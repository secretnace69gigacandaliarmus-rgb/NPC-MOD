package de.nacedev.npcmod.ai;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.RandomSource;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Das lernende Gehirn eines NPCs - Reinforcement Learning wie bei echten KIs (Deep Q-Learning):
 * <ul>
 *   <li>Ein neuronales Netz schaetzt fuer jede Faehigkeit, wie viel Belohnung sie in der aktuellen Lage bringt.</li>
 *   <li>Nach jeder Aufgabe gibt es Belohnung oder Strafe (Fortschritt, Ausruestung, Haus, Freunde, Drache ...
 *       oder Tod, Schaden, Feststecken, verschwendete Zeit).</li>
 *   <li>Alle Erlebnisse landen in einem Erinnerungsspeicher (Replay) und werden immer wieder durchtrainiert.</li>
 *   <li>Am Anfang hilft ein angeborener Instinkt. Je mehr Erfahrung, desto mehr entscheidet das Gelernte.</li>
 *   <li>Manchmal probiert der NPC bewusst etwas anderes aus (Neugier), um Neues zu entdecken.</li>
 * </ul>
 */
public final class Brain {
    /** 80 Sinne -> 144 -> 128 Neuronen -> eine Bewertung pro Faehigkeit (gut 33.000 lernbare Werte). */
    public static final int INPUTS = 96;
    public static final int[] LAYERS = {INPUTS, 144, 128, Skill.COUNT};
    private static final int REPLAY = 2000;
    private static final float GAMMA = 0.9F;
    private static final float LR = 0.003F;

    /** Woher Belohnungen kommen (fuer die Anzeige). */
    public enum Kind {
        PROGRESS("Fortschritt"), WEALTH("Reichtum"), SOCIAL("Freunde & Familie"), TEAM("Team"), CURIOSITY("Neugier"),
        THINKING("Nachdenken"), SAFETY("Gefahr & Schaden"), FAILURE("Fehlschläge"), NEEDS("Bedürfnisse"), FIGHT("Kämpfen"),
        EFFICIENCY("Effizienz");

        public final String title;

        Kind(String title) {
            this.title = title;
        }
    }

    public final float[] byKind = new float[Kind.values().length];

    /** Gelernte Loesungen fuer Probleme: Wert jeder Loesung je Art von Problem. */
    public final float[][] fixValue = new float[ProblemSolver.Diagnosis.values().length][ProblemSolver.Fix.values().length];
    public final int[][] fixTries = new int[ProblemSolver.Diagnosis.values().length][ProblemSolver.Fix.values().length];

    private static final class Exp {
        final float[] s;
        final int a;
        final float r;
        final float[] s2;
        final boolean[] ok2;
        final boolean end;
        /** Wie lehrreich (ueberraschend) das Erlebnis war - solche werden oefter wiederholt. */
        float prio = 2.0F;

        Exp(float[] s, int a, float r, float[] s2, boolean[] ok2, boolean end) {
            this.s = s;
            this.a = a;
            this.r = r;
            this.s2 = s2;
            this.ok2 = ok2;
            this.end = end;
        }
    }

    public NeuralNet net;
    private final NeuralNet target;
    private final ArrayDeque<Exp> replay = new ArrayDeque<>();

    private int action = -1;
    private float[] state;
    private float pending;
    private long started;

    public long decisions;
    public long updates;
    public long explored;
    public float lifetimeReward;
    /** Lernkurve: Summe der Belohnungen pro Minecraft-Tag (die letzten 10 Tage). */
    private final float[] days = new float[10];
    private int dayCount;
    private long currentDay = -1L;
    private float today;
    private final ArrayDeque<String> recent = new ArrayDeque<>();
    public final int[] skillUse = new int[Skill.COUNT];
    public final float[] skillValue = new float[Skill.COUNT];
    public float[] lastQ = new float[Skill.COUNT];
    public float[] lastOwnQ = new float[Skill.COUNT];
    /** Q-Werte des Grosshirns fuer diese Entscheidung (oder null). */
    @javax.annotation.Nullable
    public float[] external;
    public float externalWeight;
    /** Vorschlag aus dem eigenen Nachdenken (Sprachmodell), als Bonus je Taetigkeit (oder null). */
    @javax.annotation.Nullable
    public float[] advice;
    public boolean followedAdvice;
    public String lastWhy = "";
    public float lastError;

