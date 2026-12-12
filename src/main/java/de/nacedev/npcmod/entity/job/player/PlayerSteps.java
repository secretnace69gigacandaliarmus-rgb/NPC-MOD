package de.nacedev.npcmod.entity.job.player;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.entity.job.AreaScanner;
import de.nacedev.npcmod.entity.job.DepositRoutine;
import de.nacedev.npcmod.entity.job.TreeCutter;
import de.nacedev.npcmod.entity.job.Tunneler;
import de.nacedev.npcmod.util.BlockRules;
import de.nacedev.npcmod.util.BlockWorker;
import de.nacedev.npcmod.util.Gear;
import de.nacedev.npcmod.util.Inv;
import de.nacedev.npcmod.util.Mover;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.portal.PortalShape;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/**
 * Die einzelnen Arbeitsschritte des Spieler-Modus.
 */
final class PlayerSteps {
    private PlayerSteps() {}

    // ------------------------------------------------------------------ Holz

    /** Baum in der Naehe suchen und faellen; findet er keinen, erkundet er die Gegend. */
    static final class GatherWood implements Step {
        private final PlayerJob job;
        private final NpcEntity npc;
        private final AreaScanner scanner = new AreaScanner();
        private final TreeCutter cutter;
        private final int trees;
        private int felled;
        private int explores;
        @Nullable
        private BlockPos explore;
        private int collect;

        GatherWood(PlayerJob job, int trees) {
            this.job = job;
            this.npc = job.npc();
            this.cutter = job.cutter();
            this.trees = trees;
        }

        @Override
        public String name() {
            return "Hackt Holz";
        }

        @Override
        public int tick() {
            if (collect > 0) {
                collect--;
                if (!job.collector().tick(8.0D)) npc.setStatus(name());
                if (collect == 0 && felled >= trees) return DONE;
                return RUNNING;
            }
            if (cutter.active()) {
                int r = cutter.tick();
                if (r == TreeCutter.DONE) {
                    felled++;
                    job.milestone("wood", "Endlich Holz! Jetzt kann ich mir Werkzeug bauen.");
                    collect = 60;
                } else if (r == TreeCutter.FAILED && cutter.lastBase() != null) {
                    job.badTrees.add(cutter.lastBase());
                }
                return RUNNING;
            }
            if (explore != null) {
                npc.setStatus("Erkundet die Gegend");
                int r = job.mover().stand(explore, false);
                if (r != Mover.MOVING) {
                    explore = null;
                    scanner.stop();
                }
                return RUNNING;
            }
            npc.setStatus("Sucht Bäume");
            if (!scanner.active()) scanner.start(npc.blockPosition(), 40, 10, 24);
            BlockPos base = scanner.step(job.level(), (lvl, pos, st) -> !job.badTrees.contains(pos) && job.inArea(pos) && TreeCutter.isTreeBase(lvl, pos, st), 128);
            if (base != null) {
                scanner.stop();
                cutter.begin(base);
                return RUNNING;
            }
            if (!scanner.active()) {
                if (++explores > 4) return felled > 0 ? DONE : FAILED;
                explore = job.exploreTarget(32);
                if (explore == null) return felled > 0 ? DONE : FAILED;
            }
            return RUNNING;
        }

        @Override
        public void abort() {
            cutter.cancel();
        }
    }

    // ------------------------------------------------------------------ Mine

    /** In die eigene Mine gehen, graben bis das Ziel erreicht ist, und wieder heraus. */
    static final class Mine implements Step {
        private final PlayerJob job;
        private final NpcEntity npc;
        private final BooleanSupplier quota;
        private final String goal;
        private int phase;
        private int idx;
        private int fails;
        private boolean blocked;
        final int dugAtStart;

