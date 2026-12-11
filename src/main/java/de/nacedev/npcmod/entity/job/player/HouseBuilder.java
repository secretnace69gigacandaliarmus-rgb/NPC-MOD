package de.nacedev.npcmod.entity.job.player;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.entity.job.Tunneler;
import de.nacedev.npcmod.util.BlockRules;
import de.nacedev.npcmod.util.BlockWorker;
import de.nacedev.npcmod.util.Inv;
import de.nacedev.npcmod.util.Mover;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FurnaceBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Baut ein kleines Haus (7x7, Waende 3 hoch, Flachdach) Block fuer Block:
 * Bauplatz freiraeumen, Boden auffuellen, Waende aus Bruchstein, Dach aus Brettern, Tuer,
 * innen Kiste, Werkbank, Ofen, Bett und Fackeln.
 */
final class HouseBuilder implements Step {
    static final int SIZE = 7;
    static final int WALL_H = 3;
    static final int WALL_BLOCKS = 4 * (SIZE - 1) * WALL_H - 2;
    static final int ROOF_BLOCKS = SIZE * SIZE;

    private static final int CLEAR = 0, FILL = 1, WALL = 2, ROOF = 3, DOOR = 4, CHEST = 5, TABLE = 6, FURNACE = 7, BED = 8, TORCH = 9;

    private record Action(BlockPos pos, int type) {
    }

    private final PlayerJob job;
    private final NpcEntity npc;
    final BlockPos origin;
    private final List<Action> actions = new ArrayList<>();
    int index;
    private int phase;
    private int delay;
    String missing = "";

    HouseBuilder(PlayerJob job, BlockPos origin, int startIndex) {
        this.job = job;
        this.npc = job.npc();
        this.origin = origin.immutable();
        plan((ServerLevel) npc.level());
        this.index = Math.max(0, Math.min(startIndex, actions.size()));
    }

    @Override
    public String name() {
        return "Baut ein Haus (" + Math.min(100, index * 100 / Math.max(1, actions.size())) + "%)";
    }

    BlockPos center() {
        return origin.offset(SIZE / 2, 0, SIZE / 2);
    }

    BlockPos chestPos() {
        return origin.offset(1, 0, SIZE - 2);
    }

    BlockPos tablePos() {
        return origin.offset(2, 0, SIZE - 2);
    }

    BlockPos furnacePos() {
        return origin.offset(4, 0, SIZE - 2);
    }

    BlockPos bedPos() {
        return origin.offset(SIZE - 2, 0, 2);
    }

    BlockPos doorPos() {
        return origin.offset(SIZE / 2, 0, 0);
    }

    // ------------------------------------------------------------------ Bauplatz

    /** Sucht einen ebenen 7x7-Platz (Hoehenunterschied hoechstens 1) ohne Wasser und ohne Gebautes. */
    @Nullable
    static BlockPos findSite(ServerLevel level, BlockPos center, BlockPos avoid) {
        for (int r = 6; r <= 28; r += 2) {
            for (int i = 0; i < 16; i++) {
                double a = i * Math.PI / 8.0D + r * 0.37D;
                int x0 = center.getX() + (int) Math.round(Math.cos(a) * r) - SIZE / 2;
                int z0 = center.getZ() + (int) Math.round(Math.sin(a) * r) - SIZE / 2;
                BlockPos o = checkSite(level, x0, z0, avoid, center.getY());
                if (o != null) return o;
            }
        }
        return null;
    }

    @Nullable
    private static BlockPos checkSite(ServerLevel level, int x0, int z0, BlockPos avoid, int aroundY) {
        int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE;
        for (int dx = -1; dx <= SIZE; dx++) {
            for (int dz = -1; dz <= SIZE; dz++) {
                int x = x0 + dx, z = z0 + dz;
                if (Math.abs(x - avoid.getX()) <= 3 && Math.abs(z - avoid.getZ()) <= 3) return null;
                if (!level.hasChunk(x >> 4, z >> 4)) return null;
                int h = BlockRules.standY(level, x, z, aroundY, 5, 5);
                if (h == Integer.MIN_VALUE) return null;
                BlockState top = level.getBlockState(new BlockPos(x, h - 1, z));
                if (BlockRules.isFluid(top) || top.is(BlockTags.LOGS) || top.is(BlockTags.LEAVES)) return null;
                if (dx >= 0 && dx < SIZE && dz >= 0 && dz < SIZE) {
                    if (!BlockRules.natural(level, new BlockPos(x, h - 1, z), top)) return null;
                    min = Math.min(min, h);
                    max = Math.max(max, h);
                }
            }
        }
        if (max - min > 1) return null;
        int y0 = max;
        // Im Bauraum darf nichts Gebautes oder Baumstamm sein
        for (int dx = 0; dx < SIZE; dx++) {
            for (int dz = 0; dz < SIZE; dz++) {
                for (int dy = 0; dy <= WALL_H; dy++) {
                    BlockPos p = new BlockPos(x0 + dx, y0 + dy, z0 + dz);
                    BlockState s = level.getBlockState(p);
                    if (s.isAir() || s.canBeReplaced() && s.getFluidState().isEmpty()) continue;
                    if (s.is(BlockTags.LEAVES)) continue;
                    if (!BlockRules.natural(level, p, s)) return null;
                }
            }
        }
        return new BlockPos(x0, y0, z0);
    }

