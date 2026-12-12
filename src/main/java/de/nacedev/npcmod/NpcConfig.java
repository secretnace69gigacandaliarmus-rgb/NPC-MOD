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
    private static final ForgeConfigSpec.BooleanValue LLM;
    private static final ForgeConfigSpec.ConfigValue<String> LLM_URL;
    private static final ForgeConfigSpec.ConfigValue<String> LLM_MODEL;
    private static final ForgeConfigSpec.ConfigValue<String> LLM_KEY;
    private static final ForgeConfigSpec.BooleanValue LLM_THOUGHTS;
    private static final ForgeConfigSpec.IntValue LLM_PARALLEL;
    private static final ForgeConfigSpec.BooleanValue BIG_BRAIN;
    private static final ForgeConfigSpec.IntValue BIG_BRAIN_CPU;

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
        b.push("ki");
        LLM = b.comment("Eigene Worte und Gedanken mit einem Sprachmodell (z.B. Ollama auf deinem PC). Ohne erreichbares Modell reden die NPCs wie bisher.")
                .define("sprachmodell", true);
        LLM_URL = b.comment("Adresse einer OpenAI-kompatiblen Chat-Schnittstelle. Ollama: http://localhost:11434/v1/chat/completions, LM Studio: http://localhost:1234/v1/chat/completions")
                .define("sprachmodellUrl", "http://localhost:11434/v1/chat/completions");
        LLM_MODEL = b.comment("Name des Modells (bei Ollama z.B. llama3.2, qwen2.5:3b, gemma3)").define("sprachmodellName", "llama3.2");
        LLM_KEY = b.comment("API-Schluessel (nur fuer Online-Dienste noetig, fuer Ollama leer lassen). ACHTUNG: Dann gehen Chat-Texte an diesen Dienst.")
                .define("sprachmodellSchluessel", "");
        LLM_THOUGHTS = b.comment("NPCs denken regelmaessig selbst ueber ihre Lage nach (Gedanken + Vorschlag, was sie als Naechstes tun).").define("gedanken", true);
        LLM_PARALLEL = b.comment("Wie viele Anfragen gleichzeitig an das Sprachmodell gehen duerfen.").defineInRange("sprachmodellParallel", 2, 1, 16);
        BIG_BRAIN = b.comment("Das gemeinsame Grosshirn (ca. 4,6 Mio. Werte, braucht ca. 60 MB Arbeitsspeicher und lernt im Hintergrund).").define("grosshirn", true);
        BIG_BRAIN_CPU = b.comment("Wie viel Prozent eines Prozessorkerns das Grosshirn hoechstens zum Lernen nutzt.").defineInRange("grosshirnCpuProzent", 30, 5, 100);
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

    private static String get(ForgeConfigSpec.ConfigValue<String> v, String fallback) {
        try {
            String s = v.get();
            return s == null ? fallback : s;
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private static String env(String name) {
        String v = System.getenv(name);
        return v == null || v.isBlank() ? null : v.trim();
    }

    /** Umgebungsvariablen NPCMOD_LLM (0/1), NPCMOD_LLM_URL, NPCMOD_LLM_MODEL, NPCMOD_LLM_KEY haben Vorrang. */
    public static boolean llm() {
        String e = env("NPCMOD_LLM");
        if (e != null) return !e.equals("0") && !e.equalsIgnoreCase("false") && !e.equalsIgnoreCase("aus");
        return get(LLM, true);
    }

    public static String llmUrl() {
        String e = env("NPCMOD_LLM_URL");
        return e != null ? e : get(LLM_URL, "http://localhost:11434/v1/chat/completions");
    }

    public static String llmModel() {
        String e = env("NPCMOD_LLM_MODEL");
        return e != null ? e : get(LLM_MODEL, "llama3.2");
    }

    public static String llmKey() {
        String e = env("NPCMOD_LLM_KEY");
        return e != null ? e : get(LLM_KEY, "");
    }

    /** Nur fuer die automatischen Tests: Sprachmodell nur fuer markierte NPCs. */
    public static boolean llmTestOnly() {
        String e = env("NPCMOD_LLM_TESTONLY");
        return e != null && e.equals("1");
    }

    public static boolean llmThoughts() {
        return get(LLM_THOUGHTS, true);
    }

    public static int llmParallel() {
        return get(LLM_PARALLEL, 2);
    }

    public static boolean bigBrain() {
        String e = env("NPCMOD_GROSSHIRN");
        if (e != null) return !e.equals("0");
        return get(BIG_BRAIN, true);
    }

    public static int bigBrainCpu() {
        return get(BIG_BRAIN_CPU, 30);
    }

    public static boolean babies() {
        return get(BABIES, true);
    }
}
