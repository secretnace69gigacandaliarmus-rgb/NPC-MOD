package de.nacedev.npcmod.entity.job;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.util.Mover;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;

/** Folgt dem Besitzer. Ist er zu weit weg, teleportiert sich der NPC wie ein Hund zu ihm. */
public class FollowJob extends Job {
    private int teleportCooldown;

    public FollowJob(NpcEntity npc) {
        super(npc);
    }

    @Override
    public void tick() {
        Player owner = npc.getOwnerPlayer();
        if (owner == null || owner.isSpectator()) {
            idleAtHome("Wartet auf seinen Besitzer");
            return;
        }
        status("Folgt " + owner.getGameProfile().getName());
        double d2 = npc.distanceToSqr(owner);
        if (teleportCooldown > 0) teleportCooldown--;
        if (d2 > 24.0D * 24.0D) {
            if (teleportCooldown <= 0) {
                teleportCooldown = 40;
                if (teleportNear(owner)) return;
            }
        }
        if (d2 > 9.0D) {
            int r = mover.around(owner.blockPosition(), 2.5D, d2 > 100.0D);
            if (r == Mover.FAILED && teleportCooldown <= 0 && d2 > 64.0D) {
                teleportCooldown = 40;
                teleportNear(owner);
            }
        } else {
            mover.stop();
            if (npc.settings.lookAtPlayers) npc.getLookControl().setLookAt(owner, 10.0F, 10.0F);
        }
    }

    private boolean teleportNear(Player owner) {
        BlockPos base = owner.blockPosition();
        for (int i = 0; i < 12; i++) {
            int dx = npc.getRandom().nextInt(7) - 3;
            int dy = npc.getRandom().nextInt(3) - 1;
            int dz = npc.getRandom().nextInt(7) - 3;
            if (Math.abs(dx) < 2 && Math.abs(dz) < 2) continue;
            BlockPos p = base.offset(dx, dy, dz);
            if (canTeleportTo(p)) {
                npc.moveTo(p.getX() + 0.5D, p.getY(), p.getZ() + 0.5D, npc.getYRot(), npc.getXRot());
                npc.getNavigation().stop();
                return true;
            }
        }
        return false;
    }

    private boolean canTeleportTo(BlockPos pos) {
        BlockPathTypes type = WalkNodeEvaluator.getBlockPathTypeStatic(npc.level(), pos.mutable());
        if (type != BlockPathTypes.WALKABLE) return false;
        if (npc.level().getBlockState(pos.below()).getBlock() instanceof LeavesBlock) return false;
        BlockPos d = pos.subtract(npc.blockPosition());
        return npc.level().noCollision(npc, npc.getBoundingBox().move(d));
    }
}