        Mine(PlayerJob job, int targetY, BooleanSupplier quota, String goal, boolean obsidian) {
            this.job = job;
            this.npc = job.npc();
            this.quota = quota;
            this.goal = goal;
            Tunneler t = job.mine;
            // Der alte Stollen liegt ausserhalb des (inzwischen begrenzten) Gebiets: neuen anfangen
            if (t.started() && !job.inArea(t.cursor)) job.restartMine();
            if (!t.started()) t.begin(job.mineEntrance(), job.mineDirection(), targetY);
            else if (targetY < t.targetY) t.retarget(targetY);
            // Jeder neue Versuch darf wieder in alle Richtungen probieren
            t.blockedTurns = 0;
            this.dugAtStart = t.dug;
            t.convertLava = obsidian;
            t.setWanted(s -> BlockRules.isOre(s) || (obsidian && s.is(Blocks.OBSIDIAN)) || (job.wantsGravel() && s.is(Blocks.GRAVEL)));
        }

        @Override
        public String name() {
            return goal;
        }

        @Override
        public int tick() {
            Tunneler t = job.mine;
            switch (phase) {
                case 0 -> {
                    if (idx >= t.trail.size()) {
                        phase = 1;
                        return RUNNING;
                    }
                    npc.setStatus("Geht in die Mine");
                    walkTrail(t.trail.get(idx), 1);
                }
                case 1 -> {
                    npc.setStatus(goal);
                    if (quota.getAsBoolean()) return back();
                    if (Inv.freeSlots(npc.getInventory()) <= 2) {
                        job.dropJunk();
                        if (Inv.freeSlots(npc.getInventory()) <= 2) return back();
                    }
                    if (t.trailFull()) {
                        blocked = true;
                        return back();
                    }
                    int r = t.tick();
                    if (r == Tunneler.NEED_TOOL) return back();
                    if (r == Tunneler.BLOCKED) {
                        blocked = true;
                        npc.say("Hier geht es nicht weiter.");
                        t.retarget(t.targetY);
                        return back();
                    }
                }
                default -> {
                    if (idx < 0) {
                        return blocked ? FAILED : DONE;
                    }
                    npc.setStatus("Kommt aus der Mine");
                    walkTrail(t.trail.get(Math.min(idx, t.trail.size() - 1)), -1);
                }
            }
            return RUNNING;
        }

        private int back() {
            job.mine.interrupt();
            phase = 2;
            idx = job.mine.trail.size() - 1;
            fails = 0;
            return RUNNING;
        }

        private void walkTrail(BlockPos p, int step) {
            int r = job.mover().stand(p, false);
            if (r == Mover.ARRIVED) {
                idx += step;
                fails = 0;
            } else if (r == Mover.FAILED && ++fails >= 2) {
                // Ausserhalb des begrenzten Gebiets wird nicht "durchgeschlupft", der Punkt wird nur uebersprungen
                if (!job.mover().fenced(p)) npc.moveTo(p.getX() + 0.5D, p.getY(), p.getZ() + 0.5D, npc.getYRot(), npc.getXRot());
                idx += step;
                fails = 0;
            }
        }

        @Override
        public void abort() {
            job.mine.interrupt();
        }

        @Override
        public void interrupted() {
            job.mine.interrupt();
        }

        /** Endete der Versuch blockiert, ohne einen einzigen Schritt weiterzukommen? */
        boolean blockedWithoutProgress() {
            return blocked && job.mine.dug == dugAtStart;
        }

        @Override
        public String debug() {
            return "Phase " + phase + " idx " + idx + "/" + job.mine.trail.size() + (blocked ? " blockiert" : "");
        }
    }

    /** Nach dem Tod: zur Todesstelle gehen und die fallen gelassenen Sachen einsammeln. */
    static final class Recover implements Step {
        private final PlayerJob job;
        private final NpcEntity npc;
        private final BlockPos where;
        private int timer;
        private boolean arrived;

        Recover(PlayerJob job, BlockPos where) {
            this.job = job;
            this.npc = job.npc();
            this.where = where;
        }

        @Override
        public String name() {
            return "Holt seine Sachen zurück";
        }

