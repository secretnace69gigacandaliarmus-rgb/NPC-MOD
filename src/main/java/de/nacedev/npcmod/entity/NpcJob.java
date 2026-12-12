package de.nacedev.npcmod.entity;

import net.minecraft.network.chat.Component;

/**
 * Alle Aufgaben, die ein NPC haben kann.
 */
public enum NpcJob {
    STAND("stand", "Stillstehen", "Steht an seiner Heimat und schaut Spieler an, die vorbeikommen."),
    WANDER("wander", "Frei herumlaufen", "Läuft im Arbeitsbereich um seine Heimat herum, öffnet Türen und schaut sich um."),
    FOLLOW("follow", "Folgen", "Folgt seinem Besitzer (dem Spieler, der ihn gespawnt hat) und hilft im Kampf."),
    GUARD("guard", "Wache", "Bewacht seine Heimat und greift Monster im Arbeitsbereich an."),
    ATTACK("attack", "Spieler angreifen", "Greift Spieler im Überlebens- und Abenteuermodus an. Mit Bogen schießt er aus der Ferne."),
    PATROL("patrol", "Pfad ablaufen", "Läuft den Pfad ab, den du mit dem NPC-Werkzeug setzt (Schleife, hin und zurück oder einmal)."),
    MINER("miner", "Bergbau", "Gräbt ab der Heimat eine Treppe bis zur Ziel-Höhe und baut dann einen Stollen mit allen Erzen ab. Braucht eine Spitzhacke, lädt in eine Kiste bei der Heimat ab."),
    FARMER("farmer", "Farmen", "Erntet reife Pflanzen im Arbeitsbereich (Weizen, Karotten, Kartoffeln, Rote Bete, Kürbis, Melone, Zuckerrohr, Beeren) und pflanzt neu. Lädt in eine Kiste ab."),
    LUMBERJACK("lumberjack", "Bäume abbauen", "Fällt Bäume im Arbeitsbereich, sammelt Setzlinge und pflanzt nach. Mit Axt geht es schneller. Lädt in eine Kiste ab."),
    PLAYER("player", "Wie ein echter Spieler", "Spielt selbst: Holz hacken, Werkzeuge bauen, Minen gehen, Eisen schmelzen, Rüstung anziehen, eine Basis bauen, im Chat schreiben und in den Nether gehen.");

    private final String id;
    private final String title;
    private final String description;

    NpcJob(String id, String title, String description) {
        this.id = id;
        this.title = title;
        this.description = description;
    }

    public String id() {
        return id;
    }

    public String title() {
        return title;
    }

    public String description() {
        return description;
    }

    public Component label() {
        return Component.literal(title);
    }

    /** Aufgaben, bei denen der NPC Bloecke abbaut und Gegenstaende sammelt. */
    public boolean isWorker() {
        return this == MINER || this == FARMER || this == LUMBERJACK || this == PLAYER;
    }

    public boolean usesRadius() {
        return this == WANDER || this == GUARD || this == ATTACK || this == FARMER || this == LUMBERJACK || this == PLAYER;
    }

    public static NpcJob byId(String id) {
        for (NpcJob j : values()) {
            if (j.id.equals(id)) return j;
        }
        return STAND;
    }

    public static NpcJob byOrdinal(int i) {
        NpcJob[] v = values();
        return i >= 0 && i < v.length ? v[i] : STAND;
    }
}
