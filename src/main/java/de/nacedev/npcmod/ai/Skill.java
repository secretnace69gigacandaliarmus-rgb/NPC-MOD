package de.nacedev.npcmod.ai;

/**
 * Die Faehigkeiten, die ein NPC im Spieler-Modus beherrscht. Der Code legt nur fest, WAS er kann (wie ein Spieler,
 * der weiss, wie man Holz hackt). WANN er was macht, entscheidet sein lernendes Gehirn anhand seiner Erfahrungen.
 */
public enum Skill {
    WOOD("Holz sammeln"),
    STONE("Stein abbauen"),
    IRON("Eisen suchen"),
    DIAMOND("Diamanten suchen"),
    CRAFT("Werkzeug und Rüstung herstellen"),
    SMELT("Erz schmelzen"),
    FOOD("Essen jagen"),
    HOUSE("Haus bauen"),
    BEAUTIFY("Haus verschönern"),
    STORE("Sachen einlagern"),
    SOCIAL("Leute treffen"),
    TRADE("Handeln auf dem Markt"),
    FAMILY("Familie"),
    PORTAL("Netherportal bauen"),
    NETHER("In den Nether gehen"),
    BLAZE("Lohen jagen"),
    PEARL("Enderperlen besorgen"),
    GOLD("Gold suchen"),
    EYES("Enderaugen herstellen"),
    STRONGHOLD("Festung suchen"),
    END("Das End betreten"),
    DRAGON("Gegen den Drachen kämpfen"),
    ARCHERY("Pfeil und Bogen besorgen"),
    TOWN("Stadt ausbauen"),
    EXPLORE("Gegend erkunden"),
    RETURN("Nach Hause zurückkehren"),
    EAT("Essen"),
    SLEEP("Schlafen"),
    BUILD("Bauen, worauf er Lust hat"),
    FARM("Feld bestellen");

    public static final Skill[] ALL = values();
    public static final int COUNT = ALL.length;

    public final String title;

    Skill(String title) {
        this.title = title;
    }

    public static Skill byIndex(int i) {
        return i >= 0 && i < COUNT ? ALL[i] : EXPLORE;
    }
}
