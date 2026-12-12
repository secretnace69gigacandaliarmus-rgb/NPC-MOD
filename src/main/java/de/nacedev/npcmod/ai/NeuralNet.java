package de.nacedev.npcmod.ai;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;

/**
 * Ein neuronales Netz mit beliebig vielen Schichten (Eingaben -> versteckte Schichten mit tanh -> Ausgaben),
 * komplett selbst geschrieben, damit es ohne zusaetzliche Bibliotheken im Spiel laeuft. Es schaetzt fuer jede
 * Faehigkeit, wie viel Belohnung sie in der aktuellen Lage bringt (Q-Wert), und wird mit Backpropagation und
 * Gradientenabstieg trainiert - genau wie grosse KIs, nur kleiner.
 */
public final class NeuralNet {
    public final int[] sizes;
    /** Gewichte je Schicht, zeilenweise pro Ausgabe-Neuron: w[l][o * in + i]. */
    final float[][] w;
    final float[][] b;
    private final float[][] mw;
    private final float[][] mb;

    public NeuralNet(RandomSource rnd, int... sizes) {
        this.sizes = sizes.clone();
        int layers = sizes.length - 1;
        w = new float[layers][];
        b = new float[layers][];
        mw = new float[layers][];
        mb = new float[layers][];
        for (int l = 0; l < layers; l++) {
            int in = sizes[l], out = sizes[l + 1];
            w[l] = new float[in * out];
            b[l] = new float[out];
            mw[l] = new float[in * out];
            mb[l] = new float[out];
            float s = (float) Math.sqrt(1.0D / in) * (l == layers - 1 ? 0.1F : 1.0F);
            for (int i = 0; i < w[l].length; i++) w[l][i] = (float) rnd.nextGaussian() * s;
        }
    }

    public int inputs() {
        return sizes[0];
    }

    public int outputs() {
        return sizes[sizes.length - 1];
    }

    /** Anzahl lernbarer Werte (Gewichte und Schwellen). */
    public int parameters() {
        int n = 0;
        for (int l = 0; l < w.length; l++) n += w[l].length + b[l].length;
        return n;
    }

    public NeuralNet copy() {
        NeuralNet n = new NeuralNet(RandomSource.create(0L), sizes);
        n.copyFrom(this);
        return n;
    }

    public boolean sameShape(NeuralNet o) {
        return o != null && java.util.Arrays.equals(o.sizes, sizes);
    }

    public void copyFrom(NeuralNet o) {
        if (!sameShape(o)) return;
        for (int l = 0; l < w.length; l++) {
            System.arraycopy(o.w[l], 0, w[l], 0, w[l].length);
            System.arraycopy(o.b[l], 0, b[l], 0, b[l].length);
        }
    }

    /** Langsam an ein anderes Netz annaehern (z.B. Weltwissen <- Wissen eines NPCs). */
    public void blend(NeuralNet o, float tau) {
        if (!sameShape(o)) return;
        for (int l = 0; l < w.length; l++) {
            mix(w[l], o.w[l], tau);
            mix(b[l], o.b[l], tau);
        }
    }

    private static void mix(float[] a, float[] c, float tau) {
        for (int i = 0; i < a.length; i++) a[i] += (c[i] - a[i]) * tau;
    }

    /** Erbgut eines Kindes: Mittel beider Eltern plus etwas Zufall (Mutation). */
    public static NeuralNet child(NeuralNet a, NeuralNet c, float mutation, RandomSource rnd) {
        NeuralNet n = a.copy();
        if (a.sameShape(c)) n.blend(c, 0.5F);
        n.mutate(mutation, rnd);
        return n;
    }

    public void mutate(float sigma, RandomSource rnd) {
        for (int l = 0; l < w.length; l++) {
            float s = l == w.length - 1 ? sigma * 0.5F : sigma;
            for (int i = 0; i < w[l].length; i++) w[l][i] += (float) rnd.nextGaussian() * s;
        }
    }

    public float[] forward(float[] x) {
        return forwardAll(x)[w.length];
    }

    /** Alle Aktivierungen (a[0] = Eingabe, a[L] = Ausgabe). */
    float[][] forwardAll(float[] x) {
        int layers = w.length;
        float[][] a = new float[layers + 1][];
        a[0] = x;
        for (int l = 0; l < layers; l++) {
            int in = sizes[l], out = sizes[l + 1];
            float[] prev = a[l], next = new float[out], wl = w[l], bl = b[l];
            for (int o = 0; o < out; o++) {
                float s = bl[o];
                int off = o * in;
                for (int i = 0; i < in; i++) s += wl[off + i] * prev[i];
                next[o] = l == layers - 1 ? s : (float) Math.tanh(s);
            }
            a[l + 1] = next;
        }
        return a;
    }

