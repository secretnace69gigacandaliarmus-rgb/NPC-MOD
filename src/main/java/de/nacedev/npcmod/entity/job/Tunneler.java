package de.nacedev.npcmod.entity.job;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.util.BlockRules;
import de.nacedev.npcmod.util.BlockWorker;
import de.nacedev.npcmod.util.Gear;
import de.nacedev.npcmod.util.Inv;
import de.nacedev.npcmod.util.Mover;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.Tags;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Graebt wie ein Spieler: erst eine begehbare Treppe (3 Bloecke hoch) bis zur Ziel-Hoehe, dann einen
 * 1x2-Stollen im Schlangenmuster (Strip-Mining). Erze in Waenden, Decke und Boden werden mitgenommen.
 * Lava/Wasser werden nicht angegraben, Luecken im Boden werden mit Bruchstein ueberbrueckt, Fackeln gesetzt.
 */
public final class Tunneler {
    public static final int RUNNING = 0;
    public static final int MOVED = 1;
    public static final int BLOCKED = -1;
    public static final int NEED_TOOL = -2;

    private static final int MODE_STAIRS = 0;
    private static final int MODE_MAIN = 1;
    private static final int MODE_SHIFT = 2;
    private static final int MAX_TRAIL = 512;

    private final NpcEntity npc;
    private final Mover mover;
    private final BlockWorker worker;

    @Nullable
    public BlockPos cursor;
    public Direction dir = Direction.NORTH;
    public Direction mainDir = Direction.NORTH;
    public Direction shiftDir = Direction.EAST;
    public int targetY = 16;
    public int segment;
    public int mode;
    public int blockedTurns;
    public int dug;
    public int oresMined;
    public int segmentLength = 24;
    public final List<BlockPos> trail = new ArrayList<>();

    private final List<BlockPos> plan = new ArrayList<>();
    @Nullable
    private BlockPos planNext;
    private final ArrayDeque<BlockPos> ores = new ArrayDeque<>();
    private int sinceTorch;
    private int standFails;
    private int bridges;
    private Predicate<BlockState> wanted = BlockRules::isOre;
    /** Lava mit dem Wassereimer zu Obsidian machen (Spieler-Modus, fuer das Netherportal). */
    public boolean convertLava;
    /** Gelernt: keine Bruecken ueber Luecken bauen. */
    public boolean noBridges;
    /** Gelernt: so weit Abstand zu Lava halten (1 = nur direkt daneben). */
    public int lavaRadius = 1;
    public int lavaConverted;

    public Tunneler(NpcEntity npc, Mover mover, BlockWorker worker) {
        this.npc = npc;
        this.mover = mover;
        this.worker = worker;
    }

    public void setWanted(Predicate<BlockState> wanted) {
        this.wanted = wanted;
    }

    public void begin(BlockPos start, Direction d, int targetY) {
        this.cursor = start.immutable();
        this.dir = d.getAxis().isHorizontal() ? d : Direction.NORTH;
        this.mainDir = this.dir;
        this.shiftDir = this.dir.getClockWise();
        this.targetY = targetY;
        this.mode = start.getY() > targetY ? MODE_STAIRS : MODE_MAIN;
        this.segment = 0;
        this.blockedTurns = 0;
        this.trail.clear();
        this.trail.add(cursor);
        this.plan.clear();
        this.planNext = null;
        this.ores.clear();
    }

    public boolean started() {
        return cursor != null;
    }

    /** Neues Ziel (z.B. tiefer fuer Diamanten): ab der aktuellen Stelle wieder Treppe graben. */
    public void retarget(int newY) {
        this.targetY = newY;
        if (cursor != null && cursor.getY() > newY) {
            mode = MODE_STAIRS;
            dir = mainDir;
            trail.add(cursor);
        }
    }

    private ServerLevel level() {
        return (ServerLevel) npc.level();
    }

    private boolean standingAt(BlockPos p) {
        double dx = npc.getX() - (p.getX() + 0.5D);
        double dz = npc.getZ() - (p.getZ() + 0.5D);
        return dx * dx + dz * dz < 0.5D && Math.abs(npc.getY() - p.getY()) < 0.6D;
    }

