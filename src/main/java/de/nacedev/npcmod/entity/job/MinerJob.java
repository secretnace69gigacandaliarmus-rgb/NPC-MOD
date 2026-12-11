package de.nacedev.npcmod.entity.job;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.util.Inv;
import de.nacedev.npcmod.util.Mover;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Bergmann: graebt ab der Heimat eine Treppe bis zur Ziel-Hoehe und dann einen Stollen mit allen Erzen.
 * Ist das Inventar voll oder die Spitzhacke kaputt, geht er zurueck, lagert in die Kiste und holt Nachschub.
 */
public class MinerJob extends Job {
    private static final int SETUP = 0, GO = 1, DIG = 2, RETURN = 3, DEPOSIT = 4, IDLE = 5;

    private final Tunneler tun;
    private final DepositRoutine deposit;
    private int phase = SETUP;
    private int trailIdx;
    private int idleTimer;
    private int fails;
    private boolean finished;
    private String idleReason = "";

    public MinerJob(NpcEntity npc) {
        super(npc);
        this.tun = new Tunneler(npc, mover, worker);
        this.deposit = new DepositRoutine(npc, mover);
    }

    public Tunneler tunneler() {
        return tun;
    }

    public static boolean isJunk(ItemStack s) {
        return s.is(Items.DIRT) || s.is(Items.GRAVEL) || s.is(Items.GRANITE) || s.is(Items.DIORITE) || s.is(Items.ANDESITE)
                || s.is(Items.TUFF) || s.is(Items.NETHERRACK) || s.is(Items.CALCITE) || s.is(Items.SMOOTH_BASALT);
    }

    @Override
    public boolean wants(ItemStack s) {
        return !isJunk(s);
    }

    private boolean hasPickaxe() {
        return Inv.hasAll(npc, s -> s.is(ItemTags.PICKAXES));
    }

    @Override
    public void tick() {
        switch (phase) {
            case SETUP -> {
                if (!tun.started()) {
                    Direction d = Direction.fromYRot(npc.getHomeYaw());
                    tun.begin(home(), d, npc.settings.mineY);
                }
                if (!hasPickaxe()) {
                    startReturn("Braucht eine Spitzhacke");
                    return;
                }
                phase = GO;
                trailIdx = 0;
            }
            case GO -> {
                if (trailIdx >= tun.trail.size()) {
                    phase = DIG;
                    return;
                }
                status("Geht zur Mine");
                BlockPos t = tun.trail.get(trailIdx);
                int r = mover.stand(t, fast());
                if (r == Mover.ARRIVED) {
                    trailIdx++;
                    fails = 0;
                } else if (r == Mover.FAILED) {
                    if (++fails >= 2) {
                        npc.moveTo(t.getX() + 0.5D, t.getY(), t.getZ() + 0.5D, npc.getYRot(), npc.getXRot());
                        fails = 0;
                        trailIdx++;
                    }
                }
            }
            case DIG -> {
                if (Inv.freeSlots(npc.getInventory()) <= 1) {
                    dropJunk();
                    if (Inv.freeSlots(npc.getInventory()) <= 1) {
                        startReturn("Inventar voll");
                        return;
                    }
                }
                if (tun.trailFull()) {
                    finished = true;
                    npc.say("Mein Stollen ist lang genug. Ich bin fertig!");
                    startReturn("Stollen fertig");
                    return;
                }
                int r = tun.tick();
                if (r == Tunneler.NEED_TOOL) {
                    npc.say("Meine Spitzhacke ist kaputt. Ich hole eine neue.");
                    startReturn("Braucht eine Spitzhacke");
                } else if (r == Tunneler.BLOCKED) {
                    finished = true;
                    npc.say("Hier komme ich nicht weiter. Ich gehe nach Hause.");
                    startReturn("Kommt nicht weiter");
                }
            }
            case RETURN -> {
                status("Geht nach Hause");
                if (trailIdx < 0) {
                    int r = mover.stand(home(), fast());
                    if (r != Mover.MOVING) {
                        phase = DEPOSIT;
                        deposit.begin();
                    }
                    return;
                }
                BlockPos t = tun.trail.get(Math.min(trailIdx, tun.trail.size() - 1));
                int r = mover.stand(t, fast());
                if (r == Mover.ARRIVED) {
                    trailIdx--;
                    fails = 0;
                } else if (r == Mover.FAILED) {
                    if (++fails >= 2) {
                        npc.moveTo(t.getX() + 0.5D, t.getY(), t.getZ() + 0.5D, npc.getYRot(), npc.getXRot());
                        fails = 0;
                        trailIdx--;
                    }
                }
            }
            case DEPOSIT -> {
                int r = deposit.tick(home(), 10, Keep::miner,
                        s -> s.is(ItemTags.PICKAXES) || s.is(Items.TORCH) || s.isEdible(), 16);
                if (r == DepositRoutine.RUNNING) return;
                if (!finished && hasPickaxe()) {
                    phase = GO;
                    trailIdx = 0;
                } else {
                    phase = IDLE;
                    idleTimer = 200;
                    if (!hasPickaxe()) {
                        idleReason = "Braucht eine Spitzhacke";
                        npc.say("Ich brauche eine Spitzhacke! Leg mir eine in mein Inventar oder in die Kiste.");
                    }
                }
            }
            default -> {
                idleAtHome(idleReason);
                if (--idleTimer <= 0) {
                    idleTimer = 200;
                    if (!finished) {
                        if (hasPickaxe()) {
                            phase = GO;
                            trailIdx = 0;
                        } else {
                            phase = DEPOSIT;
                            deposit.begin();
                        }
                    }
                }
            }
        }
    }

    private void startReturn(String reason) {
        idleReason = reason;
        tun.interrupt();
        phase = RETURN;
        trailIdx = tun.trail.size() - 1;
        fails = 0;
    }

    private void dropJunk() {
        SimpleContainer inv = npc.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty() && isJunk(s)) {
                ItemEntity e = npc.spawnAtLocation(inv.removeItemNoUpdate(i));
                if (e != null) e.setPickUpDelay(100);
            }
        }
        inv.setChanged();
    }

    @Override
    public void pause() {
        super.pause();
        tun.interrupt();
    }

    @Override
    public void onSettingsChanged() {
        if (tun.started() && tun.targetY != npc.settings.mineY) tun.retarget(npc.settings.mineY);
    }

    @Override
    public void reset() {
        tun.cursor = null;
        tun.trail.clear();
        finished = false;
        phase = SETUP;
    }

    @Override
    public String describe() {
        if (!tun.started()) return "Noch nicht angefangen";
        return "Gegraben: " + tun.dug + " Blöcke · Erze: " + tun.oresMined + " · Tiefe: Y " + tun.cursor.getY()
                + (finished ? " · fertig" : "");
    }

    @Override
    public void save(CompoundTag t) {
        CompoundTag tt = new CompoundTag();
        tun.save(tt);
        t.put("Tunnel", tt);
        t.putBoolean("Finished", finished);
    }

    @Override
    public void load(CompoundTag t) {
        tun.load(t.getCompound("Tunnel"));
        finished = t.getBoolean("Finished");
        phase = SETUP;
    }
}
