package de.nacedev.npcmod.event;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.entity.NpcJob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.monster.ZombifiedPiglin;
import net.minecraft.world.entity.monster.hoglin.Hoglin;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.monster.Zoglin;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;
import java.util.function.Predicate;

/**
 * Monster erkennen Spieler-NPCs wie echte Spieler: Zombies, Skelette, Creeper, Spinnen (im Dunkeln), Hexen, Blazes,
 * Ghasts, Schleime, Phantome, Waechter, Shulker, Silberfischchen, Illager ... greifen sie an. Endermen werden wuetend,
 * wenn ein NPC ihnen in die Augen schaut. Mobs mit eigenem "Gehirn" (Piglins, Hoglins, Warden) und neutrale
 * Zombie-Piglins bleiben wie in Minecraft.
 */
public final class MobsSeePlayers {
    private MobsSeePlayers() {}

    /** Ist das ein "Spieler" fuer Monster? (Spieler-NPCs und Wachen; Kinder lassen sie in Ruhe.) */
    public static boolean playerLike(LivingEntity e) {
        return e instanceof NpcEntity n && n.isAlive() && !n.settings.invulnerable && !n.isChild()
                && (n.settings.job == NpcJob.PLAYER || n.settings.job == NpcJob.GUARD);
    }

    public static void teach(Mob m) {
        if (!(m instanceof Enemy)) return;
        if (m instanceof AbstractPiglin || m instanceof Hoglin || m instanceof Zoglin || m instanceof Warden || m instanceof ZombifiedPiglin) return;
        if (m instanceof EnderMan e) {
            e.targetSelector.addGoal(1, new StareGoal(e));
            return;
        }
        Predicate<LivingEntity> ok = MobsSeePlayers::playerLike;
        int priority = 3;
        if (m instanceof Creeper || m instanceof Phantom || m instanceof Ghast) priority = 1;
        if (m instanceof Spider s) {
            // Spinnen greifen nur im Dunkeln von sich aus an - wie bei Spielern
            ok = ok.and(e -> s.getLightLevelDependentMagicValue() < 0.5F);
        }
        if (m instanceof Slime sl) ok = ok.and(e -> Math.abs(e.getY() - sl.getY()) <= 4.0D);
        m.targetSelector.addGoal(priority, new NearestAttackableTargetGoal<>(m, NpcEntity.class, 10, true, false, ok));
    }

    /** Endermen: wer ihnen ins Gesicht schaut (ohne Kuerbis auf dem Kopf), wird angegriffen. */
    static final class StareGoal extends Goal {
        private final EnderMan enderman;
        private NpcEntity starer;
        private int cooldown;

        StareGoal(EnderMan enderman) {
            this.enderman = enderman;
            this.setFlags(EnumSet.of(Flag.TARGET));
        }

        @Override
        public boolean canUse() {
            if (--cooldown > 0 || enderman.getTarget() != null) return false;
            cooldown = 5;
            starer = null;
            for (NpcEntity n : enderman.level().getEntitiesOfClass(NpcEntity.class, enderman.getBoundingBox().inflate(64.0D), MobsSeePlayers::playerLike)) {
                if (looksAtMe(n)) {
                    starer = n;
                    return true;
                }
            }
            return false;
        }

        private boolean looksAtMe(NpcEntity n) {
            if (n.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).is(Items.CARVED_PUMPKIN)) return false;
            Vec3 view = n.getViewVector(1.0F).normalize();
            Vec3 to = new Vec3(enderman.getX() - n.getX(), enderman.getEyeY() - n.getEyeY(), enderman.getZ() - n.getZ());
            double d = to.length();
            to = to.normalize();
            double dot = view.dot(to);
            return dot > 1.0D - 0.025D / d && n.hasLineOfSight(enderman)
                    && TargetingConditions.forCombat().range(64.0D).test(enderman, n);
        }

        @Override
        public void start() {
            if (starer != null) enderman.setTarget(starer);
        }

        @Override
        public boolean canContinueToUse() {
            return false;
        }
    }
}
