package de.nacedev.npcmod.social;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

import java.util.ArrayList;
import java.util.List;

/**
 * Angeborener Charakter eines NPCs (jeder Wert 0..1). Er wird beim ersten Spawn zufaellig ausgewuerfelt -
 * niemand legt fest, wer gut oder boese ist. Was daraus wird, entscheidet sich durch Erlebnisse.
 */
public final class Personality {
    public static final String[] NAMES = {"Güte", "Ehrlichkeit", "Treue", "Gier", "Angriffslust", "Geselligkeit", "Mut"};

    public float kindness;
    public float honesty;
    public float loyalty;
    public float greed;
    public float aggression;
    public float sociability;
    public float courage;

    public static Personality random(RandomSource r) {
        Personality p = new Personality();
        p.kindness = roll(r);
        p.honesty = roll(r);
        p.loyalty = roll(r);
        p.greed = roll(r);
        p.aggression = roll(r);
        p.sociability = roll(r);
        p.courage = roll(r);
        // Leichte innere Logik: gutherzige sind seltener angriffslustig und umgekehrt (aber nie festgelegt)
        p.aggression = Mth.clamp(p.aggression + (0.5F - p.kindness) * 0.3F, 0.0F, 1.0F);
        p.honesty = Mth.clamp(p.honesty + (0.5F - p.greed) * 0.2F, 0.0F, 1.0F);
        return p;
    }

    private static float roll(RandomSource r) {
        return Mth.clamp(0.5F + (float) r.nextGaussian() * 0.24F, 0.0F, 1.0F);
    }

    /** Kind: jeder Charakterzug von Mutter oder Vater (oder dazwischen), plus etwas eigener Zufall. */
    public static Personality child(Personality a, Personality b, RandomSource r) {
        float[] va = a.values(), vb = b.values(), v = new float[va.length];
        for (int i = 0; i < v.length; i++) {
            float mix = r.nextFloat();
            v[i] = va[i] * mix + vb[i] * (1.0F - mix) + (float) r.nextGaussian() * 0.08F;
        }
        Personality p = new Personality();
        p.set(v);
        return p;
    }

    public float[] values() {
        return new float[]{kindness, honesty, loyalty, greed, aggression, sociability, courage};
    }

    public void set(float[] v) {
        if (v.length < 7) return;
        kindness = Mth.clamp(v[0], 0, 1);
        honesty = Mth.clamp(v[1], 0, 1);
        loyalty = Mth.clamp(v[2], 0, 1);
        greed = Mth.clamp(v[3], 0, 1);
        aggression = Mth.clamp(v[4], 0, 1);
        sociability = Mth.clamp(v[5], 0, 1);
        courage = Mth.clamp(v[6], 0, 1);
    }

    /** 0 = durch und durch boese, 1 = herzensgut (nur die Anlage, nicht die Taten). */
    public float goodness() {
        return (kindness + honesty + loyalty + (1.0F - greed) + (1.0F - aggression)) / 5.0F;
    }

    /** Wie aehnlich sich zwei Charaktere in ihren Werten sind (0..1). Gleich und gleich gesellt sich gern. */
    public float compatibility(Personality o) {
        float d = Math.abs(kindness - o.kindness) + Math.abs(honesty - o.honesty) + Math.abs(greed - o.greed)
                + Math.abs(aggression - o.aggression) + Math.abs(loyalty - o.loyalty) * 0.5F;
        return 1.0F - d / 4.5F;
    }

    /** Kurze Beschreibung mit den auffaelligsten Eigenschaften. */
    public String describe() {
        List<String> out = new ArrayList<>();
        add(out, kindness, "gutherzig", "kaltherzig");
        add(out, honesty, "ehrlich", "verlogen");
        add(out, loyalty, "treu", "untreu");
        add(out, greed, "gierig", "bescheiden");
        add(out, aggression, "streitlustig", "friedlich");
        add(out, sociability, "gesellig", "einzelgängerisch");
        add(out, courage, "mutig", "ängstlich");
        if (out.isEmpty()) return "ausgeglichen";
        return String.join(", ", out.subList(0, Math.min(3, out.size())));
    }

    private static void add(List<String> out, float v, String high, String low) {
        if (v >= 0.7F) out.add(high);
        else if (v <= 0.3F) out.add(low);
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        float[] v = values();
        for (int i = 0; i < v.length; i++) t.putFloat("T" + i, v[i]);
        return t;
    }

    public static Personality load(CompoundTag t, RandomSource r) {
        if (!t.contains("T0")) return random(r);
        Personality p = new Personality();
        float[] v = new float[7];
        for (int i = 0; i < v.length; i++) v[i] = t.getFloat("T" + i);
        p.set(v);
        return p;
    }
}