    public Brain(RandomSource rnd) {
        net = new NeuralNet(rnd, LAYERS);
        target = net.copy();
    }

    /** Wie stark der angeborene Instinkt noch mitredet (sinkt mit der Erfahrung). */
    public float instinctWeight() {
        return 0.5F + 2.5F * (float) Math.exp(-decisions / 400.0D);
    }

    /** Neugier: wie oft absichtlich etwas Neues ausprobiert wird. */
    public float curiosity() {
        return noCuriosity ? 0.0F : 0.04F + 0.12F * (float) Math.exp(-decisions / 300.0D);
    }

    /** Nur fuer Tests: nichts zufaellig ausprobieren (damit Tests vorhersagbar sind). */
    public boolean noCuriosity;

    /** Anteil der Entscheidung, der aus eigener Erfahrung kommt (fuer die Anzeige). */
    public int learnedPercent() {
        return Math.round(100.0F * (1.0F - instinctWeight() / 3.0F));
    }

    public boolean busy() {
        return action >= 0;
    }

    public int currentAction() {
        return action;
    }

    /**
     * Waehlt eine Faehigkeit. ok = was gerade ueberhaupt moeglich ist, instinct = angeborene Vorliebe (0..1).
     * Gibt -1 zurueck, wenn nichts moeglich ist.
     */
    public int choose(float[] s, boolean[] ok, float[] instinct, RandomSource rnd) {
        float[] own = net.forward(s);
        lastOwnQ = own;
        float[] q = own.clone();
        // Grosshirn (gemeinsame Erfahrung aller NPCs) redet mit - umso mehr, je mehr es schon gelernt hat
        float[] ext = external;
        float ew = ext != null && ext.length == q.length ? externalWeight : 0.0F;
        if (ew > 0.0F) for (int i = 0; i < q.length; i++) q[i] = (1.0F - ew) * own[i] + ew * ext[i];
        lastQ = q;
        float w = instinctWeight();
        int best = -1, bestQ = -1, bestNoAdvice = -1;
        float bestV = -Float.MAX_VALUE, bestQv = -Float.MAX_VALUE, bestNa = -Float.MAX_VALUE;
        int n = 0;
        for (int i = 0; i < ok.length; i++) {
            if (!ok[i]) continue;
            n++;
            float base = q[i] + w * instinct[i];
            float v = base + (advice != null && i < advice.length ? advice[i] : 0.0F);
            if (v > bestV) {
                bestV = v;
                best = i;
            }
            if (base > bestNa) {
                bestNa = base;
                bestNoAdvice = i;
            }
            if (q[i] > bestQv) {
                bestQv = q[i];
                bestQ = i;
            }
        }
        if (best < 0) return -1;
        followedAdvice = best != bestNoAdvice;
        if (n > 1 && curiosity() > 0.0F && rnd.nextFloat() < curiosity()) {
            int k = rnd.nextInt(n);
            for (int i = 0; i < ok.length; i++) {
                if (ok[i] && k-- == 0) {
                    explored++;
                    lastWhy = "Neugier";
                    return i;
                }
            }
        }
        lastWhy = followedAdvice ? "eigener Gedanke" : best == bestQ ? (ew > 0.2F ? "Erfahrung + Großhirn" : "Erfahrung") : "Instinkt";
        return best;
    }