    public int tick() {
        if (cursor == null) return BLOCKED;
        ServerLevel level = level();

        // 1) Gefundene Erze abbauen
        if (!ores.isEmpty()) {
            BlockPos o = ores.peek();
            BlockState s = level.getBlockState(o);
            if (!wanted.test(s) || !BlockRules.breakable(level, o, s) || Mover.eyeDistSqr(npc, o) > 25.0D
                    || !Gear.hasToolFor(npc, s) || hazardAround(level, o, Set.of())) {
                ores.poll();
                worker.reset();
                return RUNNING;
            }
            npc.setStatus("Baut Erz ab");
            int r = worker.breakBlock(o);
            if (r != BlockWorker.RUNNING) {
                ores.poll();
                if (r == BlockWorker.DONE) {
                    oresMined++;
                    addVein(level, o);
                }
            }
            return RUNNING;
        }

        // 2) An der Stollenspitze stehen
        if (planNext == null && !standingAt(cursor)) {
            int r = mover.stand(cursor, false);
            standFails++;
            boolean close = npc.position().distanceToSqr(cursor.getX() + 0.5D, cursor.getY(), cursor.getZ() + 0.5D) < 16.0D;
            if (r == Mover.ARRIVED) {
                npc.getMoveControl().setWantedPosition(cursor.getX() + 0.5D, cursor.getY(), cursor.getZ() + 0.5D, Mover.WALK);
            }
            if ((r == Mover.FAILED || standFails > 60) && close) {
                npc.moveTo(cursor.getX() + 0.5D, cursor.getY(), cursor.getZ() + 0.5D, npc.getYRot(), npc.getXRot());
                standFails = 0;
            } else if (standFails > 400) {
                // Kommt gar nicht mehr an die Stollenspitze (z.B. verschuettet): diesen Stollen aufgeben
                standFails = 0;
                return BLOCKED;
            }
            return RUNNING;
        }
        standFails = 0;

        // 3) Naechsten Schritt planen (vorher ggf. Lava mit Wasser loeschen)
        if (planNext == null && convertLava && Inv.count(npc.getInventory(), i -> i.is(Items.WATER_BUCKET)) > 0 && convertLavaAhead(level)) {
            scanOres(level);
            return RUNNING;
        }
        if (planNext == null && !makePlan(level)) return turnOrBlock();
        npc.setStatus(mode == MODE_STAIRS ? "Gräbt eine Treppe nach unten (Y " + cursor.getY() + ")" : "Gräbt einen Stollen (Y " + cursor.getY() + ")");

        // 4) Bloecke wegschlagen (oben zuerst)
        while (!plan.isEmpty()) {
            BlockPos p = plan.get(0);
            BlockState s = level.getBlockState(p);
            if (BlockRules.passableAir(s)) {
                plan.remove(0);
                continue;
            }
            if (BlockRules.isFluid(s)) {
                plan.clear();
                planNext = null;
                return turnOrBlock();
            }
            if (s.requiresCorrectToolForDrops() && !Gear.hasToolFor(npc, s)) {
                // Ohne Spitzhacke: Werkzeug holen. Mit zu schlechter Spitzhacke (z.B. Diamanterz mit Steinspitzhacke): ausweichen
                if (!Inv.hasAll(npc, i -> i.is(net.minecraft.tags.ItemTags.PICKAXES))) return NEED_TOOL;
                plan.clear();
                planNext = null;
                return turnOrBlock();
            }
            int r = worker.breakBlock(p);
            if (r == BlockWorker.FAILED) {
                plan.clear();
                planNext = null;
                return turnOrBlock();
            }
            return RUNNING;
        }
        BlockPos next = planNext;
        if (next == null) return RUNNING;

        // 5) Boden sichern (Bruecke ueber Luecken)
        BlockPos floor = next.below();
        if (!BlockRules.solidGround(level, floor)) {
            // Nur ueber flache Luecken bauen (ein Sturz waere harmlos), hoechstens ein paar Bloecke am Stueck,
            // sonst ausweichen: nie ueber Schluchten, Lava oder ins Leere
            if (noBridges || BlockRules.isLava(level.getBlockState(floor)) || bridges >= 4 || !shallowGap(level, floor) || !placeFiller(floor)) {
                planNext = null;
                bridges = 0;
                return turnOrBlock();
            }
            bridges++;
            return RUNNING;
        }

        // 6) Einen Schritt vorgehen
        int r = mover.stand(next, false);
        if (r == Mover.MOVING) {
            if (++standFails > 100) {
                npc.moveTo(next.getX() + 0.5D, next.getY(), next.getZ() + 0.5D, npc.getYRot(), npc.getXRot());
                standFails = 0;
            }
            return RUNNING;
        }
        standFails = 0;
        if (r == Mover.FAILED || !standingAt(next)) {
            npc.moveTo(next.getX() + 0.5D, next.getY(), next.getZ() + 0.5D, npc.getYRot(), npc.getXRot());
        }
        cursor = next;
        planNext = null;
        dug++;
        segment++;
        blockedTurns = 0;
        if (BlockRules.solidGround(level, next.below(2)) || !BlockRules.isFluid(level.getBlockState(next.below(2))) && !level.getBlockState(next.below(2)).isAir()) bridges = 0;
        if (dug % 4 == 0) addTrail(cursor);
        scanOres(level);
        maybeTorch(level);
        updateMode();
        return MOVED;
    }

