package de.nacedev.npcmod.ai;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.ElderGuardian;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.entity.monster.Ravager;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;

/**
 * Das Kampf-Gehirn (alle Spieler-NPCs teilen es, wie ein gemeinsames Kampf-Gedaechtnis). Es entscheidet alle
 * Viertelsekunde, WIE gekaempft wird: zuschlagen, Sprungangriff, seitlich ausweichen, Abstand halten, schiessen,
 * blocken, sich zurueckziehen oder essen. Fest programmiert ist nur, was diese Bewegungen tun - nicht wann.
 * Gelernt wird nur aus dem, was passiert: Schaden austeilen (+), Schaden nehmen (-), Gegner besiegt (++),
 * selbst gestorben (--). Wer gegen einen Gegner immer wieder verliert, probiert so lange anderes aus,
 * bis etwas funktioniert.
 */
public final class CombatBrain {
    public enum Move {
        ATTACK("Angreifen"), CRIT("Sprungangriff"), STRAFE_LEFT("Links ausweichen"), STRAFE_RIGHT("Rechts ausweichen"),
        BACK_OFF("Abstand halten"), SHOOT("Bogen schießen"), BLOCK("Schild hoch"), RETREAT("Rückzug"), EAT("Essen");

        public final String title;

        Move(String title) {
            this.title = title;
        }
    }

    /** Gegner-Arten (damit es fuer jede Art eigene Taktiken lernen kann). */
    public enum Foe {
        MELEE("Nahkämpfer"), RANGED("Fernkämpfer"), CREEPER("Creeper"), SPIDER("Spinnen"), ENDERMAN("Endermen"),
        BOSS("Bosse"), PERSON("Spieler & NPCs"), OTHER("Andere");

        public final String title;

        Foe(String title) {
            this.title = title;
        }
    }

    public static final int IN = 40;
    public static final int OUT = Move.values().length;
    public static final int[] LAYERS = {IN, 256, 256, OUT};
    private static final float GAMMA = 0.95F;
    private static final float LR = 0.0015F;
    private static final int REPLAY = 30000;

    private static final class Exp {
        final float[] s;
        final int a;
        final float r;
        final float[] s2;
        final boolean[] ok2;
        final boolean end;
        /** Wie ueberraschend das Erlebnis war (wichtige Erlebnisse werden oefter wiederholt). */
        float prio = 1.0F;

        Exp(float[] s, int a, float r, float[] s2, boolean[] ok2, boolean end) {
            this.s = s;
            this.a = a;
            this.r = r;
            this.s2 = s2;
            this.ok2 = ok2;
            this.end = end;
        }
    }

    private static final int SIM_REPLAY = 30000;
    private final Exp[] simReplay = new Exp[SIM_REPLAY];
    private int simSize;
    private int simHead;
    /** Training im Kopf: so viele Kaempfe wurden im Simulator ausgefochten. */
    public long simFights;
    public long simWins;
    public long simDeaths;
    public long simDecisions;
    /** Siegquote der letzten Trainingskaempfe (gleitend). */
    public float simWinRate;
    @javax.annotation.Nullable
    private float[] simState;
    private int simMove = -1;

    public final NeuralNet net;
    private final NeuralNet target;
    private final Exp[] replay = new Exp[REPLAY];
    private int size;
    private int head;
    public long decisions;
    public long updates;
    public final int[] fights = new int[Foe.values().length];
    public final int[] wins = new int[Foe.values().length];
    public final int[] losses = new int[Foe.values().length];
    public final float[] moveUse = new float[OUT];
    public float lastError;

    public CombatBrain(RandomSource rnd) {
        net = new NeuralNet(rnd, LAYERS);
        target = net.copy();
    }

    public int parameters() {
        return net.parameters();
    }

    public static Foe foe(Entity e) {
        if (e instanceof EnderDragon || e instanceof WitherBoss || e instanceof Warden || e instanceof ElderGuardian || e instanceof Ravager) return Foe.BOSS;
        if (e instanceof Player || e instanceof de.nacedev.npcmod.entity.NpcEntity) return Foe.PERSON;
        if (e instanceof Creeper) return Foe.CREEPER;
        if (e instanceof EnderMan) return Foe.ENDERMAN;
        if (e instanceof Spider) return Foe.SPIDER;
        if (e instanceof AbstractSkeleton || e instanceof Pillager || e instanceof Blaze || e instanceof Ghast || e instanceof Witch) return Foe.RANGED;
        if (e instanceof LivingEntity) return Foe.MELEE;
        return Foe.OTHER;
    }

