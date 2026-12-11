package de.nacedev.npcmod.entity.goal;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.entity.NpcJob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;

import java.util.EnumSet;

/**
 * Ziele, die sich aus dem Sozialleben ergeben: Rache, Freunde verteidigen, Krieg zwischen Buendnissen.
 * Wen der NPC angreift, entscheidet sein eigenes Sozial-Gehirn.
 */
public class SocialTargetGoal extends TargetGoal {
    private final NpcEntity npc;
    private LivingEntity candidate;
    private int cooldown;

    public SocialTargetGoal(NpcEntity npc) {
        super(npc, false, false);
        this.npc = npc;
        this.setFlags(EnumSet.of(Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        if (npc.settings.job != NpcJob.PLAYER || npc.isSleeping() || npc.isFleeing()) return false;
        if (--cooldown > 0) return false;
        cooldown = 10;
        candidate = npc.mind().pickTarget();
        return candidate != null;
    }

    @Override
    public void start() {
        npc.setTarget(candidate);
        this.targetMob = candidate;
        super.start();
    }
}
