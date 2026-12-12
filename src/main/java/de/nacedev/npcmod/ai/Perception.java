package de.nacedev.npcmod.ai;

import de.nacedev.npcmod.entity.NpcEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.Tags;

/**
 * Was der NPC um sich herum "sieht": ein Wuerfel von 11 x 7 x 11 Bloecken um ihn herum, fuer jeden Block 6 Merkmale
 * (fest, Wasser, gefaehrlich, wertvoll, Monster, Lebewesen/Leute). Das Grosshirn bekommt diese 5082 Werte als
 * Eingabe - wie ein Bild, nur in 3D. Was davon wichtig ist, lernt es selbst.
 */
public final class Perception {
    public static final int RX = 5;
    public static final int RY = 3;
    public static final int RZ = 5;
    public static final int SX = RX * 2 + 1;
    public static final int SY = RY * 2 + 1;
    public static final int SZ = RZ * 2 + 1;
    public static final int VOXELS = SX * SY * SZ;
    public static final int CH = 6;
    public static final int BITS = VOXELS * CH;
    public static final int WORDS = (BITS + 63) / 64;
    public static final String[] CHANNELS = {"fest", "Wasser", "Gefahr", "Wertvolles", "Monster", "Lebewesen"};

    private Perception() {}

    static int index(int ch, int x, int y, int z) {
        return ((ch * SX + x) * SY + y) * SZ + z;
    }

    public static boolean get(long[] bits, int i) {
        return (bits[i >>> 6] & 1L << (i & 63)) != 0L;
    }

    private static void set(long[] bits, int i) {
        bits[i >>> 6] |= 1L << (i & 63);
    }

    public static long[] capture(NpcEntity npc) {
        long[] bits = new long[WORDS];
        if (!(npc.level() instanceof ServerLevel level)) return bits;
        BlockPos c = npc.blockPosition();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int minY = level.getMinBuildHeight();
        for (int x = 0; x < SX; x++) {
            for (int z = 0; z < SZ; z++) {
                int wx = c.getX() + x - RX, wz = c.getZ() + z - RZ;
                if (!level.hasChunk(wx >> 4, wz >> 4)) continue;
                for (int y = 0; y < SY; y++) {
                    int wy = c.getY() + y - RY;
                    if (wy < minY) {
                        set(bits, index(2, x, y, z));
                        continue;
                    }
                    p.set(wx, wy, wz);
                    BlockState s = level.getBlockState(p);
                    if (s.isAir()) continue;
                    if (s.blocksMotion()) set(bits, index(0, x, y, z));
                    if (s.getFluidState().is(FluidTags.WATER)) set(bits, index(1, x, y, z));
                    if (dangerous(s)) set(bits, index(2, x, y, z));
                    if (valuable(s)) set(bits, index(3, x, y, z));
                }
            }
        }
        AABB box = new AABB(c.getX() - RX, c.getY() - RY, c.getZ() - RZ, c.getX() + RX + 1, c.getY() + RY + 1, c.getZ() + RZ + 1);
        for (Entity e : level.getEntities(npc, box, e -> e instanceof LivingEntity && e.isAlive())) {
            BlockPos b = e.blockPosition();
            int x = b.getX() - c.getX() + RX, y = b.getY() - c.getY() + RY, z = b.getZ() - c.getZ() + RZ;
            if (x < 0 || x >= SX || y < 0 || y >= SY || z < 0 || z >= SZ) continue;
            int ch = e instanceof Enemy ? 4 : e instanceof Player || e instanceof NpcEntity || e instanceof Animal ? 5 : -1;
            if (ch < 0) continue;
            set(bits, index(ch, x, y, z));
            if (y + 1 < SY && e.getBbHeight() > 1.2F) set(bits, index(ch, x, y + 1, z));
        }
        return bits;
    }

    static boolean dangerous(BlockState s) {
        return s.getFluidState().is(FluidTags.LAVA) || s.getBlock() instanceof BaseFireBlock || s.is(Blocks.MAGMA_BLOCK)
                || s.is(Blocks.CACTUS) || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.WITHER_ROSE) || s.is(Blocks.POWDER_SNOW)
                || s.is(BlockTags.CAMPFIRES) && s.getValue(net.minecraft.world.level.block.CampfireBlock.LIT);
    }

    static boolean valuable(BlockState s) {
        return s.is(BlockTags.LOGS) || s.is(Tags.Blocks.ORES) || s.getBlock() instanceof CropBlock || s.is(Tags.Blocks.CHESTS)
                || s.is(Blocks.BARREL) || s.is(Blocks.CRAFTING_TABLE) || s.is(Blocks.FURNACE) || s.is(BlockTags.BEDS) || s.is(Blocks.HAY_BLOCK);
    }

    /** Wie viele Merkmale gerade "an" sind (fuer die Anzeige). */
    public static int[] counts(long[] bits) {
        int[] n = new int[CH];
        for (int ch = 0; ch < CH; ch++) {
            for (int v = 0; v < VOXELS; v++) if (get(bits, ch * VOXELS + v)) n[ch]++;
        }
        return n;
    }
}
