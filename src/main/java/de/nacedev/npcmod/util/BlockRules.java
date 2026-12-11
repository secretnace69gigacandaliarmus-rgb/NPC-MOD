package de.nacedev.npcmod.util;

import de.nacedev.npcmod.NpcMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.Tags;

/**
 * Welche Bloecke NPCs abbauen duerfen.
 */
public final class BlockRules {
    private BlockRules() {}

    /** Natuerliche Bloecke, durch die sich Bergleute graben duerfen (Datenpaket-Tag, erweiterbar). */
    public static final TagKey<Block> NATURAL = TagKey.create(Registries.BLOCK, new ResourceLocation(NpcMod.MODID, "natural_diggable"));
    /** Bloecke, die NPCs nie abbauen. */
    public static final TagKey<Block> NEVER_BREAK = TagKey.create(Registries.BLOCK, new ResourceLocation(NpcMod.MODID, "never_break"));

    public static boolean isOre(BlockState s) {
        return s.is(Tags.Blocks.ORES);
    }

    public static boolean isFluid(BlockState s) {
        return !s.getFluidState().isEmpty();
    }

    public static boolean isLava(BlockState s) {
        return s.getFluidState().is(FluidTags.LAVA);
    }

    /** Darf ueberhaupt abgebaut werden (keine Kisten/Spawner, kein Grundgestein, keine Fluessigkeit)? */
    public static boolean breakable(BlockGetter level, BlockPos pos, BlockState s) {
        if (s.isAir()) return false;
        if (s.getBlock() instanceof LiquidBlock) return false;
        if (s.getDestroySpeed(level, pos) < 0.0F) return false;
        if (s.is(NEVER_BREAK)) return false;
        return !s.hasBlockEntity();
    }

    /** Natuerlicher Untergrund (Stein, Erde, Erze, Sand, Kies ...), durch den gegraben werden darf. */
    public static boolean natural(BlockGetter level, BlockPos pos, BlockState s) {
        if (!breakable(level, pos, s)) return false;
        return s.is(NATURAL) || s.is(Tags.Blocks.ORES) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.BASE_STONE_NETHER)
                || s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(Tags.Blocks.GRAVEL) || s.is(Blocks.CLAY)
                || (s.canBeReplaced() && s.getFluidState().isEmpty());
    }

    /** Luft oder etwas, das man einfach ersetzen kann (Gras, Blumen, Schnee) - aber keine Fluessigkeit. */
    public static boolean passableAir(BlockState s) {
        return (s.isAir() || s.canBeReplaced()) && s.getFluidState().isEmpty();
    }

    /**
     * Hoehe, auf der man in dieser Saeule stehen kann (fester Boden, 2 Bloecke frei), gesucht von oben nach unten
     * im Bereich aroundY-down .. aroundY+up. Integer.MIN_VALUE, wenn nichts passt.
     */
    public static int standY(BlockGetter level, int x, int z, int aroundY, int up, int down) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int y = aroundY + up; y >= aroundY - down; y--) {
            m.set(x, y, z);
            if (!passableAir(level.getBlockState(m)) || !passableAir(level.getBlockState(m.above()))) continue;
            if (solidGround(level, m.below())) return y;
        }
        return Integer.MIN_VALUE;
    }

    public static boolean solidGround(BlockGetter level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        return s.isFaceSturdy(level, pos, net.minecraft.core.Direction.UP) && s.getFluidState().isEmpty();
    }
}
