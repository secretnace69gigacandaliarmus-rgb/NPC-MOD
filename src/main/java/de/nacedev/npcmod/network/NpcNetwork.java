package de.nacedev.npcmod.network;

import de.nacedev.npcmod.NpcMod;
import de.nacedev.npcmod.entity.NpcEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

public final class NpcNetwork {
    private NpcNetwork() {}

    private static final String PROTOCOL = "1";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(NpcMod.MODID, "main"), () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);
    private static boolean registered;

    public static void register() {
        if (registered) return;
        registered = true;
        int id = 0;
        CHANNEL.messageBuilder(OpenEditorPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(OpenEditorPacket::encode).decoder(OpenEditorPacket::decode).consumerMainThread(OpenEditorPacket::handle).add();
        CHANNEL.messageBuilder(SaveNpcPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(SaveNpcPacket::encode).decoder(SaveNpcPacket::decode).consumerMainThread(SaveNpcPacket::handle).add();
        CHANNEL.messageBuilder(NpcActionPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(NpcActionPacket::encode).decoder(NpcActionPacket::decode).consumerMainThread(NpcActionPacket::handle).add();
        CHANNEL.messageBuilder(OpenDialogPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(OpenDialogPacket::encode).decoder(OpenDialogPacket::decode).consumerMainThread(OpenDialogPacket::handle).add();
        CHANNEL.messageBuilder(DialogChoicePacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(DialogChoicePacket::encode).decoder(DialogChoicePacket::decode).consumerMainThread(DialogChoicePacket::handle).add();
    }

    public static void sendTo(ServerPlayer player, Object msg) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), msg);
    }

    public static void sendToServer(Object msg) {
        CHANNEL.sendToServer(msg);
    }

    public static void openEditor(ServerPlayer player, NpcEntity npc) {
        sendTo(player, OpenEditorPacket.of(npc, player));
    }

    /** Sucht den NPC fuer ein Paket vom Client (gleiche Welt, nicht zu weit weg). */
    public static NpcEntity findNpc(ServerPlayer player, int entityId, double maxDist) {
        if (player.level().getEntity(entityId) instanceof NpcEntity npc && npc.isAlive() && npc.distanceToSqr(player) <= maxDist * maxDist) {
            return npc;
        }
        return null;
    }
}
