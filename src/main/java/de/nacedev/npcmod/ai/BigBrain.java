package de.nacedev.npcmod.ai;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Random;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Das Grosshirn: ein gemeinsames, grosses neuronales Netz (gut 4,6 Millionen lernbare Werte - ueber 100-mal so viel wie
 * das alte Gehirn), das aus den Erfahrungen ALLER Spieler-NPCs lernt. Es "sieht" die Umgebung (5082 Wuerfel-Merkmale,
 * siehe {@link Perception}) und bekommt alle 96 Sinne. Es hat zwei Ausgaenge:
 * <ul>
 *     <li>Q-Werte: wie viel Belohnung jede Taetigkeit in genau dieser Lage bringt (Reinforcement Learning, DQN).</li>
 *     <li>Vorhersage: wie sich Gesundheit, Hunger, Reichtum, Beduerfnisse usw. durch eine Taetigkeit veraendern werden
 *     (ein selbst gelerntes Weltmodell). Liegt es daneben, war etwas Neues dabei - diese Ueberraschung ist die Neugier-Belohnung.</li>
 * </ul>
 * Gelernt wird in einem eigenen Hintergrund-Thread, damit der Server nicht ruckelt. Erster Schicht-Durchlauf nur ueber die
 * "eingeschalteten" Merkmale (duenn besetzt), deshalb ist es trotz der Groesse schnell.
 */
public final class BigBrain {
    public static final int SENSES = Brain.INPUTS;
    public static final int IN = Perception.BITS + SENSES;
    public static final int H1 = 768;
    public static final int H2 = 512;
    public static final int H3 = 256;
    public static final int Q = Skill.COUNT;
    /** Welche Sinne vorhergesagt werden (Gesundheit, Hunger, Reichtum, Rohstoffe, Verbuendete, Baumaterial, 10 Beduerfnisse). */
    public static final int[] PRED_SENSES = {1, 90, 78, 66, 67, 75, 80, 81, 82, 83, 84, 85, 86, 87, 88, 89};
    public static final int PRED = PRED_SENSES.length;
    private static final int MAGIC = 0x4E504342;
    private static final int VERSION = 1;
    private static final float GAMMA = 0.9F;
    private static final int REPLAY = 8000;

    /** Ein Moment: was er sieht (Bits) und spuert (Sinne). */
    public record State(long[] bits, float[] senses) {
    }

    private static final class Exp {
        final State s;
        final int a;
        final float r;
        final State s2;
        final boolean[] ok2;
        final boolean end;
        final float[] pred;
        float prio = 2.0F;

        Exp(State s, int a, float r, State s2, boolean[] ok2, boolean end, float[] pred) {
            this.s = s;
            this.a = a;
            this.r = r;
            this.s2 = s2;
            this.ok2 = ok2;
            this.end = end;
            this.pred = pred;
        }
    }

    // Gewichte: w1 eingangsweise (w1[i * H1 + o]), alle anderen ausgangsweise (w[o * in + i])
    final float[] w1 = new float[IN * H1];
    final float[] b1 = new float[H1];
    final float[] w2 = new float[H2 * H1];
    final float[] b2 = new float[H2];
    final float[] w3 = new float[H3 * H2];
    final float[] b3 = new float[H3];
    final float[] wq = new float[Q * H3];
    final float[] bq = new float[Q];
    final float[] wp = new float[Q * PRED * H3];
    final float[] bp = new float[Q * PRED];
    // Zielnetz (fuer stabile Q-Ziele)
    private final float[] tw1 = new float[w1.length];
    private final float[] tb1 = new float[H1];
    private final float[] tw2 = new float[w2.length];
    private final float[] tb2 = new float[H2];
    private final float[] tw3 = new float[w3.length];
    private final float[] tb3 = new float[H3];
    private final float[] twq = new float[wq.length];
    private final float[] tbq = new float[Q];
    // Momentum der dichten Schichten
    private final float[] mw2 = new float[w2.length];
    private final float[] mw3 = new float[w3.length];
    private final float[] mwq = new float[wq.length];
    private final float[] mwp = new float[wp.length];

    private final Exp[] replay = new Exp[REPLAY];
    private int size;
    private int head;
    private final Random rnd = new Random(12345L);
    public final AtomicLong trainSteps = new AtomicLong();
    public final AtomicLong experiences = new AtomicLong();
    private final AtomicLong pendingTrain = new AtomicLong();
    public volatile float lastQError;
    public volatile float lastPredError = 1.0F;
    public volatile boolean ready;
    public volatile String status = "lädt ...";
    private long savedAtStep = -1L;

