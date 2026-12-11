package de.nacedev.npcmod.entity.goal;

import de.nacedev.npcmod.entity.NpcEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Creeper;

import java.util.EnumSet;

/**
 * Fuehrt die aktuelle Aufgabe des NPCs aus, solange er nicht kaempft oder redet.
 */
public class NpcJobGoal extends Goal {
    private final NpcEntity npc;

    public NpcJobGoal(NpcEntity npc) {
        this.npc = npc;
        // Nur MOVE: so darf der Schwimm-Goal im Wasser parallel laufen, ohne die Aufgabe zu unterbrechen
        this.setFlags(EnumSet.of(Flag.MOVE));
    }

    private boolean allowed() {
        return npc.isAlive() && npc.getTarget() == null && !npc.isTalking() && !npc.isPassenger() && !npc.isLeashed() && !npc.isFleeing();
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
        npc.lastPauseReason = reason();
        npc.npcBrain().pause();
    }

    /** Warum die Aufgabe gerade ruht (nur fuer Fehlersuche). */
    private String reason() {
        if (!npc.isAlive()) return "tot";
        LivingEntity t = npc.getTarget();
        if (t != null) return "Ziel " + EntityType.getKey(t.getType()).getPath() + " " + Math.round(Math.sqrt(npc.distanceToSqr(t))) + "m";
        if (npc.isTalking()) return "redet";
        if (npc.isPassenger()) return "faehrt mit";
        if (npc.isLeashed()) return "Leine";
        if (npc.isFleeing()) return "Rückzug";
        if (npc.isInWater()) return "Wasser";
        if (npc.isInLava()) return "Lava";
        if (!npc.level().getEntitiesOfClass(Creeper.class, npc.getBoundingBox().inflate(8.0D)).isEmpty()) return "Creeper";
        return "?";
    }
}
