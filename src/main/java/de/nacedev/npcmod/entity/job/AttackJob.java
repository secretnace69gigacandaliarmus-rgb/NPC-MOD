package de.nacedev.npcmod.entity.job;

import de.nacedev.npcmod.entity.NpcEntity;

/** Greift Spieler an (Zielauswahl); ohne Ziel laeuft er im Radius herum. */
public class AttackJob extends WanderJob {
    public AttackJob(NpcEntity npc) {
        super(npc);
    }

    @Override
    public void tick() {
        super.tick();
        status("Sucht Spieler");
    }
}