    /** Gesamte Erfahrung: echte Zuege plus (weniger gewichtet) Zuege im Kopf. */
    private double experience() {
        return decisions + simDecisions / 10.0D;
    }

    /**
     * Belohnung fuer ausgeteilten Schaden: einen Gegner ganz runterzuhauen ist (ohne den Sieg) 5 wert - egal wie viele
     * Lebenspunkte er hat. So lohnt es sich nicht, gegen einen uebermaechtigen Boss "Punkte zu sammeln" und dabei zu sterben.
     */
    /** Aufgeben kostet etwas (der Gegner ist ja noch da) - aber viel weniger als zu sterben. */
    public static final float RETREAT_COST = -1.0F;

    public static float dealtReward(float dealt, float foeMax) {
        return 5.0F * Math.min(dealt, 40.0F) / Math.max(20.0F, foeMax);
    }

    /** Wie sehr die Erfahrung schon zaehlt (am Anfang mehr Ausprobieren). */
    public float explore() {
        return 0.04F + 0.26F * (float) Math.exp(-experience() / 3000.0D);
    }

    /**
     * Waehlt einen Zug. prior = angeborenes Bauchgefuehl (nur am Anfang wichtig, verschwindet mit der Erfahrung).
     */
    public synchronized int choose(float[] s, boolean[] ok, float[] prior, RandomSource rnd, float[] qOut) {
        float[] q = net.forward(s);
        if (qOut != null) System.arraycopy(q, 0, qOut, 0, Math.min(q.length, qOut.length));
        float w = 1.5F * (float) Math.exp(-experience() / 4000.0D);
        int best = -1;
        float bestV = -Float.MAX_VALUE;
        int n = 0;
        for (int i = 0; i < OUT; i++) {
            if (!ok[i]) continue;
            n++;
            float v = q[i] + w * prior[i];
            if (v > bestV) {
                bestV = v;
                best = i;
            }
        }
        decisions++;
        if (best >= 0 && n > 1 && rnd.nextFloat() < explore()) {
            int k = rnd.nextInt(n);
            for (int i = 0; i < OUT; i++) if (ok[i] && k-- == 0) return i;
        }
        if (best >= 0) moveUse[best] = moveUse[best] * 0.999F + 1.0F;
        return best;
    }

    public synchronized void remember(float[] s, int a, float r, float[] s2, boolean[] ok2, boolean end, RandomSource rnd) {
        if (a < 0 || s == null) return;
        replay[head] = new Exp(s, a, Math.max(-12.0F, Math.min(12.0F, r)), s2, ok2, end);
        head = (head + 1) % REPLAY;
        size = Math.min(size + 1, REPLAY);
        learn(rnd, end ? 24 : 6);
    }

    private void learn(RandomSource rnd, int n) {
        if (size < 32 && simSize < 32) return;
        float err = 0.0F;
        int done = 0;
        for (int k = 0; k < n; k++) {
            boolean real = size >= 32 && (simSize < 32 || rnd.nextBoolean());
            Exp e = real ? (k == 0 ? replay[(head - 1 + REPLAY) % REPLAY] : pick(replay, size, rnd)) : pick(simReplay, simSize, rnd);
            if (e == null) continue;
            float t = e.r;
            if (!e.end && e.s2 != null) {
                // Double-DQN: das aktuelle Netz waehlt den besten naechsten Zug, das Zielnetz bewertet ihn
                float[] qn = net.forward(e.s2);
                int bestA = -1;
                for (int i = 0; i < qn.length; i++) if ((e.ok2 == null || e.ok2[i]) && (bestA < 0 || qn[i] > qn[bestA])) bestA = i;
                if (bestA >= 0) t += GAMMA * target.forward(e.s2)[bestA];
            }
            t = Math.max(-30.0F, Math.min(30.0F, t));
            float d = Math.abs(net.train(e.s, e.a, t, LR));
            e.prio = d + 0.05F;
            err += d;
            done++;
            if (++updates % 500 == 0) target.copyFrom(net);
        }
        if (done > 0) lastError = lastError * 0.95F + err / done * 0.05F;
    }

    /** Priorisiert wiederholen: von drei zufaelligen Erlebnissen das lehrreichste (manchmal auch ganz zufaellig). */
    private static Exp pick(Exp[] buf, int n, RandomSource rnd) {
        if (n <= 0) return null;
        Exp best = buf[rnd.nextInt(n)];
        if (rnd.nextInt(4) == 0) return best;
        for (int i = 0; i < 2; i++) {
            Exp c = buf[rnd.nextInt(n)];
            if (c != null && (best == null || c.prio > best.prio)) best = c;
        }
        return best;
    }

