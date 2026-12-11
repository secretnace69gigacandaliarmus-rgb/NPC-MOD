package de.nacedev.npcmod.entity.job;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.util.Mover;
import de.nacedev.npcmod.util.Storage;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/**
 * Zur naechsten Kiste bei der Heimat gehen, Deckel oeffnen, einlagern (und ggf. etwas herausnehmen).
 */
public final class DepositRoutine {
    public static final int RUNNING = 0;
    public static final int DONE = 1;
    public static final int NO_CHEST = -1;

    private final NpcEntity npc;
    private final Mover mover;
    @Nullable
    private BlockPos chest;
    private int phase;
    private int timer;
    public int lastDeposited;
    public int lastTaken;

    public DepositRoutine(NpcEntity npc, Mover mover) {
        this.npc = npc;
        this.mover = mover;
    }

    public void begin() {
        phase = 0;
        chest = null;
        timer = 0;
    }

    public boolean active() {
        return phase > 0;
    }

    @Nullable
    public BlockPos chest() {
        return chest;
    }

    public int tick(BlockPos center, int radius, ToIntFunction<ItemStack> keep, @Nullable Predicate<ItemStack> take, int takeMax) {
        ServerLevel level = (ServerLevel) npc.level();
        if (phase == 0) {
            chest = Storage.findContainer(level, center, radius);
            if (chest == null) return NO_CHEST;
            phase = 1;
        }
        if (chest == null || Storage.containerAt(level, chest) == null) {
            phase = 0;
            return NO_CHEST;
        }
        if (phase == 1) {
            npc.setStatus("Bringt Sachen zur Kiste");
            int r = mover.near(chest, 3.0D, false);
            if (r == Mover.FAILED) {
                phase = 0;
                return NO_CHEST;
            }
            if (r == Mover.ARRIVED) {
                Storage.setOpen(level, chest, true);
                timer = 0;
                phase = 2;
            }
            return RUNNING;
        }
        npc.markWorking();
        npc.getLookControl().setLookAt(chest.getX() + 0.5D, chest.getY() + 0.5D, chest.getZ() + 0.5D, 30.0F, 30.0F);
        timer++;
        if (timer == 10) {
            Container c = Storage.containerAt(level, chest);
            if (c != null) {
                lastDeposited = Storage.deposit(npc, c, keep);
                lastTaken = take != null ? Storage.take(npc, c, take, takeMax) : 0;
            }
        }
        if (timer >= 24) {
            Storage.setOpen(level, chest, false);
            phase = 0;
            return DONE;
        }
        return RUNNING;
    }
}
