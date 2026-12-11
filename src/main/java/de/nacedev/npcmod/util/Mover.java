package de.nacedev.npcmod.util;

import de.nacedev.npcmod.entity.NpcEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * Laufen mit der normalen Wegfindung (inklusive Tueren), mit Erkennung, wenn der NPC feststeckt.
 */
public final class Mover {
    public static final int MOVING = 0;
    public static final int ARRIVED = 1;
    public static final int FAILED = -1;

    /** Geschwindigkeits-Faktoren (Attribut 0.5): gehen ~4,3 Bloecke/s, rennen ~5,6 Bloecke/s, schlendern ~2,2 Bloecke/s. */
    public static final double WALK = 0.85D;
    public static final double SPRINT = 0.75D;
    public static final double STROLL = 0.6D;

    private final NpcEntity npc;
    @Nullable
    private BlockPos target;
    private int repath;
    private int checkTimer;
    private Vec3 checkPos = Vec3.ZERO;
    private int stuckChecks;
    private int nullPaths;
    private int sinceRepath;

    public Mover(NpcEntity npc) {
        this.npc = npc;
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
        return drive(pos, Math.max(0, (int) dist - 1), fast, WALK);
    }

    private int drive(BlockPos pos, int accuracy, boolean fast, double walkSpeed) {
        if (!pos.equals(target)) {
            target = pos.immutable();
            repath = 0;
            sinceRepath = 10;
            stuckChecks = 0;
            checkTimer = 0;
            nullPaths = 0;
            checkPos = npc.position();
        }
        PathNavigation nav = npc.getNavigation();
        double speed = fast ? SPRINT : walkSpeed;
        if (npc.isSprinting() != fast) npc.setSprinting(fast);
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
            if (nav.isDone()) {
                // Kein Weg (mehr): die letzten Bloecke direkt ansteuern (aber nie in die Tiefe)
                Vec3 c = Vec3.atBottomCenterOf(pos);
                if (npc.position().distanceToSqr(c) < 16.0D && c.y >= npc.getY() - 1.0D) npc.getMoveControl().setWantedPosition(c.x, c.y, c.z, speed);
            }
        }
        if (++checkTimer >= 40) {
            checkTimer = 0;
            if (npc.position().distanceToSqr(checkPos) < 0.36D) stuckChecks++;
            else stuckChecks = 0;
            checkPos = npc.position();
        }
        if (stuckChecks >= 4 || nullPaths >= 6) {
            stop();
            return FAILED;
        }
        return MOVING;
    }

    public boolean isStuck() {
        return stuckChecks >= 2;
    }

    public void stop() {
        npc.getNavigation().stop();
        if (npc.isSprinting()) npc.setSprinting(false);
        target = null;
        stuckChecks = 0;
        nullPaths = 0;
    }

    public void reset() {
        target = null;
        stuckChecks = 0;
        nullPaths = 0;
    }
}