    public void begin(int a, float[] s, long now) {
        action = a;
        state = s;
        pending = 0.0F;
        started = now;
        decisions++;
        if (a >= 0 && a < Skill.COUNT) skillUse[a]++;
    }

    /** Belohnung (positiv) oder Strafe (negativ) fuer das, was gerade passiert. */
    public void reward(float r, String why) {
        if (r == 0.0F || !Float.isFinite(r)) return;
        byKind[kindOf(r, why).ordinal()] += r;
        pending += r;
        lifetimeReward += r;
        today += r;
        if (Math.abs(r) >= 0.5F && why != null && !why.isEmpty()) {
            if (recent.size() >= 8) recent.pollFirst();
            recent.addLast(why + " " + (r > 0 ? "+" : "") + String.format(java.util.Locale.ROOT, "%.1f", r));
        }
    }

    static Kind kindOf(float r, String why) {
        String w = why == null ? "" : why.toLowerCase(java.util.Locale.ROOT);
        if (w.startsWith("team")) return Kind.TEAM;
        if (w.contains("kampf")) return Kind.FIGHT;
        if (w.contains("effizient")) return Kind.EFFICIENCY;
        if (w.contains("gestillt") || w.contains("bedürfnis")) return Kind.NEEDS;
        if (w.contains("nachgedacht") || w.contains("problem") || w.contains("befreit")) return Kind.THINKING;
        if (w.contains("gestorben") || w.contains("verletzt") || w.contains("lava") || w.contains("festgesteckt") || w.contains("unerreichbar")
                || w.contains("kam nicht weiter") || w.contains("stillstand")) return Kind.SAFETY;
        if (w.contains("freund") || w.contains("partner") || w.contains("verliebt") || w.contains("kind") || w.contains("geschenk")
                || w.contains("bündnis") || w.contains("gespräch") || w.contains("erwachsen")) return Kind.SOCIAL;
        if (w.contains("reich") || w.contains("taler") || w.contains("markt") || w.contains("verloren")) return Kind.WEALTH;
        if (w.contains("neu") || w.contains("entdeckt") || w.contains("orte") || w.contains("erkundet")) return Kind.CURIOSITY;
        return r >= 0.0F ? Kind.PROGRESS : Kind.FAILURE;
    }

    public int parameters() {
        return net.parameters();
    }

    /** Aufgabe zu Ende: Erlebnis speichern und daraus lernen. Gibt die Belohnung dieser Entscheidung zurueck. */
    public float finish(float[] s2, boolean[] ok2, boolean end, long now, RandomSource rnd) {
        if (action < 0 || state == null) return 0.0F;
        float minutes = Math.max(0.0F, (now - started) / 1200.0F);
        pending -= 0.05F * Math.min(minutes, 6.0F);
        float r = Math.max(-15.0F, Math.min(15.0F, pending));
        push(new Exp(state, action, r, s2, ok2, end));
        skillValue[action] = skillValue[action] * 0.85F + r * 0.15F;
        action = -1;
        state = null;
        pending = 0.0F;
        learn(rnd, 16);
        avgReward = avgReward * 0.95F + r * 0.05F;
        return r;
    }

    /** Durchschnittliche Belohnung pro Entscheidung (gleitend). */
    public float avgReward;

    /** Laufende Aufgabe abbrechen (z.B. nach dem Tod): zaehlt als beendet. */
    public float cancel(float[] s2, boolean[] ok2, long now, RandomSource rnd) {
        return finish(s2, ok2, true, now, rnd);
    }

    private void push(Exp e) {
        if (replay.size() >= REPLAY) replay.pollFirst();
        replay.addLast(e);
    }

