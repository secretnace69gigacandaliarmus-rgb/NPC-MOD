package de.nacedev.npcmod.entity.goal;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.entity.NpcJob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;

/**
 * Wen der NPC angreift: wer ihn verletzt (Wehren), Spieler (Aufgabe "Spieler angreifen"),
 * Monster (Wache, Folgen, Spieler-Modus). Vor Creepern laeuft er weg.
 */
public final class NpcTargetGoals {
    private NpcTargetGoals() {}

    public static void register(NpcEntity npc) {
        npc.goalSelector.addGoal(1, new AvoidEntityGoal<>(npc, Creeper.class, 6.0F, 1.0D, 1.25D) {
            @Override
            public boolean canUse() {
                NpcJob j = npc.settings.job;
                // Spieler-NPCs lernen selbst, wie sie mit Creepern umgehen (Kampf-Gehirn)
                return j != NpcJob.STAND && j != NpcJob.PATROL && j != NpcJob.ATTACK && j != NpcJob.PLAYER && super.canUse();
            }
        });

        npc.targetSelector.addGoal(1, new HurtByTargetGoal(npc) {
            @Override
            public boolean canUse() {
                if (!npc.settings.defend && npc.settings.job != NpcJob.ATTACK) return false;
                if (npc.isFleeing()) return false;
                LivingEntity attacker = npc.getLastHurtByMob();
                if (attacker != null && npc.getOwnerId() != null && attacker.getUUID().equals(npc.getOwnerId())
                        && npc.settings.job != NpcJob.ATTACK) {
                    return false;
                }
                return super.canUse();
            }
        });

        npc.targetSelector.addGoal(2, new SocialTargetGoal(npc));

        npc.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(npc, Player.class, 5, true, false,
                e -> npc.settings.job == NpcJob.ATTACK
                        && (npc.settings.unlimited() || e.distanceToSqr(npc) <= sq(npc.settings.radius + 8))));

        npc.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(npc, Mob.class, 5, true, false,
                e -> wantsToFight(npc, e)));
    }

    private static double sq(double d) {
        return d * d;
    }

    public static boolean wantsToFight(NpcEntity npc, LivingEntity e) {
        if (!(e instanceof Enemy)) return false;
        // Spieler-NPCs stellen sich auch Creepern (wie man mit ihnen umgeht, lernt das Kampf-Gehirn selbst)
        if (e instanceof Creeper) return npc.settings.job == NpcJob.PLAYER && e.distanceToSqr(npc) <= 100.0D;
        if (e instanceof NeutralMob neutral && !neutral.isAngry()) return false;
        NpcJob job = npc.settings.job;
        return switch (job) {
            case GUARD -> npc.settings.unlimited() || e.blockPosition().distSqr(npc.getHome()) <= sq(npc.settings.radius);
            case FOLLOW, PLAYER -> e.distanceToSqr(npc) <= 144.0D;
            case MINER, LUMBERJACK, FARMER -> npc.settings.defend && e.distanceToSqr(npc) <= 25.0D;
            default -> false;
        };
    }
}
