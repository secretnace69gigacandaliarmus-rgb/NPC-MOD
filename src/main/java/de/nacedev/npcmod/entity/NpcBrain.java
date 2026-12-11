package de.nacedev.npcmod.entity;

import de.nacedev.npcmod.NpcMod;
import de.nacedev.npcmod.entity.job.Job;
import de.nacedev.npcmod.entity.job.Jobs;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/**
 * Verwaltet die aktuelle Aufgabe (Job) eines NPCs und deren gespeicherten Zustand.
 */
public final class NpcBrain {
    private final NpcEntity npc;
    @Nullable
    private Job job;
    private NpcJob jobType = NpcJob.STAND;
    @Nullable
    private CompoundTag pendingData;
    @Nullable
    private NpcJob pendingType;
    private int errors;

    public NpcBrain(NpcEntity npc) {
        this.npc = npc;
    }

    public Job job() {
        NpcJob wanted = npc.settings.job;
        if (job == null || jobType != wanted) {
            if (job != null) job.stop();
            jobType = wanted;
            job = Jobs.create(wanted, npc);
            if (pendingData != null && pendingType == wanted) {
                try {
                    job.load(pendingData);
                } catch (RuntimeException e) {
                    NpcMod.LOGGER.warn("NPC-Aufgabe konnte nicht geladen werden", e);
                }
            }
            pendingData = null;
            pendingType = null;
        }
        return job;
    }

    public void tick() {
        job().tick();
    }

    public void pause() {
        if (job != null) job.pause();
    }

    public void onError(RuntimeException e) {
        if (errors++ < 5) NpcMod.LOGGER.error("Fehler in der NPC-KI ({}): ", npc.settings.job.id(), e);
        if (job != null) {
            try {
                job.pause();
                job.reset();
            } catch (RuntimeException ignored) {
            }
        }
    }

    public int errorCount() {
        return errors;
    }

    public boolean wants(ItemStack stack) {
        return job().wants(stack);
    }

    public void onSettingsChanged() {
        if (job != null) {
            if (jobType != npc.settings.job) {
                job.stop();
                job = null;
            } else {
                job.onSettingsChanged();
            }
        }
    }

    public void onPlayerInteract(ServerPlayer player) {
        job().onPlayerInteract(player);
    }

    public void onHurtByPlayer(Player player) {
        job().onHurtByPlayer(player);
    }

    public void onChat(ServerPlayer player, String message) {
        job().onChat(player, message);
    }

    public String describe() {
        return job().describe();
    }

    public void resetProgress() {
        job().reset();
    }

    public void save(CompoundTag t) {
        if (job != null) {
            t.putString("Job", jobType.id());
            CompoundTag d = new CompoundTag();
            job.save(d);
            t.put("Data", d);
        } else if (pendingData != null && pendingType != null) {
            t.putString("Job", pendingType.id());
            t.put("Data", pendingData);
        }
    }

    public void load(CompoundTag t) {
        if (t.contains("Job")) {
            pendingType = NpcJob.byId(t.getString("Job"));
            pendingData = t.getCompound("Data");
            job = null;
        }
    }
}
