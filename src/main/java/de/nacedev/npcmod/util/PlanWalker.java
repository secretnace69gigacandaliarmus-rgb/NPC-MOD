package de.nacedev.npcmod.util;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.entity.job.Tunneler;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Fuehrt einen Plan der {@link BlockPlanner}-Wegplanung aus: erst abbauen, was im Weg ist, dann setzen, was fehlt
 * (Bruecke, Hochbauen), dann den Schritt machen. Passt etwas nicht mehr (Block ist nachgerutscht, ein Tier steht
 * im Weg), wird neu geplant.
 */
public final class PlanWalker {
    public static final int MOVING = 0;
    public static final int ARRIVED = 1;
    public static final int FAILED = -1;
    public static final int UNREACHABLE = -2;

    private final NpcEntity npc;
    private final BlockWorker worker;
    @Nullable
    private BlockPlanner.Goal goal;
    @Nullable
    private BlockPlanner planner;
    private List<BlockPlanner.Move> moves = List.of();
    private int index;
    private int breakIndex;
    private int ticks;
    private int replans;
    private boolean placedPillar;
    /** Statistik fuer die Anzeige. */
    public int plansMade;
    public int blocksBroken;
    public int blocksPlaced;

    public PlanWalker(NpcEntity npc) {
        this.npc = npc;
        this.worker = new BlockWorker(npc);
    }

    public void start(BlockPlanner.Goal goal) {
        this.goal = goal;
        this.replans = 0;
        plan();
    }

    private void plan() {
        planner = new BlockPlanner(npc, goal, 7000);
        moves = List.of();
        index = 0;
        breakIndex = 0;
        ticks = 0;
        plansMade++;
    }

    public boolean active() {
        return goal != null;
    }

    public void stop() {
        goal = null;
        planner = null;
        moves = List.of();
        worker.reset();
    }

    public int tick() {
        if (goal == null) return FAILED;
        if (planner != null) {
            int st = planner.step(1500);
            if (st == BlockPlanner.SEARCHING) {
                npc.getNavigation().stop();
                return MOVING;
            }
            moves = planner.moves();
            planner = null;
            if (st == BlockPlanner.UNREACHABLE && moves.isEmpty()) return UNREACHABLE;
            if (moves.isEmpty()) return st == BlockPlanner.FOUND ? ARRIVED : UNREACHABLE;
            index = 0;
            breakIndex = 0;
            ticks = 0;
        }
        if (index >= moves.size()) {
            BlockPos f = npc.blockPosition();
            if (goal.reached(f.getX(), f.getY(), f.getZ())) return ARRIVED;
            return replan();
        }
        BlockPlanner.Move m = moves.get(index);
        ServerLevel level = (ServerLevel) npc.level();
        if (++ticks > 200) return replan();
        // 1) Abbauen, was im Weg ist
        while (breakIndex < m.breaks().size()) {
            BlockPos b = m.breaks().get(breakIndex);
            BlockState s = level.getBlockState(b);
            if (s.getCollisionShape(level, b).isEmpty() && !s.is(net.minecraft.world.level.block.Blocks.COBWEB)) {
                breakIndex++;
                continue;
            }
            npc.getNavigation().stop();
            int r = worker.breakBlock(b);
            if (r == BlockWorker.RUNNING) return MOVING;
            if (r == BlockWorker.FAILED) return replan();
            blocksBroken++;
            breakIndex++;
        }
        // Tueren und Tore auf dem Weg oeffnen
        openDoor(level, m.to());
        openDoor(level, m.to().above());
        // 2) Setzen, was fehlt
        if (m.place() != null && !placedPillar) {
            BlockPos p = m.place();
            if (m.kind() == BlockPlanner.Kind.PILLAR) {
                if (npc.onGround()) {
                    npc.getJumpControl().jump();
                    return MOVING;
                }
                if (npc.getY() < p.getY() + 0.95D) return MOVING;
                if (!worker.place(p, Tunneler::isFiller, null)) return replan();
                blocksPlaced++;
                placedPillar = true;
            } else if (level.getBlockState(p).getCollisionShape(level, p).isEmpty()) {
                npc.getNavigation().stop();
                if (!worker.place(p, Tunneler::isFiller, null)) {
                    if (ticks > 40) return replan();
                    return MOVING;
                }
                blocksPlaced++;
            }
        }
        // 3) Den Schritt machen
        BlockPos to = m.to();
        Vec3 c = Vec3.atBottomCenterOf(to);
        double dx = c.x - npc.getX(), dz = c.z - npc.getZ();
        boolean there = npc.blockPosition().equals(to) && dx * dx + dz * dz < 0.12D || dx * dx + dz * dz < 0.05D && Math.abs(npc.getY() - to.getY()) < 0.6D;
        if (there && (npc.onGround() || npc.isInWater())) {
            index++;
            breakIndex = 0;
            ticks = 0;
            placedPillar = false;
            return MOVING;
        }
        if (m.kind() == BlockPlanner.Kind.PILLAR) {
            // Nach dem Setzen landet er von selbst oben
            if (npc.onGround() && npc.getBlockY() >= to.getY()) {
                index++;
                breakIndex = 0;
                ticks = 0;
                placedPillar = false;
            }
            return MOVING;
        }
        npc.getNavigation().stop();
        npc.getMoveControl().setWantedPosition(c.x, c.y, c.z, Mover.WALK);
        if ((to.getY() > npc.getBlockY() || m.kind() == BlockPlanner.Kind.SWIM) && (npc.onGround() || npc.isInWater())
                && dx * dx + dz * dz < 2.0D) {
            npc.getJumpControl().jump();
        }
        return MOVING;
    }

    private void openDoor(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        if (s.getBlock() instanceof DoorBlock door && !s.getValue(DoorBlock.OPEN)) {
            door.setOpen(npc, level, s, p, true);
        } else if (s.getBlock() instanceof FenceGateBlock && !s.getValue(FenceGateBlock.OPEN)) {
            level.setBlock(p, s.setValue(FenceGateBlock.OPEN, true), 10);
        }
    }

    private int replan() {
        if (++replans > 4) return FAILED;
        worker.reset();
        placedPillar = false;
        plan();
        return MOVING;
    }

    public String debug() {
        if (goal == null) return "-";
        if (planner != null) return "plant (" + planner.expanded() + " Knoten)";
        return "Schritt " + Math.min(index + 1, moves.size()) + "/" + moves.size() + (index < moves.size() ? " " + moves.get(index).kind() : "")
                + " Neuplanungen " + replans;
    }
}