    /** Ist unter dieser Luecke nach hoechstens drei Bloecken fester Boden (ohne Lava)? */
    private static boolean shallowGap(ServerLevel level, BlockPos floor) {
        for (int i = 1; i <= 3; i++) {
            BlockPos b = floor.below(i);
            BlockState s = level.getBlockState(b);
            if (BlockRules.isLava(s)) return false;
            if (BlockRules.solidGround(level, b)) return true;
        }
        return false;
    }

    private void addTrail(BlockPos p) {
        if (trail.isEmpty() || !trail.get(trail.size() - 1).equals(p)) trail.add(p.immutable());
    }

    public boolean trailFull() {
        return trail.size() >= MAX_TRAIL;
    }

    private boolean makePlan(ServerLevel level) {
        BlockPos next;
        List<BlockPos> clear = new ArrayList<>(3);
        if (mode == MODE_STAIRS) {
            next = cursor.relative(dir).below();
            clear.add(next.above(2));
            clear.add(next.above());
            clear.add(next);
        } else {
            next = cursor.relative(dir);
            clear.add(next.above());
            clear.add(next);
        }
        if (next.getY() <= level.getMinBuildHeight() + 3) return false;
        // Begrenzter Arbeitsbereich: an der Grenze abbiegen (zurueck nach drinnen geht immer)
        if (npc.outsideWorkArea(next, 0.0D) && npc.homeDistXZ(next) > npc.homeDistXZ(cursor)) return false;
        Set<BlockPos> space = new HashSet<>(clear);
        space.add(cursor);
        space.add(cursor.above());
        if (mode == MODE_STAIRS) space.add(cursor.above(2));
        for (BlockPos p : clear) {
            BlockState s = level.getBlockState(p);
            if (!BlockRules.passableAir(s)) {
                if (BlockRules.isFluid(s)) return false;
                if (!BlockRules.natural(level, p, s) && !wanted.test(s)) return false;
            }
            if (hazardAround(level, p, space)) return false;
            if (lavaRadius > 1 && lavaNear(level, p, lavaRadius)) return false;
        }
        if (BlockRules.isFluid(level.getBlockState(next.below()))) return false;
        plan.clear();
        plan.addAll(clear);
        planNext = next;
        return true;
    }

