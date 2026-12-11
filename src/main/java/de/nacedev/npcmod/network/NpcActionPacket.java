package de.nacedev.npcmod.network;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.item.NpcToolItem;
import de.nacedev.npcmod.menu.NpcInventoryMenu;
import net.minecraft.ChatFormatting;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkHooks;

import java.util.function.Supplier;

/** Client -> Server: Knopf im Editor gedrueckt. */
public record NpcActionPacket(int entityId, int action) {
    public static final int REMOVE = 0;
    public static final int INVENTORY = 1;
    public static final int PATH_EDIT = 2;
    public static final int PATH_CLEAR = 3;
    public static final int HOME_HERE = 4;
    public static final int HOME_AT_PLAYER = 5;
    public static final int TELEPORT_TO_PLAYER = 6;
    public static final int COPY = 7;
    public static final int RESET_JOB = 8;

    public static void encode(NpcActionPacket p, FriendlyByteBuf buf) {
        buf.writeVarInt(p.entityId);
        buf.writeVarInt(p.action);
    }

    public static NpcActionPacket decode(FriendlyByteBuf buf) {
        return new NpcActionPacket(buf.readVarInt(), buf.readVarInt());
    }

    public static void handle(NpcActionPacket p, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        ctx.get().setPacketHandled(true);
        if (player == null) return;
        NpcEntity npc = NpcNetwork.findNpc(player, p.entityId, 64.0D);
        if (npc == null || !npc.canEdit(player)) return;
        switch (p.action) {
            case REMOVE -> {
                if (!player.isCreative()) {
                    // Im Ueberlebensmodus nichts verlieren: Inventar und Ausruestung fallen lassen
                    for (int i = 0; i < npc.getInventory().getContainerSize(); i++) {
                        ItemStack s = npc.getInventory().removeItemNoUpdate(i);
                        if (!s.isEmpty()) npc.spawnAtLocation(s);
                    }
                    for (EquipmentSlot slot : EquipmentSlot.values()) {
                        ItemStack s = npc.getItemBySlot(slot);
                        if (!s.isEmpty()) {
                            npc.spawnAtLocation(s);
                            npc.setItemSlot(slot, ItemStack.EMPTY);
                        }
                    }
                }
                npc.discard();
                msg(player, "NPC entfernt.");
            }
            case INVENTORY -> NetworkHooks.openScreen(player,
                    new SimpleMenuProvider((id, inv, pl) -> new NpcInventoryMenu(id, inv, npc), Component.literal("Inventar von " + npc.settings.name)),
                    buf -> buf.writeVarInt(npc.getId()));
            case PATH_EDIT -> {
                ItemStack tool = player.getMainHandItem();
                if (!(tool.getItem() instanceof NpcToolItem)) tool = player.getOffhandItem();
                if (!(tool.getItem() instanceof NpcToolItem)) {
                    msg(player, "Halte das NPC-Werkzeug in der Hand.");
                    return;
                }
                NpcToolItem.startPathEdit(tool, player, npc);
            }
            case PATH_CLEAR -> {
                npc.settings.path.points.clear();
                npc.applySettings(false);
                msg(player, "Pfad gelöscht.");
            }
            case HOME_HERE -> {
                npc.setHome(npc.blockPosition(), npc.getYRot());
                msg(player, "Heimat auf die Position des NPCs gesetzt.");
            }
            case HOME_AT_PLAYER -> {
                npc.setHome(player.blockPosition(), player.getYRot());
                msg(player, "Heimat auf deine Position gesetzt. Der NPC geht dorthin.");
            }
            case TELEPORT_TO_PLAYER -> {
                npc.moveTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), 0.0F);
                npc.getNavigation().stop();
                msg(player, "NPC zu dir teleportiert.");
            }
            case COPY -> {
                if (!player.isCreative() && !player.hasPermissions(2)) {
                    msg(player, "Kopieren geht nur im Kreativmodus.");
                    return;
                }
                NpcEntity copy = npc.duplicate();
                if (copy != null) {
                    copy.setOwnerId(player.getUUID());
                    msg(player, "NPC kopiert.");
                }
            }
            case RESET_JOB -> {
                npc.npcBrain().resetProgress();
                msg(player, "Fortschritt der Aufgabe zurückgesetzt.");
            }
            default -> {
            }
        }
    }

    private static void msg(ServerPlayer player, String text) {
        player.displayClientMessage(Component.literal(text).withStyle(ChatFormatting.GREEN), true);
    }
}
