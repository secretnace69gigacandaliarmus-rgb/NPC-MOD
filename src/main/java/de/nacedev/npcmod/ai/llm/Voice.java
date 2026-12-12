package de.nacedev.npcmod.ai.llm;

import de.nacedev.npcmod.ai.Economy;
import de.nacedev.npcmod.ai.Needs;
import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.entity.job.player.PlayerJob;
import de.nacedev.npcmod.social.AllianceData;
import de.nacedev.npcmod.social.Conversation;
import de.nacedev.npcmod.social.Memory;
import de.nacedev.npcmod.social.Personality;
import de.nacedev.npcmod.social.Relation;
import de.nacedev.npcmod.social.SocialMind;
import de.nacedev.npcmod.social.SocialWorld;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Die eigene Stimme eines NPCs: Aus Charakter, Lage, Erinnerungen und Beziehungen wird beschrieben, wer er ist - das
 * Sprachmodell formuliert daraus, was er sagt. Die Entscheidungen (zustimmen, ablehnen, angreifen ...) trifft weiter
 * sein Kopf (Gehirne + Charakter); das Sprachmodell gibt ihm nur eigene Worte statt fester Saetze.
 */
public final class Voice {
    private Voice() {}

    /** Gespraechsverlauf je NPC und Spieler (fuer Antworten, die zum vorher Gesagten passen). */
    private static final Map<NpcEntity, Map<UUID, ArrayDeque<String>>> HISTORY = new WeakHashMap<>();
    private static final Map<NpcEntity, Long> LAST_REWORD = new WeakHashMap<>();

    public static boolean canSpeak(NpcEntity npc) {
        return npc.isPlayerMode() && Llm.usableFor(npc);
    }

    // ------------------------------------------------------------------ Wer bin ich?

    static String traitsWords(Personality t) {
        List<String> w = new ArrayList<>();
        w.add(t.kindness > 0.65F ? "freundlich" : t.kindness < 0.35F ? "eher unfreundlich" : "mal so, mal so gelaunt");
        if (t.honesty > 0.7F) w.add("ehrlich");
        else if (t.honesty < 0.3F) w.add("nicht immer ehrlich");
        if (t.loyalty > 0.7F) w.add("treu");
        if (t.greed > 0.65F) w.add("gierig");
        else if (t.greed < 0.3F) w.add("großzügig");
        if (t.aggression > 0.65F) w.add("hitzköpfig");
        else if (t.aggression < 0.3F) w.add("friedlich");
        w.add(t.sociability > 0.6F ? "gesellig" : t.sociability < 0.35F ? "eher Einzelgänger" : "normal gesellig");
        w.add(t.courage > 0.65F ? "mutig" : t.courage < 0.35F ? "vorsichtig" : "mittelmutig");
        return String.join(", ", w);
    }

    /** Beschreibung der eigenen Lage fuer das Sprachmodell. */
    public static String situation(NpcEntity npc) {
        StringBuilder b = new StringBuilder();
        SocialMind m = npc.mind();
        b.append("Gerade: ").append(npc.getStatus().isBlank() ? "nichts Besonderes" : npc.getStatus()).append(". ");
        Level level = npc.level();
        String dim = level.dimension() == Level.NETHER ? "im Nether" : level.dimension() == Level.END ? "im End" : "in der Oberwelt";
        b.append("Ort: ").append(dim).append(", ").append(level.isNight() ? "Nacht" : "Tag").append(". ");
        b.append("Leben ").append(Math.round(npc.getHealth())).append("/").append(Math.round(npc.getMaxHealth()))
                .append(", Hunger ").append(npc.hunger.food).append("/20. ");
        String needs = npc.needs.describe();
        if (!needs.equals("zufrieden")) b.append("Gefühle: ").append(needs).append(". ");
        b.append("Besitz: ").append(inventory(npc)).append(", ").append(Math.round(Economy.wealth(npc))).append(" Taler wert. ");
        AllianceData.Alliance a = m.alliance();
        if (a != null) b.append("Bündnis: ").append(a.name).append(" (").append(a.members.size()).append(" Mitglieder). ");
        if (m.family.partner != null && !m.family.partnerName.isEmpty()) b.append("Partner: ").append(m.family.partnerName).append(". ");
        List<String> friends = new ArrayList<>(), enemies = new ArrayList<>();
        for (Relation r : m.friends()) if (friends.size() < 4) friends.add(r.name);
        for (Relation r : m.enemies()) if (enemies.size() < 4) enemies.add(r.name);
        if (!friends.isEmpty()) b.append("Freunde: ").append(String.join(", ", friends)).append(". ");
        if (!enemies.isEmpty()) b.append("Feinde: ").append(String.join(", ", enemies)).append(". ");
        if (level.getServer() != null) {
            boolean dragon = de.nacedev.npcmod.ai.WorldMind.get(level.getServer()).dragonDefeated;
            b.append(dragon ? "Der Enderdrache ist besiegt - jetzt geht es um eine eigene Zivilisation. "
                    : "Großes Ziel aller Spieler: zusammen den Enderdrachen besiegen und danach eine Zivilisation gründen. ");
        }
        if (m.xp.totalDeaths() > 0) b.append("Schon ").append(m.xp.totalDeaths()).append(" Mal gestorben, zuletzt: ").append(m.xp.lastDeath).append(". ");
        List<Memory> mem = m.memories();
        int n = 0;
        StringBuilder mb = new StringBuilder();
        for (int i = mem.size() - 1; i >= 0 && n < 3; i--, n++) mb.append(mem.get(i).thought()).append(" ");
        if (mb.length() > 0) b.append("Erinnerungen: ").append(mb.toString().trim()).append(" ");
        if (npc.npcBrain().job() instanceof PlayerJob pj) {
            String recent = pj.recentEvents();
            if (!recent.isEmpty()) b.append("Zuletzt passiert: ").append(recent).append(". ");
        }
        return b.toString().trim();
    }

