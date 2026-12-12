package de.nacedev.npcmod.ai;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;

/**
 * Ein kleines neuronales Netz (Eingaben -> versteckte Schicht mit tanh -> Ausgaben), komplett selbst geschrieben,
 * damit es ohne zusaetzliche Bibliotheken im Spiel laeuft. Es schaetzt fuer jede Faehigkeit, wie viel Belohnung
 * sie in der aktuellen Lage bringt (Q-Wert), und wird mit Gradientenabstieg trainiert - genau wie bei grossen KIs,
 * nur viel kleiner.
 */
public final class NeuralNet {
    public final int in;
    public final int hid;
    public final int out;
    final float[] w1;
    final float[] b1;
    final float[] w2;
    final float[] b2;
    /** Momentum fuer schnelleres, ruhigeres Lernen. */
    private final float[] m1;
    private final float[] m2;

    public NeuralNet(int in, int hid, int out, RandomSource rnd) {
        this.in = in;
        this.hid = hid;
        this.out = out;
        w1 = new float[hid * in];
        b1 = new float[hid];
        w2 = new float[out * hid];
        b2 = new float[out];
        m1 = new float[w1.length];
        m2 = new float[w2.length];
        float s1 = (float) Math.sqrt(1.0D / in);
        float s2 = (float) Math.sqrt(1.0D / hid) * 0.1F;
        for (int i = 0; i < w1.length; i++) w1[i] = (float) rnd.nextGaussian() * s1;
        for (int i = 0; i < w2.length; i++) w2[i] = (float) rnd.nextGaussian() * s2;
    }

    public NeuralNet copy() {
        NeuralNet n = new NeuralNet(in, hid, out, RandomSource.create(0L));
        n.copyFrom(this);
        return n;
    }

    public void copyFrom(NeuralNet o) {
        if (!sameShape(o)) return;
        System.arraycopy(o.w1, 0, w1, 0, w1.length);
        System.arraycopy(o.b1, 0, b1, 0, b1.length);
        System.arraycopy(o.w2, 0, w2, 0, w2.length);
        System.arraycopy(o.b2, 0, b2, 0, b2.length);
    }

    public boolean sameShape(NeuralNet o) {
        return o != null && o.in == in && o.hid == hid && o.out == out;
    }

    /** Langsam an ein anderes Netz annaehern (z.B. Weltwissen <- Wissen eines NPCs). */
    public void blend(NeuralNet o, float tau) {
        if (!sameShape(o)) return;
        mix(w1, o.w1, tau);
        mix(b1, o.b1, tau);
        mix(w2, o.w2, tau);
        mix(b2, o.b2, tau);
    }

    private static void mix(float[] a, float[] b, float tau) {
        for (int i = 0; i < a.length; i++) a[i] += (b[i] - a[i]) * tau;
    }

    /** Erbgut eines Kindes: Mittel beider Eltern plus etwas Zufall (Mutation). */
    public static NeuralNet child(NeuralNet a, NeuralNet b, float mutation, RandomSource rnd) {
        NeuralNet c = a.copy();
        if (a.sameShape(b)) c.blend(b, 0.5F);
        c.mutate(mutation, rnd);
        return c;
    }

    public void mutate(float sigma, RandomSource rnd) {
        for (int i = 0; i < w1.length; i++) w1[i] += (float) rnd.nextGaussian() * sigma;
        for (int i = 0; i < w2.length; i++) w2[i] += (float) rnd.nextGaussian() * sigma * 0.5F;
    }

    public float[] forward(float[] x) {
        return forward(x, new float[hid]);
    }

    public float[] forward(float[] x, float[] h) {
        for (int j = 0; j < hid; j++) {
            float s = b1[j];
            int o = j * in;
            for (int i = 0; i < in; i++) s += w1[o + i] * x[i];
            h[j] = (float) Math.tanh(s);
        }
        float[] y = new float[out];
        for (int k = 0; k < out; k++) {
            float s = b2[k];
            int o = k * hid;
            for (int j = 0; j < hid; j++) s += w2[o + j] * h[j];
            y[k] = s;
        }
        return y;
    }

    /**
     * Ein Lernschritt: die Ausgabe 'action' soll naeher an 'target' kommen (quadratischer Fehler, Backpropagation).
     * Gibt den Fehler vor dem Schritt zurueck.
     */
    public float train(float[] x, int action, float target, float lr) {
        float[] h = new float[hid];
        float[] y = forward(x, h);
        float err = y[action] - target;
        float g = Math.max(-2.0F, Math.min(2.0F, err));
        int o = action * hid;
        for (int j = 0; j < hid; j++) {
            float gw2 = g * h[j];
            float back = g * w2[o + j] * (1.0F - h[j] * h[j]);
            m2[o + j] = 0.9F * m2[o + j] + gw2;
            w2[o + j] -= lr * m2[o + j];
            int p = j * in;
            for (int i = 0; i < in; i++) {
                if (x[i] == 0.0F) continue;
                float gw1 = back * x[i];
                m1[p + i] = 0.9F * m1[p + i] + gw1;
                w1[p + i] -= lr * m1[p + i];
            }
            b1[j] -= lr * back;
        }
        b2[action] -= lr * g;
        return err;
    }

    // ------------------------------------------------------------------ Speichern

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putInt("In", in);
        t.putInt("Hid", hid);
        t.putInt("Out", out);
        t.putIntArray("W1", bits(w1));
        t.putIntArray("B1", bits(b1));
        t.putIntArray("W2", bits(w2));
        t.putIntArray("B2", bits(b2));
        return t;
    }

    /** Laedt nur, wenn die Form passt (sonst bleibt das Netz, wie es ist). */
    public boolean load(CompoundTag t) {
        if (t.getInt("In") != in || t.getInt("Hid") != hid || t.getInt("Out") != out) return false;
        int[] a = t.getIntArray("W1"), b = t.getIntArray("B1"), c = t.getIntArray("W2"), d = t.getIntArray("B2");
        if (a.length != w1.length || b.length != b1.length || c.length != w2.length || d.length != b2.length) return false;
        unbits(a, w1);
        unbits(b, b1);
        unbits(c, w2);
        unbits(d, b2);
        return true;
    }

    private static int[] bits(float[] f) {
        int[] r = new int[f.length];
        for (int i = 0; i < f.length; i++) r[i] = Float.floatToIntBits(f[i]);
        return r;
    }

    private static void unbits(int[] src, float[] dst) {
        for (int i = 0; i < dst.length; i++) {
            float v = Float.intBitsToFloat(src[i]);
            dst[i] = Float.isFinite(v) ? v : 0.0F;
        }
    }
}