        @Override
        public int tick() {
            npc.setStatus(name());
            if (++timer > 1200) return FAILED;
            if (!arrived) {
                if (npc.hurtTime > 0) return FAILED;
                int r = job.mover().near(where, 3.0D, false);
                if (r == Mover.FAILED) return FAILED;
                if (r == Mover.ARRIVED) {
                    arrived = true;
                    timer = 1000;
                }
                return RUNNING;
            }
            if (job.collector().tick(8.0D)) return RUNNING;
            return timer > 1060 ? DONE : RUNNING;
        }
    }

    // ------------------------------------------------------------------ Kiste

    static final class Deposit implements Step {
        private final PlayerJob job;
        private final DepositRoutine routine;
        private final BlockPos chest;
        @Nullable
        private final Predicate<ItemStack> take;

        Deposit(PlayerJob job, BlockPos chest, @Nullable Predicate<ItemStack> take) {
            this.job = job;
            this.chest = chest;
            this.take = take;
            this.routine = new DepositRoutine(job.npc(), job.mover());
            this.routine.begin();
        }

        @Override
        public String name() {
            return "Räumt seine Kiste ein";
        }

        @Override
        public int tick() {
            int r = routine.tick(chest, 1, job::keepCount, take, 64);
            if (r == DepositRoutine.RUNNING) return RUNNING;
            return r == DepositRoutine.DONE ? DONE : FAILED;
        }
    }

    // ------------------------------------------------------------------ Essen & Schlafen

    static final class Eat implements Step {
        private final PlayerJob job;
        private final NpcEntity npc;
        private int phase;
        private int timer;
        private ItemStack previous = ItemStack.EMPTY;
        @javax.annotation.Nullable
        private FoodProperties fp0;

        Eat(PlayerJob job) {
            this.job = job;
            this.npc = job.npc();
        }

        @Override
        public String name() {
            return "Isst etwas";
        }

        @Override
        public int tick() {
            npc.setStatus(name());
            if (phase == 0) {
                int slot = bestFood();
                if (slot < 0) return FAILED;
                previous = npc.getMainHandItem().copy();
                Gear.swapIntoHand(npc, slot);
                npc.startUsingItem(InteractionHand.MAIN_HAND);
                phase = 1;
                return RUNNING;
            }
            ItemStack food = npc.getMainHandItem();
            if (fp0 == null) fp0 = food.getFoodProperties(npc);
            if (npc.isUsingItem() && ++timer < 60) return RUNNING;
            FoodProperties fp = fp0 != null ? fp0 : food.getFoodProperties(npc);
            if (npc.isPlayerMode()) {
                // Wie ein Spieler: Essen fuellt den Hunger, geheilt wird ueber den vollen Magen
                if (fp != null) npc.hunger.eat(fp.getNutrition(), fp.getSaturationModifier());
            } else {
                npc.heal(fp != null ? Math.max(2, fp.getNutrition()) : 2);
            }
            if (npc.isUsingItem()) {
                npc.stopUsingItem();
                if (!food.isEmpty() && fp != null) food.shrink(1);
            }
            Gear.emptyHand(npc);
            return DONE;
        }

        private int bestFood() {
            int best = -1;
            int bestVal = 0;
            for (int i = 0; i < npc.getInventory().getContainerSize(); i++) {
                ItemStack s = npc.getInventory().getItem(i);
                FoodProperties fp = s.getFoodProperties(npc);
                if (fp == null || s.is(Items.ROTTEN_FLESH) || s.is(Items.SPIDER_EYE) || s.is(Items.POISONOUS_POTATO)) continue;
                if (fp.getNutrition() > bestVal) {
                    bestVal = fp.getNutrition();
                    best = i;
                }
            }
            return best;
        }
    }

    static final class Sleep implements Step {
        private final PlayerJob job;
        private final NpcEntity npc;
        private final BlockPos bed;
        private int phase;

