package de.nacedev.npcmod.event;

import de.nacedev.npcmod.NpcMod;
import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.entity.NpcJob;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.AbstractIllager;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.monster.Zombie;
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
        server.execute(() -> {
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
        });
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        if (event.getEntity() instanceof Monster m
                && (m instanceof Zombie || m instanceof AbstractSkeleton || m instanceof Spider || m instanceof AbstractIllager)) {
            m.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(m, NpcEntity.class, 10, true, false,
                    e -> e instanceof NpcEntity n && (n.settings.job == NpcJob.PLAYER || n.settings.job == NpcJob.GUARD) && !n.settings.invulnerable));
        }
    }
}
