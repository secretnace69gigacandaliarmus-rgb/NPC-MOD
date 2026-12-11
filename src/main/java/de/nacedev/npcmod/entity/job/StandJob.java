package de.nacedev.npcmod.entity.job;

import de.nacedev.npcmod.entity.NpcEntity;

/** Steht an seiner Heimat. Wird er weggeschubst, geht er zurueck. */
public class StandJob extends Job {
    public StandJob(NpcEntity npc) {
        super(npc);
    }

    @Override
    public void tick() {
        idleAtHome("");
    }
}
