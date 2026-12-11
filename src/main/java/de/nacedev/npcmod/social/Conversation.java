package de.nacedev.npcmod.social;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.social.AllianceData.Alliance;
import de.nacedev.npcmod.util.Inv;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.Tags;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Ein Gespraech zwischen einem NPC und einem anderen NPC (oder Spieler). Worueber geredet wird und wie der andere
 * antwortet, ergibt sich aus Charakter, Beziehung, Buendnissen und Erinnerungen beider Seiten.
 */
public final class Conversation {
    private Conversation() {}

    public enum Topic { SMALLTALK, GOSSIP, INVITE, FOUND, ASK_JOIN, ASK_FOOD, INSULT, THREAT, APOLOGY, COLD }

    /** Eine Zeile: wer spricht, was, und was es bewirkt. */
    public record Line(NpcEntity speaker, String text, @Nullable Runnable effect) {
        public void say() {
            speaker.chatNear(text, 48.0D);
            if (effect != null) effect.run();
        }
    }

    public static String pick(RandomSource r, String[] arr) {
        return arr[r.nextInt(arr.length)];
    }

    /** Plant das ganze Gespraech; der Gespraechs-Schritt spricht die Zeilen dann nacheinander. */
    public static List<Line> plan(SocialMind a, LivingEntity b) {
        List<Line> out = new ArrayList<>();
        NpcEntity an = a.npc;
        RandomSource rnd = an.getRandom();
        SocialMind bm = SocialWorld.mind(b);
        String bn = SocialWorld.nameOf(b);
        String me = a.name();
        Relation ab = a.relation(b);
        boolean firstTime = ab.talks == 0;

        // Begruessung
        out.add(new Line(an, greet(rnd, ab, bn, me, firstTime), null));
        if (bm != null) {
            Relation ba = bm.relation(an);
            String reply = firstTime && ba.talks == 0 ? pick(rnd, new String[]{"Ich bin " + bm.name() + ". Freut mich!", "Hallo, ich heiße " + bm.name() + "."})
                    : greet(rnd, ba, me, bm.name(), false);
            out.add(new Line(bm.npc, reply, null));
        }

        Topic topic = chooseTopic(a, b, bm, ab);
        a.did(Experience.Action.TALK);
        if (topic == Topic.INSULT || topic == Topic.THREAT) {
            a.did(Experience.Action.INSULT);
            a.lastInsulted = b.getUUID();
        }
        if (topic == Topic.INVITE || topic == Topic.FOUND || topic == Topic.ASK_JOIN) a.did(Experience.Action.ALLIANCE);
        boolean friendly = true;
        switch (topic) {
            case APOLOGY -> {
                out.add(new Line(an, pick(rnd, new String[]{bn + ", das vorhin tut mir leid.", "Entschuldige wegen vorhin, " + bn + "."}), null));
                if (bm != null) {
                    boolean forgive = bm.traits.kindness > 0.35F && bm.relation(an).affinity > -60.0F;
                    out.add(new Line(bm.npc, forgive ? pick(rnd, new String[]{"Schon gut, vergeben.", "Okay. Vergessen wir das."})
                            : pick(rnd, new String[]{"Das sagst du jetzt...", "Das reicht mir nicht."}),
                            () -> bm.onWords(an, SocialMind.Words.APOLOGY)));
                    friendly = forgive;
                }
            }
            case THREAT -> {
                friendly = false;
                Alliance theirs = allianceOf(a, b.getUUID());
                out.add(new Line(an, pick(rnd, new String[]{bn + ", verschwinde aus unserem Gebiet!",
                        theirs != null ? "Der " + theirs.name + " wird untergehen, " + bn + "!" : bn + ", du hast hier nichts verloren!"}), null));
                if (bm != null) {
                    boolean brave = bm.traits.courage >= 0.5F;
                    out.add(new Line(bm.npc, brave ? pick(rnd, new String[]{"Wir haben keine Angst vor euch!", "Komm doch, wenn du dich traust!"})
                            : pick(rnd, new String[]{"Schon gut, ich gehe ja...", "Lass mich in Ruhe!"}),
                            () -> bm.onWords(an, SocialMind.Words.THREAT)));
                }
            }
            case INSULT -> {
                friendly = false;
                String ins = pick(rnd, new String[]{"Trottel", "Versager", "Feigling", "Hohlkopf", "Nichtsnutz", "Angeber"});
                out.add(new Line(an, pick(rnd, new String[]{bn + ", du bist ein " + ins + "!", "Geh mir aus dem Weg, du " + ins + "."}), null));
                if (bm != null) {
                    String reply;
                    if (bm.traits.aggression >= 0.6F) reply = pick(rnd, new String[]{"Sag das nochmal und du bereust es!", "Pass auf, was du sagst, " + me + "!"});
                    else if (bm.traits.courage < 0.35F) reply = pick(rnd, new String[]{"Das war gemein...", "Lass mich doch in Ruhe!"});
                    else reply = pick(rnd, new String[]{"Selber " + ins + "!", "Pff. Red du nur."});
                    out.add(new Line(bm.npc, reply, () -> bm.onWords(an, SocialMind.Words.INSULT)));
                }
            }
            case COLD -> {
                friendly = false;
                out.add(new Line(an, pick(rnd, new String[]{"Was willst du hier?", "Hm."}), null));
                if (bm != null) out.add(new Line(bm.npc, pick(rnd, new String[]{"Nichts.", "Geht dich nichts an."}), null));
            }
            case ASK_FOOD -> {
                out.add(new Line(an, pick(rnd, new String[]{"Hast du was zu essen übrig? Ich habe Hunger.", bn + ", hast du etwas Essen für mich?"}), null));
                if (bm != null) {
                    boolean give = (bm.traits.kindness >= 0.5F || bm.relation(an).friend()) && bm.traits.greed < 0.75F
                            && Inv.count(bm.npc.getInventory(), s -> s.getItem().isEdible()) >= 3;
                    if (give) {
                        out.add(new Line(bm.npc, pick(rnd, new String[]{"Klar, hier hast du was.", "Nimm, ich habe genug."}), () -> {
                            ItemStack food = takeFood(bm.npc, 2);
                            if (!food.isEmpty()) {
                                ItemStack rest = Inv.give(an, food);
                                if (!rest.isEmpty()) an.spawnAtLocation(rest);
                                a.onGift(bm.npc, SocialWorld.value(food));
                                bm.goodDeeds++;
                                for (SocialMind w : SocialWorld.witnesses(bm.npc, an, 16.0D)) w.witnessGift(bm.npc, an);
                            }
                        }));
                    } else {
                        friendly = false;
                        out.add(new Line(bm.npc, pick(rnd, new String[]{"Sorry, ich brauche es selbst.", "Nein, besorg dir selbst was."}),
                                () -> a.relation(bm.npc).change(-3.0F, -1.0F)));
                    }
                }
            }
            case INVITE, FOUND -> {
                Alliance mine = a.alliance();
                String q = topic == Topic.INVITE && mine != null
                        ? bn + ", willst du dem " + mine.name + " beitreten? Zusammen sind wir stärker."
                        : bn + ", lass uns zusammentun und ein Bündnis gründen!";
                if (b instanceof Player p) {
                    out.add(new Line(an, q + " (Schreib \"ja\" oder \"nein\")", () -> a.ask(p, topic)));
                } else if (bm != null) {
                    out.add(new Line(an, q, null));
                    Alliance theirs = bm.alliance();
                    boolean accept = acceptsAlliance(bm, an, theirs);
                    String reply = accept ? pick(rnd, new String[]{"Ja, ich bin dabei!", "Gerne, auf gute Zusammenarbeit!", "Abgemacht!"})
                            : theirs != null && theirs != mine ? "Danke, aber ich bin schon im " + theirs.name + "."
                            : pick(rnd, new String[]{"Hm, ich kenne dich noch nicht gut genug.", "Nein danke, ich bleibe lieber für mich."});
                    out.add(new Line(bm.npc, reply, accept ? () -> a.allyWith(bm.npc) : () -> a.relation(bm.npc).change(-2.0F, 0.0F)));
                }
            }
            case ASK_JOIN -> {
                Alliance theirs = allianceOf(a, b.getUUID());
                String aname = theirs != null ? theirs.name : "Bündnis";
                out.add(new Line(an, "Kann ich bei eurem " + aname + " mitmachen, " + bn + "?", null));
                if (bm != null) {
                    Relation r = bm.relation(an);
                    boolean accept = r.affinity >= 30.0F && r.trust >= 5.0F;
                    out.add(new Line(bm.npc, accept ? pick(rnd, new String[]{"Klar, willkommen!", "Gern, du bist dabei."})
                            : r.affinity < 0.0F ? "Nein, dich wollen wir nicht." : "Lieber nicht, tut mir leid.",
                            accept ? () -> bm.allyWith(an) : null));
                }
            }
            case GOSSIP -> {
                Relation subject = gossipSubject(a, b.getUUID());
                if (subject == null) {
                    smallTalk(a, b, bm, out, rnd);
                    break;
                }
                float op = subject.opinion();
                out.add(new Line(an, gossipLine(a, subject, rnd), null));
                if (bm != null) {
                    UUID sid = subject.id;
                    String sname = subject.name;
                    Relation before = bm.get(sid);
                    boolean knew = before != null;
                    float old = knew ? before.opinion() : 0.0F;
                    String reply;
                    if (!knew) reply = pick(rnd, new String[]{"Kenne ich nicht, aber gut zu wissen.", "Danke, ich merke es mir."});
                    else if (Math.signum(old) == Math.signum(op) && Math.abs(old) >= 15.0F) reply = op < 0 ? "Finde ich auch." : "Stimmt, " + sname + " ist echt nett.";
                    else reply = op < 0 ? "Echt? Ich mag " + sname + " eigentlich." : "Hm, ich sehe das anders.";
                    out.add(new Line(bm.npc, reply, () -> bm.hearGossip(an, sid, sname, op)));
                } else if (b instanceof Player) {
                    // Spieler bekommen nur die Info
                }
            }
            default -> smallTalk(a, b, bm, out, rnd);
        }

        if (friendly) {
            out.add(new Line(an, pick(rnd, new String[]{"Bis dann, " + bn + "!", "Mach's gut!", "Wir sehen uns!"}), () -> {
                a.talkEffect(b);
                a.reward(0.02F + 0.1F * a.traits.sociability, Experience.Action.TALK);
                if (bm != null) bm.talkEffect(an);
            }));
            if (bm != null) out.add(new Line(bm.npc, pick(rnd, new String[]{"Tschüss!", "Bis bald, " + me + "!", "Ciao!"}), null));
        } else {
            // Unfreundliche Gespraeche zaehlen trotzdem als Begegnung
            Runnable chill = () -> {
                Relation r = a.relation(b);
                r.talks++;
                r.lastTalk = a.now();
            };
            out.add(new Line(an, pick(rnd, new String[]{"...", "Hmpf."}), chill));
        }
        return out;
    }

