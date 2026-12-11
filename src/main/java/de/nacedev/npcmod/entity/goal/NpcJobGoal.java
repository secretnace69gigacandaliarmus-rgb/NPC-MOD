package de.nacedev.npcmod.entity.goal;

import de.nacedev.npcmod.entity.NpcEntity;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;

/**
 * Fuehrt die aktuelle Aufgabe des NPCs aus, solange er nicht kaempft oder redet.
 */
public class NpcJobGoal extends Goal {
    private final NpcEntity npc;

    public NpcJobGoal(NpcEntity npc) {
        this.npc = npc;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.JUMP));
    }

    private boolean allowed() {
        return npc.isAlive() && npc.getTarget() == null && !npc.isTalking() && !npc.isPassenger() && !npc.isLeashed();
    }

    @Override
    public boolean canUse() {
        return allowed();
    }

    @Override
    public boolean canContinueToUse() {
        return allowed();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        try {
            npc.npcBrain().tick();
        } catch (RuntimeException e) {
            npc.npcBrain().onError(e);
        }
    }

    @Override
    public void stop() {
        npc.npcBrain().pause();
    }
}
