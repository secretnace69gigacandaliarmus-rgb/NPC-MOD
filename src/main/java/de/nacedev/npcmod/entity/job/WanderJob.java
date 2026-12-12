package de.nacedev.npcmod.entity.job;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.util.Mover;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/** Laeuft zufaellig im Arbeitsradius um die Heimat herum. */
public class WanderJob extends Job {
    @Nullable
    private BlockPos goal;
    private int wait;

    public WanderJob(NpcEntity npc) {
        super(npc);
    }

    @Override
    public void tick() {
        status("");
        int radius = npc.settings.radius;
        boolean free = npc.settings.unlimited();
        if (free) npc.clearRestriction();
        else npc.restrictTo(home(), radius);
        if (goal == null) {
            if (wait > 0) {
                wait--;
                return;
            }
            // Ausserhalb des Radius? Erst zurueck Richtung Heimat (unbegrenzt: einfach weiter, wohin er will)
            if (!free && !nearHome(radius + 2)) {
                goal = home();
            } else {
                Vec3 v = LandRandomPos.getPos(npc, free ? 12 : Math.min(12, radius), 5);
                if (v == null) {
                    wait = 40;
                    return;
                }
                goal = BlockPos.containing(v);
            }
        }
        int r = mover.stand(goal, fast(), Mover.STROLL);
        if (r != Mover.MOVING) {
            goal = null;
            wait = 60 + npc.getRandom().nextInt(140);
        }
    }

    @Override
    public void stop() {
        super.stop();
        npc.clearRestriction();
    }
}
