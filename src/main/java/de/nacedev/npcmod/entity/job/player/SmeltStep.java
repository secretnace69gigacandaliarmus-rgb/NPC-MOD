package de.nacedev.npcmod.entity.job.player;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.util.Inv;
import de.nacedev.npcmod.util.Mover;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.FurnaceBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.ForgeHooks;

import javax.annotation.Nullable;
import java.util.function.Predicate;

/**
 * Schmelzen in einem echten Ofen: Rohstoffe und Brennstoff einlegen, warten, Ergebnis herausnehmen.
 */
final class SmeltStep implements Step {
    private final PlayerJob job;
    private final NpcEntity npc;
    private final Predicate<ItemStack> input;
    private final String title;
    @Nullable
    private BlockPos furnace;
    private int phase;
    private int timer;
    private int waitLimit;
    int produced;

    SmeltStep(PlayerJob job, Predicate<ItemStack> input, String title) {
        this.job = job;
        this.npc = job.npc();
        this.input = input;
        this.title = title;
    }

    @Override
    public String name() {
        return "Schmilzt " + title;
    }

    @Nullable
    private AbstractFurnaceBlockEntity furnaceEntity(ServerLevel level) {
        if (furnace == null) return null;
        BlockEntity be = level.getBlockEntity(furnace);
        return be instanceof AbstractFurnaceBlockEntity f ? f : null;
    }

    static boolean isFuel(ItemStack s) {
        return s.is(ItemTags.COALS) || s.is(ItemTags.LOGS) || s.is(ItemTags.PLANKS);
    }

    @Override
    public int tick() {
        ServerLevel level = (ServerLevel) npc.level();
        npc.setStatus(name());
        switch (phase) {
            case 0 -> {
                if (job.baseFurnace != null && level.getBlockEntity(job.baseFurnace) instanceof AbstractFurnaceBlockEntity
                        && job.baseFurnace.distSqr(npc.blockPosition()) < 48 * 48) {
                    furnace = job.baseFurnace;
                } else {
                    furnace = findNear(level);
                    if (furnace == null) furnace = place(level);
                    if (furnace == null) return FAILED;
                    if (job.isNearBase(furnace, 12)) job.baseFurnace = furnace;
                }
                phase = 1;
                return RUNNING;
            }
            case 1 -> {
                int r = job.mover().near(furnace, 3.5D, false);
                if (r == Mover.FAILED) return FAILED;
                if (r == Mover.ARRIVED) phase = 2;
                return RUNNING;
            }
            case 2 -> {
                AbstractFurnaceBlockEntity f = furnaceEntity(level);
                if (f == null) return FAILED;
                load(f);
                phase = 3;
                timer = 0;
                return RUNNING;
            }
            default -> {
                AbstractFurnaceBlockEntity f = furnaceEntity(level);
                if (f == null) return produced > 0 ? DONE : FAILED;
                npc.markWorking();
                npc.getLookControl().setLookAt(furnace.getX() + 0.5D, furnace.getY() + 0.5D, furnace.getZ() + 0.5D);
                if (npc.distanceToSqr(furnace.getX() + 0.5D, furnace.getY(), furnace.getZ() + 0.5D) > 16.0D) {
                    job.mover().near(furnace, 3.5D, false);
                }
                if (++timer % 20 != 0) return RUNNING;
                collect(f);
                ItemStack in = f.getItem(0);
                ItemStack fuel = f.getItem(1);
                boolean burning = level.getBlockState(furnace).getOptionalValue(FurnaceBlock.LIT).orElse(false);
                if (in.isEmpty() && f.getItem(2).isEmpty()) return DONE;
                if (!in.isEmpty() && fuel.isEmpty() && !burning) {
                    if (!addFuel(f, in.getCount())) {
                        // Kein Brennstoff mehr: Rest wieder mitnehmen
                        ItemStack back = f.removeItemNoUpdate(0);
                        npc.getInventory().addItem(back);
                        return produced > 0 ? DONE : FAILED;
                    }
                }
                if (timer > waitLimit) return produced > 0 ? DONE : FAILED;
                return RUNNING;
            }
        }
    }

