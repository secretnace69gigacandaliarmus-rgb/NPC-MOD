package de.nacedev.npcmod.ai;

import net.minecraft.util.RandomSource;

/**
 * Nachdenken bei Problemen: Was fuer ein Problem habe ich (Diagnose) - und welche Loesung hat bei so einem
 * Problem bisher am besten geholfen? Am Anfang hilft ein Bauchgefuehl, danach zaehlt die eigene Erfahrung
 * (und die, die andere NPCs erzaehlt haben).
 */
public final class ProblemSolver {
    private ProblemSolver() {}

    public enum Diagnosis {
        ENCLOSED("eingeschlossen"),
        DEEP_UNDERGROUND("tief unter der Erde ohne Ausweg"),
        IN_WATER("im Wasser gefangen"),
        NEAR_LAVA("an der Lava festgehangen"),
        UNREACHABLE("Ziel ist unerreichbar"),
        SKILL_LOOP("dieselbe Aufgabe klappt immer wieder nicht"),
        NO_TOOL("Werkzeug fehlt"),
        INVENTORY_FULL("Inventar voll"),
        WALKING_IN_CIRCLES("läuft im Kreis");

        public final String title;

        Diagnosis(String title) {
            this.title = title;
        }
    }

    public enum Fix {
        REPLAN("neu planen (mit Abbauen und Bauen)"),
        DIG_OUT("mich nach oben rausgraben"),
        GO_HOME("nach Hause gehen"),
        SWITCH_TASK("etwas ganz anderes machen"),
        AVOID_AREA("die Stelle meiden"),
        WANDER("ein Stück woanders hingehen"),
        CLEAR_INVENTORY("Inventar aufräumen"),
        CRAFT_TOOL("Werkzeug bauen");

        public final String title;

        Fix(String title) {
            this.title = title;
        }
    }

    /** Bauchgefuehl am Anfang (bevor es Erfahrung gibt). */
    private static float prior(Diagnosis d, Fix f) {
        return switch (d) {
            case ENCLOSED -> f == Fix.DIG_OUT ? 0.6F : f == Fix.REPLAN ? 0.4F : 0.0F;
            case DEEP_UNDERGROUND -> f == Fix.DIG_OUT ? 0.6F : f == Fix.GO_HOME ? 0.3F : 0.0F;
            case IN_WATER -> f == Fix.WANDER ? 0.5F : f == Fix.GO_HOME ? 0.3F : 0.0F;
            case NEAR_LAVA -> f == Fix.WANDER ? 0.5F : f == Fix.AVOID_AREA ? 0.4F : 0.0F;
            case UNREACHABLE -> f == Fix.AVOID_AREA ? 0.6F : f == Fix.SWITCH_TASK ? 0.4F : 0.0F;
            case SKILL_LOOP -> f == Fix.SWITCH_TASK ? 0.6F : f == Fix.AVOID_AREA ? 0.3F : 0.0F;
            case NO_TOOL -> f == Fix.CRAFT_TOOL ? 0.7F : 0.0F;
            case INVENTORY_FULL -> f == Fix.CLEAR_INVENTORY ? 0.7F : 0.0F;
            case WALKING_IN_CIRCLES -> f == Fix.REPLAN ? 0.4F : f == Fix.WANDER ? 0.35F : f == Fix.SWITCH_TASK ? 0.3F : 0.0F;
        };
    }

    /** Loesung waehlen: Erfahrung + Bauchgefuehl, ab und zu etwas Neues probieren; zuletzt erfolgloses meiden. */
    public static Fix choose(Brain brain, Diagnosis d, Fix lastFailed, RandomSource rnd) {
        Fix[] all = Fix.values();
        if (rnd.nextFloat() < 0.15F) {
            Fix f = all[rnd.nextInt(all.length)];
            if (f != lastFailed) return f;
        }
        Fix best = Fix.REPLAN;
        float bestV = -Float.MAX_VALUE;
        for (Fix f : all) {
            int tries = brain.fixTries[d.ordinal()][f.ordinal()];
            float v = brain.fixValue[d.ordinal()][f.ordinal()] + prior(d, f) / (1.0F + tries * 0.5F);
            if (f == lastFailed) v -= 1.0F;
            if (v > bestV) {
                bestV = v;
                best = f;
            }
        }
        return best;
    }

    /** Hat die Loesung geholfen? Daraus lernen. */
    public static void learn(Brain brain, Diagnosis d, Fix f, boolean helped) {
        int di = d.ordinal(), fi = f.ordinal();
        brain.fixTries[di][fi]++;
        float r = helped ? 1.0F : -1.0F;
        brain.fixValue[di][fi] += (r - brain.fixValue[di][fi]) * 0.3F;
    }
}
