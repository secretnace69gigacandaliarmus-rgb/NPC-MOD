package de.nacedev.npcmod.util;

import de.nacedev.npcmod.entity.NpcEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Bloecke abbauen und setzen wie ein Spieler: passendes Werkzeug, Abbau-Risse, Geraeusche, Drops ins Inventar.
 */
public final class BlockWorker {
    public static final int RUNNING = 0;
    public static final int DONE = 1;
    public static final int FAILED = -1;

    private final NpcEntity npc;
    @Nullable
    private BlockPos pos;
    @Nullable
    private BlockState startState;
    private int progress;
    private int needed;
    private int lastStage = -1;

    public int broken;
    public int placed;

    public BlockWorker(NpcEntity npc) {
        this.npc = npc;
    }

    private ServerLevel level() {
        return (ServerLevel) npc.level();
    }

    public boolean isBusy() {
        return pos != null;
    }

    /** Baut den Block Schritt fuer Schritt ab (jeden Tick aufrufen). */
    public int breakBlock(BlockPos p) {
        ServerLevel level = level();
        BlockState state = level.getBlockState(p);
        if (state.isAir() || (BlockRules.isFluid(state) && !state.blocksMotion())) {
            if (p.equals(pos)) reset();
            return DONE;
        }
        if (pos == null || !pos.equals(p) || startState != state) start(p, state);
        if (needed < 0) {
            reset();
            return FAILED;
        }
        npc.markWorking();
        npc.getLookControl().setLookAt(p.getX() + 0.5D, p.getY() + 0.5D, p.getZ() + 0.5D, 60.0F, 60.0F);
        progress++;
        if (progress % 4 == 1) {
            npc.swing(InteractionHand.MAIN_HAND);
            SoundType st = state.getSoundType(level, p, npc);
            level.playSound(null, p, st.getHitSound(), SoundSource.BLOCKS, (st.getVolume() + 1.0F) / 8.0F, st.getPitch() * 0.5F);
        }
        int stage = Math.min(9, progress * 10 / Math.max(1, needed));
        if (stage != lastStage) {
            level.destroyBlockProgress(npc.getId(), p, stage);
            lastStage = stage;
        }
        if (progress >= needed) {
            finish(p, state, true);
            return DONE;
        }
        return RUNNING;
    }

    private void start(BlockPos p, BlockState state) {
        reset();
        pos = p.immutable();
        startState = state;
        if (!BlockRules.breakable(level(), p, state)) {
            needed = -1;
            return;
        }
        Gear.selectTool(npc, state);
        needed = Gear.breakTicks(state, level(), p, npc.getMainHandItem());
    }

    /** Sofort abbauen (z.B. fuer umfallende Baumstaemme). */
    public void breakInstantly(BlockPos p) {
        BlockState state = level().getBlockState(p);
        if (state.isAir() || !BlockRules.breakable(level(), p, state)) return;
        finish(p, state, false);
    }

    private void finish(BlockPos p, BlockState state, boolean damageTool) {
        ServerLevel level = level();
        ItemStack tool = npc.getMainHandItem();
        List<ItemStack> drops = List.of();
        if (Gear.canHarvest(state, tool)) {
            BlockEntity be = state.hasBlockEntity() ? level.getBlockEntity(p) : null;
            drops = Block.getDrops(state, level, p, be, npc, tool);
            int fortune = EnchantmentHelper.getItemEnchantmentLevel(Enchantments.BLOCK_FORTUNE, tool);
            int silk = EnchantmentHelper.getItemEnchantmentLevel(Enchantments.SILK_TOUCH, tool);
            int xp = state.getExpDrop(level, level.random, p, fortune, silk);
            if (xp > 0) ExperienceOrb.award(level, Vec3.atCenterOf(p), xp);
        }
        level.destroyBlock(p, false, npc);
        level.destroyBlockProgress(npc.getId(), p, -1);
        for (ItemStack d : drops) give(d, p);
        if (damageTool && !tool.isEmpty() && tool.isDamageableItem() && state.getDestroySpeed(level, p) != 0.0F) {
            tool.hurtAndBreak(1, npc, e -> e.broadcastBreakEvent(EquipmentSlot.MAINHAND));
        }
        broken++;
        pos = null;
        startState = null;
        progress = 0;
        needed = 0;
        lastStage = -1;
    }