    public BigBrain() {
        init(w1, IN, 1.0F);
        init(w2, H1, 1.0F);
        init(w3, H2, 1.0F);
        init(wq, H3, 0.1F);
        init(wp, H3, 0.1F);
        copyTarget();
    }

    private void init(float[] w, int fanIn, float scale) {
        float s = (float) Math.sqrt(2.0D / fanIn) * scale;
        for (int i = 0; i < w.length; i++) w[i] = (float) rnd.nextGaussian() * s;
    }

    public static long parameters() {
        return (long) IN * H1 + H1 + (long) H1 * H2 + H2 + (long) H2 * H3 + H3 + (long) H3 * Q + Q + (long) H3 * Q * PRED + (long) Q * PRED;
    }

    /** Wie stark das Grosshirn bei Entscheidungen mitredet (waechst mit seiner Erfahrung). */
    public float weight() {
        if (!ready) return 0.0F;
        return 0.65F * Math.min(1.0F, trainSteps.get() / 40000.0F);
    }

    // ------------------------------------------------------------------ Vorwaerts

    private static final class Acts {
        final float[] h1 = new float[H1];
        final float[] h2 = new float[H2];
        final float[] h3 = new float[H3];
    }

    private void forward(State s, Acts a, float[] W1, float[] B1, float[] W2, float[] B2, float[] W3, float[] B3) {
        float[] h1 = a.h1;
        System.arraycopy(B1, 0, h1, 0, H1);
        long[] bits = s.bits();
        for (int wi = 0; wi < bits.length; wi++) {
            long word = bits[wi];
            while (word != 0L) {
                int bit = Long.numberOfTrailingZeros(word);
                word &= word - 1L;
                int i = (wi << 6) + bit;
                if (i >= Perception.BITS) break;
                int base = i * H1;
                for (int o = 0; o < H1; o++) h1[o] += W1[base + o];
            }
        }
        float[] sv = s.senses();
        for (int k = 0; k < SENSES && k < sv.length; k++) {
            float x = sv[k];
            if (x == 0.0F) continue;
            int base = (Perception.BITS + k) * H1;
            for (int o = 0; o < H1; o++) h1[o] += W1[base + o] * x;
        }
        for (int o = 0; o < H1; o++) if (h1[o] < 0.0F) h1[o] = 0.0F;
        dense(h1, H1, W2, B2, a.h2, H2, true);
        dense(a.h2, H2, W3, B3, a.h3, H3, true);
    }

    private static void dense(float[] in, int n, float[] w, float[] b, float[] out, int m, boolean relu) {
        for (int o = 0; o < m; o++) {
            float s = b[o];
            int off = o * n;
            for (int i = 0; i < n; i++) s += w[off + i] * in[i];
            out[o] = relu && s < 0.0F ? 0.0F : s;
        }
    }

    private void qHead(float[] h3, float[] W, float[] B, float[] q) {
        dense(h3, H3, W, B, q, Q, false);
    }

    /** Q-Werte fuer alle Taetigkeiten (auf dem Server-Thread aufgerufen; das Lernen laeuft parallel). */
    public float[] q(State s) {
        Acts a = new Acts();
        forward(s, a, w1, b1, w2, b2, w3, b3);
        float[] q = new float[Q];
        qHead(a.h3, wq, bq, q);
        return q;
    }

    /** Vorhersage, wie sich die Lage durch Taetigkeit 'action' veraendert. */
    public float[] predict(State s, int action) {
        Acts a = new Acts();
        forward(s, a, w1, b1, w2, b2, w3, b3);
        float[] p = new float[PRED];
        for (int k = 0; k < PRED; k++) {
            int row = action * PRED + k;
            float v = bp[row];
            int off = row * H3;
            for (int j = 0; j < H3; j++) v += wp[off + j] * a.h3[j];
            p[k] = v;
        }
        return p;
    }

    /** Was sich tatsaechlich veraendert hat (Ziel fuer die Vorhersage). */
    public static float[] change(float[] before, float[] after) {
        float[] d = new float[PRED];
        for (int k = 0; k < PRED; k++) {
            int i = PRED_SENSES[k];
            float v = i < before.length && i < after.length ? (after[i] - before[i]) * 2.0F : 0.0F;
            d[k] = Math.max(-1.0F, Math.min(1.0F, v));
        }
        return d;
    }