        Sleep(PlayerJob job, BlockPos bed) {
            this.job = job;
            this.npc = job.npc();
            this.bed = bed;
        }

        @Override
        public String name() {
            return "Geht schlafen";
        }

        @Override
        public int tick() {
            ServerLevel level = job.level();
            if (!(level.getBlockState(bed).getBlock() instanceof BedBlock)) return FAILED;
            if (!level.isNight()) return DONE;
            if (phase == 0) {
                npc.setStatus(name());
                int r = job.mover().near(bed, 2.0D, false);
                if (r == Mover.FAILED) return FAILED;
                if (r == Mover.ARRIVED) {
                    if (level.getBlockState(bed).getValue(BedBlock.OCCUPIED)) return FAILED;
                    npc.startSleeping(bed);
                    job.chatMaybe("Gute Nacht!");
                    phase = 1;
                }
                return RUNNING;
            }
            return npc.isSleeping() ? DONE : FAILED;
        }
    }

    // ------------------------------------------------------------------ Jagen

    static final class Hunt implements Step {
        private final PlayerJob job;
        private final NpcEntity npc;
        @Nullable
        private LivingEntity prey;
        private int timer;

        Hunt(PlayerJob job, LivingEntity prey) {
            this.job = job;
            this.npc = job.npc();
            this.prey = prey;
        }

        static boolean isPrey(LivingEntity e, boolean wantWool) {
            if (!(e instanceof Animal a) || a.isBaby()) return false;
            if (wantWool) return e instanceof Sheep s && !s.isSheared();
            return e instanceof Cow || e instanceof Pig || e instanceof Chicken || e instanceof Sheep;
        }

        @Override
        public String name() {
            return "Geht jagen";
        }

        @Override
        public int tick() {
            npc.setStatus(name());
            timer++;
            if (prey != null && prey.isAlive()) {
                if (timer > 600) return FAILED;
                npc.setTarget(prey);
                return RUNNING;
            }
            prey = null;
            if (timer > 700 || !job.collector().tick(8.0D)) return DONE;
            return RUNNING;
        }
    }

    // ------------------------------------------------------------------ Eimer, Feuerstein

    static final class FillBucket implements Step {
        private final PlayerJob job;
        private final NpcEntity npc;
        private final AreaScanner scanner = new AreaScanner();
        @Nullable
        private BlockPos water;
        private int explores;
        @Nullable
        private BlockPos explore;

        FillBucket(PlayerJob job) {
            this.job = job;
            this.npc = job.npc();
        }

        @Override
        public String name() {
            return "Holt Wasser mit dem Eimer";
        }

        @Override
        public int tick() {
            npc.setStatus(name());
            ServerLevel level = job.level();
            if (water == null) {
                if (explore != null) {
                    if (job.mover().stand(explore, false) != Mover.MOVING) {
                        explore = null;
                        scanner.stop();
                    }
                    return RUNNING;
                }
                if (!scanner.active()) scanner.start(npc.blockPosition(), 40, 12, 12);
                water = scanner.step(level, (lvl, p, s) -> s.getFluidState().is(FluidTags.WATER) && s.getFluidState().isSource()
                        && lvl.getBlockState(p.above()).isAir() && job.inArea(p), 128);
                if (water == null && !scanner.active()) {
                    if (++explores > 4) return FAILED;
                    explore = job.exploreTarget(40);
                    if (explore == null) return FAILED;
                }
                return RUNNING;
            }
            int r = job.mover().near(water, 4.0D, false);
            if (r == Mover.FAILED) {
                water = null;
                scanner.stop();
                return RUNNING;
            }
            if (r != Mover.ARRIVED) return RUNNING;
            if (Inv.remove(npc.getInventory(), s -> s.is(Items.BUCKET), 1) == 0) return FAILED;
            npc.getInventory().addItem(new ItemStack(Items.WATER_BUCKET));
            npc.swing(InteractionHand.MAIN_HAND);
            npc.getLookControl().setLookAt(Vec3.atCenterOf(water));
            level.playSound(null, water, SoundEvents.BUCKET_FILL, SoundSource.NEUTRAL, 1.0F, 1.0F);
            return DONE;
        }
    }

