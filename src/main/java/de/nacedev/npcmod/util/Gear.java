package de.nacedev.npcmod.util;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.entity.NpcJob;
import net.minecraft.core.BlockPos;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

import java.util.WeakHashMap;
import java.util.function.ToDoubleFunction;

/**
 * Ausruestung: beste Ruestung anziehen, passendes Werkzeug oder Waffe in die Hand nehmen.
 */
public final class Gear {
    private Gear() {}

    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static final WeakHashMap<NpcEntity, Boolean> DIRTY = new WeakHashMap<>();

    public static void markDirty(NpcEntity npc) {
        DIRTY.put(npc, Boolean.TRUE);
    }

    public static void tick(NpcEntity npc) {
        boolean dirty = DIRTY.remove(npc) != null;
        if (!dirty && npc.tickCount % 100 != 0) return;
        NpcJob job = npc.settings.job;
        if (job == NpcJob.STAND || job == NpcJob.PATROL || job == NpcJob.WANDER) {
            // Deko-NPCs: nur ziehen, was im Inventar liegt, wenn der Platz frei ist
            equipArmor(npc, true);
            return;
        }
        equipArmor(npc, false);
        equipShield(npc);
        if (npc.getTarget() != null) holdWeapon(npc);
    }

    // ------------------------------------------------------------------ Ruestung

    public static double armorScore(ItemStack s) {
        if (!(s.getItem() instanceof ArmorItem a)) return s.isEmpty() ? -1.0D : 0.0D;
        return a.getDefense() + a.getToughness() * 0.5D + EnchantmentHelper.getItemEnchantmentLevel(Enchantments.ALL_DAMAGE_PROTECTION, s) * 0.6D;
    }

    public static void equipArmor(NpcEntity npc, boolean onlyEmpty) {
        SimpleContainer inv = npc.getInventory();
        for (EquipmentSlot slot : ARMOR) {
            ItemStack cur = npc.getItemBySlot(slot);
            if (onlyEmpty && !cur.isEmpty()) continue;
            double best = armorScore(cur);
            int bestSlot = -1;
            for (int i = 0; i < inv.getContainerSize(); i++) {
                ItemStack s = inv.getItem(i);
                if (s.getItem() instanceof ArmorItem a && a.getEquipmentSlot() == slot) {
                    double sc = armorScore(s);
                    if (sc > best) {
                        best = sc;
                        bestSlot = i;
                    }
                }
            }
            if (bestSlot >= 0) {
                ItemStack take = inv.getItem(bestSlot);
                inv.setItem(bestSlot, cur.isEmpty() ? ItemStack.EMPTY : cur);
                npc.setItemSlot(slot, take);
            }
        }
    }

    public static void equipShield(NpcEntity npc) {
        if (!npc.getOffhandItem().isEmpty()) return;
        int slot = Inv.findSlot(npc.getInventory(), s -> s.getItem() instanceof ShieldItem);
        if (slot < 0) return;
        npc.setItemSlot(EquipmentSlot.OFFHAND, npc.getInventory().removeItemNoUpdate(slot));
    }

    // ------------------------------------------------------------------ Haende

