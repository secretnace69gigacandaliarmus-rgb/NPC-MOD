package de.nacedev.npcmod.entity.job.player;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TorchBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Wie schoen ist ein Haus? Der NPC schaut sein Haus an wie ein Spieler: Loecher, ein Mischmasch aus
 * verschiedenen Steinen in den Waenden, keine Fenster, kein Dachrand, dunkel, Erdboden, nichts Huebsches davor.
 * Ergibt einen Wert von 0 bis 100 und eine Liste von Maengeln, die er nach und nach behebt.
 */
final class HouseBeauty {
    private HouseBeauty() {}

    enum Flaw {
        HOLES("Löcher in Wand oder Dach"),
        MIXED_WALLS("Wände aus wildem Steine-Mischmasch"),
        NO_WINDOWS("keine Fenster"),
        NO_ROOF_EDGE("kein Dachrand"),
        DARK("zu dunkel"),
        UGLY_FLOOR("hässlicher Fußboden"),
        NO_CORNERS("keine Holzbalken an den Ecken"),
        NO_DECORATION("nichts Schönes vor der Tür");

        final String title;

        Flaw(String title) {
            this.title = title;
        }
    }

    static final class Result {
        int score;
        final List<Flaw> flaws = new ArrayList<>();
        Block majority = Blocks.COBBLESTONE;
        final List<BlockPos> holes = new ArrayList<>();
        final List<BlockPos> oddWalls = new ArrayList<>();
        final List<BlockPos> windowSpots = new ArrayList<>();
        final List<BlockPos> rimSpots = new ArrayList<>();
        final List<BlockPos> floorSpots = new ArrayList<>();
        final List<BlockPos> cornerSpots = new ArrayList<>();
        final List<BlockPos> lightSpots = new ArrayList<>();
        final List<BlockPos> decoSpots = new ArrayList<>();

        String describe() {
            if (flaws.isEmpty()) return "schön";
            StringBuilder b = new StringBuilder();
            for (Flaw f : flaws) {
                if (b.length() > 0) b.append(", ");
                b.append(f.title);
            }
            return b.toString();
        }
    }

    static final int S = HouseBuilder.SIZE;
    static final int H = HouseBuilder.WALL_H;

    static boolean edge(int dx, int dz) {
        return dx == 0 || dz == 0 || dx == S - 1 || dz == S - 1;
    }

    static boolean corner(int dx, int dz) {
        return (dx == 0 || dx == S - 1) && (dz == 0 || dz == S - 1);
    }

    static boolean doorColumn(int dx, int dz) {
        return dx == S / 2 && dz == 0;
    }

    /** Fensterplaetze: Mitte jeder Wand in Augenhoehe (nicht die Tuerseite). */
    static List<BlockPos> windowPlaces(BlockPos o) {
        List<BlockPos> l = new ArrayList<>();
        l.add(o.offset(0, 1, S / 2));
        l.add(o.offset(S - 1, 1, S / 2));
        l.add(o.offset(S / 2, 1, S - 1));
        l.add(o.offset(1, 1, 0));
        l.add(o.offset(S - 2, 1, 0));
        l.add(o.offset(0, 1, 2));
        l.add(o.offset(S - 1, 1, S - 3));
        return l;
    }

    static boolean ugly(BlockState s) {
        return s.is(BlockTags.DIRT) || s.is(Blocks.GRAVEL) || s.is(Blocks.SAND) || s.is(Blocks.NETHERRACK) || s.is(Blocks.SOUL_SAND)
                || s.is(BlockTags.LEAVES);
    }

    static boolean isGlass(BlockState s) {
        return s.is(Blocks.GLASS) || s.is(Blocks.GLASS_PANE) || s.is(net.minecraftforge.common.Tags.Blocks.GLASS) || s.is(net.minecraftforge.common.Tags.Blocks.GLASS_PANES);
    }