    /** Kies setzen und abbauen, bis Feuerstein herauskommt (der klassische Trick). */
    static final class Flint implements Step {
        private final PlayerJob job;
        private final NpcEntity npc;
        @Nullable
        private BlockPos spot;
        private int tries;

        Flint(PlayerJob job) {
            this.job = job;
            this.npc = job.npc();
        }

        @Override
        public String name() {
            return "Sucht Feuerstein im Kies";
        }

        @Override
        public int tick() {
            npc.setStatus(name());
            ServerLevel level = job.level();
            if (Inv.count(npc.getInventory(), s -> s.is(Items.FLINT)) > 0) return DONE;
            if (spot == null) {
                if (Inv.count(npc.getInventory(), s -> s.is(Items.GRAVEL)) == 0 || ++tries > 40) return FAILED;
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    BlockPos p = npc.blockPosition().relative(d);
                    if (level.getBlockState(p).isAir() && BlockRules.solidGround(level, p.below())
                            && job.worker().place(p, s -> s.is(Items.GRAVEL), null)) {
                        spot = p;
                        break;
                    }
                }
                if (spot == null) return FAILED;
                return RUNNING;
            }
            int r = job.worker().breakBlock(spot);
            if (r != BlockWorker.RUNNING) spot = null;
            return RUNNING;
        }
    }

    // ------------------------------------------------------------------ Netherportal

    static final class BuildPortal implements Step {
        private final PlayerJob job;
        private final NpcEntity npc;
        private final BlockPos base;
        private final List<BlockPos> clear = new ArrayList<>();
        private final List<BlockPos> frame = new ArrayList<>();
        private int phase;
        private int delay;

        BuildPortal(PlayerJob job, BlockPos base) {
            this.job = job;
            this.npc = job.npc();
            this.base = base;
            for (int y = 4; y >= 0; y--) {
                for (int x = 0; x <= 3; x++) clear.add(base.offset(x, y, 0));
            }
            frame.add(base.offset(1, 0, 0));
            frame.add(base.offset(2, 0, 0));
            for (int y = 1; y <= 3; y++) {
                frame.add(base.offset(0, y, 0));
                frame.add(base.offset(3, y, 0));
            }
            frame.add(base.offset(1, 4, 0));
            frame.add(base.offset(2, 4, 0));
        }

        /** Freie Stelle fuer das Portal vor dem Haus (oder in der Naehe der Basis). */
        @Nullable
        static BlockPos findSite(ServerLevel level, BlockPos near) {
            for (int r = 0; r <= 12; r += 2) {
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4.0D;
                    int x = near.getX() + (int) Math.round(Math.cos(a) * r);
                    int z = near.getZ() + (int) Math.round(Math.sin(a) * r);
                    int y = BlockRules.standY(level, x, z, near.getY(), 4, 6);
                    if (y == Integer.MIN_VALUE) continue;
                    BlockPos b = new BlockPos(x, y, z);
                    if (ok(level, b)) return b;
                }
            }
            return null;
        }

        private static boolean ok(ServerLevel level, BlockPos b) {
            for (int x = 0; x <= 3; x++) {
                if (!BlockRules.solidGround(level, b.offset(x, -1, 0)) && !(x == 0 || x == 3)) return false;
                for (int y = 0; y <= 4; y++) {
                    BlockState s = level.getBlockState(b.offset(x, y, 0));
                    if (!s.isAir() && !(s.canBeReplaced() && s.getFluidState().isEmpty())) return false;
                }
                for (int dz = -3; dz <= -1; dz++) {
                    BlockState s = level.getBlockState(b.offset(x, 0, dz));
                    if (BlockRules.isFluid(s)) return false;
                }
            }
            return true;
        }

        @Override
        public String name() {
            return "Baut ein Netherportal";
        }

        @Override
        public int tick() {
            ServerLevel level = job.level();
            npc.setStatus(name());
            if (delay > 0) {
                delay--;
                return RUNNING;
            }
            BlockPos stand = base.offset(1, 0, -2);
            if (phase == 0) {
                int r = job.mover().stand(stand, false);
                if (r == Mover.FAILED) npc.moveTo(stand.getX() + 0.5D, stand.getY(), stand.getZ() + 0.5D, npc.getYRot(), 0.0F);
                if (r != Mover.MOVING) phase = 1;
                return RUNNING;
            }
            if (phase == 1) {
                while (!clear.isEmpty()) {
                    BlockPos p = clear.get(0);
                    BlockState s = level.getBlockState(p);
                    if (s.isAir() || frame.contains(p) && s.is(Blocks.OBSIDIAN) || s.is(Blocks.NETHER_PORTAL)) {
                        clear.remove(0);
                        continue;
                    }
                    int r = job.worker().breakBlock(p);
                    if (r != BlockWorker.RUNNING) clear.remove(0);
                    return RUNNING;
                }
                phase = 2;
                return RUNNING;
            }
            if (phase == 2) {
                for (BlockPos p : frame) {
                    if (level.getBlockState(p).is(Blocks.OBSIDIAN)) continue;
                    if (!job.worker().place(p, s -> s.is(Items.OBSIDIAN), null)) return FAILED;
                    delay = 4;
                    return RUNNING;
                }
                phase = 3;
                return RUNNING;
            }
            // Anzuenden
            int slot = Inv.findSlot(npc.getInventory(), s -> s.is(Items.FLINT_AND_STEEL));
            if (slot < 0) return FAILED;
            BlockPos inside = base.offset(1, 1, 0);
            if (level.getBlockState(inside).is(Blocks.NETHER_PORTAL)) {
                job.portalBuilt = true;
                return DONE;
            }
            Gear.swapIntoHand(npc, slot);
            npc.getLookControl().setLookAt(Vec3.atCenterOf(inside));
            npc.swing(InteractionHand.MAIN_HAND);
            level.playSound(null, inside, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 1.0F, level.random.nextFloat() * 0.4F + 0.8F);
            var shape = PortalShape.findEmptyPortalShape(level, inside, Direction.Axis.X);
            if (shape.isEmpty()) return FAILED;
            shape.get().createPortalBlocks();
            npc.getMainHandItem().hurtAndBreak(1, npc, e -> e.broadcastBreakEvent(EquipmentSlot.MAINHAND));
            job.portalBuilt = true;
            return DONE;
        }
    }

    /** In ein Netherportal laufen (die Reise selbst macht Minecraft). */
    static final class EnterPortal implements Step {
        private final PlayerJob job;
        private final NpcEntity npc;
        private final BlockPos near;
        @Nullable
        private BlockPos portal;
        private int timer;

        EnterPortal(PlayerJob job, BlockPos near) {
            this.job = job;
            this.npc = job.npc();
            this.near = near;
        }

        @Override
        public String name() {
            return "Geht durchs Netherportal";
        }

        @Override
        public int tick() {
            npc.setStatus(name());
            ServerLevel level = job.level();
            if (portal == null) {
                for (BlockPos p : BlockPos.betweenClosed(near.offset(-6, -4, -6), near.offset(6, 4, 6))) {
                    if (level.getBlockState(p).is(Blocks.NETHER_PORTAL) && !level.getBlockState(p.below()).is(Blocks.NETHER_PORTAL)) {
                        portal = p.immutable();
                        break;
                    }
                }
                if (portal == null) return FAILED;
            }
            if (!level.getBlockState(portal).is(Blocks.NETHER_PORTAL)) return FAILED;
            int r = job.mover().stand(portal, false);
            if (r == Mover.FAILED || ++timer > 400) {
                npc.moveTo(portal.getX() + 0.5D, portal.getY(), portal.getZ() + 0.5D, npc.getYRot(), 0.0F);
            }
            return timer > 600 ? FAILED : RUNNING;
        }
    }

    /** Im Nether umsehen: Quarz und Gold abbauen, nicht zu weit vom Portal weg. */
    static final class NetherExplore implements Step {
        private final PlayerJob job;
        private final NpcEntity npc;
        private final BlockPos portal;
        private final AreaScanner scanner = new AreaScanner();
        @Nullable
        private BlockPos ore;
        @Nullable
        private BlockPos walk;
        private int timer;

        NetherExplore(PlayerJob job, BlockPos portal) {
            this.job = job;
            this.npc = job.npc();
            this.portal = portal;
        }

        @Override
        public String name() {
            return "Erkundet den Nether";
        }

        private static boolean isNetherOre(BlockState s) {
            return s.is(Blocks.NETHER_QUARTZ_ORE) || s.is(Blocks.NETHER_GOLD_ORE);
        }

        @Override
        public int tick() {
            npc.setStatus(name());
            ServerLevel level = job.level();
            if (++timer > 600) return DONE;
            if (ore != null) {
                if (!isNetherOre(level.getBlockState(ore))) {
                    ore = null;
                    return RUNNING;
                }
                int r = job.mover().near(ore, 4.0D, false);
                if (r == Mover.FAILED) {
                    ore = null;
                    return RUNNING;
                }
                if (r == Mover.ARRIVED && job.worker().breakBlock(ore) != BlockWorker.RUNNING) {
                    job.milestone("quartz", "Ich habe Netherquarz gefunden!");
                    ore = null;
                }
                return RUNNING;
            }
            if (timer % 40 == 1) {
                scanner.start(npc.blockPosition(), 8, 4, 4);
                ore = scanner.step(level, (lvl, p, s) -> isNetherOre(s) && exposed(lvl, p), 400);
                if (ore != null) return RUNNING;
            }
            if (walk == null) {
                npc.restrictTo(portal, 18);
                Vec3 v = LandRandomPos.getPos(npc, 10, 4);
                npc.clearRestriction();
                walk = v != null ? BlockPos.containing(v) : portal;
            }
            if (job.mover().stand(walk, false) != Mover.MOVING) walk = null;
            return RUNNING;
        }

        private static boolean exposed(ServerLevel level, BlockPos p) {
            for (Direction d : Direction.values()) {
                if (level.getBlockState(p.relative(d)).isAir()) return true;
            }
            return false;
        }
    }

    /** Herumlaufen und sich umsehen (Freizeit). */
    static final class Stroll implements Step {
        private final PlayerJob job;
        private final NpcEntity npc;
        private final BlockPos center;
        private int timer;
        @Nullable
        private BlockPos walk;

        Stroll(PlayerJob job, BlockPos center) {
            this.job = job;
            this.npc = job.npc();
            this.center = center;
        }

        @Override
        public String name() {
            return "Macht eine Pause";
        }

        @Override
        public int tick() {
            npc.setStatus(name());
            if (++timer > 400) return DONE;
            if (walk == null) {
                if (npc.getRandom().nextInt(40) != 0) return RUNNING;
                npc.restrictTo(center, 12);
                Vec3 v = LandRandomPos.getPos(npc, 8, 3);
                npc.clearRestriction();
                walk = v != null ? BlockPos.containing(v) : center;
            }
            if (job.mover().stand(walk, false, Mover.STROLL) != Mover.MOVING) walk = null;
            return RUNNING;
        }
    }

    static boolean isFood(ItemStack s, LivingEntity e) {
        return s.getFoodProperties(e) != null && !s.is(Items.ROTTEN_FLESH) && !s.is(Items.SPIDER_EYE) && !s.is(Items.POISONOUS_POTATO);
    }
}