    /** Ueberraschung = wie falsch die Vorhersage war (0 = genau so erwartet). */
    public float surprise(State s, int action, float[] actual) {
        if (!ready || action < 0 || action >= Q) return 0.0F;
        float[] p = predict(s, action);
        float e = 0.0F;
        for (int k = 0; k < PRED; k++) {
            float d = p[k] - actual[k];
            e += d * d;
        }
        return e / PRED;
    }

    // ------------------------------------------------------------------ Erfahrung & Lernen

    public void remember(State s, int a, float r, State s2, boolean[] ok2, boolean end, float[] pred) {
        if (s == null || a < 0 || a >= Q) return;
        Exp e = new Exp(s, a, Math.max(-15.0F, Math.min(15.0F, r)), s2, ok2, end, pred);
        synchronized (replay) {
            replay[head] = e;
            head = (head + 1) % REPLAY;
            size = Math.min(size + 1, REPLAY);
        }
        experiences.incrementAndGet();
        pendingTrain.addAndGet(24);
    }

    private Exp sample(boolean newest) {
        synchronized (replay) {
            if (size == 0) return null;
            if (newest) return replay[(head - 1 + REPLAY) % REPLAY];
            // Priorisiert: lehrreiche (ueberraschende) Erlebnisse oefter wiederholen
            Exp e = replay[rnd.nextInt(size)];
            if (rnd.nextInt(4) != 0) {
                for (int c = 0; c < 2; c++) {
                    Exp o = replay[rnd.nextInt(size)];
                    if (o != null && (e == null || o.prio > e.prio)) e = o;
                }
            }
            return e;
        }
    }

    public int replaySize() {
        synchronized (replay) {
            return size;
        }
    }

    /**
     * Ein paar Lernschritte (vom Hintergrund-Thread). Gibt zurueck, wie viele es waren. Neue Erfahrungen werden zuerst
     * gelernt; ohne neue Erfahrungen wird nur gelegentlich wiederholt (spart Rechenzeit).
     */
    public int trainSome(int max) {
        if (!ready || replaySize() < 16) return 0;
        int n = 0;
        while (n < max) {
            long p = pendingTrain.get();
            if (p <= 0) break;
            if (!pendingTrain.compareAndSet(p, p - 1)) continue;
            Exp e = sample(n == 0 && p % 24 == 0);
            if (e == null) break;
            trainOne(e);
            n++;
        }
        return n;
    }

    /** Ohne neue Erfahrungen: ab und zu alte Erlebnisse wiederholen ("im Schlaf lernen"). */
    public void rehearse() {
        if (!ready || replaySize() < 64) return;
        Exp e = sample(false);
        if (e != null) trainOne(e);
    }

    /** Sofort lernen (fuer Tests, ohne Hintergrund-Thread). */
    public void learnNow(State s, int a, float r, float[] pred) {
        trainOne(new Exp(s, a, r, null, null, true, pred));
    }

    private static final float LR = 0.0004F;
    private static final float LR1 = 0.0004F;