    static Topic chooseTopic(SocialMind a, LivingEntity b, @Nullable SocialMind bm, Relation ab) {
        RandomSource rnd = a.npc.getRandom();
        Alliance aa = a.alliance();
        Alliance ba = allianceOf(a, b.getUUID());
        boolean war = aa != null && ba != null && aa != ba && aa.atWar(ba.id);
        if (a.attackedByMe.containsKey(b.getUUID()) && ab.affinity >= -10.0F && a.traits.kindness >= 0.45F && !war) return Topic.APOLOGY;
        if (war) return a.traits.aggression >= 0.4F ? Topic.THREAT : Topic.COLD;
        if (ab.affinity <= Relation.ENEMY) return a.traits.aggression >= 0.5F - 0.15F * a.xp.value(Experience.Action.INSULT) ? Topic.INSULT : Topic.COLD;
        if (bm != null && ab.affinity >= 10.0F && Inv.count(a.npc.getInventory(), s -> s.getItem().isEdible()) == 0
                && a.npc.getHealth() < a.npc.getMaxHealth()) return Topic.ASK_FOOD;
        float learned = 8.0F * a.xp.value(Experience.Action.ALLIANCE);
        if (aa != null && ba != aa && ab.affinity >= 35.0F - learned && ab.trust >= 15.0F && aa.members.size() < 12) return Topic.INVITE;
        if (aa == null && ba == null && ab.affinity >= 40.0F - learned && ab.trust >= 15.0F && a.traits.sociability + a.traits.loyalty >= 0.8F) return Topic.FOUND;
        if (aa == null && ba != null && ab.affinity >= 35.0F && ab.trust >= 10.0F && a.traits.sociability >= 0.4F) return Topic.ASK_JOIN;
        if (gossipSubject(a, b.getUUID()) != null && rnd.nextFloat() < 0.6F) return Topic.GOSSIP;
        if (ab.affinity <= -15.0F && a.traits.aggression >= 0.65F - 0.15F * a.xp.value(Experience.Action.INSULT) && rnd.nextBoolean()) return Topic.INSULT;
        return Topic.SMALLTALK;
    }