    static String inventory(NpcEntity npc) {
        List<String> parts = new ArrayList<>();
        ItemStack hand = npc.getMainHandItem();
        if (!hand.isEmpty()) parts.add("in der Hand " + hand.getHoverName().getString());
        int armor = npc.getArmorValue();
        if (armor > 0) parts.add("Rüstung " + armor + "/20");
        int food = 0;
        for (int i = 0; i < npc.getInventory().getContainerSize(); i++) {
            ItemStack s = npc.getInventory().getItem(i);
            if (s.getFoodProperties(npc) != null) food += s.getCount();
        }
        parts.add(food == 0 ? "kein Essen" : food + " Essen");
        return String.join(", ", parts);
    }

    static String persona(NpcEntity npc, String extraKnowledgeQuery) {
        StringBuilder b = new StringBuilder();
        String name = npc.settings.name;
        b.append("Du bist ").append(name).append(", ein Mensch, der Minecraft spielt (Survival, Version 1.20). ")
                .append("Du bist kein Bot und kein Assistent; sag nie, dass du eine KI oder ein Programm bist. ");
        b.append("Dein Charakter: ").append(traitsWords(npc.mind().traits)).append(". ");
        b.append("Du redest locker wie im Minecraft-Chat, auf Deutsch, kurz (1 bis 2 Sätze), ohne Emojis, ohne Anführungszeichen, ")
                .append("ohne Sternchen-Aktionen und ohne deinen Namen voranzustellen. Du sagst ehrlich, was du denkst und fühlst.\n");
        b.append("Deine Lage: ").append(situation(npc)).append("\n");
        List<String> facts = Knowledge.about(extraKnowledgeQuery + " " + npc.getStatus() + " " + npc.needs.describe(), 3);
        if (!facts.isEmpty()) b.append("Was du über Minecraft weißt: ").append(String.join(" ", facts)).append("\n");
        return b.toString();
    }

    // ------------------------------------------------------------------ Antworten