    private void trainOne(Exp e) {
        // Q-Ziel mit dem Zielnetz
        float t = e.r;
        if (!e.end && e.s2 != null) {
            Acts ta = new Acts();
            forward(e.s2, ta, tw1, tb1, tw2, tb2, tw3, tb3);
            float[] q2 = new float[Q];
            qHead(ta.h3, twq, tbq, q2);
            float m = -Float.MAX_VALUE;
            for (int i = 0; i < Q; i++) if (e.ok2 == null || e.ok2[i]) m = Math.max(m, q2[i]);
            if (m > -Float.MAX_VALUE) t += GAMMA * m;
        }
        t = Math.max(-40.0F, Math.min(40.0F, t));
        Acts a = new Acts();
        forward(e.s, a, w1, b1, w2, b2, w3, b3);
        float[] h1 = a.h1, h2 = a.h2, h3 = a.h3;
        int act = e.a;
        // Ausgaenge
        float q = bq[act];
        int qo = act * H3;
        for (int j = 0; j < H3; j++) q += wq[qo + j] * h3[j];
        float dq = clip(q - t);
        float[] dp = new float[PRED];
        float perr = 0.0F;
        if (e.pred != null) {
            for (int k = 0; k < PRED; k++) {
                int row = act * PRED + k;
                float v = bp[row];
                int off = row * H3;
                for (int j = 0; j < H3; j++) v += wp[off + j] * h3[j];
                float d = v - e.pred[k];
                perr += d * d;
                dp[k] = clip(d) * 0.5F;
            }
        }
        // Gradient an h3
        float[] g3 = new float[H3];
        for (int j = 0; j < H3; j++) {
            if (h3[j] <= 0.0F) continue;
            float g = dq * wq[qo + j];
            for (int k = 0; k < PRED; k++) g += dp[k] * wp[(act * PRED + k) * H3 + j];
            g3[j] = clip(g);
        }
        // Ausgabeschichten aktualisieren
        for (int j = 0; j < H3; j++) {
            float m = mwq[qo + j] = 0.9F * mwq[qo + j] + dq * h3[j];
            wq[qo + j] -= LR * m;
        }
        bq[act] -= LR * dq;
        for (int k = 0; k < PRED; k++) {
            if (dp[k] == 0.0F) continue;
            int row = act * PRED + k, off = row * H3;
            for (int j = 0; j < H3; j++) {
                float m = mwp[off + j] = 0.9F * mwp[off + j] + dp[k] * h3[j];
                wp[off + j] -= LR * m;
            }
            bp[row] -= LR * dp[k];
        }
        // Schicht 3 (h2 -> h3)
        float[] g2 = new float[H2];
        for (int o = 0; o < H3; o++) {
            float g = g3[o];
            if (g == 0.0F) continue;
            int off = o * H2;
            for (int i = 0; i < H2; i++) {
                if (h2[i] > 0.0F) g2[i] += g * w3[off + i];
                float m = mw3[off + i] = 0.9F * mw3[off + i] + g * h2[i];
                w3[off + i] -= LR * m;
            }
            b3[o] -= LR * g;
        }
        for (int i = 0; i < H2; i++) g2[i] = clip(g2[i]);
        // Schicht 2 (h1 -> h2)
        float[] g1 = new float[H1];
        for (int o = 0; o < H2; o++) {
            float g = g2[o];
            if (g == 0.0F) continue;
            int off = o * H1;
            for (int i = 0; i < H1; i++) {
                if (h1[i] > 0.0F) g1[i] += g * w2[off + i];
                float m = mw2[off + i] = 0.9F * mw2[off + i] + g * h1[i];
                w2[off + i] -= LR * m;
            }
            b2[o] -= LR * g;
        }
        for (int i = 0; i < H1; i++) g1[i] = clip(g1[i]);
        // Schicht 1: nur die eingeschalteten Eingaenge
        long[] bits = e.s.bits();
        for (int wi = 0; wi < bits.length; wi++) {
            long word = bits[wi];
            while (word != 0L) {
                int bit = Long.numberOfTrailingZeros(word);
                word &= word - 1L;
                int i = (wi << 6) + bit;
                if (i >= Perception.BITS) break;
                int base = i * H1;
                for (int o = 0; o < H1; o++) w1[base + o] -= LR1 * g1[o];
            }
        }
        float[] sv = e.s.senses();
        for (int k = 0; k < SENSES && k < sv.length; k++) {
            float x = sv[k];
            if (x == 0.0F) continue;
            int base = (Perception.BITS + k) * H1;
            for (int o = 0; o < H1; o++) w1[base + o] -= LR1 * g1[o] * x;
        }
        for (int o = 0; o < H1; o++) b1[o] -= LR1 * g1[o];
        e.prio = Math.abs(q - t) + (e.pred != null ? (float) Math.sqrt(perr / PRED) : 0.0F) + 0.05F;
        lastQError = lastQError * 0.99F + Math.abs(q - t) * 0.01F;
        if (e.pred != null) lastPredError = lastPredError * 0.99F + perr / PRED * 0.01F;
        if (trainSteps.incrementAndGet() % 2000 == 0) copyTarget();
    }

    private static float clip(float v) {
        return v > 1.0F ? 1.0F : v < -1.0F ? -1.0F : Float.isFinite(v) ? v : 0.0F;
    }