    /** Ob ein NPC einem Buendnis-Angebot zustimmt. */
    static boolean acceptsAlliance(SocialMind bm, NpcEntity asker, @Nullable Alliance own) {
        Relation r = bm.relation(asker);
        if ((bm.traits.sociability + bm.traits.loyalty) / 2.0F < 0.3F) return false;
        if (r.affinity < 30.0F || r.trust < 5.0F) return false;
        if (own == null) return true;
        // Schon in einem Buendnis: nur wer wenig treu ist und den anderen sehr mag, wechselt
        Relation leader = own.leader != null ? bm.get(own.leader) : null;
        float leaderOpinion = leader != null ? leader.opinion() : 0.0F;
        return bm.traits.loyalty < 0.5F && r.affinity >= 60.0F && r.opinion() > leaderOpinion + 20.0F;
    }

    @Nullable
    static Alliance allianceOf(SocialMind m, UUID who) {
        MinecraftServer s = m.server();
        return s == null ? null : AllianceData.get(s).of(who);
    }

    /** Ueber wen ich eine starke Meinung habe (nicht ueber den Zuhoerer selbst). */
    @Nullable
    static Relation gossipSubject(SocialMind a, UUID listener) {
        Relation best = null;
        for (Relation r : a.relations.values()) {
            if (r.id.equals(listener) || Math.abs(r.opinion()) < 30.0F) continue;
            if (best == null || Math.abs(r.opinion()) > Math.abs(best.opinion())) best = r;
        }
        return best;
    }

