package de.nacedev.npcmod.entity.job.player;

/** Ein Arbeitsschritt im Spieler-Modus. */
interface Step {
    int RUNNING = 0;
    int DONE = 1;
    int FAILED = -1;

    int tick();

    default void abort() {
    }

    /**
     * Kurz unterbrochen (Kampf, Gespraech): der Schritt wird danach fortgesetzt.
     * Laufende Arbeit am Block wird ohnehin zurueckgesetzt.
     */
    default void interrupted() {
    }

    String name();

    /** Kurzer Zustand fuer Fehlersuche (Tests). */
    default String debug() {
        return "";
    }
}
