package de.nacedev.npcmod.entity.job;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.util.BlockWorker;
import de.nacedev.npcmod.util.Mover;
import de.nacedev.npcmod.util.NpcChat;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Basis fuer alle Aufgaben. Wird nur auf dem Server und nur ausserhalb von Kampf und Gespraech getickt.
 */
public abstract class Job {
    protected final NpcEntity npc;
    protected final Mover mover;
    protected final BlockWorker worker;

    protected Job(NpcEntity npc) {
        this.npc = npc;
        this.mover = new Mover(npc);
        this.worker = new BlockWorker(npc);
    }

    public abstract void tick();

    /** Kampf oder Gespraech unterbricht die Aufgabe. */
    public void pause() {
        mover.stop();
        worker.reset();
    }

    public void stop() {
        pause();
    }

    public void onSettingsChanged() {
    }

    public boolean wants(ItemStack stack) {
        return false;
    }

    public void onPlayerInteract(ServerPlayer player) {
        NpcChat.greet(npc, player);
    }

    public void onHurtByPlayer(Player player) {
    }

    public void onChat(ServerPlayer player, String message) {
        NpcChat.reply(npc, player, message);
    }

    /** Fortschritt/Zustand fuer den Editor. */
    public String describe() {
        return npc.getStatus();
    }

    /** Zustand zuruecksetzen (z.B. "Fortschritt zuruecksetzen" im Editor oder nach einem Fehler). */
    public void reset() {
    }

    public void save(CompoundTag t) {
    }

    public void load(CompoundTag t) {
    }

    protected ServerLevel level() {
        return (ServerLevel) npc.level();
    }

    protected BlockPos home() {
        return npc.getHome();
    }

    protected boolean fast() {
        return npc.settings.sprint;
    }

    protected void status(String s) {
        npc.setStatus(s);
    }

    /** Geht zur Heimat und steht dort in seiner Blickrichtung. */
    protected void idleAtHome(String statusText) {
        status(statusText);
        int r = mover.stand(home(), false);
        if (r != Mover.MOVING) faceHomeDirection();
    }

    protected void faceHomeDirection() {
        if (npc.level().getNearestPlayer(npc, 6.0D) != null && npc.settings.lookAtPlayers) return;
        float yaw = npc.getHomeYaw();
        double x = npc.getX() - Mth.sin(yaw * Mth.DEG_TO_RAD) * 4.0D;
        double z = npc.getZ() + Mth.cos(yaw * Mth.DEG_TO_RAD) * 4.0D;
        npc.getLookControl().setLookAt(x, npc.getEyeY(), z, 10.0F, 10.0F);
    }

    protected boolean nearHome(double dist) {
        return npc.blockPosition().distSqr(home()) <= dist * dist;
    }
}
