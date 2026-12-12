package de.nacedev.npcmod.entity.job.player;

import de.nacedev.npcmod.ai.Brain;
import de.nacedev.npcmod.ai.PlaceMemory;
import de.nacedev.npcmod.ai.ProblemSolver;
import de.nacedev.npcmod.ai.ProblemSolver.Diagnosis;
import de.nacedev.npcmod.ai.ProblemSolver.Fix;
import de.nacedev.npcmod.ai.Skill;
import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.util.BlockPlanner;
import de.nacedev.npcmod.util.BlockRules;
import de.nacedev.npcmod.util.Inv;
import de.nacedev.npcmod.util.PlanWalker;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;

import javax.annotation.Nullable;
import java.util.ArrayDeque;

/**
 * Nachdenken, wenn etwas nicht klappt - wie ein Spieler, der merkt: "Ich laufe hier seit Minuten herum."
 * <ol>
 *   <li>Bemerken: Alle paar Sekunden merkt er sich, wo er ist. Bleibt er zu lange auf engem Raum, scheitert
 *       dieselbe Aufgabe immer wieder oder sind Ziele unerreichbar, ist etwas faul.</li>
 *   <li>Verstehen: Was ist das Problem? Eingeschlossen, tief unter der Erde, im Wasser, an der Lava, Ziel
 *       unerreichbar, Werkzeug fehlt, Inventar voll oder im Kreis gelaufen.</li>
 *   <li>Loesen: Er waehlt die Loesung, die bei dieser Art Problem bisher am besten geholfen hat
 *       (rausgraben, neu planen, Stelle meiden, etwas anderes machen ...).</li>
 *   <li>Lernen: Danach prueft er, ob es geholfen hat, und merkt es sich fuer das naechste Mal.</li>
 * </ol>
 */
final class Thinking {
    private final PlayerJob job;
    private final NpcEntity npc;
    private final ArrayDeque<BlockPos> samples = new ArrayDeque<>();
    private final ArrayDeque<Float> health = new ArrayDeque<>();
    /** Wie viele Gegenstaende er bei jeder Probe hatte (wer etwas sammelt, steckt nicht fest). */
    private final ArrayDeque<Integer> items = new ArrayDeque<>();
    private int sampleTimer;
    private long cooldownUntil;
    /** Nur fuer Tests: schneller bemerken. */
    boolean fast;

    // laufende Loesung
    @Nullable
    private Diagnosis diagnosis;
    @Nullable
    private Fix fix;
    @Nullable
    private BlockPos problemPos;
    private long fixStart;
    private boolean skillSucceeded;
    private final Fix[] lastFailed = new Fix[Diagnosis.values().length];

    // Statistik / Anzeige
    int problems;
    int solved;
    String lastThought = "";
    long stillSince = -1L;
    int unreachableSeen;

    // Fehlschlaege derselben Aufgabe
    @Nullable
    private Skill failSkill;
    int failStreak;

    Thinking(PlayerJob job) {
        this.job = job;
        this.npc = job.npc();
    }

    private int sampleTicks() {
        return fast ? 20 : 100;
    }

    private int window(boolean miner) {
        return fast ? (miner ? 8 : 6) : (miner ? 36 : 24);
    }

    private int evalTicks() {
        return fast ? 200 : 1200;
    }

    boolean busy() {
        return fix != null;
    }

    /** Wie weit er sich in letzter Zeit bewegt hat (Radius um den Mittelpunkt). */
    double recentRadius() {
        if (samples.size() < 3) return 99.0D;
        double cx = 0, cy = 0, cz = 0;
        for (BlockPos p : samples) {
            cx += p.getX();
            cy += p.getY();
            cz += p.getZ();
        }
        int n = samples.size();
        cx /= n;
        cy /= n;
        cz /= n;
        double r = 0.0D;
        for (BlockPos p : samples) r = Math.max(r, Math.sqrt((p.getX() - cx) * (p.getX() - cx) + (p.getY() - cy) * (p.getY() - cy) + (p.getZ() - cz) * (p.getZ() - cz)));
        return r;
    }

