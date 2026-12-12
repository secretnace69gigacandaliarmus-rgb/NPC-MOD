package de.nacedev.npcmod.ai;

import de.nacedev.npcmod.entity.NpcEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.item.Tiers;
import net.minecraftforge.common.Tags;

/**
 * Wirtschaft der NPCs: was Dinge wert sind (in Talern) und wie sich Preise nach Angebot und Nachfrage richten.
 * Ist von etwas viel auf dem Markt, wird es billig - ist es knapp, wird es teuer. So lohnt es sich fuer
 * die NPCs, das herzustellen, was gerade gebraucht wird (Arbeitsteilung entsteht von selbst).
 */
public final class Economy {
    private Economy() {}

    /** Grundpreis pro Stueck in Talern. */
    public static float basePrice(ItemStack s) {
        if (s.isEmpty()) return 0.0F;
        if (s.is(Items.ENDER_EYE)) return 30.0F;
        if (s.is(Items.BLAZE_ROD)) return 15.0F;
        if (s.is(Items.BLAZE_POWDER)) return 7.0F;
        if (s.is(Items.ENDER_PEARL)) return 12.0F;
        if (s.is(Items.DIAMOND)) return 20.0F;
        if (s.is(Items.EMERALD)) return 15.0F;
        if (s.is(Items.NETHERITE_INGOT)) return 80.0F;
        if (s.is(Tags.Items.INGOTS_GOLD) || s.is(Items.RAW_GOLD)) return 5.0F;
        if (s.is(Tags.Items.INGOTS_IRON) || s.is(Items.RAW_IRON)) return 4.0F;
        if (s.is(Items.OBSIDIAN)) return 3.0F;
        if (s.is(ItemTags.COALS)) return 1.0F;
        if (s.is(ItemTags.LOGS)) return 1.0F;
        if (s.is(ItemTags.PLANKS)) return 0.25F;
        if (s.is(Items.STICK)) return 0.1F;
        if (s.is(Tags.Items.COBBLESTONE) || s.is(Items.COBBLED_DEEPSLATE)) return 0.2F;
        if (s.is(ItemTags.WOOL)) return 1.0F;
        if (s.is(Items.STRING) || s.is(Items.FLINT) || s.is(Items.FEATHER)) return 1.0F;
        if (s.is(Items.ARROW)) return 0.5F;
        if (s.is(Items.SAND) || s.is(Items.GRAVEL)) return 0.2F;
        if (s.is(Items.GLASS) || s.is(Items.GLASS_PANE)) return 0.5F;
        if (s.is(Items.TORCH)) return 0.3F;
        if (s.is(Items.WHEAT) || s.is(Items.CARROT) || s.is(Items.POTATO)) return 0.5F;
        if (s.is(Items.BREAD)) return 1.5F;
        if (s.getItem().isEdible()) return s.is(Items.ROTTEN_FLESH) ? 0.0F : 1.5F;
        if (s.getItem() instanceof ArmorItem a) return a.getDefense() * (a.getMaterial() == net.minecraft.world.item.ArmorMaterials.DIAMOND ? 12.0F : 4.0F);
        if (s.getItem() instanceof TieredItem t) {
            if (t.getTier() == Tiers.DIAMOND || t.getTier() == Tiers.NETHERITE) return 50.0F;
            if (t.getTier() == Tiers.IRON) return 14.0F;
            if (t.getTier() == Tiers.STONE) return 2.0F;
            return 1.0F;
        }
        if (s.is(Items.BOW)) return 8.0F;
        if (s.is(Items.SHIELD)) return 6.0F;
        if (s.is(Items.BUCKET) || s.is(Items.WATER_BUCKET)) return 12.0F;
        return 0.05F;
    }

    public static float value(ItemStack s) {
        return basePrice(s) * s.getCount();
    }

    public static float value(Container c) {
        float v = 0.0F;
        for (int i = 0; i < c.getContainerSize(); i++) v += value(c.getItem(i));
        return v;
    }

    /** Alles, was ein NPC besitzt (Inventar, Ausruestung, Taler). */
    public static float wealth(NpcEntity npc) {
        float v = value(npc.getInventory());
        for (EquipmentSlot slot : EquipmentSlot.values()) v += value(npc.getItemBySlot(slot));
        return v + npc.mind().taler;
    }

    public static String id(ItemStack s) {
        return BuiltInRegistries.ITEM.getKey(s.getItem()).toString();
    }

    /** Aktueller Marktpreis: knapp = teuer, viel vorraetig = billig. */
    public static float price(WorldMind world, ItemStack s) {
        int stock = world.stock.getOrDefault(id(s), 0);
        float factor = (float) Math.sqrt(25.0D / (stock + 1.0D));
        return basePrice(s) * Math.max(0.4F, Math.min(2.5F, factor));
    }
}
