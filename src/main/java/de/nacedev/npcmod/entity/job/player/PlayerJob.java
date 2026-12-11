package de.nacedev.npcmod.entity.job.player;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.entity.job.Job;

/** Platzhalter, wird ersetzt. */
public class PlayerJob extends Job {
    public PlayerJob(NpcEntity npc) {
        super(npc);
    }

    @Override
    public void tick() {
        idleAtHome("");
    }
}
