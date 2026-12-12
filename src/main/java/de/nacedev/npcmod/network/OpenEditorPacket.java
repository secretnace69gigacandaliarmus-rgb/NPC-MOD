package de.nacedev.npcmod.network;

import de.nacedev.npcmod.entity.NpcEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Server -> Client: Editor fuer einen NPC oeffnen. */
public record OpenEditorPacket(int entityId, CompoundTag settings, CompoundTag info) {

    public static OpenEditorPacket of(NpcEntity npc, ServerPlayer viewer) {
        CompoundTag info = new CompoundTag();
        info.putLong("Home", npc.getHome().asLong());
        info.putString("Status", npc.getStatus());
        info.putString("Progress", safeDescribe(npc));
        info.putFloat("Health", npc.getHealth());
        info.putBoolean("Commands", viewer.hasPermissions(2));
        info.putBoolean("CanCopy", viewer.isCreative() || viewer.hasPermissions(2));
        Player owner = npc.getOwnerPlayer();
        info.putString("Owner", owner != null ? owner.getGameProfile().getName() : (npc.getOwnerId() != null ? "?" : "-"));
        try {
            info.put("Mind", npc.mind().summary());
            if (npc.npcBrain().job() instanceof de.nacedev.npcmod.entity.job.player.PlayerJob pj) info.put("Ai", pj.aiSummary());
        } catch (RuntimeException e) {
            de.nacedev.npcmod.NpcMod.LOGGER.warn("Charakter-Anzeige fehlgeschlagen", e);
        }
        return new OpenEditorPacket(npc.getId(), npc.settings.save(), info);
    }

    private static String safeDescribe(NpcEntity npc) {
        try {
            return npc.npcBrain().describe();
        } catch (RuntimeException e) {
            return "";
        }
    }

    public static void encode(OpenEditorPacket p, FriendlyByteBuf buf) {
        buf.writeVarInt(p.entityId);
        buf.writeNbt(p.settings);
        buf.writeNbt(p.info);
    }

    public static OpenEditorPacket decode(FriendlyByteBuf buf) {
        int id = buf.readVarInt();
        CompoundTag s = buf.readNbt();
        CompoundTag i = buf.readNbt();
        return new OpenEditorPacket(id, s == null ? new CompoundTag() : s, i == null ? new CompoundTag() : i);
    }

    public static void handle(OpenEditorPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().setPacketHandled(true);
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> de.nacedev.npcmod.client.ClientHooks.openEditor(p));
    }
}