    private void learn(RandomSource rnd, int n) {
        if (replay.size() < 6) return;
        Exp[] all = replay.toArray(new Exp[0]);
        float errSum = 0.0F;
        for (int k = 0; k < n; k++) {
            Exp e;
            if (k == 0) {
                e = all[all.length - 1];
            } else {
                // Priorisiert: von drei zufaelligen Erlebnissen das lehrreichste (jedes vierte Mal ganz zufaellig)
                e = all[rnd.nextInt(all.length)];
                if (rnd.nextInt(4) != 0) {
                    for (int c = 0; c < 2; c++) {
                        Exp o = all[rnd.nextInt(all.length)];
                        if (o.prio > e.prio) e = o;
                    }
                }
            }
            float t = e.r;
            if (!e.end && e.s2 != null) {
                // Double-DQN: das eigene Netz waehlt, das Zielnetz bewertet (verhindert Ueberschaetzung)
                float[] qn = net.forward(e.s2);
                int bestA = -1;
                for (int i = 0; i < qn.length; i++) if ((e.ok2 == null || e.ok2[i]) && (bestA < 0 || qn[i] > qn[bestA])) bestA = i;
                if (bestA >= 0) t += GAMMA * target.forward(e.s2)[bestA];
            }
            t = Math.max(-40.0F, Math.min(40.0F, t));
            float d = Math.abs(net.train(e.s, e.a, t, LR));
            e.prio = d + 0.05F;
            errSum += d;
            if (++updates % 300 == 0) target.copyFrom(net);
        }
        lastError = lastError * 0.9F + errSum / n * 0.1F;
    }

    /** Neuer Minecraft-Tag: Lernkurve fortschreiben. */
    public void tickDay(long day) {
        if (currentDay < 0L) {
            currentDay = day;
            return;
        }
        if (day == currentDay) return;
        System.arraycopy(days, 1, days, 0, days.length - 1);
        days[days.length - 1] = today;
        dayCount++;
        today = 0.0F;
        currentDay = day;
    }

    public float[] learningCurve() {
        int n = Math.min(dayCount, days.length);
        float[] r = new float[n];
        System.arraycopy(days, days.length - n, r, 0, n);
        return r;
    }

    public float today() {
        return today;
    }

    public List<String> recentRewards() {
        return new ArrayList<>(recent);
    }

    // ------------------------------------------------------------------ Weitergeben

    /** Erfahrungen an jemand anderen weitergeben (beim Reden, an Kinder). Gibt die Anzahl zurueck. */
    public int teach(Brain student, int n, RandomSource rnd) {
        if (replay.isEmpty() || student == this) return 0;
        Exp[] all = replay.toArray(new Exp[0]);
        int given = 0;
        for (int k = 0; k < n; k++) {
            // wichtige Erlebnisse (grosse Belohnung oder Strafe) werden lieber erzaehlt
            Exp a = all[rnd.nextInt(all.length)], b = all[rnd.nextInt(all.length)];
            student.push(Math.abs(a.r) >= Math.abs(b.r) ? a : b);
            given++;
        }
        student.learn(rnd, Math.min(24, given * 2));
        // Auch erzaehlen, welche Loesungen bei Problemen geholfen haben
        for (int d = 0; d < fixValue.length; d++) {
            for (int f = 0; f < fixValue[d].length; f++) {
                if (fixTries[d][f] > student.fixTries[d][f]) student.fixValue[d][f] += (fixValue[d][f] - student.fixValue[d][f]) * 0.3F;
            }
        }
        return given;
    }

    /** Kind: Gehirn aus beiden Eltern (Mittelwert + Mutation) und ein Teil ihrer Erinnerungen. */
    public void inherit(Brain a, Brain b, RandomSource rnd) {
        net = NeuralNet.child(a.net, b.net, 0.02F, rnd);
        target.copyFrom(net);
        decisions = (a.decisions + b.decisions) / 4;
        a.teach(this, 40, rnd);
        b.teach(this, 40, rnd);
        for (int d = 0; d < fixValue.length; d++) {
            for (int f = 0; f < fixValue[d].length; f++) {
                fixValue[d][f] = (a.fixValue[d][f] + b.fixValue[d][f]) * 0.5F;
                fixTries[d][f] = (a.fixTries[d][f] + b.fixTries[d][f]) / 2;
            }
        }
    }