    private void load(AbstractFurnaceBlockEntity f) {
        Container c = f;
        ItemStack cur = c.getItem(0);
        int slot = Inv.findSlot(npc.getInventory(), s -> input.test(s) && (cur.isEmpty() || ItemStack.isSameItemSameTags(cur, s)));
        if (slot >= 0) {
            ItemStack s = npc.getInventory().getItem(slot);
            int room = cur.isEmpty() ? 64 : 64 - cur.getCount();
            int n = Math.min(room, s.getCount());
            if (n > 0) {
                ItemStack put = s.split(n);
                if (cur.isEmpty()) c.setItem(0, put);
                else cur.grow(put.getCount());
                if (s.isEmpty()) npc.getInventory().setItem(slot, ItemStack.EMPTY);
            }
        }
        int count = c.getItem(0).getCount();
        if (c.getItem(1).isEmpty()) addFuel(f, count);
        npc.swing(InteractionHand.MAIN_HAND);
        c.setChanged();
        npc.getInventory().setChanged();
        waitLimit = 220 * Math.max(1, count) + 200;
    }

    private boolean addFuel(AbstractFurnaceBlockEntity f, int items) {
        // Kohle zuerst, dann Bretter, zuletzt Staemme (die braucht man eher fuer Bretter)
        int slot = Inv.findSlot(npc.getInventory(), s -> s.is(ItemTags.COALS));
        if (slot < 0) slot = Inv.findSlot(npc.getInventory(), s -> s.is(ItemTags.PLANKS));
        if (slot < 0) slot = Inv.findSlot(npc.getInventory(), s -> s.is(ItemTags.LOGS) && !input.test(s));
        if (slot < 0) return false;
        ItemStack s = npc.getInventory().getItem(slot);
        int burn = Math.max(1, ForgeHooks.getBurnTime(s, RecipeType.SMELTING));
        int need = Math.max(1, (int) Math.ceil(items * 200.0D / burn));
        ItemStack put = s.split(Math.min(need, s.getCount()));
        if (s.isEmpty()) npc.getInventory().setItem(slot, ItemStack.EMPTY);
        ItemStack cur = f.getItem(1);
        if (cur.isEmpty()) f.setItem(1, put);
        else if (ItemStack.isSameItemSameTags(cur, put)) cur.grow(put.getCount());
        else npc.getInventory().addItem(put);
        f.setChanged();
        return true;
    }

    private void collect(AbstractFurnaceBlockEntity f) {
        ItemStack out = f.getItem(2);
        if (out.isEmpty()) return;
        int n = out.getCount();
        ItemStack left = npc.getInventory().addItem(out.copy());
        int taken = n - left.getCount();
        if (taken > 0) {
            out.shrink(taken);
            produced += taken;
            f.setChanged();
            npc.swing(InteractionHand.MAIN_HAND);
            if (taken > 0 && produced == taken) job.onSmelted(out.isEmpty() ? left : out, taken);
        }
    }

    @Nullable
    private BlockPos findNear(ServerLevel level) {
        BlockPos c = npc.blockPosition();
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-8, -3, -8), c.offset(8, 3, 8))) {
            if (level.getBlockEntity(p) instanceof AbstractFurnaceBlockEntity) return p.immutable();
        }
        return null;
    }

    @Nullable
    private BlockPos place(ServerLevel level) {
        if (Inv.count(npc.getInventory(), s -> s.is(Items.FURNACE)) == 0) return null;
        BlockPos c = npc.blockPosition();
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos p = c.relative(d, 2);
            if (level.getBlockState(p).canBeReplaced() && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)
                    && job.worker().place(p, s -> s.is(Items.FURNACE),
                    bi -> bi.getBlock().defaultBlockState().setValue(FurnaceBlock.FACING, d.getOpposite()))) {
                return p;
            }
        }
        return null;
    }
}
