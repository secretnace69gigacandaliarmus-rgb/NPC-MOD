package de.nacedev.npcmod.ai.llm;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.nacedev.npcmod.ai.Skill;
import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.entity.job.player.PlayerJob;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * Eigenes Nachdenken: Ab und zu (und wenn etwas schiefgeht) beschreibt der NPC dem Sprachmodell seine Lage und denkt
 * darueber nach - was los ist, was sinnvoll waere, worauf er Lust hat. Heraus kommen ein Gedanke (sichtbar im
 * Zauberstab-Menue), vielleicht ein Satz fuer den Chat und ein Vorschlag fuer die naechste Taetigkeit.
 * <p>
 * Der Vorschlag ist KEIN Befehl: er ist nur ein Bonus bei der naechsten Entscheidung. Ob er ihm folgt, lernt der NPC
 * selbst - brachten seine eigenen Ideen frueher mehr Belohnung als sonst, vertraut er ihnen mehr, sonst weniger.
 */
public final class Thoughts {
    public String thought = "";
    public long thoughtAt = -1L;
    @Nullable
    public Skill suggestion;
    private long suggestionUntil;
    /** Gelerntes Vertrauen in die eigenen Ideen (0 = ignorieren, 2 = sehr hoch). */
    public float trust = 1.0F;
    public int followed;
    public int followedGood;
    public int count;
    private boolean pending;
    private long nextAt = -1L;
    private int lastProblems;
    private int lastDeaths;

    /** Alle 20 Ticks: Zeit zum Nachdenken? */
    public static void tick(PlayerJob job, long now) {
        NpcEntity npc = job.npc();
        Thoughts t = job.thoughts;
        if (t.pending || !de.nacedev.npcmod.NpcConfig.llmThoughts() || !Llm.usableFor(npc) || npc.isChild()) return;
        // Wichtiges passiert? (festgesteckt, gestorben) -> sofort nachdenken
        int problems = job.problemCount();
        int deaths = npc.mind().xp.totalDeaths();
        boolean urgent = problems > t.lastProblems || deaths > t.lastDeaths;
        if (t.nextAt < 0L) t.nextAt = now + 200L + npc.getRandom().nextInt(600);
        if (!urgent && now < t.nextAt) return;
        if (Llm.busy()) return;
        boolean playerNear = false;
        for (Player p : npc.level().players()) {
            if (!p.isSpectator() && p.distanceToSqr(npc) < 128.0D * 128.0D) {
                playerNear = true;
                break;
            }
        }
        t.lastProblems = problems;
        t.lastDeaths = deaths;
        t.nextAt = now + (playerNear ? 1500L : 6000L) + npc.getRandom().nextInt(600);
        t.think(job, urgent ? (deaths > 0 && problems == t.lastProblems ? "Du bist gerade gestorben." : "Du kommst gerade nicht weiter.") : "");
    }

    /** Nur fuer Tests: sofort nachdenken. */
    public void debugThink(PlayerJob job, String trigger) {
        think(job, trigger);
    }

    public boolean pending() {
        return pending;
    }

    void think(PlayerJob job, String trigger) {
        NpcEntity npc = job.npc();
        boolean[] ok = job.allowedSkillsPublic();
        StringBuilder skills = new StringBuilder();
        for (Skill s : Skill.ALL) {
            if (!ok[s.ordinal()]) continue;
            skills.append(s.name()).append(" (").append(s.title).append(")");
            float q = npc.aiBrain().lastQ != null && s.ordinal() < npc.aiBrain().lastQ.length ? npc.aiBrain().lastQ[s.ordinal()] : 0.0F;
            skills.append(" [Erfahrungswert ").append(String.format(Locale.ROOT, "%.1f", q)).append("], ");
        }
        StringBuilder u = new StringBuilder();
        if (!trigger.isEmpty()) u.append(trigger).append("\n");
        u.append("Deine Tätigkeit gerade: ").append(job.currentSkillTitle()).append(" seit ").append(job.secondsInSkill()).append(" Sekunden.\n");
        String problems = job.problemsText();
        if (!problems.isEmpty()) u.append("Probleme: ").append(problems).append("\n");
        if (!thought.isEmpty()) u.append("Dein letzter Gedanke war: ").append(thought).append("\n");
        u.append("Was du jetzt tun kannst: ").append(skills).append("\n");
        u.append("Denk kurz nach wie ein echter Spieler: Was ist gerade los? Was wäre klug? Worauf hast du Lust? ")
                .append("Antworte NUR als JSON: {\"gedanke\": \"1-2 Sätze in Ich-Form\", \"als_naechstes\": \"einer der Namen oben (z.B. WOOD)\", ")
                .append("\"sagen\": \"ein kurzer Satz für den Chat, oder leer\"}");
        pending = true;
        count++;
        String q = job.currentSkillTitle() + " " + problems + " " + trigger;
        Llm.chat(List.of(Llm.Msg.system(Voice.persona(npc, q)), Llm.Msg.user(u.toString())), 160, 0.8F, true)
                .orTimeout(40, TimeUnit.SECONDS)
                .whenComplete((res, err) -> Llm.onServer(() -> {
                    pending = false;
                    if (err != null || res == null || !npc.isAlive() || npc.isRemoved()) return;
                    apply(job, res);
                }));
    }