    /** Lava vor dem Stollen mit Wasser in Obsidian (Quelle) bzw. Bruchstein (fliessend) verwandeln. */
    private boolean convertLavaAhead(ServerLevel level) {
        List<BlockPos> clear = new ArrayList<>(3);
        if (mode == MODE_STAIRS) {
            BlockPos next = cursor.relative(dir).below();
            clear.add(next.above(2));
            clear.add(next.above());
            clear.add(next);
            clear.add(next.below());
        } else {
            BlockPos next = cursor.relative(dir);
            clear.add(next.above());
            clear.add(next);
            clear.add(next.below());
        }
        boolean any = false;
        for (BlockPos p : clear) {
            for (Direction d : Direction.values()) {
                BlockPos n = p.relative(d);
                BlockState s = level.getBlockState(n);
                if (!BlockRules.isLava(s) || Mover.eyeDistSqr(npc, n) > 36.0D) continue;
                boolean source = s.getFluidState().isSource();
                level.setBlock(n, source ? net.minecraft.world.level.block.Blocks.OBSIDIAN.defaultBlockState()
                        : net.minecraft.world.level.block.Blocks.COBBLESTONE.defaultBlockState(), 3);
                level.levelEvent(1501, n, 0);
                if (source) lavaConverted++;
                any = true;
            }
            BlockState self = level.getBlockState(p);
            if (BlockRules.isLava(self)) {
                level.setBlock(p, self.getFluidState().isSource() ? net.minecraft.world.level.block.Blocks.OBSIDIAN.defaultBlockState()
                        : net.minecraft.world.level.block.Blocks.COBBLESTONE.defaultBlockState(), 3);
                level.levelEvent(1501, p, 0);
                any = true;
            }
        }
        if (any) {
            npc.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            level.playSound(null, npc.blockPosition(), net.minecraft.sounds.SoundEvents.BUCKET_EMPTY, net.minecraft.sounds.SoundSource.NEUTRAL, 1.0F, 1.0F);
            npc.setStatus("Löscht Lava mit Wasser");
        }
        return any;
    }

    /** Liegt neben dem Block eine Fluessigkeit, die in den Stollen laufen wuerde? */
    private static boolean lavaNear(ServerLevel level, BlockPos p, int r) {
        for (BlockPos q : BlockPos.betweenClosed(p.offset(-r, -1, -r), p.offset(r, r, r))) {
            if (BlockRules.isLava(level.getBlockState(q))) return true;
        }
        return false;
    }

    private static boolean hazardAround(ServerLevel level, BlockPos p, Set<BlockPos> space) {
        for (Direction d : Direction.values()) {
            BlockPos n = p.relative(d);
            if (space.contains(n)) continue;
            if (BlockRules.isFluid(level.getBlockState(n))) return true;
        }
        return false;
    }

    private int turnOrBlock() {
        worker.reset();
        if (++blockedTurns > 4) return BLOCKED;
        if (mode == MODE_STAIRS) {
            dir = dir.getClockWise();
            mainDir = dir;
            // Seitenrichtung fuer die spaeteren Querstollen bleibt quer zur Hauptrichtung
            if (shiftDir.getAxis() == mainDir.getAxis()) shiftDir = mainDir.getClockWise();
        } else if (mode == MODE_MAIN) {
            startShift();
        } else {
            shiftDir = shiftDir.getOpposite();
            dir = shiftDir;
            segment = 0;
        }
        addTrail(cursor);
        return RUNNING;
    }

    private void startShift() {
        mode = MODE_SHIFT;
        dir = shiftDir;
        segment = 0;
        addTrail(cursor);
    }

    private void updateMode() {
        if (mode == MODE_STAIRS) {
            if (cursor.getY() <= targetY) {
                mode = MODE_MAIN;
                mainDir = dir;
                segment = 0;
                addTrail(cursor);
            }
        } else if (mode == MODE_MAIN) {
            if (segment >= segmentLength) startShift();
        } else if (segment >= 3) {
            mode = MODE_MAIN;
            mainDir = mainDir.getOpposite();
            dir = mainDir;
            segment = 0;
            addTrail(cursor);
        }
    }