    /** Nimmt den besten Gegenstand nach 'score' in die Haupthand (aus dem Inventar). Score <= 0 = ungeeignet. */
    public static boolean holdBest(NpcEntity npc, ToDoubleFunction<ItemStack> score) {
        ItemStack main = npc.getMainHandItem();
        double best = main.isEmpty() ? 0.0D : score.applyAsDouble(main);
        int bestSlot = -1;
        SimpleContainer inv = npc.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.isEmpty()) continue;
            double sc = score.applyAsDouble(s);
            if (sc > best + 1.0E-4D) {
                best = sc;
                bestSlot = i;
            }
        }
        if (bestSlot >= 0) {
            swapIntoHand(npc, bestSlot);
            return true;
        }
        return best > 0.0D;
    }

    public static void swapIntoHand(NpcEntity npc, int slot) {
        SimpleContainer inv = npc.getInventory();
        ItemStack fromInv = inv.getItem(slot);
        ItemStack inHand = npc.getMainHandItem();
        inv.setItem(slot, inHand.isEmpty() ? ItemStack.EMPTY : inHand);
        npc.setItemSlot(EquipmentSlot.MAINHAND, fromInv);
    }

    /** Legt das Werkzeug in der Hand ins Inventar (z.B. bevor ein Block in die Hand genommen wird). */
    public static void emptyHand(NpcEntity npc) {
        ItemStack main = npc.getMainHandItem();
        if (main.isEmpty()) return;
        ItemStack left = npc.getInventory().addItem(main);
        npc.setItemSlot(EquipmentSlot.MAINHAND, left);
    }

    public static double weaponScore(ItemStack s) {
        if (s.isEmpty()) return 0.0D;
        double dmg = 0.0D;
        double speed = 0.0D;
        boolean any = false;
        for (AttributeModifier m : s.getAttributeModifiers(EquipmentSlot.MAINHAND).get(Attributes.ATTACK_DAMAGE)) {
            if (m.getOperation() == AttributeModifier.Operation.ADDITION) {
                dmg += m.getAmount();
                any = true;
            }
        }
        for (AttributeModifier m : s.getAttributeModifiers(EquipmentSlot.MAINHAND).get(Attributes.ATTACK_SPEED)) {
            if (m.getOperation() == AttributeModifier.Operation.ADDITION) speed += m.getAmount();
        }
        if (!any) return 0.0D;
        dmg += EnchantmentHelper.getItemEnchantmentLevel(Enchantments.SHARPNESS, s) * 0.5D + 0.5D;
        return (1.0D + dmg) * Math.max(0.5D, 4.0D + speed);
    }

    public static void holdWeapon(NpcEntity npc) {
        holdBest(npc, Gear::weaponScore);
    }

    public static boolean hasBowAndArrows(NpcEntity npc) {
        boolean bow = Inv.hasAll(npc, s -> s.getItem() instanceof BowItem);
        if (!bow) return false;
        ItemStack b = npc.getMainHandItem().getItem() instanceof BowItem ? npc.getMainHandItem() : ItemStack.EMPTY;
        boolean infinite = !b.isEmpty() && EnchantmentHelper.getItemEnchantmentLevel(Enchantments.INFINITY_ARROWS, b) > 0;
        return infinite || Inv.count(npc.getInventory(), s -> s.is(Items.ARROW)) > 0;
    }

    // ------------------------------------------------------------------ Werkzeuge

    public static float toolSpeed(ItemStack tool, BlockState state) {
        float speed = tool.isEmpty() ? 1.0F : tool.getDestroySpeed(state);
        if (speed > 1.0F && !tool.isEmpty()) {
            int eff = EnchantmentHelper.getItemEnchantmentLevel(Enchantments.BLOCK_EFFICIENCY, tool);
            if (eff > 0) speed += eff * eff + 1;
        }
        return speed;
    }

    public static boolean canHarvest(BlockState state, ItemStack tool) {
        return !state.requiresCorrectToolForDrops() || (!tool.isEmpty() && tool.isCorrectToolForDrops(state));
    }

    /** Wie viele Ticks ein Spieler mit diesem Werkzeug braucht (ohne Effekte). -1 = unzerstoerbar. */
    public static int breakTicks(BlockState state, BlockGetter level, BlockPos pos, ItemStack tool) {
        float hardness = state.getDestroySpeed(level, pos);
        if (hardness < 0.0F) return -1;
        if (hardness == 0.0F) return 1;
        float perTick = toolSpeed(tool, state) / hardness / (canHarvest(state, tool) ? 30.0F : 100.0F);
        return Math.max(1, (int) Math.ceil(1.0F / perTick));
    }

    /** Nimmt das beste Werkzeug fuer den Block in die Hand. */
    public static void selectTool(NpcEntity npc, BlockState state) {
        holdBest(npc, s -> {
            if (s.isEmpty()) return 0.0D;
            if (!s.isDamageableItem() && s.getMaxStackSize() > 1) return 0.0D;
            float sp = toolSpeed(s, state);
            if (sp <= 1.0F && !(state.requiresCorrectToolForDrops() && canHarvest(state, s))) return 0.0D;
            return sp + (canHarvest(state, s) ? 100.0D : 0.0D);
        });
        // Mit leerer Hand ist besser als mit einer unpassenden Waffe zu graben
    }

    /** Ist ein Werkzeug vorhanden, mit dem der Block abgebaut werden kann und Drops gibt? */
    public static boolean hasToolFor(NpcEntity npc, BlockState state) {
        if (!state.requiresCorrectToolForDrops()) return true;
        if (canHarvest(state, npc.getMainHandItem())) return true;
        return Inv.findSlot(npc.getInventory(), s -> canHarvest(state, s)) >= 0;
    }
}
