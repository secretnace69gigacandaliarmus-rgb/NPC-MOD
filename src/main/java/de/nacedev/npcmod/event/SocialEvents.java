package de.nacedev.npcmod.event;

import de.nacedev.npcmod.NpcMod;
import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.entity.job.player.PlayerJob;
import de.nacedev.npcmod.social.SocialMind;
import de.nacedev.npcmod.social.SocialWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Was NPCs mitbekommen: wer wen angreift oder toetet (Opfer, Taeter und Zeugen) und wer an fremde Kisten geht.
 */
@Mod.EventBusSubscriber(modid = NpcMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SocialEvents {
    private SocialEvents() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onHurt(LivingHurtEvent event) {
        if (event.isCanceled() || event.getAmount() <= 0.0F) return;
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) return;
        if (!(event.getSource().getEntity() instanceof LivingEntity attacker) || attacker == victim) return;
        if (!SocialWorld.isPerson(victim) && !SocialWorld.isPerson(attacker)) return;
        try {
            SocialMind vm = SocialWorld.mind(victim);
            SocialMind am = SocialWorld.mind(attacker);
            boolean provoked = am != null ? am.wasProvokedBy(victim) : vm != null && vm.hasAttacked(attacker.getUUID());
            if (vm != null) vm.onHurtBy(attacker, event.getAmount());
            if (am != null) am.onAttacked(victim);
            if (!SocialWorld.isPerson(victim) || !SocialWorld.isPerson(attacker)) {
                // Jemand verteidigt einen Freund gegen ein Monster oder Ähnliches
                helped(attacker, victim);
                return;
            }
            boolean war = am != null && am.atWarWith(victim) || vm != null && vm.atWarWith(attacker);
            for (SocialMind w : SocialWorld.witnesses(attacker, victim, 20.0D)) w.witnessAttack(attacker, victim, false, provoked || war);
            helped(attacker, victim);
        } catch (RuntimeException e) {
            NpcMod.LOGGER.warn("Fehler im Sozialverhalten (Treffer)", e);
        }
    }

    /** Wer jemanden angreift, der gerade meinen Freund angegriffen hat, hilft meinem Freund. */
    private static void helped(LivingEntity defender, LivingEntity attackerOfFriend) {
        if (!SocialWorld.isPerson(defender)) return;
        for (SocialMind m : SocialWorld.listeners(defender, 16.0D)) {
            if (m.lastAttackerIs(attackerOfFriend.getUUID()) && m.npc() != defender) m.onHelped(defender);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        if (event.isCanceled() || event.getEntity().level().isClientSide) return;
        // NPCs im Spieler-Modus melden ihren Tod selbst (sie sterben wie Spieler und tauchen wieder auf)
        if (event.getEntity() instanceof NpcEntity n && n.mind() != null && SocialWorld.mind(n) != null) return;
        onDeath(event.getEntity(), event.getSource());
    }

    public static void onDeath(LivingEntity victim, DamageSource source) {
        if (!(source.getEntity() instanceof LivingEntity killer) || killer == victim) return;
        if (!SocialWorld.isPerson(victim) || !SocialWorld.isPerson(killer)) return;
        try {
            SocialMind vm = SocialWorld.mind(victim);
            SocialMind km = SocialWorld.mind(killer);
            boolean provoked = km != null ? km.wasProvokedBy(victim) : vm != null && vm.hasAttacked(killer.getUUID());
            boolean war = km != null && km.atWarWith(victim);
            if (vm != null) vm.onKilledBy(killer);
            if (km != null) km.onKilled(victim);
            for (SocialMind w : SocialWorld.witnesses(killer, victim, 24.0D)) w.witnessAttack(killer, victim, true, provoked || war);
        } catch (RuntimeException e) {
            NpcMod.LOGGER.warn("Fehler im Sozialverhalten (Tod)", e);
        }
    }

    /** Spieler an der Kiste eines NPCs: wenn der Besitzer zusieht, gefaellt ihm das gar nicht. */
    @SubscribeEvent
    public static void onUseBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator()) return;
        BlockHitResult hit = event.getHitVec();
        BlockPos pos = hit.getBlockPos();
        for (NpcEntity n : player.level().getEntitiesOfClass(NpcEntity.class, player.getBoundingBox().inflate(24.0D))) {
            SocialMind m = SocialWorld.mind(n);
            if (m == null || !(n.npcBrain().job() instanceof PlayerJob pj) || !pos.equals(pj.chestPos())) continue;
            if (!n.hasLineOfSight(player) || m.isFriendOrAlly(player.getUUID())) continue;
            m.relation(player).change(-8.0F, -10.0F);
            n.chatNear("Hey " + player.getGameProfile().getName() + ", Finger weg von meiner Kiste!", 32.0D);
        }
    }
}
