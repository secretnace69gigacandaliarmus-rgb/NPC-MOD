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
    public static final int INPUTS = 40;
    public static final int HIDDEN = 48;
    private static final int REPLAY = 800;
    private static final float GAMMA = 0.9F;
    private static final float LR = 0.008F;

    private record Exp(float[] s, int a, float r, float[] s2, boolean[] ok2, boolean end) {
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
    public String lastWhy = "";
    public float lastError;

    public Brain(RandomSource rnd) {
        net = new NeuralNet(INPUTS, HIDDEN, Skill.COUNT, rnd);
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
        float[] q = net.forward(s);
        lastQ = q;
        float w = instinctWeight();
        int best = -1, bestQ = -1;
        float bestV = -Float.MAX_VALUE, bestQv = -Float.MAX_VALUE;
        int n = 0;
        for (int i = 0; i < ok.length; i++) {
            if (!ok[i]) continue;
            n++;
            float v = q[i] + w * instinct[i];
            if (v > bestV) {
                bestV = v;
                best = i;
            }
            if (q[i] > bestQv) {
                bestQv = q[i];
                bestQ = i;
            }
        }
        if (best < 0) return -1;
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
        lastWhy = best == bestQ ? "Erfahrung" : "Instinkt";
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
        pending += r;
        lifetimeReward += r;
        today += r;
        if (Math.abs(r) >= 0.5F && why != null && !why.isEmpty()) {
            if (recent.size() >= 8) recent.pollFirst();
            recent.addLast(why + " " + (r > 0 ? "+" : "") + String.format(java.util.Locale.ROOT, "%.1f", r));
        }
    }

    /** Aufgabe zu Ende: Erlebnis speichern und daraus lernen. */
    public void finish(float[] s2, boolean[] ok2, boolean end, long now, RandomSource rnd) {
        if (action < 0 || state == null) return;
        float minutes = Math.max(0.0F, (now - started) / 1200.0F);
        pending -= 0.05F * Math.min(minutes, 6.0F);
        float r = Math.max(-15.0F, Math.min(15.0F, pending));
        push(new Exp(state, action, r, s2, ok2, end));
        skillValue[action] = skillValue[action] * 0.85F + r * 0.15F;
        action = -1;
        state = null;
        pending = 0.0F;
        learn(rnd, 12);
    }

    /** Laufende Aufgabe abbrechen (z.B. nach dem Tod): zaehlt als beendet. */
    public void cancel(float[] s2, boolean[] ok2, long now, RandomSource rnd) {
        finish(s2, ok2, true, now, rnd);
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
            Exp e = k == 0 ? all[all.length - 1] : all[rnd.nextInt(all.length)];
            float t = e.r;
            if (!e.end) {
                float[] q2 = target.forward(e.s2);
                float m = -Float.MAX_VALUE;
                for (int i = 0; i < q2.length; i++) if (e.ok2 == null || e.ok2[i]) m = Math.max(m, q2[i]);
                if (m > -Float.MAX_VALUE) t += GAMMA * m;
            }
            t = Math.max(-40.0F, Math.min(40.0F, t));
            errSum += Math.abs(net.train(e.s, e.a, t, LR));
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
        return given;
    }

    /** Kind: Gehirn aus beiden Eltern (Mittelwert + Mutation) und ein Teil ihrer Erinnerungen. */
    public void inherit(Brain a, Brain b, RandomSource rnd) {
        net = NeuralNet.child(a.net, b.net, 0.02F, rnd);
        target.copyFrom(net);
        decisions = (a.decisions + b.decisions) / 4;
        a.teach(this, 40, rnd);
        b.teach(this, 40, rnd);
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
        return t;
    }

    public void load(CompoundTag t) {
        if (t.contains("Net", Tag.TAG_COMPOUND) && net.load(t.getCompound("Net"))) {
            target.copyFrom(net);
            decisions = t.getLong("Decisions");
            updates = t.getLong("Updates");
            explored = t.getLong("Explored");
            int[] u = t.getIntArray("Use");
            if (u.length == skillUse.length) System.arraycopy(u, 0, skillUse, 0, u.length);
            int[] v = t.getIntArray("Value");
            if (v.length == skillValue.length) for (int i = 0; i < v.length; i++) skillValue[i] = Float.intBitsToFloat(v[i]);
        }
        lifetimeReward = t.getFloat("Lifetime");
        currentDay = t.contains("Day") ? t.getLong("Day") : -1L;
        today = t.getFloat("Today");
        dayCount = t.getInt("DayCount");
        int[] d = t.getIntArray("Days");
        if (d.length == days.length) for (int i = 0; i < d.length; i++) days[i] = Float.intBitsToFloat(d[i]);
        recent.clear();
        for (Tag x : t.getList("Recent", Tag.TAG_STRING)) recent.addLast(x.getAsString());
    }
}