    static String gossipLine(SocialMind a, Relation x, RandomSource rnd) {
        Memory m = a.strongestMemoryAbout(x.id);
        String n = x.name;
        if (x.opinion() < 0) {
            if (m != null) {
                switch (m.kind) {
                    case KILLED_ME: return n + " hat mich umgebracht! Pass bloß auf.";
                    case BETRAYED_ME: return n + " ist ein Verräter. Trau ihm nicht!";
                    case STOLE_FROM_ME: return n + " hat mich bestohlen!";
                    case HURT_ME: return n + " hat mich angegriffen, einfach so!";
                    case SAW_KILL: return "Ich habe gesehen, wie " + n + " " + m.otherName + " getötet hat.";
                    case SAW_THEFT: return n + " klaut. Ich habe es selbst gesehen.";
                    case INSULTED_ME: return n + " hat mich beleidigt.";
                    default: break;
                }
            }
            return pick(rnd, new String[]{"Ich kann " + n + " nicht leiden.", "Halt dich von " + n + " fern.", "Mit " + n + " stimmt was nicht."});
        }
        if (m != null) {
            switch (m.kind) {
                case HELPED_ME: return n + " hat mir im Kampf geholfen. Guter Kerl!";
                case GIFT_TO_ME: return n + " hat mir was geschenkt. Echt nett.";
                default: break;
            }
        }
        return pick(rnd, new String[]{n + " ist echt in Ordnung.", "Auf " + n + " ist Verlass.", "Ich mag " + n + "."});
    }