    // ------------------------------------------------------------------ Training im Kopf

    /**
     * Ein Stueck Training im Simulator (ein paar Zuege). Laeuft im Hintergrund in kleinen Happen, damit der Server
     * nicht warten muss. Gibt zurueck, wie viele Zuege es waren.
     */
    public synchronized int simTrain(CombatSim sim, int moves, RandomSource rnd) {
        int n = 0;
        while (n < moves) {
            if (simState == null) {
                sim.reset();
                simState = sim.features();
                simMove = -1;
            }
            boolean[] ok = sim.allowed();
            int a = chooseSim(simState, ok, sim.prior(), rnd);
            float r = sim.step(a);
            simDecisions++;
            n++;
            float[] s2 = sim.over ? null : sim.features();
            boolean[] ok2 = sim.over ? null : sim.allowed();
            storeSim(new Exp(simState, a, Math.max(-12.0F, Math.min(12.0F, r)), s2, ok2, sim.over));
            learn(rnd, 2);
            if (sim.over) {
                simFights++;
                if (sim.won) simWins++;
                if (sim.died) simDeaths++;
                simWinRate = simWinRate * 0.995F + (sim.won ? 0.005F : 0.0F);
                simState = null;
            } else {
                simState = s2;
            }
        }
        return n;
    }

    private int chooseSim(float[] s, boolean[] ok, float[] prior, RandomSource rnd) {
        float[] q = net.forward(s);
        float w = 1.5F * (float) Math.exp(-simDecisions / 20000.0D);
        int best = -1, n = 0;
        for (int i = 0; i < OUT; i++) {
            if (!ok[i]) continue;
            n++;
            if (best < 0 || q[i] + w * prior[i] > q[best] + w * prior[best]) best = i;
        }
        float eps = 0.08F + 0.3F * (float) Math.exp(-simDecisions / 40000.0D);
        if (n > 1 && rnd.nextFloat() < eps) {
            int k = rnd.nextInt(n);
            for (int i = 0; i < OUT; i++) if (ok[i] && k-- == 0) return i;
        }
        return best;
    }

    private void storeSim(Exp e) {
        simReplay[simHead] = e;
        simHead = (simHead + 1) % SIM_REPLAY;
        simSize = Math.min(simSize + 1, SIM_REPLAY);
    }

    /** Bester Zug (ohne Ausprobieren) - fuer Tests und die Anzeige. */
    public synchronized int best(float[] s, boolean[] ok) {
        float[] q = net.forward(s);
        int best = -1;
        for (int i = 0; i < OUT; i++) if (ok[i] && (best < 0 || q[i] > q[best])) best = i;
        return best;
    }

    public synchronized CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.put("Net", net.save());
        t.putLong("Decisions", decisions);
        t.putLong("Updates", updates);
        t.putIntArray("Fights", fights);
        t.putIntArray("Wins", wins);
        t.putIntArray("Losses", losses);
        t.putLong("SimFights", simFights);
        t.putLong("SimWins", simWins);
        t.putLong("SimDeaths", simDeaths);
        t.putLong("SimDecisions", simDecisions);
        t.putFloat("SimWinRate", simWinRate);
        return t;
    }

    public void load(CompoundTag t) {
        if (t.contains("Net", Tag.TAG_COMPOUND) && net.load(t.getCompound("Net"))) target.copyFrom(net);
        decisions = t.getLong("Decisions");
        updates = t.getLong("Updates");
        simFights = t.getLong("SimFights");
        simWins = t.getLong("SimWins");
        simDeaths = t.getLong("SimDeaths");
        simDecisions = t.getLong("SimDecisions");
        simWinRate = t.getFloat("SimWinRate");
        copy(t.getIntArray("Fights"), fights);
        copy(t.getIntArray("Wins"), wins);
        copy(t.getIntArray("Losses"), losses);
    }

    private static void copy(int[] src, int[] dst) {
        System.arraycopy(src, 0, dst, 0, Math.min(src.length, dst.length));
    }

    /** Kurzer Bericht fuer die Anzeige. */
    public String summary() {
        StringBuilder b = new StringBuilder();
        for (Foe f : Foe.values()) {
            int i = f.ordinal();
            if (fights[i] == 0) continue;
            if (b.length() > 0) b.append(", ");
            b.append(f.title).append(" ").append(wins[i]).append("/").append(fights[i]);
        }
        return b.length() == 0 ? "noch keine Kämpfe" : b.toString();
    }
}
