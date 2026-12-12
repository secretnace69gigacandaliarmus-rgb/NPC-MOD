package de.nacedev.npcmod.entity.job;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.util.BlockWorker;
import de.nacedev.npcmod.util.Inv;
import de.nacedev.npcmod.util.Mover;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.AttachedStemBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.StemGrownBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.TorchflowerCropBlock;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

/**
 * Bauer: erntet reife Pflanzen im Arbeitsradius, pflanzt sofort nach und bepflanzt leeres Ackerland.
 */
public class FarmerJob extends Job {
    private static final int HARVEST = 1;
    private static final int PLANT = 2;
    private static final int BERRIES = 3;

    private final WorkSearch search;
    private final ItemCollector collector;
    private final DepositRoutine deposit;
    private final Map<BlockPos, Long> blacklist = new HashMap<>();
    @Nullable
    private BlockPos target;
    private int kind;
    @Nullable
    private Item replantSeed;
    private int idle;
    private boolean depositing;
    private boolean warned;
    public int harvested;
    public int planted;

    public FarmerJob(NpcEntity npc) {
        super(npc);
        this.collector = new ItemCollector(npc, mover);
        this.deposit = new DepositRoutine(npc, mover);
        this.search = new WorkSearch(npc, mover, 4, 4);
    }

    @Override
    public boolean wants(ItemStack s) {
        return Keep.isSeed(s) || s.is(Items.WHEAT) || s.is(Items.BEETROOT) || s.is(Items.PUMPKIN) || s.is(Items.MELON_SLICE)
                || s.is(Items.MELON) || s.is(Items.SUGAR_CANE) || s.is(Items.SWEET_BERRIES) || s.is(Items.POISONOUS_POTATO)
                || s.is(Items.NETHER_WART);
    }

    @Nullable
    private static Item seedFor(BlockState crop) {
        if (crop.is(Blocks.WHEAT)) return Items.WHEAT_SEEDS;
        if (crop.is(Blocks.CARROTS)) return Items.CARROT;
        if (crop.is(Blocks.POTATOES)) return Items.POTATO;
        if (crop.is(Blocks.BEETROOTS)) return Items.BEETROOT_SEEDS;
        if (crop.is(Blocks.NETHER_WART)) return Items.NETHER_WART;
        return null;
    }

