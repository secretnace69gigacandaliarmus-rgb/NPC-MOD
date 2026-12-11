package de.nacedev.npcmod.menu;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.registry.ModMenus;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/**
 * Inventar eines NPCs: 6 Ausruestungsplaetze (Ruestung, Haupthand, Nebenhand) und 27 Taschenplaetze.
 */
public class NpcInventoryMenu extends AbstractContainerMenu {
    public static final int EQUIP_X = 8;
    public static final int GRID_X = 30;
    public static final int TOP_Y = 18;
    public static final int PLAYER_Y = 140;
    public static final int WIDTH = 200;
    public static final int HEIGHT = 222;

    private static final EquipmentSlot[] EQUIP = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET,
            EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND};

    @Nullable
    public final NpcEntity npc;

    public static NpcInventoryMenu fromNetwork(int id, Inventory inv, FriendlyByteBuf buf) {
        int entityId = buf.readVarInt();
        NpcEntity npc = inv.player.level().getEntity(entityId) instanceof NpcEntity n ? n : null;
        return new NpcInventoryMenu(id, inv, npc, true);
    }

    public NpcInventoryMenu(int id, Inventory playerInv, NpcEntity npc) {
        this(id, playerInv, npc, false);
    }

    private NpcInventoryMenu(int id, Inventory playerInv, @Nullable NpcEntity npc, boolean client) {
        super(ModMenus.NPC_INVENTORY.get(), id);
        this.npc = npc;
        Container equip = !client && npc != null ? new EquipmentContainer(npc) : new SimpleContainer(EQUIP.length);
        Container bag = !client && npc != null ? npc.getInventory() : new SimpleContainer(27);

        for (int i = 0; i < EQUIP.length; i++) {
            this.addSlot(new EquipSlot(equip, i, EQUIP_X, TOP_Y + i * 18, EQUIP[i]));
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(bag, col + row * 9, GRID_X + col * 18, TOP_Y + row * 18));
            }
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInv, col + row * 9 + 9, GRID_X + col * 18, PLAYER_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(playerInv, col, GRID_X + col * 18, PLAYER_Y + 58));
        }
    }

    @Override
    public boolean stillValid(Player player) {
        return npc == null || (npc.isAlive() && player.distanceToSqr(npc) < 100.0D);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = this.slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        int npcEnd = EQUIP.length + 27;
        if (index < npcEnd) {
            if (!this.moveItemStackTo(stack, npcEnd, this.slots.size(), true)) return ItemStack.EMPTY;
        } else {
            EquipmentSlot target = LivingEntity.getEquipmentSlotForItem(stack);
            boolean moved = false;
            if (target.getType() == EquipmentSlot.Type.ARMOR) {
                for (int i = 0; i < 4; i++) {
                    if (EQUIP[i] == target && !this.slots.get(i).hasItem()) {
                        moved = this.moveItemStackTo(stack, i, i + 1, false);
                        break;
                    }
                }
            }
            if (!moved && !this.moveItemStackTo(stack, EQUIP.length, npcEnd, false)) return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        if (stack.getCount() == copy.getCount()) return ItemStack.EMPTY;
        slot.onTake(player, stack);
        return copy;
    }

    /** Ausruestungsplatz mit Einschraenkung (Helm nur auf den Kopf usw.). */
    static final class EquipSlot extends Slot {
        private final EquipmentSlot type;

        EquipSlot(Container c, int index, int x, int y, EquipmentSlot type) {
            super(c, index, x, y);
            this.type = type;
            switch (type) {
                case HEAD -> setBackground(InventoryMenu.BLOCK_ATLAS, InventoryMenu.EMPTY_ARMOR_SLOT_HELMET);
                case CHEST -> setBackground(InventoryMenu.BLOCK_ATLAS, InventoryMenu.EMPTY_ARMOR_SLOT_CHESTPLATE);
                case LEGS -> setBackground(InventoryMenu.BLOCK_ATLAS, InventoryMenu.EMPTY_ARMOR_SLOT_LEGGINGS);
                case FEET -> setBackground(InventoryMenu.BLOCK_ATLAS, InventoryMenu.EMPTY_ARMOR_SLOT_BOOTS);
                case OFFHAND -> setBackground(InventoryMenu.BLOCK_ATLAS, InventoryMenu.EMPTY_ARMOR_SLOT_SHIELD);
                default -> {
                }
            }
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            if (type.getType() != EquipmentSlot.Type.ARMOR) return true;
            return LivingEntity.getEquipmentSlotForItem(stack) == type;
        }

        @Override
        public int getMaxStackSize() {
            return type.getType() == EquipmentSlot.Type.ARMOR ? 1 : super.getMaxStackSize();
        }
    }

    /** Verbindet die Ausruestung des NPCs mit Menue-Plaetzen. */
    static final class EquipmentContainer implements Container {
        private final NpcEntity npc;

        EquipmentContainer(NpcEntity npc) {
            this.npc = npc;
        }

        @Override
        public int getContainerSize() {
            return EQUIP.length;
        }

        @Override
        public boolean isEmpty() {
            for (EquipmentSlot s : EQUIP) {
                if (!npc.getItemBySlot(s).isEmpty()) return false;
            }
            return true;
        }

        @Override
        public ItemStack getItem(int i) {
            return npc.getItemBySlot(EQUIP[i]);
        }

        @Override
        public ItemStack removeItem(int i, int count) {
            ItemStack cur = npc.getItemBySlot(EQUIP[i]);
            if (cur.isEmpty() || count <= 0) return ItemStack.EMPTY;
            ItemStack split = cur.split(count);
            if (cur.isEmpty()) npc.setItemSlot(EQUIP[i], ItemStack.EMPTY);
            return split;
        }

        @Override
        public ItemStack removeItemNoUpdate(int i) {
            ItemStack cur = npc.getItemBySlot(EQUIP[i]);
            npc.setItemSlot(EQUIP[i], ItemStack.EMPTY);
            return cur;
        }

        @Override
        public void setItem(int i, ItemStack stack) {
            npc.setItemSlot(EQUIP[i], stack);
        }

        @Override
        public void setChanged() {
        }

        @Override
        public boolean stillValid(Player player) {
            return npc.isAlive() && player.distanceToSqr(npc) < 100.0D;
        }

        @Override
        public void clearContent() {
            for (EquipmentSlot s : EQUIP) npc.setItemSlot(s, ItemStack.EMPTY);
        }
    }
}