    float healthTrend() {
        if (health.isEmpty()) return 0.0F;
        return npc.getHealth() - health.peekFirst();
    }

    void onSkillEnd(@Nullable Skill skill, boolean ok) {
        if (ok) {
            skillSucceeded = true;
            failStreak = 0;
            failSkill = null;
            return;
        }
        if (skill == null) return;
        if (skill == failSkill) failStreak++;
        else {
            failSkill = skill;
            failStreak = 1;
        }
    }

    /** Jeden Tick (guenstig). Gibt einen Schritt zurueck, wenn er eine Loesung ausprobieren will. */
    @Nullable
    Step tick(long now, @Nullable Step current, boolean idle) {
        if (++sampleTimer >= sampleTicks()) {
            sampleTimer = 0;
            samples.addLast(npc.blockPosition());
            health.addLast(npc.getHealth());
            items.addLast(Inv.countAll(npc, st -> true) + job.worker().placed);
            while (samples.size() > 40) samples.pollFirst();
            while (items.size() > 40) items.pollFirst();
            while (health.size() > Math.max(3, 1200 / sampleTicks())) health.pollFirst();
            if (recentRadius() > 3.0D) stillSince = -1L;
            else if (stillSince < 0L) stillSince = now;
        }
        if (job.mover().unreachableCount > unreachableSeen) {
            unreachableSeen = job.mover().unreachableCount;
        }
        // Laufende Loesung auswerten
        if (fix != null) {
            if (now - fixStart < evalTicks()) return null;
            boolean helped = skillSucceeded || problemPos != null && npc.blockPosition().distSqr(problemPos) >= 64.0D;
            Brain brain = npc.aiBrain();
            ProblemSolver.learn(brain, diagnosis, fix, helped);
            if (helped) {
                solved++;
                brain.reward(1.5F, "Problem durch Nachdenken gelöst");
                lastThought = "Gelöst (" + diagnosis.title + "): " + fix.title + " hat geholfen.";
                lastFailed[diagnosis.ordinal()] = null;
                npc.chat(pick("Na also, " + fix.title + " hat geklappt!", "Geschafft. Das merke ich mir.", "Problem gelöst!"));
                cooldownUntil = now + evalTicks();
            } else {
                brain.reward(-0.5F, "Nachdenken half nicht");
                lastThought = "Nicht gelöst (" + diagnosis.title + "): " + fix.title + " hat nicht geholfen.";
                lastFailed[diagnosis.ordinal()] = fix;
                cooldownUntil = now + sampleTicks() * 2L;
            }
            fix = null;
            diagnosis = null;
            samples.clear();
            items.clear();
            return null;
        }
        if (now < cooldownUntil || npc.isChild() || npc.isSleeping()) return null;
        // Bemerken
        boolean stationary = isStationary(current) || idle && npc.blockPosition().distSqr(job.home()) < 64.0D;
        boolean miner = current instanceof PlayerSteps.Mine;
        boolean stuck = !stationary && samples.size() >= window(miner) && lastRadius(window(miner)) <= 4.0D && !productive(window(miner));
        boolean loop = failStreak >= 3;
        boolean unreachable = job.mover().unreachableCount >= 2 && now - job.mover().lastUnreachable < 2400L;
        if (!stuck && !loop && !unreachable) return null;
        // Verstehen
        Diagnosis d = diagnose(unreachable, loop, current);
        Brain brain = npc.aiBrain();
        Fix f = ProblemSolver.choose(brain, d, lastFailed[d.ordinal()], npc.getRandom());
        problems++;
        brain.reward(-1.0F, "Stillstand bemerkt");
        int minutes = (int) Math.max(1, (sampleTicks() * (long) Math.min(samples.size(), window(miner))) / 1200L);
        lastThought = "Problem: " + d.title + " → Lösung: " + f.title;
        npc.chat(stuck ? "Moment... ich komme hier seit " + minutes + " Minute" + (minutes == 1 ? "" : "n") + " nicht weiter (" + d.title + "). Ich versuche: " + f.title + "."
                : "Hm, " + d.title + ". Ich versuche: " + f.title + ".");
        diagnosis = d;
        fix = f;
        problemPos = npc.blockPosition();
        fixStart = now;
        skillSucceeded = false;
        failStreak = 0;
        job.mover().unreachableCount = 0;
        unreachableSeen = 0;
        triggered = true;
        return apply(d, f, current);
    }

