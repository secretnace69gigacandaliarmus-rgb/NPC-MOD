package de.nacedev.npcmod.entity.job;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.util.Mover;
import net.minecraft.world.entity.item.ItemEntity;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Laeuft zu herumliegenden Gegenstaenden, die der NPC haben will (Aufheben passiert automatisch).
 */
public final class ItemCollector {
    private final NpcEntity npc;
    private final Mover mover;
    @Nullable
    private ItemEntity target;
    private int timeout;
    private final Set<UUID> ignore = new HashSet<>();

    public ItemCollector(NpcEntity npc, Mover mover) {
        this.npc = npc;
        this.mover = mover;
    }

    /** true, solange er unterwegs zu einem Gegenstand ist. */
    public boolean tick(double radius) {
        if (target != null && (!target.isAlive() || target.isRemoved() || --timeout <= 0)) {
            if (target.isAlive() && timeout <= 0) ignore.add(target.getUUID());
            target = null;
        }
        if (target == null) {
            if (npc.tickCount % 10 != 0) return false;
            target = find(radius);
            if (target == null) return false;
            timeout = 200;
        }
        int r = mover.stand(target.blockPosition(), false);
        if (r == Mover.FAILED) {
            ignore.add(target.getUUID());
            target = null;
            return false;
        }
        if (r == Mover.ARRIVED && npc.distanceToSqr(target) < 2.0D) target = null;
        npc.setStatus("Sammelt Gegenstände ein");
        return true;
    }

    @Nullable
    private ItemEntity find(double radius) {
        if (ignore.size() > 64) ignore.clear();
        List<ItemEntity> items = npc.level().getEntitiesOfClass(ItemEntity.class, npc.getBoundingBox().inflate(radius, 4.0D, radius),
                e -> e.isAlive() && !e.getItem().isEmpty() && !ignore.contains(e.getUUID()) && npc.wantsToPickUp(e.getItem()));
        ItemEntity best = null;
        double bestD = Double.MAX_VALUE;
        for (ItemEntity e : items) {
            double d = e.distanceToSqr(npc);
            if (d < bestD) {
                bestD = d;
                best = e;
            }
        }
        return best;
    }

    public void reset() {
        target = null;
    }
}
