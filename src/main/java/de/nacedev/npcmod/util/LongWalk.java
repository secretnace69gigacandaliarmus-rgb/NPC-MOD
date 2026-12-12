package de.nacedev.npcmod.util;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.entity.job.Tunneler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * Weite Strecken wie ein Spieler: in Etappen von Wegpunkt zu Wegpunkt laufen. Kommt er so nicht weiter
 * (Berge, Schluchten, Hoehlen, Netherrack), graebt er sich in gerader Linie durch - mit Treppen nach oben
 * oder unten, Bloecken ueber Loechern und Abstand zu Lava. Danach versucht er es wieder zu Fuss.
 */
public final class LongWalk {
    public static final int MOVING = 0;
    public static final int ARRIVED = 1;
    public static final int FAILED = -1;

    private final NpcEntity npc;
    private final Mover mover;
    private final BlockWorker worker;
    @Nullable
    private BlockPos goal;
    private int arrive;
    private int vertical = 4;
    @Nullable
    private BlockPos waypoint;
    private int walkFails;
    private boolean tunnel;
    private int tunnelSteps;
    private int blocked;
    @Nullable
    private BlockPos next;
    @Nullable
    private Direction tunnelDir;
    private int moveTicks;
    private int checkTimer;
    private double bestDist = Double.MAX_VALUE;
    private int noProgress;
    /** Darf er graben? (z.B. nicht in fremden Staedten) */
    public boolean mayDig = true;

    public LongWalk(NpcEntity npc, Mover mover, BlockWorker worker) {
        this.npc = npc;
        this.mover = mover;
        this.worker = worker;
    }

    public void setGoal(BlockPos goal, int arrive) {
        setGoal(goal, arrive, 4);
    }

    public void setGoal(BlockPos goal, int arrive, int vertical) {
        if (goal.equals(this.goal)) return;
        this.goal = goal.immutable();
        this.arrive = arrive;
        this.vertical = vertical;
        waypoint = null;
        walkFails = 0;
        tunnel = false;
        next = null;
        blocked = 0;
        bestDist = Double.MAX_VALUE;
        noProgress = 0;
    }

    @Nullable
    public BlockPos goal() {
        return goal;
    }

    public boolean tunneling() {
        return tunnel;
    }

    private double hDist() {
        double dx = goal.getX() + 0.5D - npc.getX(), dz = goal.getZ() + 0.5D - npc.getZ();
        return Math.sqrt(dx * dx + dz * dz);
    }

    public int tick() {
        if (goal == null) return FAILED;
        double h = hDist();
        int dy = goal.getY() - npc.getBlockY();
        if (h <= arrive && Math.abs(dy) <= vertical) {
            mover.stop();
            return ARRIVED;
        }
        if (++checkTimer >= 200) {
            checkTimer = 0;
            double d = h + Math.abs(dy);
            if (d < bestDist - 2.0D) {
                bestDist = d;
                noProgress = 0;
            } else if (++noProgress >= 3) {
                // Seit 30 Sekunden nicht naeher gekommen: Taktik wechseln
                noProgress = 0;
                if (tunnel && blocked > 6) return FAILED;
                tunnel = !tunnel && mayDig;
                waypoint = null;
                next = null;
            }
        }
        return tunnel ? tunnel(h, dy) : walk(h, dy);
    }

    private int walk(double h, int dy) {
        if (waypoint == null) {
            waypoint = pickWaypoint(h);
            if (waypoint == null) {
                if (!mayDig) return FAILED;
                tunnel = true;
                tunnelSteps = 0;
                return MOVING;
            }
        }
        int r = mover.stand(waypoint, false);
        if (r == Mover.ARRIVED) {
            waypoint = null;
            walkFails = 0;
        } else if (r == Mover.FAILED) {
            waypoint = null;
            if (++walkFails >= 3) {
                if (!mayDig) return FAILED;
                tunnel = true;
                tunnelSteps = 0;
            }
        }
        return MOVING;
    }

    @Nullable
    private BlockPos pickWaypoint(double h) {
        ServerLevel level = (ServerLevel) npc.level();
        double dx = goal.getX() + 0.5D - npc.getX(), dz = goal.getZ() + 0.5D - npc.getZ();
        double len = Math.max(0.001D, Math.sqrt(dx * dx + dz * dz));
        dx /= len;
        dz /= len;
        double dist = Math.min(h, 14.0D);
        int baseY = npc.getBlockY();
        int towards = Integer.compare(goal.getY(), baseY);
        long now = level.getGameTime();
        for (int a : new int[]{0, 25, -25, 50, -50, 80, -80}) {
            double rad = Math.toRadians(a + npc.getRandom().nextInt(7) - 3);
            double rx = dx * Math.cos(rad) - dz * Math.sin(rad), rz = dx * Math.sin(rad) + dz * Math.cos(rad);
            int x = (int) Math.floor(npc.getX() + rx * dist), z = (int) Math.floor(npc.getZ() + rz * dist);
            if (!level.hasChunk(x >> 4, z >> 4)) continue;
            int y = BlockRules.standY(level, x, z, baseY + towards * 3, 8, 8);
            if (y == Integer.MIN_VALUE) continue;
            BlockPos p = new BlockPos(x, y, z);
            if (BlockRules.isFluid(level.getBlockState(p)) || BlockRules.isFluid(level.getBlockState(p.below()))) continue;
            if (npc.places().isBad(p, level.dimension(), now, 3)) continue;
            return p;
        }
        return null;
    }