    /**
     * Antwort an einen Spieler, der etwas geschrieben hat. intent = was der Kopf des NPCs entschieden hat (oder null);
     * fallback = was er ohne Sprachmodell gesagt haette. Kommt immer NACH der Nachricht des Spielers an.
     */
    public static void reply(NpcEntity npc, ServerPlayer player, String message, @Nullable String intent, @Nullable String fallback) {
        String pname = player.getGameProfile().getName();
        Relation rel = npc.mind().relation(player);
        StringBuilder u = new StringBuilder();
        ArrayDeque<String> hist = history(npc, player.getUUID());
        if (!hist.isEmpty()) u.append("Bisheriges Gespräch:\n").append(String.join("\n", hist)).append("\n");
        u.append(pname).append(" schreibt im Chat: ").append(message).append("\n");
        u.append("Was du von ").append(pname).append(" hältst: ").append(opinion(rel)).append(".\n");
        if (intent != null && !intent.isBlank()) {
            u.append("Deine Entscheidung dazu (sag das sinngemäß, aber mit deinen eigenen Worten): ").append(intent).append("\n");
        }
        u.append("Antworte jetzt als ").append(npc.settings.name).append(" direkt an ").append(pname).append(".");
        List<Llm.Msg> msgs = List.of(Llm.Msg.system(persona(npc, message)), Llm.Msg.user(u.toString()));
        AtomicBoolean done = new AtomicBoolean();
        Consumer<String> deliver = text -> {
            if (!done.compareAndSet(false, true)) return;
            if (!npc.isAlive() || npc.isRemoved() || text == null || text.isBlank()) return;
            npc.getLookControl().setLookAt(player, 30.0F, 30.0F);
            npc.chatTo(player, text);
            remember(npc, player.getUUID(), pname + ": " + message, "Du: " + text);
        };
        CompletableFuture<String> f = Llm.chat(msgs, 90, 0.85F, false);
        f.orTimeout(25, TimeUnit.SECONDS).whenComplete((res, err) -> Llm.onServer(() -> {
            if (err == null && res != null) {
                String clean = clean(res, npc.settings.name);
                deliver.accept(clean.isEmpty() ? fallback : clean);
            } else {
                deliver.accept(fallback);
            }
        }));
    }

    static String opinion(Relation r) {
        String a = r.affinity >= Relation.BEST_FRIEND ? "bester Freund" : r.affinity >= Relation.FRIEND ? "Freund"
                : r.affinity <= Relation.ARCH_ENEMY ? "Erzfeind" : r.affinity <= Relation.ENEMY ? "Feind" : r.talks == 0 ? "kennst du noch nicht" : "neutral";
        return a + " (Sympathie " + Math.round(r.affinity) + ", Vertrauen " + Math.round(r.trust) + ")";
    }

    private static ArrayDeque<String> history(NpcEntity npc, UUID who) {
        synchronized (HISTORY) {
            return new ArrayDeque<>(HISTORY.computeIfAbsent(npc, k -> new java.util.HashMap<>()).computeIfAbsent(who, k -> new ArrayDeque<>()));
        }
    }

    private static void remember(NpcEntity npc, UUID who, String a, String b) {
        synchronized (HISTORY) {
            ArrayDeque<String> h = HISTORY.computeIfAbsent(npc, k -> new java.util.HashMap<>()).computeIfAbsent(who, k -> new ArrayDeque<>());
            h.addLast(a);
            h.addLast(b);
            while (h.size() > 8) h.pollFirst();
        }
    }

    /**
     * Ein Satz, den der NPC von sich aus sagen will: das Sprachmodell sagt es in seinen eigenen Worten (oder laesst es,
     * wenn es nicht passt). Hoechstens alle 20 Sekunden je NPC; sonst der Originalsatz.
     */
    public static boolean reword(NpcEntity npc, String text, Consumer<String> out) {
        if (!canSpeak(npc) || Llm.busy()) return false;
        long now = npc.level().getGameTime();
        Long last = LAST_REWORD.get(npc);
        if (last != null && now - last < 400L) return false;
        LAST_REWORD.put(npc, now);
        String u = "Dir ist gerade danach, ungefähr das zu sagen: " + text + "\nSag es mit deinen eigenen Worten, passend zu deiner Lage und deinem Charakter.";
        Llm.chat(List.of(Llm.Msg.system(persona(npc, text)), Llm.Msg.user(u)), 70, 0.9F, false).orTimeout(20, TimeUnit.SECONDS)
                .whenComplete((res, err) -> Llm.onServer(() -> {
                    if (!npc.isAlive() || npc.isRemoved()) return;
                    String c = err == null && res != null ? clean(res, npc.settings.name) : "";
                    out.accept(c.isEmpty() ? text : c);
                }));
        return true;
    }

