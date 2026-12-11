package de.nacedev.npcmod.network;

import de.nacedev.npcmod.entity.NpcEntity;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Client -> Server: Antwort im Dialog gewaehlt (-1 = Weiter/Tschuess, -3 = Fenster geschlossen). */
public record DialogChoicePacket(int entityId, int page, int option) {

    public static void encode(DialogChoicePacket p, FriendlyByteBuf buf) {
        buf.writeVarInt(p.entityId);
        buf.writeVarInt(p.page);
        buf.writeVarInt(p.option + 8);
    }

    public static DialogChoicePacket decode(FriendlyByteBuf buf) {
        return new DialogChoicePacket(buf.readVarInt(), buf.readVarInt(), buf.readVarInt() - 8);
    }

    public static void handle(DialogChoicePacket p, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        ctx.get().setPacketHandled(true);
        if (player == null) return;
        NpcEntity npc = NpcNetwork.findNpc(player, p.entityId, 12.0D);
        if (npc != null) npc.handleDialogChoice(player, p.page, p.option);
    }
}
