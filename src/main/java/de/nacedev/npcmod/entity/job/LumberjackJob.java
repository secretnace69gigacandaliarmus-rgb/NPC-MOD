package de.nacedev.npcmod.entity.job;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.util.Inv;
import de.nacedev.npcmod.util.Mover;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Holzfaeller: sucht Baeume im Arbeitsradius, faellt sie, sammelt Setzlinge/Aepfel und pflanzt nach.
 */
public class LumberjackJob extends Job {
    private final AreaScanner scanner = new AreaScanner();
    private final TreeCutter cutter;
    private final ItemCollector collector;
    private final DepositRoutine deposit;
    private final List<BlockPos> replant = new ArrayList<>();
    private final Map<BlockPos, Long> blacklist = new HashMap<>();
    @Nullable
    private Item lastSapling;
    private int idleTimer;
    private boolean depositing;
    private boolean noChestWarned;

    public LumberjackJob(NpcEntity npc) {
        super(npc);
        this.cutter = new TreeCutter(npc, mover, worker);
        this.collector = new ItemCollector(npc, mover);
        this.deposit = new DepositRoutine(npc, mover);
    }

    public int treesFelled() {
        return cutter.treesFelled;
    }

    @Override
    public boolean wants(ItemStack s) {
        return s.is(ItemTags.LOGS) || s.is(ItemTags.SAPLINGS) || s.is(Items.MANGROVE_PROPAGULE) || s.is(Items.APPLE) || s.is(Items.STICK);
    }

    @Override
    public void tick() {
        if (depositing) {
            int r = deposit.tick(home(), 10, Keep::lumberjack, s -> s.is(ItemTags.AXES), 1);
            if (r == DepositRoutine.RUNNING) return;
            depositing = false;
            if (r == DepositRoutine.NO_CHEST && Inv.freeSlots(npc.getInventory()) == 0) {
                if (!noChestWarned) {
                    npc.say("Mein Inventar ist voll! Stell mir eine Kiste neben meine Heimat.");
                    noChestWarned = true;
                }
                idleTimer = 200;
            }
            return;
        }
        if (cutter.active()) {
            int r = cutter.tick();
            if (r == TreeCutter.DONE) {
                replant.addAll(cutter.replantSpots());
                if (cutter.sapling() != null) lastSapling = cutter.sapling();
                idleTimer = 20;
            } else if (r == TreeCutter.FAILED) {
                if (cutter.lastBase() != null) blacklist.put(cutter.lastBase(), level().getGameTime());
            }
            return;
        }
        if (idleTimer > 0) {
            idleTimer--;
            if (!collector.tick(10.0D)) status("Pause");
            return;
        }
        // Volles Inventar? Erst einlagern
        if (Inv.freeSlots(npc.getInventory()) <= 2) {
            depositing = true;
            deposit.begin();
            return;
        }
        if (tickReplant()) return;
        if (collector.tick(10.0D)) return;

        if (!scanner.active()) scanner.start(home(), npc.settings.radius, 6, 20);
        long now = level().getGameTime();
        blacklist.values().removeIf(t -> now - t > 6000L);
        BlockPos base = scanner.step(level(), (lvl, pos, st) -> !blacklist.containsKey(pos) && TreeCutter.isTreeBase(lvl, pos, st), 96);
        if (base != null) {
            noChestWarned = false;
            cutter.begin(base);
            scanner.stop();
            return;
        }
        if (!scanner.active()) {
            // Keine Baeume: Sachen wegbringen und an der Heimat warten
            if (Inv.count(npc.getInventory(), s -> s.is(ItemTags.LOGS)) > 0 && !noChestWarned) {
                depositing = true;
                deposit.begin();
                noChestWarned = true;
                return;
            }
            idleTimer = 100;
            idleAtHome("Keine Bäume in der Nähe");
        }
    }

    private boolean tickReplant() {
        while (!replant.isEmpty()) {
            BlockPos spot = replant.get(0);
            if (!level().getBlockState(spot).isAir() || !level().getBlockState(spot.below()).is(BlockTags.DIRT)) {
                replant.remove(0);
                continue;
            }
            Item want = lastSapling;
            int slot = Inv.findSlot(npc.getInventory(), s -> want != null ? s.is(want) : s.is(ItemTags.SAPLINGS));
            if (slot < 0) slot = Inv.findSlot(npc.getInventory(), s -> s.is(ItemTags.SAPLINGS) || s.is(Items.MANGROVE_PROPAGULE));
            if (slot < 0) return false; // erst Setzlinge sammeln
            Item sap = npc.getInventory().getItem(slot).getItem();
            status("Pflanzt einen Setzling");
            int r = mover.near(spot, 4.0D, false);
            if (r == Mover.FAILED) {
                replant.remove(0);
                return true;
            }
            if (r == Mover.ARRIVED) {
                if (!(sap instanceof BlockItem bi) || !worker.place(spot, s -> s.is(sap), b -> bi.getBlock().defaultBlockState())) {
                    // Passt nicht (z.B. falscher Boden): anderen Setzling probieren wir nicht
                }
                replant.remove(0);
            }
            return true;
        }
        return false;
    }

    @Override
    public void pause() {
        super.pause();
        collector.reset();
    }

    @Override
    public void reset() {
        cutter.cancel();
        replant.clear();
        blacklist.clear();
        depositing = false;
    }

    @Override
    public String describe() {
        return "Gefällte Bäume: " + cutter.treesFelled + (replant.isEmpty() ? "" : " · nachzupflanzen: " + replant.size());
    }

    @Override
    public void save(CompoundTag t) {
        long[] arr = new long[replant.size()];
        for (int i = 0; i < arr.length; i++) arr[i] = replant.get(i).asLong();
        t.put("Replant", new LongArrayTag(arr));
        t.putInt("Trees", cutter.treesFelled);
    }

    @Override
    public void load(CompoundTag t) {
        replant.clear();
        for (long l : t.getLongArray("Replant")) replant.add(BlockPos.of(l));
        cutter.treesFelled = t.getInt("Trees");
    }
}
