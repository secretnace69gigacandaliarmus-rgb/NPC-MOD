package de.nacedev.npcmod.event;

import de.nacedev.npcmod.NpcMod;
import de.nacedev.npcmod.ai.WorldMind;
import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.entity.NpcJob;
import de.nacedev.npcmod.social.SocialWorld;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

/**
 * Belohnungen und Strafen fuer das lernende Gehirn, die aus der Welt kommen: verletzt werden, Monster besiegen,
 * dem Drachen schaden - und der grosse Sieg ueber den Ender-Drachen.
 */
@Mod.EventBusSubscriber(modid = NpcMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AiEvents {
    private AiEvents() {}

    /** Wer hat das verursacht (auch bei Pfeilen)? */
    private static Entity causer(net.minecraft.world.damagesource.DamageSource source) {
        Entity e = source.getEntity();
        if (e == null && source.getDirectEntity() instanceof Projectile p) e = p.getOwner();
        return e;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onHurt(LivingHurtEvent event) {
        if (event.isCanceled() || event.getAmount() <= 0.0F || event.getEntity().level().isClientSide) return;
        LivingEntity victim = event.getEntity();
        float amount = Math.min(event.getAmount(), victim.getHealth());
        try {
            if (victim instanceof NpcEntity n && n.isPlayerMode()) n.reward(-0.06F * amount, amount >= 6.0F ? "schwer verletzt" : null);
            Entity by = causer(event.getSource());
            if (by instanceof NpcEntity n && n.isPlayerMode()) {
                if (victim instanceof EnderDragon) {
                    n.reward(0.1F * amount, "Drache getroffen");
                    if (n.npcBrain().job() instanceof de.nacedev.npcmod.entity.job.player.PlayerJob pj) pj.dragonHit(amount);
                } else if (victim instanceof Monster) {
                    n.reward(0.02F * amount, null);
                }
            }
        } catch (RuntimeException e) {
            NpcMod.LOGGER.warn("Fehler bei Belohnungen (Treffer)", e);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        if (event.isCanceled() || !(event.getEntity().level() instanceof ServerLevel level)) return;
        LivingEntity dead = event.getEntity();
        try {
            Entity by = causer(event.getSource());
            if (by instanceof NpcEntity n && n.isPlayerMode() && dead instanceof Monster) n.reward(0.5F, "Monster besiegt");
            if (dead instanceof EnderDragon) dragonDefeated(level);
        } catch (RuntimeException e) {
            NpcMod.LOGGER.warn("Fehler bei Belohnungen (Tod)", e);
        }
    }

    /** Der Ender-Drache ist besiegt! Alle NPCs im End sind Helden - und lernen, dass sich Teamarbeit lohnt. */
    private static void dragonDefeated(ServerLevel level) {
        if (level.getServer() == null) return;
        WorldMind world = WorldMind.get(level.getServer());
        List<String> heroes = new ArrayList<>();
        for (Entity e : level.getAllEntities()) {
            if (!(e instanceof NpcEntity n) || n.settings.job != NpcJob.PLAYER) continue;
            heroes.add(n.mind().name());
            n.reward(30.0F, "Ender-Drache besiegt!");
            n.chat("WIR HABEN DEN DRACHEN BESIEGT!!!");
            if (n.npcBrain().job() instanceof de.nacedev.npcmod.entity.job.player.PlayerJob pj) pj.markDragonDefeated();
        }
        world.dragonDefeated = true;
        world.dragonDefeatedAt = level.getGameTime();
        for (String h : heroes) if (!world.dragonHeroes.contains(h)) world.dragonHeroes.add(h);
        world.setDirty();
        if (!heroes.isEmpty()) {
            SocialWorld.announce(level.getServer(), "Der Ender-Drache ist besiegt! Helden: " + String.join(", ", heroes)
                    + ". Jetzt wird eine Zivilisation aufgebaut!");
        }
    }
}