    static String greet(RandomSource rnd, Relation r, String other, String me, boolean firstTime) {
        if (firstTime && Math.abs(r.affinity) < 20.0F) {
            return pick(rnd, new String[]{"Hallo! Ich bin " + me + ". Und du?", "Hi, ich bin " + me + ". Wir kennen uns noch nicht, oder?"});
        }
        if (r.affinity >= Relation.FRIEND) return pick(rnd, new String[]{"Hey " + other + ", schön dich zu sehen!", other + "! Mein Freund!", "Na " + other + ", alles gut bei dir?"});
        if (r.affinity >= -15.0F) return pick(rnd, new String[]{"Hallo " + other + ".", "Hi " + other + "!", "Na, " + other + "?", "Moin " + other + "."});
        return pick(rnd, new String[]{"Was willst du, " + other + "?", "Ach, du schon wieder.", other + "... was gibt's?"});
    }

    private static void smallTalk(SocialMind a, LivingEntity b, @Nullable SocialMind bm, List<Line> out, RandomSource rnd) {
        NpcEntity an = a.npc;
        String status = an.getStatus();
        int k = rnd.nextInt(5);
        switch (k) {
            case 0 -> {
                out.add(new Line(an, status.isBlank() ? "Was machst du so?" : "Ich bin gerade dabei: " + status + ". Und du?", null));
                if (bm != null) {
                    String s2 = bm.npc.getStatus();
                    out.add(new Line(bm.npc, s2.isBlank() ? "Nichts Besonderes." : "Ich: " + s2 + ".", null));
                }
            }
            case 1 -> {
                out.add(new Line(an, "Hast du in letzter Zeit Diamanten gefunden?", null));
                if (bm != null) {
                    int d = Inv.count(bm.npc.getInventory(), s -> s.is(Tags.Items.GEMS_DIAMOND));
                    out.add(new Line(bm.npc, d > 0 ? (bm.traits.honesty >= 0.4F ? "Ja, " + d + " Stück!" : "Nein, leider nicht.") : "Leider noch nicht.", null));
                }
            }
            case 2 -> {
                out.add(new Line(an, "Die Nächte werden immer gefährlicher.", null));
                if (bm != null) out.add(new Line(bm.npc, bm.traits.courage >= 0.5F ? "Ach, ich habe keine Angst vor Zombies." : "Ja, ich bleibe nachts lieber drinnen.", null));
            }
            case 3 -> {
                out.add(new Line(an, "Weißt du, wo es hier Eisen gibt?", null));
                if (bm != null) out.add(new Line(bm.npc, bm.traits.kindness >= 0.4F ? "Tief unten in den Höhlen, so bei Y 16." : "Keine Ahnung.", null));
            }
            default -> {
                out.add(new Line(an, "Wie läuft's bei dir?", null));
                if (bm != null) out.add(new Line(bm.npc, bm.npc.getHealth() < bm.npc.getMaxHealth() * 0.5F ? "Geht so, ich bin etwas verletzt." : "Super, danke!", null));
            }
        }
    }

    private static ItemStack takeFood(NpcEntity npc, int n) {
        for (int i = 0; i < npc.getInventory().getContainerSize(); i++) {
            ItemStack s = npc.getInventory().getItem(i);
            if (!s.isEmpty() && s.getItem().isEdible()) return npc.getInventory().removeItem(i, Math.min(n, s.getCount()));
        }
        return ItemStack.EMPTY;
    }
}
