package de.nacedev.npcmod.entity.job;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.entity.NpcJob;
import de.nacedev.npcmod.entity.job.player.PlayerJob;

public final class Jobs {
    private Jobs() {}

    public static Job create(NpcJob type, NpcEntity npc) {
        return switch (type) {
            case STAND -> new StandJob(npc);
            case WANDER -> new WanderJob(npc);
            case FOLLOW -> new FollowJob(npc);
            case GUARD -> new GuardJob(npc);
            case ATTACK -> new AttackJob(npc);
            case PATROL -> new PatrolJob(npc);
            case MINER -> new MinerJob(npc);
            case FARMER -> new FarmerJob(npc);
            case LUMBERJACK -> new LumberjackJob(npc);
            case PLAYER -> new PlayerJob(npc);
        };
    }
}
