package de.nacedev.npcmod.social;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Lernen aus Erfahrung: Belohnungen und Strafen veraendern, wie gern ein NPC bestimmte Dinge wieder tut
 * (eine einfache Form von "Reinforcement Learning"), und nach jedem Tod wird die Ursache ausgewertet und
 * eine Lehre daraus gezogen, die sein Verhalten tatsaechlich aendert.
 */
public final class Experience {
    /** Entscheidungen, deren Folgen bewertet werden. */
    public enum Action {
        TALK("Reden"), GIFT("Schenken"), STEAL("Stehlen"), VILLAINY("Überfallen"), REVENGE("Rache"),
        ALLIANCE("Bündnisse"), BETRAY("Verrat"), INSULT("Beleidigen"), FIGHT("Kämpfen");

        public final String title;

        Action(String title) {
            this.title = title;
        }
    }

    public enum Cause {
        FALL("Sturz"), LAVA("Lava"), FIRE("Feuer"), DROWN("Ertrinken"), EXPLOSION("Explosion"), MONSTER("Monster"),
        PERSON("Kampf"), SUFFOCATE("Ersticken"), STARVE("Hunger"), VOID("Leere"), OTHER("Unbekannt");

        public final String title;

        Cause(String title) {
            this.title = title;
        }
    }

    private static final long WINDOW = 6000L;

    /** Gelernter Wert jeder Entscheidung (-1.5 .. 1.5): wie gut sie sich bisher ausgezahlt hat. */
    final float[] value = new float[Action.values().length];
    final long[] lastUsed = new long[Action.values().length];
    final int[] deaths = new int[Cause.values().length];

    /** Gelernte Vorsicht (0..1) und Schwellen. */
    public float cautionFall;
    public float cautionLava;
    public float cautionWater;
    public float cautionNight;
    public float cautionCreeper;
    public float fleeHealth = 0.25F;
    public float eatAt = 0.6F;
    /** Wie schnell Vertrauen waechst (sinkt nach Verrat). */
    public float trustFactor = 1.0F;

    /** Alle Belohnungen zusammen (Erfahrungspunkte) und die Bilanz aus Gut und Schlecht. */
    public float points;
    public float balance;
    public int fightsWon;
    public int fightsLost;
    @Nullable
    public String lastDeath;
    final List<String> lessons = new ArrayList<>();

    public void used(Action a, long now) {
        lastUsed[a.ordinal()] = now;
    }

    public boolean usedRecently(Action a, long now, long within) {
        long t = lastUsed[a.ordinal()];
        return t > 0 && now - t <= within;
    }

    /**
     * Belohnung (positiv) oder Strafe (negativ). Sie wird den Entscheidungen der letzten Zeit zugeschrieben -
     * je kuerzer her, desto mehr. {@code direct} bekommt den vollen Anteil.
     */
    public void reward(float r, long now, @Nullable Action direct) {
        if (r > 0) points += r;
        balance += r;
        for (Action a : Action.values()) {
            long t = lastUsed[a.ordinal()];
            if (t <= 0 || now - t > WINDOW) continue;
            float e = 1.0F - (now - t) / (float) WINDOW;
            value[a.ordinal()] = Mth.clamp(value[a.ordinal()] + 0.25F * e * r, -1.5F, 1.5F);
        }
        if (direct != null) value[direct.ordinal()] = Mth.clamp(value[direct.ordinal()] + 0.4F * r, -1.5F, 1.5F);
    }

    /** Faktor fuer Entscheidungen: was sich gelohnt hat, wird oefter gemacht. */
    public float bias(Action a) {
        return Mth.clamp((float) Math.exp(value[a.ordinal()]), 0.2F, 4.0F);
    }

    public float value(Action a) {
        return value[a.ordinal()];
    }

    /** Langsames Vergessen. */
    public void decay() {
        for (int i = 0; i < value.length; i++) value[i] *= 0.998F;
    }

    public int level() {
        return (int) Math.sqrt(Math.max(0.0F, points) * 4.0F);
    }

    public int deaths(Cause c) {
        return deaths[c.ordinal()];
    }

    public int totalDeaths() {
        int n = 0;
        for (int d : deaths) n += d;
        return n;
    }

    void learn(String lesson) {
        lessons.remove(lesson);
        lessons.add(lesson);
        while (lessons.size() > 8) lessons.remove(0);
    }

    public List<String> lessons() {
        return new ArrayList<>(lessons);
    }

    /** Wie tief er hoechstens springt (Bloecke). */
    public double allowedDrop() {
        return Math.max(1.6D, 3.5D - 1.8D * cautionFall);
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        for (Action a : Action.values()) {
            t.putFloat("V" + a.name(), value[a.ordinal()]);
            t.putLong("U" + a.name(), lastUsed[a.ordinal()]);
        }
        for (Cause c : Cause.values()) t.putInt("D" + c.name(), deaths[c.ordinal()]);
        t.putFloat("CFall", cautionFall);
        t.putFloat("CLava", cautionLava);
        t.putFloat("CWater", cautionWater);
        t.putFloat("CNight", cautionNight);
        t.putFloat("CCreeper", cautionCreeper);
        t.putFloat("Flee", fleeHealth);
        t.putFloat("Eat", eatAt);
        t.putFloat("TrustF", trustFactor);
        t.putFloat("Points", points);
        t.putFloat("Balance", balance);
        t.putInt("Won", fightsWon);
        t.putInt("Lost", fightsLost);
        if (lastDeath != null) t.putString("LastDeath", lastDeath);
        ListTag l = new ListTag();
        for (String s : lessons) l.add(StringTag.valueOf(s));
        t.put("Lessons", l);
        return t;
    }

    public void load(CompoundTag t) {
        for (Action a : Action.values()) {
            value[a.ordinal()] = t.getFloat("V" + a.name());
            lastUsed[a.ordinal()] = t.getLong("U" + a.name());
        }
        for (Cause c : Cause.values()) deaths[c.ordinal()] = t.getInt("D" + c.name());
        cautionFall = t.getFloat("CFall");
        cautionLava = t.getFloat("CLava");
        cautionWater = t.getFloat("CWater");
        cautionNight = t.getFloat("CNight");
        cautionCreeper = t.getFloat("CCreeper");
        fleeHealth = t.contains("Flee") ? t.getFloat("Flee") : 0.25F;
        eatAt = t.contains("Eat") ? t.getFloat("Eat") : 0.6F;
        trustFactor = t.contains("TrustF") ? t.getFloat("TrustF") : 1.0F;
        points = t.getFloat("Points");
        balance = t.getFloat("Balance");
        fightsWon = t.getInt("Won");
        fightsLost = t.getInt("Lost");
        lastDeath = t.contains("LastDeath") ? t.getString("LastDeath") : null;
        lessons.clear();
        for (Tag x : t.getList("Lessons", Tag.TAG_STRING)) lessons.add(x.getAsString());
    }
}