    /** Hat er in diesem Zeitraum etwas gesammelt oder gebaut? Dann arbeitet er und steckt nicht fest. */
    private boolean productive(int n) {
        if (items.size() < n) return false;
        Integer[] arr = items.toArray(new Integer[0]);
        return arr[arr.length - 1] - arr[arr.length - n] >= 2;
    }

    private double lastRadius(int n) {
        if (samples.size() < n) return 99.0D;
        ArrayDeque<BlockPos> keep = new ArrayDeque<>(samples);
        while (samples.size() > n) samples.pollFirst();
        double r = recentRadius();
        samples.clear();
        samples.addAll(keep);
        return r;
    }

    private static boolean isStationary(@Nullable Step s) {
        return s instanceof PlayerSteps.Sleep || s instanceof SocialSteps.Shelter || s instanceof SmeltStep || s instanceof SocialSteps.Talk
                || s instanceof CraftStep || s instanceof PlayerSteps.Eat || s instanceof CivSteps.FamilyTime
                || s instanceof DragonSteps.OpenEndPortal o && o.waiting() || s instanceof HouseBuilder || s instanceof CivSteps.Builder;
    }

    private Diagnosis diagnose(boolean unreachable, boolean loop, @Nullable Step current) {
        ServerLevel level = job.level();
        BlockPos feet = npc.blockPosition();
        if (Inv.freeSlots(npc.getInventory()) <= 1) return Diagnosis.INVENTORY_FULL;
        if (npc.isInWater()) return Diagnosis.IN_WATER;
        for (BlockPos p : BlockPos.betweenClosed(feet.offset(-2, -1, -2), feet.offset(2, 2, 2))) {
            if (BlockRules.isLava(level.getBlockState(p))) return Diagnosis.NEAR_LAVA;
        }
        if (unreachable) return Diagnosis.UNREACHABLE;
        if (loop) return Diagnosis.SKILL_LOOP;
        if (job.pickTier() < 0 && (current instanceof PlayerSteps.Mine || job.skillNow() == Skill.STONE)) return Diagnosis.NO_TOOL;
        // Freier Himmel = nichts Festes ueber dem Kopf (die Himmels-Pruefung allein irrt sich unter hohen Ueberhaengen)
        boolean sky = level.canSeeSky(feet.above()) || BlockPlanner.openAbove(level, feet, 24);
        int exits = 0;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos n = feet.relative(d);
            if (BlockRules.passableAir(level.getBlockState(n)) && BlockRules.passableAir(level.getBlockState(n.above()))) exits++;
        }
        if (!sky && exits <= 1) return Diagnosis.ENCLOSED;
        int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, feet.getX(), feet.getZ());
        if (!sky && surface - feet.getY() > 8 && !(current instanceof PlayerSteps.Mine)) return Diagnosis.DEEP_UNDERGROUND;
        return Diagnosis.WALKING_IN_CIRCLES;
    }

    @Nullable
    private Step apply(Diagnosis d, Fix f, @Nullable Step current) {
        ServerLevel level = job.level();
        long now = level.getGameTime();
        BlockPos here = npc.blockPosition();
        switch (f) {
            case REPLAN -> {
                job.mover().preferPlanUntil = now + 2400L;
                return null;
            }
            case DIG_OUT -> {
                return new PlanStep(job, BlockPlanner.Goal.sky(level, here), "Gräbt sich nach oben raus");
            }
            case GO_HOME -> {
                return new CivSteps.Travel(job, job.home(), "Geht erst mal nach Hause");
            }
            case SWITCH_TASK -> {
                Skill s = job.skillNow();
                if (s != null) job.banSkill(s, 6000L);
                return null;
            }
            case AVOID_AREA -> {
                for (int i = 0; i < 3; i++) npc.places().remember(PlaceMemory.Kind.STUCK, here, level.dimension(), now);
                Skill s = job.skillNow();
                if (s != null) job.banSkill(s, 2400L);
                return null;
            }
            case WANDER -> {
                double a = npc.getRandom().nextDouble() * Math.PI * 2.0D;
                BlockPos hint = here.offset((int) (Math.cos(a) * 16), 0, (int) (Math.sin(a) * 16));
                return new PlanStep(job, BlockPlanner.Goal.away(here, 10, hint), "Geht ein Stück woanders hin");
            }
            case CLEAR_INVENTORY -> {
                job.dropJunkNow();
                return job.chestOk() ? new PlayerSteps.Deposit(job, job.baseChestPos(), null) : null;
            }
            case CRAFT_TOOL -> {
                Recipes.Recipe r = job.craftWantedNow();
                if (r != null && (!r.table() || job.hasTable())) return new CraftStep(job, r, 1);
                return new PlayerSteps.GatherWood(job, 1);
            }
            default -> {
                return null;
            }
        }
    }

    private String pick(String... s) {
        return s[npc.getRandom().nextInt(s.length)];
    }

    /** Mit der eigenen Wegplanung irgendwohin (raus nach oben, ein Stueck weg ...). */
    static final class PlanStep implements Step {
        private final PlayerJob job;
        private final PlanWalker walker;
        private final String title;
        private int timer;

        PlanStep(PlayerJob job, BlockPlanner.Goal goal, String title) {
            this.job = job;
            this.title = title;
            this.walker = new PlanWalker(job.npc());
            this.walker.start(goal);
        }

        @Override
        public String name() {
            return title;
        }

        @Override
        public int tick() {
            job.npc().setStatus(title);
            if (++timer > 3600) return FAILED;
            int r = walker.tick();
            if (r == PlanWalker.ARRIVED) return DONE;
            if (r == PlanWalker.MOVING) return RUNNING;
            return FAILED;
        }

        @Override
        public void abort() {
            walker.stop();
        }

        @Override
        public String debug() {
            return walker.debug();
        }
    }

    String summary() {
        return problems == 0 ? "noch keine Probleme gehabt" : solved + " von " + problems + " Problemen selbst gelöst";
    }

    /** Was er gelernt hat: beste Loesung je Problem (nur wo es Erfahrung gibt). */
    String learnedFixes() {
        Brain b = npc.aiBrain();
        StringBuilder sb = new StringBuilder();
        for (Diagnosis d : Diagnosis.values()) {
            Fix best = null;
            float v = 0.2F;
            for (Fix f : Fix.values()) {
                if (b.fixTries[d.ordinal()][f.ordinal()] > 0 && b.fixValue[d.ordinal()][f.ordinal()] > v) {
                    v = b.fixValue[d.ordinal()][f.ordinal()];
                    best = f;
                }
            }
            if (best == null) continue;
            if (sb.length() > 0) sb.append("; ");
            sb.append(d.title).append(" → ").append(best.title);
        }
        return sb.toString();
    }

    private boolean triggered;

    /** Wurde gerade ein Problem bemerkt (laufende Aufgabe abbrechen)? */
    boolean consumeTrigger() {
        boolean t = triggered;
        triggered = false;
        return t;
    }
}
