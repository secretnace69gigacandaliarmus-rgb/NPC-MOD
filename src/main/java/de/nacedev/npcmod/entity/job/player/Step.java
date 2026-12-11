package de.nacedev.npcmod.entity.job.player;

/** Ein Arbeitsschritt im Spieler-Modus. */
interface Step {
    int RUNNING = 0;
    int DONE = 1;
    int FAILED = -1;

    int tick();

    default void abort() {
    }

    String name();

    /** Kurzer Zustand fuer Fehlersuche (Tests). */
    default String debug() {
        return "";
    }
}
