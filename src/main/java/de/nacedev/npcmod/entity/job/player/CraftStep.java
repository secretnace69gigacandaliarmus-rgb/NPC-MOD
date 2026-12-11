package de.nacedev.npcmod.entity.job.player;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.util.BlockWorker;
import de.nacedev.npcmod.util.Inv;
import de.nacedev.npcmod.util.Mover;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

import javax.annotation.Nullable;

/**
 * Craften: an eine Werkbank gehen (oder eine aufstellen und danach wieder einpacken) und das Rezept ausfuehren.
 */
final class CraftStep implements Step {
    private final PlayerJob job;
    private final NpcEntity npc;
    private final Recipes.Recipe recipe;
    private int times;
    @Nullable
    private BlockPos table;
    private boolean tempTable;
    private int phase;
    private int timer;
    int crafted;

    CraftStep(PlayerJob job, Recipes.Recipe recipe, int times) {
        this.job = job;
        this.npc = job.npc();
        this.recipe = recipe;
        this.times = times;
    }

    @Override
    public String name() {
        return "Craftet: " + recipe.title();
    }

    @Override
    public int tick() {
        npc.setStatus(name());
        if (!recipe.table()) {
            if (++timer % 6 != 0) return RUNNING;
            if (times <= 0 || !recipe.canCraft(npc)) return crafted > 0 ? DONE : FAILED;
            recipe.craft(npc);
            npc.swing(InteractionHand.MAIN_HAND);
            crafted++;
            times--;
            return times <= 0 ? DONE : RUNNING;
        }
        ServerLevel level = (ServerLevel) npc.level();
        switch (phase) {
            case 0 -> {
                table = findTable(level);
                if (table == null) {
                    if (Inv.count(npc.getInventory(), s -> s.is(Items.CRAFTING_TABLE)) == 0) return FAILED;
                    table = placeTable(level);
                    if (table == null) return FAILED;
                    tempTable = !job.isNearBase(table, 12);
                    if (!tempTable) job.baseTable = table;
                }
                phase = 1;
                return RUNNING;
            }
            case 1 -> {
                if (!level.getBlockState(table).is(Blocks.CRAFTING_TABLE)) {
                    phase = 0;
                    return RUNNING;
                }
                int r = job.mover().near(table, 3.5D, false);
                if (r == Mover.FAILED) return FAILED;
                if (r == Mover.ARRIVED) {
                    phase = 2;
                    timer = 0;
                }
                return RUNNING;
            }
            case 2 -> {
                npc.markWorking();
                npc.getLookControl().setLookAt(table.getX() + 0.5D, table.getY() + 0.5D, table.getZ() + 0.5D);
                if (++timer % 10 != 0) return RUNNING;
                if (times > 0 && recipe.canCraft(npc)) {
                    recipe.craft(npc);
                    npc.swing(InteractionHand.MAIN_HAND);
                    crafted++;
                    times--;
                    return RUNNING;
                }
                phase = 3;
                return RUNNING;
            }
            default -> {
                if (tempTable && level.getBlockState(table).is(Blocks.CRAFTING_TABLE)) {
                    int r = job.worker().breakBlock(table);
                    if (r == BlockWorker.RUNNING) return RUNNING;
                }
                return crafted > 0 ? DONE : FAILED;
            }
        }
    }

    @Nullable
    private BlockPos findTable(ServerLevel level) {
        if (job.baseTable != null && level.getBlockState(job.baseTable).is(Blocks.CRAFTING_TABLE)
                && job.baseTable.distSqr(npc.blockPosition()) < 24 * 24) {
            return job.baseTable;
        }
        BlockPos c = npc.blockPosition();
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-6, -3, -6), c.offset(6, 3, 6))) {
            if (level.getBlockState(p).is(Blocks.CRAFTING_TABLE)) {
                double d = p.distSqr(c);
                if (d < bestD) {
                    bestD = d;
                    best = p.immutable();
                }
            }
        }
        return best;
    }

    @Nullable
    private BlockPos placeTable(ServerLevel level) {
        BlockPos c = npc.blockPosition();
        for (Direction d : Direction.Plane.HORIZONTAL) {
            for (int dist = 1; dist <= 2; dist++) {
                BlockPos p = c.relative(d, dist);
                if (level.getBlockState(p).canBeReplaced() && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)
                        && job.worker().place(p, s -> s.is(Items.CRAFTING_TABLE), null)) {
                    return p;
                }
            }
        }
        return null;
    }
}
