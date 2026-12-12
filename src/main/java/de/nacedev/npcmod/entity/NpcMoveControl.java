package de.nacedev.npcmod.entity;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.MoveControl;

/** Wie die normale Steuerung, nur kann man beim Seitwaerts-/Rueckwaertslaufen das Tempo waehlen (fuer den Kampf). */
public class NpcMoveControl extends MoveControl {
    public NpcMoveControl(Mob mob) {
        super(mob);
    }

    public void strafe(float forward, float right, double speed) {
        super.strafe(forward, right);
        this.speedModifier = speed;
    }
}
