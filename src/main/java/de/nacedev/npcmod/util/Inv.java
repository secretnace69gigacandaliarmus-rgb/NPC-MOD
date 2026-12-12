package de.nacedev.npcmod.util;

import de.nacedev.npcmod.entity.NpcEntity;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

import java.util.function.Predicate;

/**
 * Kleine Helfer fuer das NPC-Inventar.
 */
public final class Inv {
    private Inv() {}

    public static int count(Container c, Predicate<ItemStack> p) {
        int n = 0;
        for (int i = 0; i < c.getContainerSize(); i++) {
            ItemStack s = c.getItem(i);
            if (!s.isEmpty() && p.test(s)) n += s.getCount();
        }
        return n;
    }

    /** Zaehlt im Inventar und in beiden Haenden. */
    public static int countAll(NpcEntity npc, Predicate<ItemStack> p) {
        int n = count(npc.getInventory(), p);
        ItemStack main = npc.getItemBySlot(EquipmentSlot.MAINHAND);
        ItemStack off = npc.getItemBySlot(EquipmentSlot.OFFHAND);
        if (!main.isEmpty() && p.test(main)) n += main.getCount();
        if (!off.isEmpty() && p.test(off)) n += off.getCount();
        return n;
    }

    public static boolean hasAll(NpcEntity npc, Predicate<ItemStack> p) {
        return countAll(npc, p) > 0;
    }

    public static int findSlot(Container c, Predicate<ItemStack> p) {
        for (int i = 0; i < c.getContainerSize(); i++) {
            ItemStack s = c.getItem(i);
            if (!s.isEmpty() && p.test(s)) return i;
        }
        return -1;
    }

    /** Entfernt bis zu n passende Gegenstaende. Gibt zurueck, wie viele entfernt wurden. */
    public static int remove(Container c, Predicate<ItemStack> p, int n) {
        int left = n;
        for (int i = 0; i < c.getContainerSize() && left > 0; i++) {
            ItemStack s = c.getItem(i);
            if (s.isEmpty() || !p.test(s)) continue;
            int take = Math.min(left, s.getCount());
            s.shrink(take);
            if (s.isEmpty()) c.setItem(i, ItemStack.EMPTY);
            left -= take;
        }
        if (left != n) c.setChanged();
        return n - left;
    }

    /** Entfernt aus Inventar und Haenden. */
    public static int removeAll(NpcEntity npc, Predicate<ItemStack> p, int n) {
        int removed = remove(npc.getInventory(), p, n);
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.OFFHAND, EquipmentSlot.MAINHAND}) {
            if (removed >= n) break;
            ItemStack s = npc.getItemBySlot(slot);
            if (s.isEmpty() || !p.test(s)) continue;
            int take = Math.min(n - removed, s.getCount());
            s.shrink(take);
            if (s.isEmpty()) npc.setItemSlot(slot, ItemStack.EMPTY);
            removed += take;
        }
        return removed;
    }

    /** Genau n Stueck herausnehmen (nur wenn genug da sind). */
    public static boolean take(Container c, Predicate<ItemStack> p, int n) {
        if (count(c, p) < n) return false;
        return remove(c, p, n) >= n;
    }

    public static int freeSlots(Container c) {
        int n = 0;
        for (int i = 0; i < c.getContainerSize(); i++) {
            if (c.getItem(i).isEmpty()) n++;
        }
        return n;
    }

    /** Gibt dem NPC einen Gegenstand; was nicht passt, bleibt im Rueckgabewert. */
    public static ItemStack give(NpcEntity npc, ItemStack stack) {
        return npc.getInventory().addItem(stack);
    }
}
