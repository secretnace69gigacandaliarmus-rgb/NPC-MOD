package de.nacedev.npcmod.social;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.social.AllianceData.Alliance;
import de.nacedev.npcmod.util.Inv;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;

/**
 * Spieler reden im Chat mit NPCs im Spieler-Modus: Freundschaft, Buendnisse, Beleidigungen, Entschuldigungen,
 * Geruechte ueber andere, Bitten um Hilfe oder Sachen. Was der NPC daraus macht, haengt von ihm selbst ab.
 */
public final class SocialChat {
    private SocialChat() {}

    private static final String[] INSULTS = {"idiot", "dumm", "doof", "blöd", "bloed", "noob", "trottel", "versager", "loser", "hässlich",
            "haesslich", "halt die klappe", "nervst", "stinkst", "depp", "nichtsnutz", "feigling"};
    private static final String[] COMPLIMENTS = {"cool", "toll", "super", "klasse", "gut gemacht", "nett von dir", "bist nett", "mag dich",
            "bist der beste", "bist die beste", "genial", "respekt"};
    private static final String[] THREATS = {"ich töte dich", "ich toete dich", "bring dich um", "mach dich fertig", "du bist tot", "wirst sterben",
            "ich krieg dich"};
    private static final String[] APOLOGY = {"sorry", "tut mir leid", "entschuldig", "verzeih"};
    private static final String[] BAD = {"verräter", "verraeter", "dieb", "böse", "boese", "mörder", "moerder", "lügner", "luegner", "gefährlich",
            "gefaehrlich", "angegriffen", "bestohlen", "getötet", "getoetet", "trau ihm nicht", "trau ihr nicht", "fies", "gemein"};
    private static final String[] GOOD = {"nett", "freundlich", "vertrauenswürdig", "vertrauenswuerdig", "hilfsbereit", "ehrlich", "ist cool", "ist toll",
            "ist super", "ist gut", "guter kerl", "gute frau"};
    private static final String[] ATTACK = {"greif", "kämpf", "kaempf", "töte", "toete", "angreifen", "erledige", "mach ihn fertig", "mach sie fertig"};

    /** Alle NPCs in Hoerweite schnappen Geruechte auf (auch wenn sie nicht angesprochen sind). */
    public static void overhear(NpcEntity npc, ServerPlayer player, String message) {
        SocialMind m = SocialWorld.mind(npc);
        if (m == null || player.distanceToSqr(npc) > 32 * 32) return;
        String t = message.toLowerCase(Locale.ROOT);
        Relation about = mentioned(m, t, player);
        if (about == null) return;
        if (any(t, ATTACK)) return;
        if (any(t, BAD)) m.hearGossip(player, about.id, about.name, -60.0F);
        else if (any(t, GOOD)) m.hearGossip(player, about.id, about.name, 45.0F);
    }

