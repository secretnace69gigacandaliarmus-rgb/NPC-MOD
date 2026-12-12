package de.nacedev.npcmod.util;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.entity.job.Tunneler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * Laufen mit der normalen Wegfindung (inklusive Tueren). Bleibt der NPC haengen, befreit er sich selbst wie ein Spieler:
 * springen, Blaetter/Gras/Spinnweben wegmachen, Hindernisse abbauen, eine Treppe aus Loechern graben, aus dem Wasser
 * ans Ufer schwimmen, seitlich ausweichen und notfalls hochbauen. Erst wenn das alles nichts hilft, gibt er auf
 * und merkt sich die Stelle.
 */
public final class Mover {
    public static final int MOVING = 0;
    public static final int ARRIVED = 1;
    public static final int FAILED = -1;

    /**
     * Geschwindigkeits-Faktoren auf das Spieler-Grundtempo (Attribut 0.1, volle Eingabe wie bei einem Spieler):
     * gehen 4,3 Bloecke/s, rennen 5,6 Bloecke/s (mit Springen etwa 7), schlendern 2,6 Bloecke/s.
     */
    public static final double WALK = 1.0D;
    public static final double SPRINT = 1.3D;
    public static final double STROLL = 0.6D;
    /** Ab dieser Entfernung rennen NPCs im Spieler-Modus von selbst los. */
    private static final double AUTO_SPRINT = 14.0D;
    /** Nach so vielen Pruefungen (je 1 Sekunde) ohne Fortschritt wird aufgegeben. */
    private static final int GIVE_UP = 10;

    private final NpcEntity npc;
    @Nullable
    private BlockPos target;
    private int repath;
    private int checkTimer;
    private Vec3 checkPos = Vec3.ZERO;
    private int stuckChecks;
    private int nullPaths;
    private int sinceRepath;
    @Nullable
    private BlockWorker digger;
    @Nullable
    private BlockPos digging;
    @Nullable
    private BlockPos pillarAt;
    private int detourTicks;
    /** Hochbauen nur, wenn er genau auf eine hoehere Stelle will (nicht nur in Reichweite eines Blocks). */
    private boolean exactTarget;
    /** Statistik: wie oft sich der NPC schon selbst befreit hat. */
    public int freedCount;
    /** Eigene Wegplanung mit Abbauen/Platzieren (Spieler-Modus), wenn die normale Wegfindung nicht weiterkommt. */
    private final PlanWalker walker;
    private boolean planning;
    private int plansForTarget;
    @Nullable
    private BlockPlanner.Goal goalSpec;
    /** Wann zuletzt ein Ziel als unerreichbar erkannt wurde (fuer das Nachdenken). */
    public long lastUnreachable = -100000L;
    public int unreachableCount;
    @Nullable
    private BlockPos lastUnreachableTarget;
    /** Nach dem Nachdenken: eine Weile lang gleich selbst planen. */
    public long preferPlanUntil = -1L;

    public Mover(NpcEntity npc) {
        this.npc = npc;
        this.walker = new PlanWalker(npc);
    }

    public PlanWalker walker() {
        return walker;
    }

    public boolean planning() {
        return planning;
    }

