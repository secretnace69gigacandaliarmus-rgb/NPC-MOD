package de.nacedev.npcmod.entity.job;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Durchsucht ein Gebiet Saeule fuer Saeule (die naechsten zuerst), verteilt auf mehrere Ticks.
 */
public final class AreaScanner {
    public interface Test {
        boolean test(ServerLevel level, BlockPos pos, BlockState state);
    }

    private static final Map<Integer, int[][]> OFFSETS = new ConcurrentHashMap<>();

    private int[][] cols = new int[0][];
    private int idx;
    private BlockPos center = BlockPos.ZERO;
    private int down;
    private int up;
    private boolean active;

    private static int[][] offsets(int radius) {
        return OFFSETS.computeIfAbsent(radius, r -> {
            List<int[]> list = new ArrayList<>();
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (dx * dx + dz * dz <= r * r) list.add(new int[]{dx, dz});
                }
            }
            list.sort(Comparator.comparingInt(a -> a[0] * a[0] + a[1] * a[1]));
            return list.toArray(new int[0][]);
        });
    }

    public void start(BlockPos center, int radius, int down, int up) {
        this.cols = offsets(Math.max(1, Math.min(64, radius)));
        this.idx = 0;
        this.center = center.immutable();
        this.down = down;
        this.up = up;
        this.active = true;
    }

    public boolean active() {
        return active;
    }

    public void stop() {
        active = false;
    }

    /** Prueft bis zu 'budget' Saeulen und gibt den ersten Treffer zurueck (oder null). */
    @Nullable
    public BlockPos step(ServerLevel level, Test test, int budget) {
        if (!active) return null;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int end = Math.min(cols.length, idx + budget);
        while (idx < end) {
            int x = center.getX() + cols[idx][0];
            int z = center.getZ() + cols[idx][1];
            idx++;
            if (!level.hasChunk(x >> 4, z >> 4)) continue;
            int minY = Math.max(level.getMinBuildHeight(), center.getY() - down);
            int maxY = Math.min(level.getMaxBuildHeight() - 1, center.getY() + up);
            for (int y = minY; y <= maxY; y++) {
                m.set(x, y, z);
                BlockState s = level.getBlockState(m);
                if (!s.isAir() && test.test(level, m, s)) return m.immutable();
            }
        }
        if (idx >= cols.length) active = false;
        return null;
    }
}
