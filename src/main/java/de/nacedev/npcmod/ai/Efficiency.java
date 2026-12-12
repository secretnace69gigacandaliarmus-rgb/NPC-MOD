package de.nacedev.npcmod.ai;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.RandomSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Was lohnt sich? Der NPC misst bei jeder Sammel-Taetigkeit, wie viel sie pro Minute einbringt (in Talern), und bei
 * Taetigkeiten mit mehreren Wegen (z.B. Eisen: zu einer bekannten Stelle gehen oder einen Stollen graben), welcher Weg
 * besser ist. Gewaehlt wird der bisher beste Weg - mit etwas Neugier fuer die weniger erprobten (UCB-Verfahren).
 * Freunde erzaehlen sich gegenseitig, was sich bei ihnen gelohnt hat.
 */
public final class Efficiency {
    public static final class Stat {
        public float rate;
        public float n;
    }

    private final Map<String, Stat> stats = new TreeMap<>();
    /** Durchschnittlicher Ertrag pro Minute ueber alle Sammel-Taetigkeiten. */
    public float avgRate;
    public int samples;

    private static final Map<String, String> NAMES = Map.of("stelle", "bekannte Stelle", "stollen", "Stollen graben", "feld", "eigenes Feld",
            "jagen", "Jagen");

    /** Ein Ergebnis eintragen: so viel Wert in so vielen Ticks. */
    public void record(String key, float value, long ticks, boolean overall) {
        float minutes = Math.max(100L, ticks) / 1200.0F;
        float r = Math.max(-50.0F, Math.min(200.0F, value / minutes));
        Stat st = stats.computeIfAbsent(key, k -> new Stat());
        st.n = Math.min(st.n + 1.0F, 40.0F);
        float alpha = Math.max(0.15F, 1.0F / st.n);
        st.rate += alpha * (r - st.rate);
        if (overall) {
            samples++;
            avgRate += (samples < 10 ? 1.0F / samples : 0.1F) * (r - avgRate);
        }
    }

    public float rate(String key, float fallback) {
        Stat st = stats.get(key);
        return st == null || st.n <= 0.0F ? fallback : st.rate;
    }

    public float tries(String key) {
        Stat st = stats.get(key);
        return st == null ? 0.0F : st.n;
    }

    /**
     * Den Weg waehlen, der am meisten verspricht: bisheriger Ertrag (oder Schaetzung, wenn noch nie probiert) plus
     * ein Neugier-Bonus fuer wenig Erprobtes.
     */
    public int choose(String skill, String[] methods, float[] guess, RandomSource rnd) {
        float total = 1.0F;
        for (String m : methods) total += tries(skill + ":" + m);
        float scale = Math.max(2.0F, Math.abs(avgRate));
        int best = 0;
        float bestV = -Float.MAX_VALUE;
        for (int i = 0; i < methods.length; i++) {
            String k = skill + ":" + methods[i];
            float n = tries(k);
            float v = rate(k, guess[i]) + scale * 0.8F * (float) Math.sqrt(Math.log(total + 1.0F) / (n + 1.0F)) + rnd.nextFloat() * 0.01F;
            if (v > bestV) {
                bestV = v;
                best = i;
            }
        }
        return best;
    }

    /** Von einem Freund lernen, was sich bei ihm gelohnt hat (gewichtet nach Vertrauen). Gibt die Anzahl zurueck. */
    public int learnFrom(Efficiency other, float weight) {
        if (other == this || weight <= 0.0F) return 0;
        int n = 0;
        for (Map.Entry<String, Stat> e : other.stats.entrySet()) {
            Stat o = e.getValue();
            if (o.n < 1.0F) continue;
            Stat mine = stats.computeIfAbsent(e.getKey(), k -> new Stat());
            float w = o.n * weight * 0.5F;
            float sum = mine.n + w;
            if (sum <= 0.0F) continue;
            mine.rate = (mine.rate * mine.n + o.rate * w) / sum;
            mine.n = Math.min(40.0F, mine.n + w * 0.5F);
            n++;
        }
        return n;
    }

    /** Die eintraeglichsten Wege, z.B. "Eisen (bekannte Stelle) 6,2/min". */
    public String top(int k) {
        List<Map.Entry<String, Stat>> list = new ArrayList<>(stats.entrySet());
        list.removeIf(e -> e.getValue().n < 1.0F);
        list.sort((a, b) -> Float.compare(b.getValue().rate, a.getValue().rate));
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < Math.min(k, list.size()); i++) {
            if (b.length() > 0) b.append(" · ");
            b.append(title(list.get(i).getKey())).append(String.format(Locale.GERMANY, " %.1f/min", list.get(i).getValue().rate));
        }
        return b.toString();
    }

    public static String title(String key) {
        int c = key.indexOf(':');
        String skill = c < 0 ? key : key.substring(0, c);
        String t = skill;
        for (Skill s : Skill.ALL) if (s.name().equals(skill)) t = s.title;
        if (c < 0) return t;
        String m = key.substring(c + 1);
        return t + " (" + NAMES.getOrDefault(m, m) + ")";
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        ListTag list = new ListTag();
        for (Map.Entry<String, Stat> e : stats.entrySet()) {
            CompoundTag c = new CompoundTag();
            c.putString("K", e.getKey());
            c.putFloat("R", e.getValue().rate);
            c.putFloat("N", e.getValue().n);
            list.add(c);
        }
        t.put("S", list);
        t.putFloat("Avg", avgRate);
        t.putInt("Samples", samples);
        return t;
    }

    public void load(CompoundTag t) {
        stats.clear();
        ListTag list = t.getList("S", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag c = list.getCompound(i);
            Stat st = new Stat();
            st.rate = c.getFloat("R");
            st.n = c.getFloat("N");
            if (Float.isFinite(st.rate)) stats.put(c.getString("K"), st);
        }
        avgRate = t.getFloat("Avg");
        samples = t.getInt("Samples");
    }
}
