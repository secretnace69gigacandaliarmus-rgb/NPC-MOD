package de.nacedev.npcmod;

import net.minecraftforge.common.ForgeConfigSpec;

/** Einstellungen (Datei config/npcmod-common.toml). */
public final class NpcConfig {
    public static final ForgeConfigSpec SPEC;
    private static final ForgeConfigSpec.IntValue CHAT_RANGE;
    private static final ForgeConfigSpec.IntValue TALK_RANGE;
    private static final ForgeConfigSpec.BooleanValue WORLD_NEWS;
    private static final ForgeConfigSpec.IntValue CHAT_PAUSE;
    private static final ForgeConfigSpec.IntValue MAX_PLAYER_NPCS;
    private static final ForgeConfigSpec.BooleanValue BABIES;
    private static final ForgeConfigSpec.BooleanValue LOAD_CHUNKS;
    private static final ForgeConfigSpec.BooleanValue HUNT_SPAWNS;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.push("chat");
        CHAT_RANGE = b.comment("Wie weit (in Bloecken) man hoert, was ein NPC von sich aus sagt.").defineInRange("chatRange", 16, 0, 256);
        TALK_RANGE = b.comment("Wie weit man Gespraeche zwischen NPCs mithoert.").defineInRange("talkRange", 10, 0, 256);
        CHAT_PAUSE = b.comment("Mindestens so viele Sekunden zwischen zwei Selbstgespraechen eines NPCs.").defineInRange("chatPauseSeconds", 25, 0, 3600);
        WORLD_NEWS = b.comment("Grosse Ereignisse (Drache besiegt, Buendnis gegruendet, Krieg, Geburt) fuer alle Spieler melden.").define("worldNews", true);
        b.pop();
        b.push("civilization");
        MAX_PLAYER_NPCS = b.comment("Hoechstens so viele Spieler-NPCs bekommen noch Kinder (gegen Lag).").defineInRange("maxPlayerNpcs", 24, 0, 500);
        BABIES = b.comment("Verliebte Spieler-NPCs koennen Kinder bekommen.").define("babies", true);
        LOAD_CHUNKS = b.comment("Spieler-NPCs halten die Chunks um sich geladen (wie ein Spieler), damit sie auch ohne dich weiterspielen.").define("npcsLoadChunks", true);
        HUNT_SPAWNS = b.comment("Wenn kein Spieler in der Naehe ist, spawnen fuer jagende NPCs ab und zu Lohen/Endermen (Minecraft spawnt Monster sonst nur bei echten Spielern).").define("huntSpawns", true);
        b.pop();
        SPEC = b.build();
    }

    private NpcConfig() {}

    private static int get(ForgeConfigSpec.IntValue v, int fallback) {
        try {
            return v.get();
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private static boolean get(ForgeConfigSpec.BooleanValue v, boolean fallback) {
        try {
            return v.get();
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    public static int chatRange() {
        return get(CHAT_RANGE, 16);
    }

    public static int talkRange() {
        return get(TALK_RANGE, 10);
    }

    public static int chatPauseTicks() {
        return get(CHAT_PAUSE, 25) * 20;
    }

    public static boolean worldNews() {
        return get(WORLD_NEWS, true);
    }

    public static int maxPlayerNpcs() {
        return get(MAX_PLAYER_NPCS, 24);
    }

    public static boolean loadChunks() {
        return get(LOAD_CHUNKS, true);
    }

    public static boolean huntSpawns() {
        return get(HUNT_SPAWNS, true);
    }

    public static boolean babies() {
        return get(BABIES, true);
    }
}