    /** Ist an dieser Stelle etwas zu tun? */
    private int workAt(ServerLevel level, BlockPos pos, BlockState s) {
        if (blacklist.containsKey(pos)) return 0;
        if (s.getBlock() instanceof CropBlock crop && !(crop instanceof TorchflowerCropBlock)) {
            return crop.isMaxAge(s) ? HARVEST : 0;
        }
        if (s.getBlock() instanceof NetherWartBlock) return s.getValue(NetherWartBlock.AGE) >= 3 ? HARVEST : 0;
        if (s.getBlock() instanceof SweetBerryBushBlock) return s.getValue(SweetBerryBushBlock.AGE) >= 3 ? BERRIES : 0;
        if (s.getBlock() instanceof StemGrownBlock) {
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockState n = level.getBlockState(pos.relative(d));
                if (n.getBlock() instanceof AttachedStemBlock && n.getValue(AttachedStemBlock.FACING) == d.getOpposite()) return HARVEST;
            }
            return 0;
        }
        if (s.is(Blocks.SUGAR_CANE)) {
            return level.getBlockState(pos.below()).is(Blocks.SUGAR_CANE) && !level.getBlockState(pos.below(2)).is(Blocks.SUGAR_CANE) ? HARVEST : 0;
        }
        if (s.getBlock() instanceof FarmBlock && level.getBlockState(pos.above()).isAir() && hasSeedFor(Blocks.FARMLAND)) return PLANT;
        if (s.is(Blocks.SOUL_SAND) && level.getBlockState(pos.above()).isAir() && Inv.count(npc.getInventory(), i -> i.is(Items.NETHER_WART)) > 0
                && isFarmedSoulSand(level, pos)) {
            return PLANT;
        }
        return 0;
    }

    /** Seelensand nur bepflanzen, wenn daneben schon Netherwarzen wachsen (also ein Feld ist). */
    private boolean isFarmedSoulSand(ServerLevel level, BlockPos pos) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (level.getBlockState(pos.relative(d).above()).is(Blocks.NETHER_WART)) return true;
        }
        return false;
    }

    private boolean hasSeedFor(Block soil) {
        return Inv.findSlot(npc.getInventory(), s -> Keep.isSeed(s) && !s.is(Items.NETHER_WART)) >= 0;
    }

    @Override
    public void tick() {
        if (depositing) {
            int r = deposit.tick(home(), 10, Keep::farmer, Keep::isSeed, 32);
            if (r == DepositRoutine.RUNNING) return;
            depositing = false;
            if (r == DepositRoutine.NO_CHEST && Inv.freeSlots(npc.getInventory()) == 0 && !warned) {
                npc.say("Mein Inventar ist voll! Stell mir eine Kiste neben meine Heimat.");
                warned = true;
                idle = 200;
            }
            return;
        }
        if (target != null) {
            tickTarget();
            return;
        }
        if (idle > 0) {
            idle--;
            if (!collector.tick(8.0D)) status("Wartet auf reife Pflanzen");
            return;
        }
        if (Inv.freeSlots(npc.getInventory()) <= 2) {
            depositing = true;
            deposit.begin();
            return;
        }
        if (collector.tick(8.0D)) return;
        long now = level().getGameTime();
        blacklist.values().removeIf(t -> now - t > 2400L);
        BlockPos p = search.step((lvl, pos, st) -> workAt(lvl, pos, st) > 0, 128, "Zieht weiter und sucht Felder");
        if (p != null) {
            kind = workAt(level(), p, level().getBlockState(p));
            target = p;
            warned = false;
            return;
        }
        if (search.exhausted()) {
            // Nichts zu tun: Ernte wegbringen, dann an der Heimat warten
            if (Inv.count(npc.getInventory(), s -> wants(s) && !Keep.isSeed(s)) >= 16 && !warned) {
                depositing = true;
                deposit.begin();
                warned = true;
                return;
            }
            idle = search.roaming() ? 600 : 100;
            idleAtHome("Wartet auf reife Pflanzen");
        }
    }

    private void tickTarget() {
        ServerLevel level = level();
        BlockPos t = target;
        if (t == null) return;
        BlockState s = level.getBlockState(t);
        if (kind != PLANT && workAt(level, t, s) == 0) {
            target = null;
            return;
        }
        status(kind == PLANT ? "Pflanzt an" : "Erntet");
        int r = mover.near(t, 3.5D, fast());
        if (r == Mover.FAILED) {
            blacklist.put(t, level.getGameTime());
            target = null;
            return;
        }
        if (r != Mover.ARRIVED) return;

        if (kind == BERRIES) {
            int count = 1 + level.random.nextInt(2) + 1;
            worker.give(new ItemStack(Items.SWEET_BERRIES, count), t);
            level.playSound(null, t, SoundEvents.SWEET_BERRY_BUSH_PICK_BERRIES, SoundSource.BLOCKS, 1.0F, 0.8F + level.random.nextFloat() * 0.4F);
            level.setBlock(t, s.setValue(SweetBerryBushBlock.AGE, 1), 2);
            npc.swing(InteractionHand.MAIN_HAND);
            harvested++;
            target = null;
            return;
        }
        if (kind == PLANT) {
            plant(t.above(), level.getBlockState(t).is(Blocks.SOUL_SAND));
            target = null;
            return;
        }
        // Ernten
        if (replantSeed == null) replantSeed = seedFor(s);
        boolean isCrop = s.getBlock() instanceof CropBlock || s.getBlock() instanceof NetherWartBlock;
        int br = worker.breakBlock(t);
        if (br == BlockWorker.RUNNING) return;
        if (br == BlockWorker.DONE) {
            harvested++;
            if (isCrop) replant(t, replantSeed);
        } else {
            blacklist.put(t, level.getGameTime());
        }
        replantSeed = null;
        target = null;
    }

    private void replant(BlockPos pos, @Nullable Item seed) {
        if (seed == null || !(seed instanceof BlockItem bi)) return;
        if (worker.place(pos, s -> s.is(seed), b -> bi.getBlock().defaultBlockState())) planted++;
    }

    private void plant(BlockPos pos, boolean soulSand) {
        if (soulSand) {
            if (worker.place(pos, s -> s.is(Items.NETHER_WART), null)) planted++;
            return;
        }
        // Haeufigstes Saatgut zuerst
        Item best = null;
        int bestCount = 0;
        for (Item seed : new Item[]{Items.WHEAT_SEEDS, Items.CARROT, Items.POTATO, Items.BEETROOT_SEEDS}) {
            int c = Inv.count(npc.getInventory(), s -> s.is(seed));
            if (c > bestCount) {
                bestCount = c;
                best = seed;
            }
        }
        if (best != null) replant(pos, best);
    }

    @Override
    public void pause() {
        super.pause();
        collector.reset();
    }

    @Override
    public void reset() {
        target = null;
        blacklist.clear();
        depositing = false;
    }

    @Override
    public String describe() {
        return "Geerntet: " + harvested + " · gepflanzt: " + planted;
    }

    @Override
    public void save(CompoundTag t) {
        t.putInt("Harvested", harvested);
        t.putInt("Planted", planted);
    }

    @Override
    public void load(CompoundTag t) {
        harvested = t.getInt("Harvested");
        planted = t.getInt("Planted");
    }
}
