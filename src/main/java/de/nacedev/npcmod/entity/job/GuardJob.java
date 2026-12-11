package de.nacedev.npcmod.entity.job;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.util.Mover;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/** Bewacht die Heimat: geht kleine Runden und kehrt nach Kaempfen zurueck. Monster werden ueber die Zielauswahl angegriffen. */
public class GuardJob extends Job {
    @Nullable
    private BlockPos goal;
    private int wait = 100;

    public GuardJob(NpcEntity npc) {
        super(npc);
    }

    @Override
    public void tick() {
        status("Hält Wache");
        if (goal == null) {
            if (!nearHome(6)) {
                goal = home();
            } else if (--wait <= 0) {
                npc.restrictTo(home(), 6);
                Vec3 v = LandRandomPos.getPos(npc, 5, 3);
                npc.clearRestriction();
                goal = v != null ? BlockPos.containing(v) : home();
            } else {
                faceHomeDirection();
                return;
            }
        }
        int r = mover.stand(goal, false, Mover.STROLL);
        if (r != Mover.MOVING) {
            goal = null;
            wait = 100 + npc.getRandom().nextInt(200);
        }
    }
}