    void apply(PlayerJob job, String res) {
        NpcEntity npc = job.npc();
        JsonObject o = object(res);
        if (o == null) {
            String c = Voice.clean(res, npc.settings.name);
            if (!c.isEmpty()) {
                thought = c;
                thoughtAt = npc.level().getGameTime();
            }
            return;
        }
        String g = str(o, "gedanke");
        if (!g.isEmpty()) {
            thought = Voice.clean(g, npc.settings.name);
            thoughtAt = npc.level().getGameTime();
        }
        String next = str(o, "als_naechstes");
        Skill s = parseSkill(next);
        boolean[] ok = job.allowedSkillsPublic();
        if (s != null && ok[s.ordinal()]) {
            suggestion = s;
            suggestionUntil = npc.level().getGameTime() + 3600L;
        }
        String say = str(o, "sagen");
        if (!say.isEmpty()) {
            String c = Voice.clean(say, npc.settings.name);
            if (!c.isEmpty() && c.length() > 2) npc.chatDirect(c);
        }
    }

    @Nullable
    static Skill parseSkill(String s) {
        if (s == null || s.isBlank()) return null;
        String t = s.trim().toUpperCase(Locale.ROOT);
        for (Skill k : Skill.ALL) if (t.equals(k.name()) || t.startsWith(k.name() + " ") || t.startsWith(k.name() + "(")) return k;
        String l = s.toLowerCase(Locale.ROOT);
        for (Skill k : Skill.ALL) if (l.contains(k.title.toLowerCase(Locale.ROOT))) return k;
        return null;
    }

    /** Bonus fuer die naechste Entscheidung (oder null, wenn es keinen frischen Vorschlag gibt). */
    @Nullable
    public float[] advice(boolean[] ok, long now) {
        if (suggestion == null || now > suggestionUntil || !ok[suggestion.ordinal()]) return null;
        float[] a = new float[Skill.COUNT];
        a[suggestion.ordinal()] = 0.6F * trust;
        return a;
    }

    /** Ergebnis, wenn er seiner eigenen Idee gefolgt ist: daraus lernt er, wie viel seine Ideen taugen. */
    public void adviceResult(boolean executed, float reward, float average) {
        followed++;
        if (reward > average) followedGood++;
        trust = Math.max(0.0F, Math.min(2.0F, trust + 0.12F * Math.max(-2.0F, Math.min(2.0F, reward - average)) + (executed ? 0.0F : -0.05F)));
        suggestion = null;
    }

    // ------------------------------------------------------------------ JSON

    @Nullable
    static JsonObject object(String res) {
        int a = res.indexOf('{'), b = res.lastIndexOf('}');
        if (a < 0 || b <= a) return null;
        try {
            JsonElement e = JsonParser.parseString(res.substring(a, b + 1));
            return e.isJsonObject() ? e.getAsJsonObject() : null;
        } catch (RuntimeException ex) {
            return null;
        }
    }

    static String str(JsonObject o, String key) {
        JsonElement e = o.get(key);
        if (e == null || e.isJsonNull()) return "";
        try {
            return e.isJsonPrimitive() ? e.getAsString().trim() : e.toString();
        } catch (RuntimeException ex) {
            return "";
        }
    }

    static List<String> jsonStrings(String res, String key) {
        List<String> out = new ArrayList<>();
        JsonObject o = object(res);
        if (o == null) return out;
        JsonElement e = o.get(key);
        if (e == null || !e.isJsonArray()) return out;
        JsonArray arr = e.getAsJsonArray();
        for (JsonElement x : arr) {
            try {
                out.add(x.isJsonPrimitive() ? x.getAsString() : x.toString());
            } catch (RuntimeException ex) {
                out.add("");
            }
        }
        return out;
    }
}