    static boolean isLight(BlockState s) {
        return s.getBlock() instanceof TorchBlock || s.getBlock() instanceof LanternBlock || s.getLightEmission() >= 10;
    }

    static boolean isDeco(BlockState s) {
        return s.is(BlockTags.FLOWERS) || s.getBlock() instanceof FlowerPotBlock || s.is(BlockTags.FENCES) || s.is(Blocks.DIRT_PATH)
                || s.getBlock() instanceof LanternBlock || s.is(BlockTags.SAPLINGS);
    }

    static Result evaluate(ServerLevel level, BlockPos o) {
        Result r = new Result();
        Map<Block, Integer> counts = new HashMap<>();
        int wallTotal = 0, present = 0;
        List<BlockPos> wallBlocks = new ArrayList<>();
        for (int dy = 0; dy < H; dy++) {
            for (int dx = 0; dx < S; dx++) {
                for (int dz = 0; dz < S; dz++) {
                    if (!edge(dx, dz)) continue;
                    if (doorColumn(dx, dz) && dy < 2) continue;
                    BlockPos p = o.offset(dx, dy, dz);
                    BlockState s = level.getBlockState(p);
                    wallTotal++;
                    if (s.isAir() || !s.getFluidState().isEmpty()) {
                        r.holes.add(p);
                        continue;
                    }
                    present++;
                    if (isGlass(s) || s.getBlock() instanceof DoorBlock) continue;
                    if (corner(dx, dz) && s.is(BlockTags.LOGS)) continue;
                    counts.merge(s.getBlock(), 1, Integer::sum);
                    wallBlocks.add(p);
                }
            }
        }
        int roofTotal = S * S, roofPresent = 0;
        for (int dx = 0; dx < S; dx++) {
            for (int dz = 0; dz < S; dz++) {
                BlockPos p = o.offset(dx, H, dz);
                if (level.getBlockState(p).isAir()) r.holes.add(p);
                else roofPresent++;
            }
        }
        float complete = (present + roofPresent) / (float) (wallTotal + roofTotal);
        // Einheitliche Waende
        Block maj = Blocks.COBBLESTONE;
        int majN = 0, sum = 0;
        for (Map.Entry<Block, Integer> e : counts.entrySet()) {
            sum += e.getValue();
            if (e.getValue() > majN) {
                majN = e.getValue();
                maj = e.getKey();
            }
        }
        r.majority = maj;
        int uglyN = 0;
        for (BlockPos p : wallBlocks) {
            BlockState s = level.getBlockState(p);
            if (s.getBlock() != maj || ugly(s)) r.oddWalls.add(p);
            if (ugly(s)) uglyN++;
        }
        float uniform = sum == 0 ? 0.0F : Math.max(0.0F, majN / (float) sum - uglyN * 0.05F);
        if (ugly(maj.defaultBlockState())) uniform *= 0.4F;
        // Fenster
        int windows = 0;
        for (BlockPos p : windowPlaces(o)) {
            if (isGlass(level.getBlockState(p))) windows++;
            else r.windowSpots.add(p);
        }
        // Dachrand (Treppen/Stufen rundherum eine Reihe ausserhalb)
        int rim = 0, rimTotal = 0;
        for (int dx = -1; dx <= S; dx++) {
            for (int dz = -1; dz <= S; dz++) {
                if (dx >= 0 && dx < S && dz >= 0 && dz < S) continue;
                rimTotal++;
                BlockPos p = o.offset(dx, H, dz);
                BlockState s = level.getBlockState(p);
                if (s.getBlock() instanceof StairBlock || s.getBlock() instanceof SlabBlock) rim++;
                else if (s.isAir()) r.rimSpots.add(p);
            }
        }
        // Licht innen und vor der Tuer
        int inside = 0, outside = 0;
        for (BlockPos p : BlockPos.betweenClosed(o.offset(1, 0, 1), o.offset(S - 2, H - 1, S - 2))) {
            if (isLight(level.getBlockState(p))) inside++;
        }
        BlockPos front = o.offset(S / 2, 0, -1);
        for (BlockPos p : BlockPos.betweenClosed(front.offset(-2, 0, -2), front.offset(2, 2, 0))) {
            if (isLight(level.getBlockState(p))) outside++;
        }
        if (inside < 2) {
            r.lightSpots.add(o.offset(S - 2, 2, 1));
            r.lightSpots.add(o.offset(1, 2, S - 2));
        }
        if (outside < 1) r.lightSpots.add(o.offset(S / 2 - 1, 2, -1));
        // Boden innen
        int nice = 0, floorTotal = 0;
        for (int dx = 1; dx < S - 1; dx++) {
            for (int dz = 1; dz < S - 1; dz++) {
                BlockPos p = o.offset(dx, -1, dz);
                BlockState s = level.getBlockState(p);
                floorTotal++;
                if (s.is(BlockTags.PLANKS) || s.is(Blocks.STONE_BRICKS) || s.is(BlockTags.WOOL) || s.is(Blocks.POLISHED_ANDESITE)
                        || s.is(Blocks.SMOOTH_STONE) || s.is(BlockTags.LOGS)) nice++;
                else r.floorSpots.add(p);
            }
        }
        // Eckbalken
        int logs = 0;
        for (int dx : new int[]{0, S - 1}) {
            for (int dz : new int[]{0, S - 1}) {
                for (int dy = 0; dy < H; dy++) {
                    BlockPos p = o.offset(dx, dy, dz);
                    if (level.getBlockState(p).is(BlockTags.LOGS)) logs++;
                    else r.cornerSpots.add(p);
                }
            }
        }
        // Deko vor dem Haus
        int deco = 0;
        for (BlockPos p : BlockPos.betweenClosed(o.offset(-3, -1, -4), o.offset(S + 2, 1, -1))) {
            if (isDeco(level.getBlockState(p))) deco++;
        }
        for (BlockPos p : new BlockPos[]{o.offset(S / 2 - 2, 0, -1), o.offset(S / 2 + 2, 0, -1), o.offset(S / 2 - 2, 0, -2), o.offset(S / 2 + 2, 0, -2)}) {
            r.decoSpots.add(p);
        }

        float score = 15.0F * complete
                + 20.0F * uniform
                + 15.0F * Math.min(4, windows) / 4.0F
                + 15.0F * rim / (float) rimTotal
                + 5.0F * Math.min(2, inside) / 2.0F + 5.0F * Math.min(1, outside)
                + 10.0F * nice / (float) floorTotal
                + 5.0F * logs / 12.0F
                + 10.0F * Math.min(3, deco) / 3.0F;
        r.score = Math.round(score);
        if (complete < 0.99F) r.flaws.add(Flaw.HOLES);
        if (uniform < 0.9F) r.flaws.add(Flaw.MIXED_WALLS);
        if (windows < 4) r.flaws.add(Flaw.NO_WINDOWS);
        if (rim < rimTotal * 0.8F) r.flaws.add(Flaw.NO_ROOF_EDGE);
        if (inside < 2 || outside < 1) r.flaws.add(Flaw.DARK);
        if (nice < floorTotal * 0.8F) r.flaws.add(Flaw.UGLY_FLOOR);
        if (logs < 12) r.flaws.add(Flaw.NO_CORNERS);
        if (deco < 3) r.flaws.add(Flaw.NO_DECORATION);
        return r;
    }

    /** Richtung von einem Dachrand-Block zur Hausmitte (fuer Treppen, die zum Dach hin ansteigen). */
    static Direction inward(BlockPos o, BlockPos rimPos) {
        int dx = rimPos.getX() - o.getX(), dz = rimPos.getZ() - o.getZ();
        if (dz < 0) return Direction.SOUTH;
        if (dz >= S) return Direction.NORTH;
        if (dx < 0) return Direction.EAST;
        return Direction.WEST;
    }
}
