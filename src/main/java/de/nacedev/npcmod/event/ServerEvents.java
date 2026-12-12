package de.nacedev.npcmod.event;

import de.nacedev.npcmod.NpcMod;
import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.entity.NpcJob;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.ServerChatEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

/**
 * Server-Ereignisse: NPCs antworten im Chat; Monster greifen NPCs im Spieler-Modus (und Wachen) an wie echte Spieler.
 */
@Mod.EventBusSubscriber(modid = NpcMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ServerEvents {
    private ServerEvents() {}

    @SubscribeEvent
    public static void onChat(ServerChatEvent event) {
        ServerPlayer player = event.getPlayer();
        String text = event.getRawText();
        MinecraftServer server = player.getServer();
        if (server == null || text == null || text.isBlank()) return;
        scheduleChat(player, text);
    }

    /** NPCs zertrampeln keine Felder (ein guter Bauer springt nicht auf seinen Weizen). */
    @SubscribeEvent
    public static void onTrample(net.minecraftforge.event.level.BlockEvent.FarmlandTrampleEvent event) {
        if (event.getEntity() instanceof NpcEntity) event.setCanceled(true);
    }

    /** Erst NACH der Nachricht des Spielers reagieren (die wird erst nach diesem Ereignis im Chat gezeigt). */
    public static void scheduleChat(ServerPlayer player, String text) {
        de.nacedev.npcmod.util.Later.run(2, () -> handleChat(player, text));
    }

    /** Auch fuer Tests: ein Spieler hat etwas in den Chat geschrieben. */
    public static void handleChat(ServerPlayer player, String text) {
        List<NpcEntity> npcs = player.level().getEntitiesOfClass(NpcEntity.class, player.getBoundingBox().inflate(48.0D));
        for (NpcEntity npc : npcs) {
            if (!npc.isAlive()) continue;
            try {
                if (npc.settings.job == NpcJob.PLAYER) de.nacedev.npcmod.social.SocialChat.overhear(npc, player, text);
                npc.npcBrain().onChat(player, text);
            } catch (RuntimeException e) {
                NpcMod.LOGGER.warn("NPC-Chat-Fehler", e);
            }
        }
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        if (event.getEntity() instanceof net.minecraft.world.entity.Mob m) de.nacedev.npcmod.event.MobsSeePlayers.teach(m);
    }
}