    private void copyTarget() {
        System.arraycopy(w1, 0, tw1, 0, w1.length);
        System.arraycopy(b1, 0, tb1, 0, H1);
        System.arraycopy(w2, 0, tw2, 0, w2.length);
        System.arraycopy(b2, 0, tb2, 0, H2);
        System.arraycopy(w3, 0, tw3, 0, w3.length);
        System.arraycopy(b3, 0, tb3, 0, H3);
        System.arraycopy(wq, 0, twq, 0, wq.length);
        System.arraycopy(bq, 0, tbq, 0, Q);
    }

    // ------------------------------------------------------------------ Speichern (eigene Datei, ca. 18 MB)

    public boolean needsSave() {
        return ready && trainSteps.get() != savedAtStep;
    }

    public synchronized void save(Path file) throws IOException {
        long steps = trainSteps.get();
        Files.createDirectories(file.getParent());
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(tmp), 1 << 16))) {
            out.writeInt(MAGIC);
            out.writeInt(VERSION);
            int[] shape = {IN, H1, H2, H3, Q, PRED, Perception.BITS, SENSES};
            out.writeInt(shape.length);
            for (int v : shape) out.writeInt(v);
            out.writeLong(steps);
            out.writeLong(experiences.get());
            for (float[] a : new float[][]{w1, b1, w2, b2, w3, b3, wq, bq, wp, bp}) write(out, a);
        }
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        savedAtStep = steps;
    }

    private static void write(DataOutputStream out, float[] a) throws IOException {
        byte[] buf = new byte[4096 * 4];
        int i = 0;
        while (i < a.length) {
            int n = Math.min(4096, a.length - i);
            for (int k = 0; k < n; k++) {
                int v = Float.floatToIntBits(a[i + k]);
                buf[k * 4] = (byte) (v >>> 24);
                buf[k * 4 + 1] = (byte) (v >>> 16);
                buf[k * 4 + 2] = (byte) (v >>> 8);
                buf[k * 4 + 3] = (byte) v;
            }
            out.write(buf, 0, n * 4);
            i += n;
        }
    }

    /**
     * Laedt ein gespeichertes Grosshirn. Passt die Form nicht (z.B. neue Taetigkeiten), werden die passenden Teile
     * uebernommen (Wahrnehmung, Denken), die neuen Ausgaenge starten frisch.
     */
    public synchronized boolean load(Path file) throws IOException {
        if (!Files.exists(file)) return false;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file), 1 << 16))) {
            if (in.readInt() != MAGIC) return false;
            in.readInt();
            int n = in.readInt();
            int[] shape = new int[n];
            for (int i = 0; i < n; i++) shape[i] = in.readInt();
            long steps = in.readLong();
            long exps = in.readLong();
            if (n < 8 || shape[0] != IN || shape[1] != H1 || shape[2] != H2 || shape[3] != H3 || shape[5] != PRED) return false;
            int oldQ = shape[4];
            read(in, w1);
            read(in, b1);
            read(in, w2);
            read(in, b2);
            read(in, w3);
            read(in, b3);
            // Ausgaenge: so viele Taetigkeiten uebernehmen, wie es damals gab
            float[] oq = new float[oldQ * H3], obq = new float[oldQ], op = new float[oldQ * PRED * H3], obp = new float[oldQ * PRED];
            read(in, oq);
            read(in, obq);
            read(in, op);
            read(in, obp);
            int keep = Math.min(oldQ, Q);
            System.arraycopy(oq, 0, wq, 0, keep * H3);
            System.arraycopy(obq, 0, bq, 0, keep);
            System.arraycopy(op, 0, wp, 0, keep * PRED * H3);
            System.arraycopy(obp, 0, bp, 0, keep * PRED);
            trainSteps.set(steps);
            experiences.set(exps);
            savedAtStep = steps;
        }
        copyTarget();
        return true;
    }

    private static void read(DataInputStream in, float[] a) throws IOException {
        byte[] buf = new byte[4096 * 4];
        int i = 0;
        while (i < a.length) {
            int n = Math.min(4096, a.length - i);
            in.readFully(buf, 0, n * 4);
            for (int k = 0; k < n; k++) {
                int v = (buf[k * 4] & 0xFF) << 24 | (buf[k * 4 + 1] & 0xFF) << 16 | (buf[k * 4 + 2] & 0xFF) << 8 | buf[k * 4 + 3] & 0xFF;
                float f = Float.intBitsToFloat(v);
                a[i + k] = Float.isFinite(f) ? f : 0.0F;
            }
            i += n;
        }
    }
}
