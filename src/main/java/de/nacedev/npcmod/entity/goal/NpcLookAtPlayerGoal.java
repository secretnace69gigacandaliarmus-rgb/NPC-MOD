package de.nacedev.npcmod.entity.goal;

import de.nacedev.npcmod.entity.NpcEntity;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.player.Player;

/**
 * Schaut Spieler an, wenn der NPC gerade nichts zu tun hat.
 */
public class NpcLookAtPlayerGoal extends LookAtPlayerGoal {
    private final NpcEntity npc;

    public NpcLookAtPlayerGoal(NpcEntity npc) {
        super(npc, Player.class, 8.0F, 0.05F);
        this.npc = npc;
    }

    @Override
    public boolean canUse() {
        return npc.settings.lookAtPlayers && !npc.isWorking() && !npc.isTalking() && super.canUse();
    }

    @Override
    public boolean canContinueToUse() {
        return npc.settings.lookAtPlayers && !npc.isWorking() && super.canContinueToUse();
    }
}