    private void scanOres(ServerLevel level) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dy = -1; dy <= 2; dy++) {
                    m.set(cursor.getX() + dx, cursor.getY() + dy, cursor.getZ() + dz);
                    if (wanted.test(level.getBlockState(m)) && !ores.contains(m)) ores.add(m.immutable());
                }
            }
        }
    }

    private void addVein(ServerLevel level, BlockPos mined) {
        for (Direction d : Direction.values()) {
            BlockPos n = mined.relative(d);
            if (ores.size() < 24 && wanted.test(level.getBlockState(n)) && !ores.contains(n) && Mover.eyeDistSqr(npc, n) <= 25.0D) {
                ores.add(n);
            }
        }
    }

    private void maybeTorch(ServerLevel level) {
        if (mode == MODE_STAIRS && cursor.getY() > 50) return;
        if (++sinceTorch < 8) return;
        if (level.getBrightness(LightLayer.BLOCK, cursor) >= 8) return;
        BlockPos behind = cursor.relative(dir.getOpposite());
        if (!level.getBlockState(behind).isAir() || !BlockRules.solidGround(level, behind.below())) return;
        if (worker.place(behind, s -> s.is(Items.TORCH), null)) sinceTorch = 0;
    }

    public static boolean isFiller(ItemStack s) {
        return s.is(Tags.Items.COBBLESTONE) || s.is(Items.COBBLED_DEEPSLATE) || s.is(Items.DIRT) || s.is(Items.NETHERRACK)
                || s.is(Items.STONE) || s.is(Items.ANDESITE) || s.is(Items.DIORITE) || s.is(Items.GRANITE) || s.is(Items.TUFF)
                || s.is(Items.BLACKSTONE) || s.is(Items.DEEPSLATE);
    }

    private boolean placeFiller(BlockPos p) {
        return worker.place(p, Tunneler::isFiller, null);
    }

    public boolean hasFiller() {
        return Inv.count(npc.getInventory(), Tunneler::isFiller) > 0;
    }

    public String debug() {
        if (cursor == null) return "kein Stollen";
        return "Start=" + (trail.isEmpty() ? "?" : trail.get(0).toShortString()) + " Spitze=" + cursor.toShortString() + " Richtung=" + dir.getName()
                + " Modus=" + mode + " Versuche=" + blockedTurns + " Gegraben=" + dug + " Spur=" + trail.size();
    }

    public void interrupt() {
        plan.clear();
        planNext = null;
        ores.clear();
        worker.reset();
    }

    // ------------------------------------------------------------------ Speichern

    public void save(CompoundTag t) {
        if (cursor != null) t.putLong("Cursor", cursor.asLong());
        t.putInt("Dir", dir.get3DDataValue());
        t.putInt("MainDir", mainDir.get3DDataValue());
        t.putInt("ShiftDir", shiftDir.get3DDataValue());
        t.putInt("TargetY", targetY);
        t.putInt("Segment", segment);
        t.putInt("Mode", mode);
        t.putInt("Dug", dug);
        t.putInt("Ores", oresMined);
        long[] arr = new long[trail.size()];
        for (int i = 0; i < arr.length; i++) arr[i] = trail.get(i).asLong();
        t.put("Trail", new LongArrayTag(arr));
    }

    public void load(CompoundTag t) {
        cursor = t.contains("Cursor") ? BlockPos.of(t.getLong("Cursor")) : null;
        dir = horizontal(Direction.from3DDataValue(t.getInt("Dir")));
        mainDir = horizontal(Direction.from3DDataValue(t.getInt("MainDir")));
        shiftDir = horizontal(Direction.from3DDataValue(t.getInt("ShiftDir")));
        targetY = t.getInt("TargetY");
        segment = t.getInt("Segment");
        mode = t.getInt("Mode");
        dug = t.getInt("Dug");
        oresMined = t.getInt("Ores");
        trail.clear();
        for (long l : t.getLongArray("Trail")) trail.add(BlockPos.of(l));
    }

    private static Direction horizontal(Direction d) {
        return d.getAxis().isHorizontal() ? d : Direction.NORTH;
    }
}
