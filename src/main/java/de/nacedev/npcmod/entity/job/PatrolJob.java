package de.nacedev.npcmod.entity.job;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.entity.NpcPath;
import de.nacedev.npcmod.util.Mover;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

import java.util.List;

/** Laeuft die selbst gesetzten Wegpunkte ab: Schleife, hin und zurueck oder einmal. */
public class PatrolJob extends Job {
    private int index;
    private int dir = 1;
    private int waitTicks;
    private boolean finished;
    private int fails;
    private int lastSize = -1;
    private long lastHash;

    /** Fuer Tests: wie viele Wegpunkte schon erreicht wurden. */
    public int reached;

    public PatrolJob(NpcEntity npc) {
        super(npc);
    }

    @Override
    public void tick() {
        NpcPath path = npc.settings.path;
        List<BlockPos> pts = path.points;
        checkPathChanged(pts);
        if (pts.isEmpty()) {
            idleAtHome("Kein Pfad gesetzt");
            return;
        }
        if (index < 0 || index >= pts.size()) index = 0;
        if (finished) {
            status("Am Ziel angekommen");
            int r = mover.stand(pts.get(pts.size() - 1), false);
            if (r != Mover.MOVING) faceHomeDirection();
            return;
        }
        if (waitTicks > 0) {
            waitTicks--;
            status("Wartet am Wegpunkt " + (index + 1));
            return;
        }
        BlockPos target = pts.get(index);
        status("Läuft Pfad (" + (index + 1) + "/" + pts.size() + ")");
        int r = mover.stand(target, fast());
        if (r == Mover.ARRIVED) {
            reached++;
            fails = 0;
            waitTicks = path.waitSeconds * 20;
            advance(path);
        } else if (r == Mover.FAILED) {
            if (++fails >= 2) {
                // Nicht erreichbar: zum naechsten Punkt
                fails = 0;
                advance(path);
            }
        }
    }

    private void advance(NpcPath path) {
        int n = path.points.size();
        if (n <= 1) {
            finished = path.mode == NpcPath.Mode.ONCE;
            return;
        }
        switch (path.mode) {
            case LOOP -> index = (index + 1) % n;
            case PINGPONG -> {
                if (index + dir >= n || index + dir < 0) dir = -dir;
                index += dir;
            }
            case ONCE -> {
                if (index + 1 >= n) finished = true;
                else index++;
            }
        }
    }

    private void checkPathChanged(List<BlockPos> pts) {
        long h = 17;
        for (BlockPos p : pts) h = h * 31 + p.asLong();
        if (pts.size() != lastSize || h != lastHash) {
            if (lastSize >= 0) {
                // Neuer Pfad: beim naechstgelegenen Punkt weitermachen
                index = nearestIndex(pts);
                finished = false;
                dir = 1;
                waitTicks = 0;
            }
            lastSize = pts.size();
            lastHash = h;
        }
    }

    private int nearestIndex(List<BlockPos> pts) {
        int best = 0;
        double bestD = Double.MAX_VALUE;
        for (int i = 0; i < pts.size(); i++) {
            double d = pts.get(i).distToCenterSqr(npc.position());
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }
        return best;
    }

    @Override
    public void onSettingsChanged() {
        if (npc.settings.path.mode != NpcPath.Mode.ONCE) finished = false;
    }

    @Override
    public void reset() {
        index = 0;
        dir = 1;
        finished = false;
        waitTicks = 0;
    }

    @Override
    public void save(CompoundTag t) {
        t.putInt("Index", index);
        t.putInt("Dir", dir);
        t.putBoolean("Finished", finished);
    }

    @Override
    public void load(CompoundTag t) {
        index = t.getInt("Index");
        dir = t.getInt("Dir") == -1 ? -1 : 1;
        finished = t.getBoolean("Finished");
    }
}
