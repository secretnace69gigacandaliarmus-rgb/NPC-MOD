package de.nacedev.npcmod.entity.goal;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.util.Gear;
import de.nacedev.npcmod.util.Inv;
import de.nacedev.npcmod.util.Mover;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;

import java.util.EnumSet;

/**
 * Kaempfen wie ein Spieler: mit der besten Waffe zuschlagen (Abklingzeit wie die Waffe),
 * mit dem Bogen aus der Ferne schiessen und mit dem Schild blocken.
 */
public class NpcCombatGoal extends Goal {
    private final NpcEntity npc;
    private int cooldown;
    private int repath;
    private int lostSight;

    public NpcCombatGoal(NpcEntity npc) {
        this.npc = npc;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        LivingEntity t = npc.getTarget();
        return t != null && t.isAlive() && !npc.isTalking() && !npc.isFleeing() && !npc.isChild() && valid(t);
    }

    @Override
    public boolean canContinueToUse() {
        LivingEntity t = npc.getTarget();
        return t != null && t.isAlive() && valid(t) && !npc.isFleeing() && npc.distanceToSqr(t) < 48.0D * 48.0D && lostSight < 200;
    }

    private static boolean valid(LivingEntity t) {
        return !(t instanceof Player p) || (!p.isCreative() && !p.isSpectator());
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        repath = 0;
        lostSight = 0;
        npc.setAggressive(true);
        Gear.holdWeapon(npc);
    }

    @Override
    public void stop() {
        npc.getNavigation().stop();
        if (npc.isUsingItem()) npc.stopUsingItem();
        npc.setSprinting(false);
        npc.setAggressive(false);
        LivingEntity t = npc.getTarget();
        if (t == null || !t.isAlive() || !valid(t) || lostSight >= 200) npc.setTarget(null);
    }

    @Override
    public void tick() {
        LivingEntity t = npc.getTarget();
        if (t == null) return;
        npc.getLookControl().setLookAt(t, 30.0F, 30.0F);
        double d2 = npc.distanceToSqr(t);
        boolean see = npc.getSensing().hasLineOfSight(t);
        lostSight = see ? 0 : lostSight + 1;
        if (cooldown > 0) cooldown--;

        boolean melee = Gear.weaponScore(bestMelee()) > 0.0D;
        boolean bow = Gear.hasBowAndArrows(npc);
        if (bow && (d2 > 36.0D || !melee)) tickBow(t, d2, see);
        else tickMelee(t, d2, see);
    }

    private ItemStack bestMelee() {
        ItemStack best = npc.getMainHandItem();
        double score = Gear.weaponScore(best);
        for (int i = 0; i < npc.getInventory().getContainerSize(); i++) {
            ItemStack s = npc.getInventory().getItem(i);
            double sc = Gear.weaponScore(s);
            if (sc > score) {
                score = sc;
                best = s;
            }
        }
        return best;
    }

    private void tickMelee(LivingEntity t, double d2, boolean see) {
        if (npc.isUsingItem() && npc.getUseItem().getItem() instanceof BowItem) npc.stopUsingItem();
        if (npc.tickCount % 10 == 0 || npc.getMainHandItem().getItem() instanceof BowItem) Gear.holdWeapon(npc);
        boolean far = d2 > 25.0D;
        if (--repath <= 0) {
            repath = 4 + npc.getRandom().nextInt(6) + (d2 > 1024.0D ? 10 : 0);
            npc.setSprinting(far);
            npc.getNavigation().moveTo(t, far ? Mover.SPRINT : Mover.WALK);
        }
        double reach = 6.25D + t.getBbWidth();
        boolean shield = npc.getOffhandItem().getItem() instanceof ShieldItem;
        if (d2 <= reach && see && cooldown <= 0) {
            if (npc.isUsingItem()) npc.stopUsingItem();
            npc.doHurtTarget(t);
            cooldown = attackCooldown();
        } else if (shield && d2 < 16.0D && cooldown > 4 && !npc.isUsingItem()) {
            npc.startUsingItem(InteractionHand.OFF_HAND);
        } else if (shield && npc.isUsingItem() && cooldown <= 2) {
            npc.stopUsingItem();
        }
    }

    private int attackCooldown() {
        double speed = Math.max(0.5D, npc.getAttributeValue(Attributes.ATTACK_SPEED));
        return Math.max(8, (int) Math.ceil(20.0D / speed));
    }

    private void tickBow(LivingEntity t, double d2, boolean see) {
        if (!(npc.getMainHandItem().getItem() instanceof BowItem)) {
            if (npc.isUsingItem()) npc.stopUsingItem();
            Gear.holdBest(npc, s -> s.getItem() instanceof BowItem ? 1.0D + EnchantmentHelper.getItemEnchantmentLevel(Enchantments.POWER_ARROWS, s) : 0.0D);
        }
        if (d2 > 225.0D || !see) {
            if (--repath <= 0) {
                repath = 10;
                npc.getNavigation().moveTo(t, Mover.WALK);
            }
        } else {
            npc.getNavigation().stop();
        }
        if (!(npc.getMainHandItem().getItem() instanceof BowItem)) return;
        if (see) {
            if (!npc.isUsingItem()) {
                if (cooldown <= 0) npc.startUsingItem(InteractionHand.MAIN_HAND);
            } else if (npc.getTicksUsingItem() >= 20) {
                int used = npc.getTicksUsingItem();
                npc.stopUsingItem();
                shoot(t, BowItem.getPowerForTime(used));
                cooldown = 10;
            }
        } else if (npc.isUsingItem() && lostSight > 60) {
            npc.stopUsingItem();
        }
    }

    private void shoot(LivingEntity t, float power) {
        ItemStack bow = npc.getMainHandItem();
        boolean infinite = EnchantmentHelper.getItemEnchantmentLevel(Enchantments.INFINITY_ARROWS, bow) > 0;
        int slot = Inv.findSlot(npc.getInventory(), s -> s.getItem() instanceof ArrowItem);
        ItemStack arrowStack = slot >= 0 ? npc.getInventory().getItem(slot) : new ItemStack(Items.ARROW);
        if (slot < 0 && !infinite) return;
        AbstractArrow arrow = ProjectileUtil.getMobArrow(npc, arrowStack, power);
        double dx = t.getX() - npc.getX();
        double dy = t.getY(0.3333333333333333D) - arrow.getY();
        double dz = t.getZ() - npc.getZ();
        double dh = Math.sqrt(dx * dx + dz * dz);
        arrow.shoot(dx, dy + dh * 0.2D, dz, 1.0F + power * 1.6F, 4.0F);
        arrow.pickup = infinite && arrowStack.is(Items.ARROW) ? AbstractArrow.Pickup.CREATIVE_ONLY : AbstractArrow.Pickup.ALLOWED;
        npc.playSound(SoundEvents.ARROW_SHOOT, 1.0F, 1.0F / (npc.getRandom().nextFloat() * 0.4F + 0.8F));
        npc.level().addFreshEntity(arrow);
        if (!(infinite && arrowStack.is(Items.ARROW)) && slot >= 0) {
            arrowStack.shrink(1);
            npc.getInventory().setChanged();
        }
        bow.hurtAndBreak(1, npc, e -> e.broadcastBreakEvent(EquipmentSlot.MAINHAND));
    }
}