    /** Startwissen aus dem Weltwissen der Zivilisation. */
    public void adopt(NeuralNet culture, long cultureDecisions) {
        if (!net.sameShape(culture)) return;
        net.copyFrom(culture);
        target.copyFrom(net);
        decisions = Math.max(decisions, cultureDecisions / 8);
    }

    // ------------------------------------------------------------------ Speichern

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.put("Net", net.save());
        t.putLong("Decisions", decisions);
        t.putLong("Updates", updates);
        t.putLong("Explored", explored);
        t.putFloat("Lifetime", lifetimeReward);
        t.putLong("Day", currentDay);
        t.putFloat("Today", today);
        t.putInt("DayCount", dayCount);
        int[] d = new int[days.length];
        for (int i = 0; i < d.length; i++) d[i] = Float.floatToIntBits(days[i]);
        t.putIntArray("Days", d);
        t.putIntArray("Use", skillUse);
        int[] v = new int[skillValue.length];
        for (int i = 0; i < v.length; i++) v[i] = Float.floatToIntBits(skillValue[i]);
        t.putIntArray("Value", v);
        ListTag l = new ListTag();
        for (String s : recent) l.add(StringTag.valueOf(s));
        t.put("Recent", l);
        int[] k = new int[byKind.length];
        for (int i = 0; i < k.length; i++) k[i] = Float.floatToIntBits(byKind[i]);
        t.putIntArray("Kinds", k);
        int nd = fixValue.length, nf = fixValue[0].length;
        int[] fv = new int[nd * nf], ft = new int[nd * nf];
        for (int di = 0; di < nd; di++) {
            for (int f = 0; f < nf; f++) {
                fv[di * nf + f] = Float.floatToIntBits(fixValue[di][f]);
                ft[di * nf + f] = fixTries[di][f];
            }
        }
        t.putIntArray("FixValue", fv);
        t.putIntArray("FixTries", ft);
        return t;
    }

    public void load(CompoundTag t) {
        if (t.contains("Net", Tag.TAG_COMPOUND) && net.load(t.getCompound("Net"))) {
            target.copyFrom(net);
            decisions = t.getLong("Decisions");
            updates = t.getLong("Updates");
            explored = t.getLong("Explored");
            int[] u = t.getIntArray("Use");
            System.arraycopy(u, 0, skillUse, 0, Math.min(u.length, skillUse.length));
            int[] v = t.getIntArray("Value");
            for (int i = 0; i < Math.min(v.length, skillValue.length); i++) skillValue[i] = Float.intBitsToFloat(v[i]);
        }
        lifetimeReward = t.getFloat("Lifetime");
        currentDay = t.contains("Day") ? t.getLong("Day") : -1L;
        today = t.getFloat("Today");
        dayCount = t.getInt("DayCount");
        int[] d = t.getIntArray("Days");
        if (d.length == days.length) for (int i = 0; i < d.length; i++) days[i] = Float.intBitsToFloat(d[i]);
        recent.clear();
        for (Tag x : t.getList("Recent", Tag.TAG_STRING)) recent.addLast(x.getAsString());
        int[] k = t.getIntArray("Kinds");
        for (int i = 0; i < Math.min(k.length, byKind.length); i++) byKind[i] = Float.intBitsToFloat(k[i]);
        int nd = fixValue.length, nf = fixValue[0].length;
        int[] fv = t.getIntArray("FixValue"), ft = t.getIntArray("FixTries");
        if (fv.length == nd * nf && ft.length == nd * nf) {
            for (int di = 0; di < nd; di++) {
                for (int f = 0; f < nf; f++) {
                    fixValue[di][f] = Float.intBitsToFloat(fv[di * nf + f]);
                    fixTries[di][f] = ft[di * nf + f];
                }
            }
        }
    }
}