    /** Gegenstand ins Inventar, sonst fallen lassen. */
    public void give(ItemStack stack, BlockPos at) {
        ItemStack left = npc.getInventory().addItem(stack);
        if (!left.isEmpty()) Block.popResource(level(), at, left);
    }

    public void reset() {
        if (pos != null && lastStage >= 0) level().destroyBlockProgress(npc.getId(), pos, -1);
        pos = null;
        startState = null;
        progress = 0;
        needed = 0;
        lastStage = -1;
    }

    // ------------------------------------------------------------------ Setzen

    /** Kann an dieser Stelle etwas gesetzt werden (ersetzbar und nicht durch Wesen blockiert)? */
    public boolean canPlaceAt(BlockPos p, BlockState state) {
        ServerLevel level = level();
        BlockState cur = level.getBlockState(p);
        if (!cur.canBeReplaced()) return false;
        if (!state.canSurvive(level, p)) return false;
        return level.isUnobstructed(state, p, CollisionContext.empty());
    }

    /**
     * Setzt einen Block aus dem Inventar. 'item' waehlt den Gegenstand, 'stateFor' bestimmt den Blockzustand
     * (null = Standard). Gibt false zurueck, wenn nichts Passendes da ist oder der Platz belegt ist.
     */
    public boolean place(BlockPos p, Predicate<ItemStack> item, @Nullable Function<BlockItem, BlockState> stateFor) {
        int slot = Inv.findSlot(npc.getInventory(), s -> s.getItem() instanceof BlockItem && item.test(s));
        ItemStack stack;
        boolean fromHand = false;
        if (slot >= 0) {
            stack = npc.getInventory().getItem(slot);
        } else if (npc.getMainHandItem().getItem() instanceof BlockItem && item.test(npc.getMainHandItem())) {
            stack = npc.getMainHandItem();
            fromHand = true;
        } else {
            return false;
        }
        BlockItem bi = (BlockItem) stack.getItem();
        BlockState state = stateFor != null ? stateFor.apply(bi) : bi.getBlock().defaultBlockState();
        if (state == null || !canPlaceAt(p, state)) return false;
        ServerLevel level = level();
        level.setBlock(p, state, 3);
        state.getBlock().setPlacedBy(level, p, state, npc, stack);
        SoundType st = state.getSoundType(level, p, npc);
        level.playSound(null, p, st.getPlaceSound(), SoundSource.BLOCKS, (st.getVolume() + 1.0F) / 2.0F, st.getPitch() * 0.8F);
        level.gameEvent(npc, GameEvent.BLOCK_PLACE, p);
        npc.swing(InteractionHand.MAIN_HAND);
        npc.getLookControl().setLookAt(p.getX() + 0.5D, p.getY() + 0.5D, p.getZ() + 0.5D, 60.0F, 60.0F);
        npc.markWorking();
        stack.shrink(1);
        if (fromHand && stack.isEmpty()) npc.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        npc.getInventory().setChanged();
        placed++;
        npc.notePlaced(p);
        return true;
    }

    /** Setzt einen Block ohne Gegenstand (fuer Bauplaene, wenn das Material schon abgezogen wurde). */
    public void placeState(BlockPos p, BlockState state) {
        ServerLevel level = level();
        level.setBlock(p, state, 3);
        SoundType st = state.getSoundType(level, p, npc);
        level.playSound(null, p, st.getPlaceSound(), SoundSource.BLOCKS, (st.getVolume() + 1.0F) / 2.0F, st.getPitch() * 0.8F);
        level.gameEvent(npc, GameEvent.BLOCK_PLACE, p);
        npc.swing(InteractionHand.MAIN_HAND);
        npc.markWorking();
        placed++;
        npc.notePlaced(p);
    }
}
