package de.nacedev.npcmod.network;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.entity.NpcSettings;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Client -> Server: Editor-Einstellungen speichern. */
public record SaveNpcPacket(int entityId, CompoundTag settings) {

    public static void encode(SaveNpcPacket p, FriendlyByteBuf buf) {
        buf.writeVarInt(p.entityId);
        buf.writeNbt(p.settings);
    }

    public static SaveNpcPacket decode(FriendlyByteBuf buf) {
        int id = buf.readVarInt();
        CompoundTag t = buf.readNbt();
        return new SaveNpcPacket(id, t == null ? new CompoundTag() : t);
    }

    public static void handle(SaveNpcPacket p, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        ctx.get().setPacketHandled(true);
        if (player == null) return;
        NpcEntity npc = NpcNetwork.findNpc(player, p.entityId, 64.0D);
        if (npc == null || !npc.canEdit(player)) return;
        NpcSettings incoming = new NpcSettings();
        incoming.load(p.settings);
        if (!player.hasPermissions(2) && incoming.hasCommands()) {
            incoming.stripCommands();
            player.displayClientMessage(Component.literal("Befehle in Dialogen brauchen Operator-Rechte (Cheats) und wurden entfernt.").withStyle(ChatFormatting.YELLOW), false);
        }
        npc.settings.load(incoming.save());
        npc.applySettings(true);
        player.displayClientMessage(Component.literal("NPC \"" + npc.settings.name + "\" gespeichert.").withStyle(ChatFormatting.GREEN), true);
    }
}
