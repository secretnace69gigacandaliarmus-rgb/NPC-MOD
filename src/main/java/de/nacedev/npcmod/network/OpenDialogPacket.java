package de.nacedev.npcmod.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Server -> Client: Dialogseite anzeigen (page = -1 schliesst den Dialog). */
public record OpenDialogPacket(int entityId, int page, String text, String[] options, boolean hasNext) {

    public static OpenDialogPacket close(int entityId) {
        return new OpenDialogPacket(entityId, -1, "", new String[0], false);
    }

    public static void encode(OpenDialogPacket p, FriendlyByteBuf buf) {
        buf.writeVarInt(p.entityId);
        buf.writeVarInt(p.page + 1);
        buf.writeUtf(p.text, 4096);
        buf.writeVarInt(p.options.length);
        for (String o : p.options) buf.writeUtf(o, 256);
        buf.writeBoolean(p.hasNext);
    }

    public static OpenDialogPacket decode(FriendlyByteBuf buf) {
        int id = buf.readVarInt();
        int page = buf.readVarInt() - 1;
        String text = buf.readUtf(4096);
        int n = Math.min(8, buf.readVarInt());
        String[] options = new String[n];
        for (int i = 0; i < n; i++) options[i] = buf.readUtf(256);
        boolean next = buf.readBoolean();
        return new OpenDialogPacket(id, page, text, options, next);
    }

    public static void handle(OpenDialogPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().setPacketHandled(true);
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> de.nacedev.npcmod.client.ClientHooks.openDialog(p));
    }
}