    /**
     * Antwort eines angesprochenen NPCs. Gibt null zurueck, wenn nichts Soziales erkannt wurde
     * (dann antwortet der normale Chat).
     */
    @Nullable
    public static String answer(NpcEntity npc, ServerPlayer player, String message, boolean addressed) {
        SocialMind m = SocialWorld.mind(npc);
        if (m == null) return null;
        String t = message.toLowerCase(Locale.ROOT);
        String p = player.getGameProfile().getName();
        Relation r = m.relation(player);
        MinecraftServer server = npc.level().getServer();

        // Antwort auf eine offene Frage (z.B. Einladung ins Buendnis)
        Conversation.Topic q = m.pendingQuestionFor(player);
        if (q != null && (addressed || player.distanceToSqr(npc) < 16 * 16)) {
            if (yes(t)) {
                m.clearQuestion();
                m.allyWith(player);
                Alliance a = m.alliance();
                return "Super, " + p + "! Willkommen" + (a != null ? " im " + a.name : "") + "!";
            }
            if (no(t)) {
                m.clearQuestion();
                r.change(-2.0F, 0.0F);
                return "Schade. Vielleicht ein andermal.";
            }
        }
        if (!addressed) return null;

        // Buendnis verlassen
        if (any(t, "bündnis", "buendnis", "allianz", "clan", "team", "bund") && any(t, "verlass", "austreten", "raus", "auflösen", "aufloesen")) {
            Alliance a = m.alliance();
            if (a == null || !a.has(player.getUUID()) || server == null) return "Wir sind doch gar nicht im selben Bündnis.";
            boolean dissolved = AllianceData.get(server).remove(a, player.getUUID());
            SocialWorld.announceNear(npc, p + " verlässt den " + a.name + "." + (dissolved ? " Der " + a.name + " löst sich auf." : ""));
            r.change(-12.0F, -10.0F);
            m.remember(Memory.Kind.LEFT, player.getUUID(), p, a.id, a.name);
            return m.traits.kindness >= 0.5F ? "Schade, dass du gehst, " + p + "." : "Dann geh doch!";
        }
        // Buendnis vorschlagen
        if (any(t, "bündnis", "buendnis", "allianz", "verbünden", "verbuenden", "clan", "beitreten", "mitmachen", "zusammentun", "team")) {
            Alliance mine = m.alliance();
            Alliance theirs = server == null ? null : AllianceData.get(server).of(player.getUUID());
            if (mine != null && mine == theirs) return "Wir sind doch schon zusammen im " + mine.name + "!";
            if (r.affinity >= 30.0F && r.trust >= 10.0F && (theirs == null || mine == null || m.traits.loyalty < 0.5F && r.affinity >= 60.0F)) {
                m.allyWith(player);
                Alliance a = m.alliance();
                return "Abgemacht, " + p + "! " + (a != null ? "Willkommen im " + a.name + "." : "");
            }
            if (r.affinity < -10.0F) return "Mit dir? Niemals!";
            return Conversation.pick(npc.getRandom(), new String[]{"Ich kenne dich noch nicht gut genug, " + p + ".", "Hm, vielleicht später. Erst muss ich dir vertrauen können."});
        }
        // Freundschaft
        if (t.contains("freund") && any(t, "sein", "werden", "wir", "bist du", "willst", "sind wir")) {
            if (r.affinity >= 20.0F) {
                m.onWords(player, SocialMind.Words.FRIENDLY);
                return "Klar sind wir Freunde, " + p + "!";
            }
            if (r.affinity >= -10.0F) {
                m.onWords(player, SocialMind.Words.FRIENDLY);
                return "Mal sehen... lern mich erst mal kennen.";
            }
            return "Freunde? Mit dir? Vergiss es.";
        }
        // Ueber andere reden
        Relation about = mentioned(m, t, player);
        if (about != null) {
            if (any(t, ATTACK)) {
                if (m.isFriendOrAlly(player.getUUID()) && r.affinity >= 40.0F && m.traits.loyalty >= 0.4F && !m.isFriendOrAlly(about.id)) {
                    LivingEntity target = SocialWorld.find((net.minecraft.server.level.ServerLevel) npc.level(), about.id);
                    if (target != null) {
                        m.planAttack(target, 1200);
                        return "Ich kümmere mich um " + about.name + "!";
                    }
                    return about.name + " ist nicht hier.";
                }
                if (m.isFriendOrAlly(about.id)) return "Niemals! " + about.name + " ist mein Freund.";
                return "Warum sollte ich das für dich tun?";
            }
            if (any(t, BAD)) return about.friend() ? "Das glaube ich nicht. " + about.name + " ist mein Freund." : "Wirklich? Danke für die Warnung.";
            if (any(t, GOOD)) return "Gut zu wissen.";
            return opinionAbout(m, about);
        }
        if (any(t, "deine freunde", "wer sind deine freunde", "wen magst du")) {
            List<Relation> f = m.friends();
            if (f.isEmpty()) return "Ich habe noch keine richtigen Freunde.";
            return "Meine Freunde: " + names(f) + ".";
        }
        if (any(t, "deine feinde", "wer sind deine feinde", "wen hasst du", "wen magst du nicht")) {
            List<Relation> e = m.enemies();
            if (e.isEmpty()) return "Ich habe keine Feinde. Noch nicht.";
            return "Meine Feinde: " + names(e) + ".";
        }
        if (any(t, "dein bündnis", "dein buendnis", "deinem bündnis", "deinem buendnis", "dein clan", "deinem clan", "wer ist in")) {
            Alliance a = m.alliance();
            if (a == null) return "Ich bin in keinem Bündnis.";
            return "Ich bin im " + a.name + ". Anführer: " + a.leaderName() + ". Mitglieder: " + String.join(", ", a.members.values()) + ".";
        }
        if (any(t, "gestorben", "warum tot", "wie bist du gestorben", "woran")) {
            Experience xp = m.xp;
            if (xp.lastDeath == null) return "Ich bin noch nie gestorben!";
            List<String> ls = xp.lessons();
            return "Zuletzt: " + xp.lastDeath + ". Insgesamt " + xp.totalDeaths() + " Mal gestorben." + (ls.isEmpty() ? "" : " Gelernt habe ich: " + ls.get(ls.size() - 1));
        }
        if (any(t, "gelernt", "lektion", "erfahrung", "level", "stufe", "was weißt du", "was weisst du")) {
            Experience xp = m.xp;
            List<String> ls = xp.lessons();
            String learned = m.learnedSummary();
            return "Erfahrungsstufe " + xp.level() + ". " + (ls.isEmpty() ? "Noch keine schlimmen Fehler gemacht." : "Lektionen: " + String.join(" ", ls.subList(Math.max(0, ls.size() - 3), ls.size())))
                    + (learned.isEmpty() ? "" : " " + learned + ".");
        }
        // Ziel, Gehirn, Haus, Familie, Geld
        if (any(t, "dein ziel", "was ist dein ziel", "was hast du vor", "drache", "ender")) {
            if (npc.npcBrain().job() instanceof de.nacedev.npcmod.entity.job.player.PlayerJob pj) {
                return "Unser großes Ziel: den Ender-Drachen als Team besiegen und eine Stadt aufbauen. Stand: " + pj.dragonStageText() + ".";
            }
        }
        if (any(t, "was ist los", "steckst du fest", "hängst du fest", "haengst du fest", "warum stehst du", "kommst du nicht weiter", "problem")) {
            if (npc.npcBrain().job() instanceof de.nacedev.npcmod.entity.job.player.PlayerJob pj) return pj.thinkingText();
        }
        if (any(t, "gehirn", "wie lernst du", "wie denkst du", "warum machst du", "lohnt sich")) {
            de.nacedev.npcmod.ai.Brain b = npc.aiBrain();
            String best = npc.npcBrain().job() instanceof de.nacedev.npcmod.entity.job.player.PlayerJob pj ? pj.skillRanking(true) : "";
            return "Ich habe schon " + b.decisions + " Entscheidungen getroffen und daraus gelernt (" + b.learnedPercent() + "% eigene Erfahrung, der Rest Instinkt)."
                    + (best.isEmpty() ? "" : " Am meisten lohnt sich bisher: " + best + ".");
        }
        if (any(t, "dein haus", "deinem haus", "haus schön", "haus schoen")) {
            if (npc.npcBrain().job() instanceof de.nacedev.npcmod.entity.job.player.PlayerJob pj) {
                if (pj.beauty() < 0) return pj.isHouseBuilt() ? "Mein Haus? Hab's mir noch gar nicht richtig angeschaut." : "Ich habe noch kein Haus.";
                return "Ich gebe meinem Haus " + pj.beauty() + " von 100 Punkten." + (pj.beautyFlaws().isBlank() || pj.beautyFlaws().equals("schön") ? " Ich bin zufrieden!" : " Was noch stört: " + pj.beautyFlaws() + ".");
            }
        }
        if (any(t, "partner", "verliebt", "freundin", "freund hast", "kinder", "familie")) {
            Family f = m.family;
            if (f.partner == null && f.children.isEmpty()) return "Ich bin noch Single.";
            return (f.partner != null ? "Ich bin mit " + f.partnerName + " zusammen." : "")
                    + (f.children.isEmpty() ? "" : " Unsere Kinder: " + String.join(", ", f.children) + ".");
        }
        if (any(t, "taler", "geld", "wie reich")) {
            return "Ich habe " + m.taler + " Taler.";
        }
        if (any(t, "wer bist du", "wie bist du", "erzähl von dir", "erzaehl von dir", "charakter")) {
            return "Ich bin " + m.traits.describe() + ". Man sagt, ich sei " + m.alignment() + ".";
        }
        // Bitte um Sachen
        if (any(t, "gib mir", "kannst du mir", "hast du was", "schenk mir", "brauche essen", "hab hunger")) {
            boolean generous = m.traits.kindness - m.traits.greed * 0.6F >= 0.1F;
            if (r.affinity >= 35.0F && generous) {
                ItemStack gift = giveSomething(npc, t);
                if (!gift.isEmpty()) {
                    ItemEntity item = new ItemEntity(npc.level(), player.getX(), player.getY() + 0.3D, player.getZ(), gift);
                    item.setPickUpDelay(5);
                    npc.level().addFreshEntity(item);
                    m.goodDeeds++;
                    return "Hier, nimm " + gift.getCount() + "x " + gift.getHoverName().getString() + ".";
                }
                return "Tut mir leid, ich habe gerade nichts übrig.";
            }
            if (m.traits.greed >= 0.7F) return "Gib du mir lieber was!";
            return "Nein, das brauche ich selbst.";
        }
        // Gefuehle
        if (any(t, THREATS)) {
            m.onWords(player, SocialMind.Words.THREAT);
            return m.traits.courage >= 0.6F ? "Versuch's doch, " + p + "!" : "Bitte tu mir nichts!";
        }
        if (any(t, INSULTS)) {
            m.onWords(player, SocialMind.Words.INSULT);
            if (m.traits.aggression >= 0.6F) return "Pass auf, was du sagst, " + p + "!";
            if (m.traits.kindness >= 0.6F) return "Das ist nicht nett, " + p + ".";
            return "Selber!";
        }
        if (any(t, APOLOGY)) {
            boolean wasAngry = r.affinity < 0.0F;
            m.onWords(player, SocialMind.Words.APOLOGY);
            if (!wasAngry) return "Wofür denn? Alles gut.";
            return m.traits.kindness > 0.35F ? "Schon gut, " + p + ". Vergeben." : "Hmpf. Das muss ich mir noch überlegen.";
        }
        if (any(t, COMPLIMENTS)) {
            m.onWords(player, SocialMind.Words.COMPLIMENT);
            return Conversation.pick(npc.getRandom(), new String[]{"Danke, " + p + "!", "Oh, das freut mich!", "Du bist auch nicht schlecht!"});
        }
        // Was haeltst du von mir?
        if (any(t, "magst du mich", "was hältst du von mir", "was haeltst du von mir", "was denkst du über mich", "was denkst du ueber mich")) {
            return opinionAbout(m, r);
        }
        return null;
    }