    // ------------------------------------------------------------------ Bauplan

    private void plan(ServerLevel level) {
        actions.clear();
        for (int dy = WALL_H; dy >= 0; dy--) {
            for (int dx = 0; dx < SIZE; dx++) {
                for (int dz = 0; dz < SIZE; dz++) actions.add(new Action(origin.offset(dx, dy, dz), CLEAR));
            }
        }
        for (int dx = 0; dx < SIZE; dx++) {
            for (int dz = 0; dz < SIZE; dz++) actions.add(new Action(origin.offset(dx, -1, dz), FILL));
        }
        BlockPos door = doorPos();
        for (int dy = 0; dy < WALL_H; dy++) {
            for (int dx = 0; dx < SIZE; dx++) {
                for (int dz = 0; dz < SIZE; dz++) {
                    boolean edge = dx == 0 || dz == 0 || dx == SIZE - 1 || dz == SIZE - 1;
                    if (!edge) continue;
                    BlockPos p = origin.offset(dx, dy, dz);
                    if (p.getX() == door.getX() && p.getZ() == door.getZ() && dy < 2) continue;
                    actions.add(new Action(p, WALL));
                }
            }
        }
        for (int dx = 0; dx < SIZE; dx++) {
            for (int dz = 0; dz < SIZE; dz++) actions.add(new Action(origin.offset(dx, WALL_H, dz), ROOF));
        }
        actions.add(new Action(chestPos(), CHEST));
        actions.add(new Action(tablePos(), TABLE));
        actions.add(new Action(furnacePos(), FURNACE));
        actions.add(new Action(bedPos(), BED));
        actions.add(new Action(origin.offset(1, 2, 1), TORCH));
        actions.add(new Action(origin.offset(SIZE - 2, 2, SIZE - 2), TORCH));
        actions.add(new Action(door, DOOR));
    }

    /** Wie viele Wand-/Dachbloecke noch fehlen (fuer die Materialplanung). */
    int wallBlocksLeft() {
        int n = 0;
        for (int i = index; i < actions.size(); i++) {
            int t = actions.get(i).type;
            if (t == WALL || t == FILL) n++;
        }
        return n;
    }

    int roofBlocksLeft() {
        int n = 0;
        for (int i = index; i < actions.size(); i++) {
            if (actions.get(i).type == ROOF) n++;
        }
        return n;
    }

    static boolean isWallMaterial(ItemStack s) {
        return s.is(ItemTags.STONE_CRAFTING_MATERIALS) || Tunneler.isFiller(s) && !s.is(Items.DIRT) && !s.is(Items.NETHERRACK);
    }

    static boolean isRoofMaterial(ItemStack s) {
        return s.is(ItemTags.PLANKS);
    }

    boolean done() {
        return index >= actions.size();
    }

    // ------------------------------------------------------------------ Bauen

    @Override
    public int tick() {
        ServerLevel level = (ServerLevel) npc.level();
        npc.setStatus(name());
        if (phase == 0) {
            int r = job.mover().stand(center(), false);
            if (r == Mover.ARRIVED) phase = 1;
            else if (r == Mover.FAILED) {
                npc.moveTo(center().getX() + 0.5D, center().getY(), center().getZ() + 0.5D, npc.getYRot(), 0.0F);
                phase = 1;
            }
            return RUNNING;
        }
        if (delay > 0) {
            delay--;
            return RUNNING;
        }
        for (int guard = 0; guard < 16 && index < actions.size(); guard++) {
            Action a = actions.get(index);
            int res = perform(level, a);
            if (res == 0) return RUNNING;
            if (res < 0) {
                return FAILED;
            }
            index++;
            if (res == 2) {
                delay = 2;
                return RUNNING;
            }
        }
        return index >= actions.size() ? DONE : RUNNING;
    }