    /**
     * Ein geplantes Gespraech zwischen zwei NPCs in eigenen Worten neu schreiben (gleicher Ablauf, gleiche Bedeutung,
     * damit Freundschaft/Streit/Buendnis zum Gesagten passen). Ersetzt die Zeilen, sobald die Antwort da ist.
     */
    @Nullable
    public static CompletableFuture<Void> rewrite(NpcEntity a, LivingEntity b, List<Conversation.Line> lines) {
        if (!canSpeak(a) || Llm.busy() || lines.isEmpty()) return null;
        boolean anyone = false;
        for (Player p : a.level().players()) {
            if (p.distanceToSqr(a) <= 32.0D * 32.0D) {
                anyone = true;
                break;
            }
        }
        if (!anyone) return null;
        String bn = SocialWorld.nameOf(b);
        StringBuilder sys = new StringBuilder();
        sys.append("Du schreibst ein kurzes Gespräch zwischen zwei Minecraft-Spielern im Chat, auf Deutsch, locker und natürlich, ohne Emojis.\n");
        sys.append(a.settings.name).append(": ").append(traitsWords(a.mind().traits)).append(". Lage: ").append(situation(a)).append("\n");
        SocialMind bm = SocialWorld.mind(b);
        if (bm != null) sys.append(bn).append(": ").append(traitsWords(bm.traits)).append(". Lage: ").append(situation(bm.npc())).append("\n");
        StringBuilder u = new StringBuilder("Der Ablauf steht fest (wer spricht und was er sinngemäß sagt):\n");
        for (int i = 0; i < lines.size(); i++) {
            Conversation.Line l = lines.get(i);
            u.append(i + 1).append(". ").append(l.speaker().settings.name).append(": ").append(l.text()).append("\n");
        }
        u.append("Schreibe jede Zeile in eigenen Worten neu, gleiche Bedeutung, gleiche Reihenfolge, gleicher Ausgang. ")
                .append("Antworte NUR als JSON: {\"zeilen\": [\"...\", \"...\"]} mit genau ").append(lines.size()).append(" Zeilen, ohne Namen davor.");
        CompletableFuture<Void> done = new CompletableFuture<>();
        Llm.chat(List.of(Llm.Msg.system(sys.toString()), Llm.Msg.user(u.toString())), 60 + 40 * lines.size(), 0.9F, true)
                .orTimeout(15, TimeUnit.SECONDS)
                .whenComplete((res, err) -> Llm.onServer(() -> {
                    try {
                        if (err != null || res == null) return;
                        List<String> out = Thoughts.jsonStrings(res, "zeilen");
                        if (out.size() != lines.size()) return;
                        for (int i = 0; i < lines.size(); i++) {
                            Conversation.Line l = lines.get(i);
                            String c = clean(out.get(i), l.speaker().settings.name);
                            if (!c.isEmpty()) lines.set(i, new Conversation.Line(l.speaker(), c, l.effect()));
                        }
                    } finally {
                        done.complete(null);
                    }
                }));
        return done;
    }

    /** Antwort aufraeumen: Namen davor, Anfuehrungszeichen, Sternchen, zu lang. */
    public static String clean(String raw, String name) {
        String s = raw.replace('\n', ' ').replace('\r', ' ').trim();
        s = s.replaceAll("(?s)<think>.*?</think>", "").trim();
        s = s.replaceAll("\\*[^*]{1,60}\\*", " ").replaceAll("\\s+", " ").trim();
        String n = name.toLowerCase(Locale.ROOT);
        String[] prefixes = {n + ":", "<" + n + ">", n + " sagt:", "du:", "antwort:", "ich:"};
        String before;
        do {
            before = s;
            // Anfuehrungszeichen aussen herum
            if (s.length() >= 2) {
                char f = s.charAt(0), l = s.charAt(s.length() - 1);
                if ((f == '"' || f == '\u201E' || f == '\u201C' || f == '\'' || f == '\u00AB') && (l == '"' || l == '\u201C' || l == '\u201D' || l == '\'' || l == '\u00BB')) {
                    s = s.substring(1, s.length() - 1).trim();
                }
            }
            // Name davor ("Max: ...")
            String lower = s.toLowerCase(Locale.ROOT);
            for (String prefix : prefixes) {
                if (lower.startsWith(prefix)) {
                    s = s.substring(prefix.length()).trim();
                    break;
                }
            }
        } while (!s.equals(before) && !s.isEmpty());
        if (s.length() > 220) {
            int cut = Math.max(s.lastIndexOf(". ", 220), Math.max(s.lastIndexOf("! ", 220), s.lastIndexOf("? ", 220)));
            s = cut > 40 ? s.substring(0, cut + 1) : s.substring(0, 217) + "...";
        }
        return s;
    }

    /** Wird die Unterhaltung mit diesem NPC gerade vom Sprachmodell gefuehrt? (fuer die Anzeige) */
    public static String needsLine(NpcEntity npc) {
        Needs.Need n = npc.needs.strongest();
        return n.title + " " + Math.round(npc.needs.get(n) * 100) + "%";
    }
}
