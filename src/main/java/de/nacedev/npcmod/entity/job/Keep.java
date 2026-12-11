package de.nacedev.npcmod.entity.job;

import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.TieredItem;
import net.minecraftforge.common.Tags;

/**
 * Was ein NPC beim Einlagern behaelt (Anzahl pro Sorte).
 */
public final class Keep {
    private Keep() {}

    public static boolean isGear(ItemStack s) {
        return s.getItem() instanceof TieredItem || s.getItem() instanceof ArmorItem || s.getItem() instanceof ShieldItem
                || s.getItem() instanceof BowItem || s.getItem() instanceof CrossbowItem || s.is(Tags.Items.TOOLS)
                || s.is(Items.FLINT_AND_STEEL) || s.is(Items.SHEARS) || s.is(Items.BUCKET) || s.is(Items.WATER_BUCKET);
    }

    public static boolean isSeed(ItemStack s) {
        return s.is(Items.WHEAT_SEEDS) || s.is(Items.BEETROOT_SEEDS) || s.is(Items.CARROT) || s.is(Items.POTATO)
                || s.is(Items.NETHER_WART);
    }

    private static int common(ItemStack s) {
        if (isGear(s)) return 64;
        if (s.getItem() instanceof ArrowItem) return 64;
        if (s.is(Items.TORCH)) return 64;
        if (s.isEdible()) return 16;
        return 0;
    }

    public static int lumberjack(ItemStack s) {
        if (s.is(ItemTags.SAPLINGS) || s.is(Items.MANGROVE_PROPAGULE)) return 16;
        return common(s);
    }

    public static int farmer(ItemStack s) {
        if (isSeed(s)) return 32;
        if (s.is(Items.BONE_MEAL)) return 64;
        return common(s);
    }

    public static int miner(ItemStack s) {
        if (s.is(Items.COBBLESTONE) || s.is(Items.COBBLED_DEEPSLATE)) return 32;
        return common(s);
    }
}