    private static String opinionAbout(SocialMind m, Relation r) {
        Memory mem = m.strongestMemoryAbout(r.id);
        String why = mem != null ? " " + mem.thought() : "";
        return switch (r.label()) {
            case "bester Freund" -> r.name + "? Mein bester Freund!" + why;
            case "Freund" -> r.name + " ist ein Freund von mir." + why;
            case "Erzfeind" -> r.name + "?! Mein Erzfeind!" + why;
            case "Feind" -> "Ich kann " + r.name + " nicht ausstehen." + why;
            case "mag ich" -> r.name + " ist ganz okay." + why;
            case "mag ich nicht" -> "Ich mag " + r.name + " nicht besonders." + why;
            default -> "Ich kenne " + r.name + " kaum." + why;
        };
    }

    /** Wird jemand Bekanntes im Text erwaehnt (ausser mir und dem Sprecher)? */
    @Nullable
    private static Relation mentioned(SocialMind m, String text, ServerPlayer speaker) {
        Relation best = null;
        for (Relation r : m.relations.values()) {
            if (r.id.equals(speaker.getUUID()) || r.name.length() < 2) continue;
            if (containsWord(text, r.name.toLowerCase(Locale.ROOT)) && (best == null || r.name.length() > best.name.length())) best = r;
        }
        return best;
    }

