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

    private record Exp(float[] s, int a, float r, float[] s2, boolean[] ok2, boolean end) {
    }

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

    /** Wie sehr die Erfahrung schon zaehlt (am Anfang mehr Ausprobieren). */
    public float explore() {
        return 0.05F + 0.25F * (float) Math.exp(-decisions / 3000.0D);
    }

    /**
     * Waehlt einen Zug. prior = angeborenes Bauchgefuehl (nur am Anfang wichtig, verschwindet mit der Erfahrung).
     */
    public int choose(float[] s, boolean[] ok, float[] prior, RandomSource rnd, float[] qOut) {
        float[] q = net.forward(s);
        if (qOut != null) System.arraycopy(q, 0, qOut, 0, Math.min(q.length, qOut.length));
        float w = 1.5F * (float) Math.exp(-decisions / 4000.0D);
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
        if (size < 32) return;
        float err = 0.0F;
        for (int k = 0; k < n; k++) {
            Exp e = replay[k == 0 ? (head - 1 + REPLAY) % REPLAY : rnd.nextInt(size)];
            if (e == null) continue;
            float t = e.r;
            if (!e.end && e.s2 != null) {
                float[] q2 = target.forward(e.s2);
                float m = -Float.MAX_VALUE;
                for (int i = 0; i < q2.length; i++) if (e.ok2 == null || e.ok2[i]) m = Math.max(m, q2[i]);
                if (m > -Float.MAX_VALUE) t += GAMMA * m;
            }
            t = Math.max(-30.0F, Math.min(30.0F, t));
            err += Math.abs(net.train(e.s, e.a, t, LR));
            if (++updates % 500 == 0) target.copyFrom(net);
        }
        lastError = lastError * 0.95F + err / n * 0.05F;
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.put("Net", net.save());
        t.putLong("Decisions", decisions);
        t.putLong("Updates", updates);
        t.putIntArray("Fights", fights);
        t.putIntArray("Wins", wins);
        t.putIntArray("Losses", losses);
        return t;
    }

    public void load(CompoundTag t) {
        if (t.contains("Net", Tag.TAG_COMPOUND) && net.load(t.getCompound("Net"))) target.copyFrom(net);
        decisions = t.getLong("Decisions");
        updates = t.getLong("Updates");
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