    /**
     * Ein Lernschritt: Ausgabe 'action' soll naeher an 'target' (Huber-Fehler, Backpropagation durch alle Schichten,
     * mit Momentum). Gibt den Fehler vor dem Schritt zurueck.
     */
    public float train(float[] x, int action, float target, float lr) {
        int layers = w.length;
        float[][] a = forwardAll(x);
        float err = a[layers][action] - target;
        float g = Math.max(-1.0F, Math.min(1.0F, err));
        // Ausgabeschicht: nur das eine Ausgabe-Neuron bekommt einen Fehler
        int L = layers - 1;
        int inL = sizes[L];
        float[] delta = new float[inL];
        int off = action * inL;
        for (int j = 0; j < inL; j++) {
            float h = a[L][j];
            delta[j] = g * w[L][off + j] * (L > 0 ? 1.0F - h * h : 1.0F);
            mw[L][off + j] = 0.9F * mw[L][off + j] + g * h;
            w[L][off + j] -= lr * mw[L][off + j];
        }
        mb[L][action] = 0.9F * mb[L][action] + g;
        b[L][action] -= lr * mb[L][action];
        // Versteckte Schichten
        for (int l = L - 1; l >= 0; l--) {
            int in = sizes[l], out = sizes[l + 1];
            float[] prevDelta = new float[in];
            float[] wl = w[l], mwl = mw[l];
            float[] act = a[l];
            for (int o = 0; o < out; o++) {
                float d = delta[o];
                if (d == 0.0F) continue;
                int o0 = o * in;
                for (int i = 0; i < in; i++) {
                    if (l > 0) prevDelta[i] += d * wl[o0 + i];
                    float gi = d * act[i];
                    if (gi == 0.0F && mwl[o0 + i] == 0.0F) continue;
                    mwl[o0 + i] = 0.9F * mwl[o0 + i] + gi;
                    wl[o0 + i] -= lr * mwl[o0 + i];
                }
                mb[l][o] = 0.9F * mb[l][o] + d;
                b[l][o] -= lr * mb[l][o];
            }
            if (l > 0) {
                for (int i = 0; i < in; i++) {
                    float h = act[i];
                    prevDelta[i] *= 1.0F - h * h;
                }
            }
            delta = prevDelta;
        }
        return err;
    }

    // ------------------------------------------------------------------ Speichern

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putIntArray("Sizes", sizes);
        for (int l = 0; l < w.length; l++) {
            t.putIntArray("W" + l, bits(w[l]));
            t.putIntArray("B" + l, bits(b[l]));
        }
        return t;
    }

    /**
     * Laedt das Netz. Ist das gespeicherte Netz kleiner (neue Sinne, neue Taetigkeiten, mehr Neuronen), waechst es
     * mit: alles Gelernte bleibt erhalten, neue Eingaenge starten mit Gewicht 0, neue Neuronen zufaellig.
     */
    public boolean load(CompoundTag t) {
        int[] old = t.getIntArray("Sizes");
        if (!java.util.Arrays.equals(old, sizes)) return grow(t, old);
        for (int l = 0; l < w.length; l++) {
            int[] a = t.getIntArray("W" + l), c = t.getIntArray("B" + l);
            if (a.length != w[l].length || c.length != b[l].length) return false;
        }
        for (int l = 0; l < w.length; l++) {
            unbits(t.getIntArray("W" + l), w[l]);
            unbits(t.getIntArray("B" + l), b[l]);
        }
        return true;
    }

    private boolean grow(CompoundTag t, int[] old) {
        if (old.length != sizes.length) return false;
        for (int k = 0; k < old.length; k++) if (old[k] <= 0 || old[k] > sizes[k]) return false;
        for (int l = 0; l < w.length; l++) {
            int[] a = t.getIntArray("W" + l), c = t.getIntArray("B" + l);
            if (a.length != old[l] * old[l + 1] || c.length != old[l + 1]) return false;
        }
        for (int l = 0; l < w.length; l++) {
            int inOld = old[l], outOld = old[l + 1], in = sizes[l], out = sizes[l + 1];
            int[] a = t.getIntArray("W" + l), c = t.getIntArray("B" + l);
            for (int o = 0; o < out; o++) {
                for (int i = 0; i < in; i++) {
                    if (o < outOld && i < inOld) {
                        float v = Float.intBitsToFloat(a[o * inOld + i]);
                        w[l][o * in + i] = Float.isFinite(v) ? v : 0.0F;
                    } else if (i >= inOld) {
                        w[l][o * in + i] = 0.0F;
                    }
                }
                if (o < outOld) {
                    float v = Float.intBitsToFloat(c[o]);
                    b[l][o] = Float.isFinite(v) ? v : 0.0F;
                }
            }
        }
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