    /** 0 = laeuft noch, 1 = nichts zu tun, 2 = Block gesetzt/abgebaut, -1 = Material fehlt. */
    private int perform(ServerLevel level, Action a) {
        BlockPos p = a.pos;
        BlockState cur = level.getBlockState(p);
        BlockWorker w = job.worker();
        if (Mover.eyeDistSqr(npc, p) > 5.2D * 5.2D) {
            int r = job.mover().near(p, 4.5D, false);
            if (r == Mover.FAILED) return 1;
            return 0;
        }
        switch (a.type) {
            case CLEAR -> {
                if (cur.isAir()) return 1;
                if (!BlockRules.breakable(level, p, cur)) return 1;
                int r = w.breakBlock(p);
                return r == BlockWorker.RUNNING ? 0 : 2;
            }
            case FILL -> {
                if (BlockRules.solidGround(level, p)) return 1;
                if (!cur.canBeReplaced() && !cur.isAir()) return 1;
                return placeMaterial(p, HouseBuilder::isFillMaterial, "Bruchstein");
            }
            case WALL -> {
                if (!cur.isAir() && !cur.canBeReplaced()) return 1;
                return placeMaterial(p, HouseBuilder::isWallMaterial, "Bruchstein");
            }
            case ROOF -> {
                if (!cur.isAir() && !cur.canBeReplaced()) return 1;
                return placeMaterial(p, HouseBuilder::isRoofMaterial, "Bretter");
            }
            case DOOR -> {
                if (cur.getBlock() instanceof DoorBlock) return 1;
                if (Inv.count(npc.getInventory(), s -> s.is(ItemTags.WOODEN_DOORS)) == 0) {
                    missing = "Tür";
                    return -1;
                }
                return w.place(p, s -> s.is(ItemTags.WOODEN_DOORS),
                        bi -> bi.getBlock().defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH)) ? 2 : 1;
            }
            case CHEST -> {
                if (cur.getBlock() instanceof ChestBlock) {
                    job.baseChest = p;
                    return 1;
                }
                if (w.place(p, s -> s.is(Items.CHEST), bi -> bi.getBlock().defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH))) {
                    job.baseChest = p;
                    return 2;
                }
                return 1;
            }
            case TABLE -> {
                if (cur.is(Blocks.CRAFTING_TABLE)) {
                    job.baseTable = p;
                    return 1;
                }
                if (w.place(p, s -> s.is(Items.CRAFTING_TABLE), null)) {
                    job.baseTable = p;
                    return 2;
                }
                return 1;
            }
            case FURNACE -> {
                if (cur.getBlock() instanceof FurnaceBlock) {
                    job.baseFurnace = p;
                    return 1;
                }
                if (w.place(p, s -> s.is(Items.FURNACE), bi -> bi.getBlock().defaultBlockState().setValue(FurnaceBlock.FACING, Direction.NORTH))) {
                    job.baseFurnace = p;
                    return 2;
                }
                return 1;
            }
            case BED -> {
                if (cur.getBlock() instanceof BedBlock) {
                    job.bedPos = p;
                    return 1;
                }
                if (!level.getBlockState(p.south()).isAir()) return 1;
                if (w.place(p, s -> s.is(ItemTags.BEDS), bi -> bi.getBlock().defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH))) {
                    job.bedPos = p;
                    return 2;
                }
                return 1;
            }
            case TORCH -> {
                if (!cur.isAir()) return 1;
                Direction facing = p.getX() == origin.getX() + 1 ? Direction.EAST : Direction.WEST;
                Function<BlockItem, BlockState> st = bi -> Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, facing);
                return w.place(p, s -> s.is(Items.TORCH), st) ? 2 : 1;
            }
            default -> {
                return 1;
            }
        }
    }

    private int placeMaterial(BlockPos p, Predicate<ItemStack> material, String name) {
        if (Inv.count(npc.getInventory(), material) == 0) {
            missing = name;
            return -1;
        }
        // Steht etwas im Weg (z.B. der NPC selbst), wird der Block uebersprungen
        return job.worker().place(p, material, null) ? 2 : 1;
    }

    static boolean isFillMaterial(ItemStack s) {
        return Tunneler.isFiller(s) || s.is(ItemTags.PLANKS);
    }

    /** Prueft, ob das Material fuer den Rest reicht. */
    boolean hasMaterials(NpcEntity npc) {
        Predicate<ItemStack> wall = HouseBuilder::isWallMaterial;
        return Inv.count(npc.getInventory(), wall) >= wallBlocksLeft() && Inv.count(npc.getInventory(), HouseBuilder::isRoofMaterial) >= roofBlocksLeft();
    }
}