    public static double eyeDistSqr(NpcEntity npc, BlockPos pos) {
        return npc.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos));
    }

    /** Laeuft, bis die Augen hoechstens 'reach' Bloecke vom Blockmittelpunkt entfernt sind. */
    public int near(BlockPos pos, double reach, boolean fast) {
        if (eyeDistSqr(npc, pos) <= reach * reach) {
            stop();
            return ARRIVED;
        }
        goalSpec = BlockPlanner.Goal.near(pos, reach);
        return drive(pos, 1, fast, WALK);
    }

    /** Laeuft genau auf diese Position (Fuesse). */
    public int stand(BlockPos pos, boolean fast) {
        return stand(pos, fast, WALK);
    }

    public int stand(BlockPos pos, boolean fast, double walkSpeed) {
        double dx = npc.getX() - (pos.getX() + 0.5D);
        double dz = npc.getZ() - (pos.getZ() + 0.5D);
        double dy = npc.getY() - pos.getY();
        if (dx * dx + dz * dz < 0.2D && dy > -0.6D && dy < 0.7D) {
            stop();
            return ARRIVED;
        }
        // Ziel besetzt (jemand anderes steht genau da) und schon ganz nah: das reicht
        if (dx * dx + dz * dz < 4.0D && Math.abs(dy) < 1.5D && occupied(pos)) {
            stop();
            return ARRIVED;
        }
        goalSpec = BlockPlanner.Goal.stand(pos);
        return drive(pos, 0, fast, walkSpeed);
    }

    /** Laeuft in die Naehe (horizontal), z.B. um einer Person zu folgen. */
    public int around(BlockPos pos, double dist, boolean fast) {
        double dx = npc.getX() - (pos.getX() + 0.5D);
        double dz = npc.getZ() - (pos.getZ() + 0.5D);
        double dy = npc.getY() - pos.getY();
        if (dx * dx + dz * dz <= dist * dist && Math.abs(dy) < 3.0D) {
            stop();
            return ARRIVED;
        }
        goalSpec = BlockPlanner.Goal.around(pos, dist);
        return drive(pos, Math.max(0, (int) dist - 1), fast, WALK);
    }

    private boolean occupied(BlockPos pos) {
        return !npc.level().getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, new net.minecraft.world.phys.AABB(pos),
                e -> e != npc && e.isAlive()).isEmpty();
    }

    private BlockWorker digger() {
        if (digger == null) digger = new BlockWorker(npc);
        return digger;
    }

    /** Wie oft ein Ziel ausserhalb des begrenzten Arbeitsbereichs abgelehnt wurde. */
    public int fencedCount;

    /**
     * Begrenzter Arbeitsbereich (Spieler-Modus): Ziele draussen werden abgelehnt - ausser sie liegen naeher an der Heimat
     * als er selbst gerade (zurueck nach drinnen geht immer).
     */
    public boolean fenced(BlockPos pos) {
        if (!npc.isPlayerMode() || !npc.outsideWorkArea(pos, 1.5D)) return false;
        return npc.homeDistXZ(pos) >= npc.homeDistXZ(npc.blockPosition()) - 0.5D;
    }

    private int drive(BlockPos pos, int accuracy, boolean fast, double walkSpeed) {
        if (!pos.equals(target) && fenced(pos)) {
            if (target != null) stop();
            fencedCount++;
            return FAILED;
        }
        if (!pos.equals(target)) {
            target = pos.immutable();
            repath = 0;
            sinceRepath = 10;
            stuckChecks = 0;
            checkTimer = 0;
            nullPaths = 0;
            digging = null;
            pillarAt = null;
            detourTicks = 0;
            checkPos = npc.position();
            planning = false;
            plansForTarget = 0;
            walker.stop();
            long now = npc.level().getGameTime();
            // Gerade erst festgestellt, dass man dort nicht hinkommt: nicht schon wieder versuchen
            if (target.equals(lastUnreachableTarget) && now - lastUnreachable < 600L) {
                target = null;
                return FAILED;
            }
            if (npc.isPlayerMode() && goalSpec != null && now < preferPlanUntil) startPlanning();
        }
        exactTarget = accuracy == 0;
        if (planning) {
            if (npc.isSprinting()) npc.setSprinting(false);
            int r = walker.tick();
            if (r == PlanWalker.MOVING) return MOVING;
            planning = false;
            walker.stop();
            if (r == PlanWalker.UNREACHABLE) {
                unreachable(pos);
                return FAILED;
            }
            if (r == PlanWalker.FAILED) {
                npc.onStuck(pos);
                stop();
                return FAILED;
            }
            freedCount++;
            repath = 0;
            stuckChecks = 0;
            nullPaths = 0;
            checkPos = npc.position();
            return MOVING;
        }
        PathNavigation nav = npc.getNavigation();
        double distSqr = npc.position().distanceToSqr(Vec3.atBottomCenterOf(pos));
        boolean sprint = !npc.isInWater() && (fast || npc.isPlayerMode() && distSqr > AUTO_SPRINT * AUTO_SPRINT && npc.getHealth() > 6.0F);
        double speed = sprint ? SPRINT : walkSpeed;
        if (npc.isSprinting() != sprint) npc.setSprinting(sprint);

        // Gerade beim Befreien: erst fertig abbauen bzw. hochbauen
        if (digging != null) {
            int r = digger().breakBlock(digging);
            if (r == BlockWorker.RUNNING) return MOVING;
            digging = null;
            repath = 0;
            checkPos = npc.position();
        }
        if (pillarAt != null) {
            if (npc.getY() >= pos.getY() - 0.2D) {
                pillarAt = null;
                repath = 0;
            } else if (npc.getY() >= pillarAt.getY() + 0.95D) {
                digger().place(pillarAt, Tunneler::isFiller, null);
                pillarAt = null;
                repath = 0;
            } else if (npc.onGround()) {
                npc.getJumpControl().jump();
            }
            return MOVING;
        }
        if (detourTicks > 0) {
            detourTicks--;
            return MOVING;
        }

        sinceRepath++;
        if (--repath <= 0 || (nav.isDone() && sinceRepath >= 10)) {
            repath = 40;
            sinceRepath = 0;
            Path path = nav.createPath(pos, accuracy);
            if (path == null) {
                if (npc.onGround() || npc.isInWater()) nullPaths++;
            } else {
                nullPaths = 0;
                nav.moveTo(path, speed);
            }
            // Spieler-Modus: Kommt die normale Wegfindung nicht ans Ziel, wird selbst geplant (mit Abbauen und Bauen)
            if (npc.isPlayerMode() && goalSpec != null && (path == null && nullPaths >= 2 || path != null && !path.canReach()
                    && npc.position().distanceToSqr(Vec3.atBottomCenterOf(pos)) > 4.0D)) {
                if (startPlanning()) return MOVING;
            }
            if (nav.isDone()) {
                // Kein Weg (mehr): die letzten Bloecke direkt ansteuern (aber nie in die Tiefe)
                Vec3 c = Vec3.atBottomCenterOf(pos);
                if (npc.position().distanceToSqr(c) < 16.0D && c.y >= npc.getY() - 1.0D) npc.getMoveControl().setWantedPosition(c.x, c.y, c.z, speed);
            }
        } else if (!nav.isDone()) {
            nav.setSpeedModifier(speed);
        }
        if (++checkTimer >= 20) {
            checkTimer = 0;
            double moved = npc.position().distanceToSqr(checkPos);
            checkPos = npc.position();
            if (moved < 0.3D || nullPaths >= 2) {
                stuckChecks++;
                if (npc.isPlayerMode() && stuckChecks >= 2 && goalSpec != null && startPlanning()) return MOVING;
                unstick(pos);
            } else if (moved > 1.0D) {
                if (stuckChecks >= 2) freedCount++;
                stuckChecks = Math.max(0, stuckChecks - 2);
            }
        }
        if (stuckChecks >= GIVE_UP || nullPaths >= 8) {
            npc.onStuck(pos);
            stop();
            return FAILED;
        }
        return MOVING;
    }

    // ------------------------------------------------------------------ Selbst planen

    private boolean startPlanning() {
        if (plansForTarget >= 3 || goalSpec == null) return false;
        plansForTarget++;
        planning = true;
        npc.getNavigation().stop();
        walker.start(goalSpec);
        return true;
    }

    private void unreachable(BlockPos pos) {
        lastUnreachable = npc.level().getGameTime();
        lastUnreachableTarget = pos.immutable();
        unreachableCount++;
        npc.onUnreachable(pos);
        stop();
    }

    // ------------------------------------------------------------------ Befreien

    private void unstick(BlockPos goal) {
        if (!(npc.level() instanceof ServerLevel level)) return;
        int stage = Math.max(stuckChecks, nullPaths);
        BlockPos feet = npc.blockPosition();
        Direction dir = directionTo(goal);
        BlockPos front = feet.relative(dir);

        // 1) Weiches Zeug sofort weg (Blaetter, hohes Gras, Ranken, Schnee, Spinnweben)
        for (BlockPos p : new BlockPos[]{front, front.above(), feet, feet.above()}) {
            BlockState s = level.getBlockState(p);
            if (soft(s)) {
                if (s.is(Blocks.COBWEB)) digging = p;
                else digger().breakInstantly(p);
                return;
            }
        }
        // 2) Springen hilft oft schon (Kante, Zaunluecke, halber Block)
        if (stage <= 1) {
            npc.getJumpControl().jump();
            return;
        }
        // 3) Im Wasser festgehangen: zum naechsten Ufer
        if (npc.isInWater()) {
            BlockPos shore = findStand(level, feet, 8);
            if (shore != null) npc.getMoveControl().setWantedPosition(shore.getX() + 0.5D, shore.getY(), shore.getZ() + 0.5D, SPRINT);
            npc.getJumpControl().jump();
            detourTicks = 20;
            return;
        }
        // 5) Seitlich ausweichen und neu versuchen
        if (stage >= 4 && stage % 2 == 0) {
            BlockPos side = findStand(level, feet.relative(dir.getClockWise(), npc.getRandom().nextBoolean() ? 2 : -2), 3);
            if (side != null) {
                npc.getNavigation().stop();
                npc.getMoveControl().setWantedPosition(side.getX() + 0.5D, side.getY(), side.getZ() + 0.5D, WALK);
                npc.getJumpControl().jump();
                detourTicks = 15;
                repath = 0;
                return;
            }
        }
        npc.getJumpControl().jump();
    }

    private Direction directionTo(BlockPos goal) {
        Path path = npc.getNavigation().getPath();
        Vec3 to;
        if (path != null && !path.isDone()) {
            Node n = path.getNextNode();
            to = new Vec3(n.x + 0.5D, n.y, n.z + 0.5D);
        } else {
            to = Vec3.atBottomCenterOf(goal);
        }
        double dx = to.x - npc.getX();
        double dz = to.z - npc.getZ();
        if (dx * dx + dz * dz < 0.01D) return npc.getDirection();
        return Direction.getNearest(dx, 0.0D, dz);
    }

    /** Blaetter (natuerliche), Gras, Blumen, Ranken, Schnee, Spinnweben - alles, was ein Spieler einfach wegschlaegt. */
    private static boolean soft(BlockState s) {
        if (s.isAir() || !s.getFluidState().isEmpty()) return false;
        if (s.is(Blocks.COBWEB)) return true;
        if (s.is(BlockTags.LEAVES)) return !s.hasProperty(LeavesBlock.PERSISTENT) || !s.getValue(LeavesBlock.PERSISTENT);
        return s.canBeReplaced() && !s.hasBlockEntity();
    }

    private boolean mayDig(ServerLevel level, BlockPos p, BlockPos feet) {
        if (p.equals(feet.below())) return false;
        BlockState s = level.getBlockState(p);
        if (s.isAir() || !s.blocksMotion()) return false;
        if (!(BlockRules.natural(level, p, s) || s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS))) return false;
        if (npc.isProtected(p)) return false;
        for (Direction d : Direction.values()) {
            if (BlockRules.isLava(level.getBlockState(p.relative(d)))) return false;
        }
        // nicht unter sich ins Leere graben
        if (p.getY() < feet.getY()) {
            BlockState below = level.getBlockState(p.below());
            if (below.isAir() || BlockRules.isFluid(below)) return false;
        }
        return true;
    }

    @Nullable
    private BlockPos findStand(ServerLevel level, BlockPos around, int r) {
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                int y = BlockRules.standY(level, around.getX() + dx, around.getZ() + dz, around.getY(), 3, 3);
                if (y == Integer.MIN_VALUE) continue;
                BlockPos p = new BlockPos(around.getX() + dx, y, around.getZ() + dz);
                if (BlockRules.isFluid(level.getBlockState(p))) continue;
                double d = p.distSqr(npc.blockPosition()) + npc.getRandom().nextDouble();
                if (d < bestD && d > 1.0D) {
                    bestD = d;
                    best = p;
                }
            }
        }
        return best;
    }

    public boolean isStuck() {
        return stuckChecks >= 3;
    }

    public void stop() {
        npc.getNavigation().stop();
        if (npc.isSprinting()) npc.setSprinting(false);
        target = null;
        stuckChecks = 0;
        nullPaths = 0;
        digging = null;
        pillarAt = null;
        detourTicks = 0;
        planning = false;
        walker.stop();
        if (digger != null) digger.reset();
    }

    public void reset() {
        target = null;
        stuckChecks = 0;
        nullPaths = 0;
        digging = null;
        pillarAt = null;
        detourTicks = 0;
    }
}