    private Direction dirTowards() {
        double dx = goal.getX() + 0.5D - npc.getX(), dz = goal.getZ() + 0.5D - npc.getZ();
        if (Math.abs(dx) < 1.0D && Math.abs(dz) < 1.0D) return npc.getDirection();
        return Math.abs(dx) >= Math.abs(dz) ? (dx > 0 ? Direction.EAST : Direction.WEST) : (dz > 0 ? Direction.SOUTH : Direction.NORTH);
    }

    private int tunnel(double h, int dy) {
        ServerLevel level = (ServerLevel) npc.level();
        BlockPos feet = npc.blockPosition();
        if (next == null) {
            Direction d = tunnelDir != null && blocked > 0 ? tunnelDir : dirTowards();
            boolean flat = h <= arrive + 1;
            BlockPos n = flat ? feet : feet.relative(d);
            if (dy > 1) n = n.above();
            else if (dy < -1) n = n.below();
            if (n.equals(feet)) {
                n = dy > 0 ? feet.above() : feet.below();
            }
            if (lavaNear(level, n) || lavaNear(level, n.above())) {
                blocked++;
                // Lava: zur Seite ausweichen (abwechselnd links/rechts), notfalls eine Etage hoeher
                tunnelDir = (blocked % 2 == 0 ? d.getClockWise() : d.getCounterClockWise());
                if (blocked % 4 == 3) n = feet.above().relative(tunnelDir);
                else return blocked > 12 ? FAILED : MOVING;
                if (lavaNear(level, n) || lavaNear(level, n.above())) return blocked > 12 ? FAILED : MOVING;
            }
            next = n;
            moveTicks = 0;
        }
        // Platz schaffen (Fuesse, Kopf, beim Treppensteigen auch darueber)
        BlockPos[] clear = next.getY() > feet.getY() ? new BlockPos[]{feet.above(2), next, next.above()}
                : next.getY() < feet.getY() ? new BlockPos[]{next.above(2), next.above(), next} : new BlockPos[]{next.above(), next};
        for (BlockPos p : clear) {
            BlockState s = level.getBlockState(p);
            if (s.isAir() || (!s.blocksMotion() && s.getFluidState().isEmpty())) continue;
            if (BlockRules.isFluid(s) && !s.blocksMotion()) {
                if (BlockRules.isLava(s)) {
                    next = null;
                    blocked++;
                    return MOVING;
                }
                continue;
            }
            if (!BlockRules.breakable(level, p, s) || npc.isProtected(p) || npc.recentlyPlaced(p)) {
                next = null;
                tunnelDir = dirTowards().getClockWise();
                blocked++;
                return blocked > 12 ? FAILED : MOVING;
            }
            int r = worker.breakBlock(p);
            if (r == BlockWorker.RUNNING) return MOVING;
            if (r == BlockWorker.FAILED) {
                next = null;
                blocked++;
                return blocked > 12 ? FAILED : MOVING;
            }
        }
        // Boden unter dem naechsten Schritt (ueber Loechern, Wasser oder dem Nichts eine Bruecke bauen)
        BlockPos floor = next.below();
        if (!BlockRules.solidGround(level, floor) && !floor.equals(feet)) {
            if (!worker.place(floor, Tunneler::isFiller, null)) {
                if (Inv.count(npc.getInventory(), Tunneler::isFiller) == 0 && level.getBlockState(floor).isAir()
                        && level.getBlockState(floor.below()).isAir()) {
                    // Keine Bloecke fuer eine Bruecke: lieber wieder zu Fuss versuchen
                    next = null;
                    tunnel = false;
                    blocked++;
                    return blocked > 12 ? FAILED : MOVING;
                }
            }
        }
        Vec3 c = Vec3.atBottomCenterOf(next);
        npc.getMoveControl().setWantedPosition(c.x, c.y, c.z, Mover.WALK);
        if (next.getY() > feet.getY() && npc.onGround()) npc.getJumpControl().jump();
        if (npc.blockPosition().equals(next) && npc.position().distanceToSqr(c) < 0.3D) {
            next = null;
            blocked = Math.max(0, blocked - 1);
            tunnelDir = null;
            if (++tunnelSteps >= 20) {
                tunnel = false;
                walkFails = 0;
            }
        } else if (++moveTicks > 60) {
            next = null;
            blocked++;
        }
        return MOVING;
    }

    private static boolean lavaNear(ServerLevel level, BlockPos p) {
        for (Direction d : Direction.values()) {
            if (BlockRules.isLava(level.getBlockState(p.relative(d)))) return true;
        }
        return BlockRules.isLava(level.getBlockState(p));
    }

    public void stop() {
        mover.stop();
        next = null;
        waypoint = null;
    }

    public String debug() {
        return (tunnel ? "gräbt" : "läuft") + " → " + (goal == null ? "-" : goal.toShortString()) + " blockiert " + blocked;
    }
}
