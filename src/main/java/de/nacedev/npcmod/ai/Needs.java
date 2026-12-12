package de.nacedev.npcmod.ai;

import net.minecraft.nbt.CompoundTag;

/**
 * Beduerfnisse - das "Worauf habe ich gerade Bock?". Jedes Beduerfnis waechst mit der Zeit oder durch die Lage
 * (0 = zufrieden, 1 = dringend). Wird eines gestillt, gibt es Belohnung; dauernd unerfuellte Beduerfnisse kosten.
 * Welche Taetigkeit welches Beduerfnis stillt, steht nirgends - das lernt das Gehirn selbst aus den Belohnungen.
 * Wie stark ein Beduerfnis zaehlt, haengt vom Charakter ab (ein geselliger NPC wird schneller einsam,
 * ein gieriger will mehr Reichtum ...).
 */
public final class Needs {
    public enum Need {
        HUNGER("Hunger"), ENERGY("Müdigkeit"), SAFETY("Angst"), SOCIAL("Einsamkeit"), BOREDOM("Langeweile"),
        CURIOSITY("Neugier"), AMBITION("Ehrgeiz"), CREATIVITY("Lust zu bauen"), COMFORT("Heimweh"), GREED("Gier");

        public final String title;

        Need(String title) {
            this.title = title;
        }
    }

    public static final int COUNT = Need.values().length;
    public final float[] level = new float[COUNT];
    public final float[] weight = new float[COUNT];
    private final float[] before = new float[COUNT];

    public Needs() {
        java.util.Arrays.fill(weight, 1.0F);
        level[Need.CURIOSITY.ordinal()] = 0.5F;
        level[Need.AMBITION.ordinal()] = 0.5F;
    }

    public float get(Need n) {
        return level[n.ordinal()];
    }

    public void set(Need n, float v) {
        level[n.ordinal()] = Math.max(0.0F, Math.min(1.0F, v));
    }

    public void add(Need n, float d) {
        set(n, get(n) + d);
    }

    /** Charakter -> wie wichtig welches Beduerfnis ist. traits: kindness, honesty, loyalty, greed, aggression, sociability, courage */
    public void personality(float[] t) {
        weight[Need.SOCIAL.ordinal()] = 0.5F + t[5];
        weight[Need.GREED.ordinal()] = 0.3F + t[3] * 1.2F;
        weight[Need.SAFETY.ordinal()] = 1.4F - t[6] * 0.8F;
        weight[Need.AMBITION.ordinal()] = 0.6F + t[6] * 0.4F + t[3] * 0.3F;
        weight[Need.CREATIVITY.ordinal()] = 0.5F + t[0] * 0.4F + (1.0F - t[4]) * 0.3F;
        weight[Need.CURIOSITY.ordinal()] = 0.6F + t[6] * 0.5F;
        weight[Need.BOREDOM.ordinal()] = 0.6F + t[5] * 0.4F;
        weight[Need.COMFORT.ordinal()] = 0.4F + t[2] * 0.4F;
        weight[Need.HUNGER.ordinal()] = 1.2F;
        weight[Need.ENERGY.ordinal()] = 0.8F;
    }

    /**
     * Belohnung seit dem letzten Aufruf: gestillte Beduerfnisse bringen Plus, dringende Beduerfnisse Minus.
     * Gibt auch das wichtigste gestillte Beduerfnis zurueck (fuer die Anzeige).
     */
    public float reward(StringBuilder why) {
        float r = 0.0F, best = 0.0F;
        for (int i = 0; i < COUNT; i++) {
            float relief = (before[i] - level[i]) * weight[i] * 2.0F;
            r += relief - 0.02F * weight[i] * level[i] * level[i];
            if (relief > best) {
                best = relief;
                why.setLength(0);
                why.append(Need.values()[i].title).append(" gestillt");
            }
            before[i] = level[i];
        }
        return r;
    }

    /** Das dringendste Beduerfnis. */
    public Need strongest() {
        Need best = Need.CURIOSITY;
        float v = -1.0F;
        for (Need n : Need.values()) {
            float x = level[n.ordinal()] * weight[n.ordinal()];
            if (x > v) {
                v = x;
                best = n;
            }
        }
        return best;
    }

    public String describe() {
        StringBuilder b = new StringBuilder();
        for (Need n : Need.values()) {
            int p = Math.round(level[n.ordinal()] * 100.0F);
            if (p < 35) continue;
            if (b.length() > 0) b.append(", ");
            b.append(n.title).append(" ").append(p).append("%");
        }
        return b.length() == 0 ? "zufrieden" : b.toString();
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        int[] a = new int[COUNT];
        for (int i = 0; i < COUNT; i++) a[i] = Float.floatToIntBits(level[i]);
        t.putIntArray("L", a);
        return t;
    }

    public void load(CompoundTag t) {
        int[] a = t.getIntArray("L");
        if (a.length != COUNT) return;
        for (int i = 0; i < COUNT; i++) {
            level[i] = Float.intBitsToFloat(a[i]);
            before[i] = level[i];
        }
    }
}
