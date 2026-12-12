package de.nacedev.npcmod.util;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.entity.NpcJob;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;

import java.util.Locale;

/**
 * Einfache Unterhaltung im Chat: NPCs antworten, wenn man sie mit Namen anspricht.
 */
public final class NpcChat {
    private NpcChat() {}

    private static final String[] HELLO = {"Hallo {player}!", "Hi {player}!", "Na, {player}?", "Hey {player}, schön dich zu sehen!", "Servus {player}!"};
    private static final String[] UNKNOWN = {"Hm? Was meinst du, {player}?", "Das verstehe ich nicht ganz.", "Wie bitte?", "Äh... okay?"};
    private static final String[] BYE = {"Tschüss {player}!", "Bis später!", "Mach's gut, {player}!"};
    private static final String[] THANKS = {"Gern geschehen!", "Kein Problem!", "Immer doch."};

    static String pick(RandomSource r, String[] arr) {
        return arr[r.nextInt(arr.length)];
    }

    /** Rechtsklick ohne Dialog: kurz gruessen. */
    public static void greet(NpcEntity npc, ServerPlayer player) {
        String line = pick(npc.getRandom(), HELLO);
        String status = npc.getStatus();
        if (!status.isBlank() && npc.getRandom().nextBoolean()) line = line + " Ich bin gerade beschäftigt: " + status + ".";
        line = npc.fill(line, player);
        npc.say(line);
        if (npc.settings.chat) player.sendSystemMessage(npc.chatLine(line));
    }

    /** Wird der NPC im Chat angesprochen? (Name im Text, oder ein Gruss in der Naehe) */
    public static boolean addressed(NpcEntity npc, ServerPlayer player, String message) {
        String m = message.toLowerCase(Locale.ROOT);
        String name = npc.settings.name.toLowerCase(Locale.ROOT);
        if (name.length() >= 2 && containsWord(m, name)) return true;
        return player.distanceToSqr(npc) < 36.0D && (m.startsWith("hallo") || m.startsWith("hi ") || m.equals("hi") || m.startsWith("hey"));
    }

    private static boolean containsWord(String text, String word) {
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

    /** Antwort auf eine Chat-Nachricht (nur wenn angesprochen). */
    public static void reply(NpcEntity npc, ServerPlayer player, String message) {
        boolean isAddressed = addressed(npc, player, message);
        if (npc.settings.job == NpcJob.PLAYER) {
            String social = de.nacedev.npcmod.social.SocialChat.answer(npc, player, message, isAddressed);
            if (social != null) {
                npc.getLookControl().setLookAt(player, 30.0F, 30.0F);
                String fallback = npc.fill(social, player);
                // Entschieden hat sein Kopf (social), die Worte findet er selbst - falls ein Sprachmodell da ist
                if (de.nacedev.npcmod.ai.llm.Voice.canSpeak(npc)) de.nacedev.npcmod.ai.llm.Voice.reply(npc, player, message, fallback, fallback);
                else npc.chatTo(player, fallback);
                return;
            }
            if (isAddressed) npc.mind().noteChat(player);
        }
        if (!isAddressed) return;
        String m = message.toLowerCase(Locale.ROOT);
        RandomSource r = npc.getRandom();
        boolean boss = npc.canEdit(player);
        String answer;
        if (m.contains("folg") && boss) {
            npc.setOwnerId(player.getUUID());
            npc.settings.job = NpcJob.FOLLOW;
            npc.applySettings(false);
            answer = "Okay {player}, ich folge dir!";
        } else if ((m.contains("bleib") || m.contains("warte") || m.contains("stopp") || m.contains("stop")) && boss) {
            npc.setHome(npc.blockPosition(), npc.getYRot());
            if (npc.settings.job == NpcJob.FOLLOW) {
                npc.settings.job = NpcJob.STAND;
                npc.applySettings(false);
            }
            answer = "Alles klar, ich warte hier.";
        } else if (m.contains("komm") && boss) {
            npc.getNavigation().moveTo(player, Mover.WALK);
            answer = "Ich komme!";
        } else if (m.contains("wie geht")) {
            answer = npc.getHealth() < npc.getMaxHealth() / 2 ? "Nicht so gut... ich bin verletzt." : "Mir geht's gut, danke!";
            String status = npc.getStatus();
            if (!status.isBlank()) answer += " Gerade: " + status + ".";
        } else if (m.contains("was machst") || m.contains("was tust") || m.contains("status") || m.contains("was geht")) {
            String status = npc.getStatus();
            String info = npc.npcBrain().describe();
            answer = status.isBlank() ? "Nichts Besonderes." : "Ich: " + status + ".";
            if (!info.isBlank()) answer += " (" + info + ")";
        } else if (m.contains("danke")) {
            answer = pick(r, THANKS);
        } else if (m.contains("tschüss") || m.contains("tschuess") || m.contains("bye") || m.contains("ciao")) {
            answer = pick(r, BYE);
        } else if (m.contains("hallo") || m.contains("hi") || m.contains("hey") || m.contains("servus") || m.contains("moin")) {
            answer = pick(r, HELLO);
        } else if (m.contains("hilfe") || m.contains("help")) {
            answer = "Sag \"" + npc.settings.name + " folge mir\", \"" + npc.settings.name + " warte\" oder frag mich, was ich mache.";
        } else {
            answer = pick(r, UNKNOWN);
            if (npc.settings.job == NpcJob.PLAYER && de.nacedev.npcmod.ai.llm.Voice.canSpeak(npc)) {
                // Kein Befehl: frei antworten, mit eigenen Gedanken
                de.nacedev.npcmod.ai.llm.Voice.reply(npc, player, message, null, npc.fill(answer, player));
                return;
            }
        }
        if (npc.settings.job == NpcJob.PLAYER && de.nacedev.npcmod.ai.llm.Voice.canSpeak(npc)) {
            de.nacedev.npcmod.ai.llm.Voice.reply(npc, player, message, npc.fill(answer, player), npc.fill(answer, player));
            return;
        }
        npc.chatTo(player, npc.fill(answer, player));
    }
}
