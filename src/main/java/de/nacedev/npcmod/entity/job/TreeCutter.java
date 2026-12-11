package de.nacedev.npcmod.entity.job;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.util.BlockWorker;
import de.nacedev.npcmod.util.Mover;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Faellt einen Baum: hinlaufen, Stamm von unten nach oben abhacken (mit Axt schneller);
 * was zu hoch ist, faellt danach um. Merkt sich die Stellen zum Nachpflanzen.
 */
public final class TreeCutter {
    public static final int RUNNING = 0;
    public static final int DONE = 1;
    public static final int FAILED = -1;

    private final NpcEntity npc;
    private final Mover mover;
    private final BlockWorker worker;

    @Nullable
    private BlockPos base;
    @Nullable
    private BlockPos lastBase;
    private final List<BlockPos> logs = new ArrayList<>();
    private final List<BlockPos> replant = new ArrayList<>();
    @Nullable
    private Item sapling;
    private int phase;
    private int timer;
    private int walkFails;
    public int treesFelled;

    public TreeCutter(NpcEntity npc, Mover mover, BlockWorker worker) {
        this.npc = npc;
        this.mover = mover;
        this.worker = worker;
    }

    // ------------------------------------------------------------------ Erkennung

    /** Unterster Stamm eines natuerlichen Baumes (Erde darunter, nicht-gesetzte Blaetter oben)? */
    public static boolean isTreeBase(ServerLevel level, BlockPos pos, BlockState s) {
        if (!s.is(BlockTags.LOGS)) return false;
        BlockState below = level.getBlockState(pos.below());
        if (below.is(BlockTags.LOGS)) return false;
        if (!below.is(BlockTags.DIRT) && !below.is(BlockTags.SAND)) return false;
        return hasNaturalLeaves(level, pos);
    }

    private static boolean hasNaturalLeaves(ServerLevel level, BlockPos base) {
        BlockPos.MutableBlockPos m = base.mutable();
        int top = base.getY();
        for (int i = 0; i < 40; i++) {
            m.setY(base.getY() + i);
            if (!level.getBlockState(m).is(BlockTags.LOGS)) break;
            top = base.getY() + i;
        }
        if (top - base.getY() < 2) return false;
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                for (int dy = -3; dy <= 2; dy++) {
                    m.set(base.getX() + dx, top + dy, base.getZ() + dz);
                    BlockState s = level.getBlockState(m);
                    if (s.getBlock() instanceof LeavesBlock && s.hasProperty(LeavesBlock.PERSISTENT) && !s.getValue(LeavesBlock.PERSISTENT)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** Alle zusammenhaengenden Staemme (auch Aeste), von unten nach oben sortiert. */
    public static List<BlockPos> collectLogs(ServerLevel level, BlockPos base) {
        List<BlockPos> out = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        queue.add(base);
        seen.add(base);
        while (!queue.isEmpty() && out.size() < 300) {
            BlockPos p = queue.poll();
            if (!level.getBlockState(p).is(BlockTags.LOGS)) continue;
            out.add(p);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = 0; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) continue;
                        BlockPos n = p.offset(dx, dy, dz);
                        if (n.getY() < base.getY() || Math.abs(n.getX() - base.getX()) > 7 || Math.abs(n.getZ() - base.getZ()) > 7) continue;
                        if (seen.add(n)) queue.add(n);
                    }
                }
            }
        }
        out.sort(Comparator.<BlockPos>comparingInt(BlockPos::getY).thenComparingDouble(p -> p.distSqr(base)));
        return out;
    }

    /** Passender Setzling zum Stamm (Eichenstamm -> Eichensetzling ...). */
    @Nullable
    public static Item saplingFor(Block log) {
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(log);
        if (id == null) return null;
        String path = id.getPath().replace("stripped_", "");
        String[] candidates = {path.replace("_log", "_sapling"), path.replace("_wood", "_sapling"), path.replace("_log", "_propagule")};
        for (String c : candidates) {
            Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(id.getNamespace(), c));
            if (item instanceof BlockItem) return item;
        }
        return null;
    }

    // ------------------------------------------------------------------ Faellen

    public void begin(BlockPos treeBase) {
        ServerLevel level = (ServerLevel) npc.level();
        base = treeBase.immutable();
        lastBase = base;
        logs.clear();
        logs.addAll(collectLogs(level, base));
        replant.clear();
        for (BlockPos p : logs) {
            if (p.getY() == base.getY() && level.getBlockState(p.below()).is(BlockTags.DIRT)) replant.add(p);
        }
        sapling = saplingFor(level.getBlockState(base).getBlock());
        phase = 0;
        timer = 0;
        walkFails = 0;
    }

    public boolean active() {
        return base != null;
    }

    @Nullable
    public BlockPos base() {
        return base;
    }

    /** Der zuletzt begonnene Baum (auch nach Abbruch). */
    @Nullable
    public BlockPos lastBase() {
        return lastBase;
    }

    /** Stellen zum Nachpflanzen nach dem Faellen. */
    public List<BlockPos> replantSpots() {
        return replant;
    }

    @Nullable
    public Item sapling() {
        return sapling;
    }

    public void cancel() {
        worker.reset();
        base = null;
    }

    public int tick() {
        if (base == null) return FAILED;
        ServerLevel level = (ServerLevel) npc.level();
        logs.removeIf(p -> !level.getBlockState(p).is(BlockTags.LOGS));
        if (logs.isEmpty()) {
            finishTree();
            return DONE;
        }
        if (phase == 0) {
            npc.setStatus("Geht zu einem Baum");
            int r = mover.near(logs.get(0), 3.5D, npc.settings.sprint);
            if (r == Mover.FAILED) {
                base = null;
                return FAILED;
            }
            if (r == Mover.ARRIVED) phase = 1;
            return RUNNING;
        }
        if (phase == 1) {
            npc.setStatus("Fällt einen Baum");
            BlockPos next = logs.get(0);
            double d2 = Mover.eyeDistSqr(npc, next);
            if (d2 <= 4.6D * 4.6D) {
                int r = worker.breakBlock(next);
                if (r == BlockWorker.FAILED) logs.remove(0);
                return RUNNING;
            }
            if (next.getY() - npc.getY() > 3.0D) {
                // Rest ist zu hoch: der Baum faellt um
                phase = 2;
                timer = 0;
                level.playSound(null, next, SoundEvents.WOOD_BREAK, SoundSource.BLOCKS, 1.0F, 0.6F);
                return RUNNING;
            }
            int r = mover.near(next, 4.0D, false);
            if (r == Mover.FAILED && ++walkFails > 2) phase = 2;
            return RUNNING;
        }
        // Phase 2: Baum faellt (ein Stamm pro 2 Ticks)
        npc.setStatus("Baum fällt!");
        npc.markWorking();
        if (++timer % 2 == 0) {
            BlockPos p = logs.remove(0);
            npc.getLookControl().setLookAt(p.getX() + 0.5D, p.getY() + 0.5D, p.getZ() + 0.5D);
            worker.breakInstantly(p);
        }
        return RUNNING;
    }

    private void finishTree() {
        treesFelled++;
        ItemStack axe = npc.getMainHandItem();
        if (!axe.isEmpty() && axe.isDamageableItem() && axe.is(ItemTags.AXES)) {
            axe.hurtAndBreak(1, npc, e -> e.broadcastBreakEvent(net.minecraft.world.entity.EquipmentSlot.MAINHAND));
        }
        base = null;
    }
}