    private static ItemStack giveSomething(NpcEntity npc, String text) {
        var inv = npc.getInventory();
        java.util.function.Predicate<ItemStack> want;
        if (any(text, "eisen")) want = s -> s.is(net.minecraftforge.common.Tags.Items.INGOTS_IRON);
        else if (any(text, "diamant")) want = s -> s.is(net.minecraftforge.common.Tags.Items.GEMS_DIAMOND);
        else if (any(text, "holz")) want = s -> s.is(net.minecraft.tags.ItemTags.LOGS) || s.is(net.minecraft.tags.ItemTags.PLANKS);
        else if (any(text, "stein")) want = s -> s.is(net.minecraft.tags.ItemTags.STONE_CRAFTING_MATERIALS);
        else want = s -> s.getItem().isEdible();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty() && want.test(s) && !s.isDamageableItem()) {
                int total = Inv.count(inv, x -> x.is(s.getItem()));
                int give = Math.max(1, Math.min(total / 2, 8));
                if (total < 2 && s.is(net.minecraftforge.common.Tags.Items.GEMS_DIAMOND)) return ItemStack.EMPTY;
                return inv.removeItem(i, give);
            }
        }
        return ItemStack.EMPTY;
    }

    private static String names(List<Relation> l) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < Math.min(5, l.size()); i++) {
            if (i > 0) b.append(", ");
            b.append(l.get(i).name);
        }
        return b.toString();
    }

    static boolean yes(String t) {
        String s = t.trim();
        return s.equals("ja") || s.startsWith("ja ") || s.startsWith("ja,") || s.startsWith("ja!") || any(s, "klar", "okay", "gerne", "einverstanden", "bin dabei", "na klar")
                || s.equals("ok") || s.startsWith("ok ") || s.equals("jo") || s.equals("jap") || s.equals("yes");
    }

    static boolean no(String t) {
        String s = t.trim();
        return s.equals("nein") || s.startsWith("nein") || s.equals("nö") || s.equals("noe") || s.equals("ne") || any(s, "lieber nicht", "kein interesse");
    }

    static boolean any(String t, String... words) {
        for (String w : words) if (t.contains(w)) return true;
        return false;
    }

    static boolean containsWord(String text, String word) {
        int i = text.indexOf(word);
        while (i >= 0) {
            boolean startOk = i == 0 || !Character.isLetterOrDigit(text.charAt(i - 1));
            int end = i + word.length();
            boolean endOk = end >= text.length() || !Character.isLetterOrDigit(text.charAt(end));
            if (startOk && endOk) return true;
            i = text.indexOf(word, i + 1);
        }
        return false;
    }
}
