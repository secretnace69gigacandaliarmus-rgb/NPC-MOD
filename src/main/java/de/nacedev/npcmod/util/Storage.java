package de.nacedev.npcmod.util;

import de.nacedev.npcmod.entity.NpcEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

import javax.annotation.Nullable;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/**
 * Kisten/Faesser in der Naehe finden, Sachen einlagern und herausnehmen.
 */
public final class Storage {
    private Storage() {}

    /** Naechste Kiste oder naechstes Fass im Umkreis. */
    @Nullable
    public static BlockPos findContainer(ServerLevel level, BlockPos center, int radius) {
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        int minCx = (center.getX() - radius) >> 4, maxCx = (center.getX() + radius) >> 4;
        int minCz = (center.getZ() - radius) >> 4, maxCz = (center.getZ() + radius) >> 4;
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                if (!level.hasChunk(cx, cz)) continue;
                LevelChunk chunk = level.getChunk(cx, cz);
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (!(be instanceof ChestBlockEntity) && !(be instanceof BarrelBlockEntity)) continue;
                    BlockPos p = be.getBlockPos();
                    if (Math.abs(p.getY() - center.getY()) > radius) continue;
                    double d = p.distSqr(center);
                    if (d <= (double) radius * radius && d < bestD) {
                        bestD = d;
                        best = p.immutable();
                    }
                }
            }
        }
        return best;
    }

    @Nullable
    public static Container containerAt(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock chest) {
            return ChestBlock.getContainer(chest, state, level, pos, true);
        }
        BlockEntity be = level.getBlockEntity(pos);
        return be instanceof Container c ? c : null;
    }

    /** Deckel auf/zu mit Geraeusch. */
    public static void setOpen(ServerLevel level, BlockPos pos, boolean open) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock) {
            level.blockEvent(pos, state.getBlock(), 1, open ? 1 : 0);
            level.playSound(null, pos, open ? SoundEvents.CHEST_OPEN : SoundEvents.CHEST_CLOSE, SoundSource.BLOCKS, 0.5F, level.random.nextFloat() * 0.1F + 0.9F);
        } else if (state.getBlock() instanceof BarrelBlock && state.hasProperty(BarrelBlock.OPEN)) {
            level.setBlock(pos, state.setValue(BarrelBlock.OPEN, open), 3);
            level.playSound(null, pos, open ? SoundEvents.BARREL_OPEN : SoundEvents.BARREL_CLOSE, SoundSource.BLOCKS, 0.5F, level.random.nextFloat() * 0.1F + 0.9F);
        }
    }

    /**
     * Lagert alles ein, was der NPC nicht behalten will. 'keep' gibt an, wie viele Stueck einer Sorte bleiben.
     * Gibt die Anzahl eingelagerter Gegenstaende zurueck.
     */
    public static int deposit(NpcEntity npc, Container target, ToIntFunction<ItemStack> keep) {
        SimpleContainer inv = npc.getInventory();
        int moved = 0;
        java.util.Map<net.minecraft.world.item.Item, Integer> kept = new java.util.HashMap<>();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.isEmpty()) continue;
            int allowed = keep.applyAsInt(s);
            int already = kept.getOrDefault(s.getItem(), 0);
            int stay = Math.max(0, Math.min(s.getCount(), allowed - already));
            kept.put(s.getItem(), already + stay);
            int give = s.getCount() - stay;
            if (give <= 0) continue;
            ItemStack part = s.copy();
            part.setCount(give);
            ItemStack left = HopperBlockEntity.addItem(null, target, part, null);
            int done = give - left.getCount();
            if (done > 0) {
                s.shrink(done);
                moved += done;
                if (s.isEmpty()) inv.setItem(i, ItemStack.EMPTY);
            }
        }
        if (moved > 0) {
            inv.setChanged();
            target.setChanged();
            npc.swing(InteractionHand.MAIN_HAND);
        }
        return moved;
    }

    /** Nimmt bis zu 'max' passende Gegenstaende aus dem Behaelter. */
    public static int take(NpcEntity npc, Container source, Predicate<ItemStack> want, int max) {
        int taken = 0;
        for (int i = 0; i < source.getContainerSize() && taken < max; i++) {
            ItemStack s = source.getItem(i);
            if (s.isEmpty() || !want.test(s)) continue;
            int n = Math.min(max - taken, s.getCount());
            ItemStack part = s.copy();
            part.setCount(n);
            ItemStack left = npc.getInventory().addItem(part);
            int done = n - left.getCount();
            if (done <= 0) break;
            s.shrink(done);
            if (s.isEmpty()) source.setItem(i, ItemStack.EMPTY);
            taken += done;
        }
        if (taken > 0) {
            source.setChanged();
            npc.swing(InteractionHand.MAIN_HAND);
        }
        return taken;
    }

    public static int count(Container c, Predicate<ItemStack> p) {
        return Inv.count(c, p);
    }
}
