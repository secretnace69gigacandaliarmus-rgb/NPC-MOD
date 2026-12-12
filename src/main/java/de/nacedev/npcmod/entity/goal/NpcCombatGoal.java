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
import de.nacedev.npcmod.ai.CombatBrain;
import de.nacedev.npcmod.ai.SharedBrains;
import de.nacedev.npcmod.entity.NpcMoveControl;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.phys.Vec3;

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
        if (brainFoe != null) endFight(false, 0.0F);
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

        if (npc.isPlayerMode() && SharedBrains.combat() != null) {
            tickBrain(SharedBrains.combat(), t, d2, see);
            return;
        }
        boolean melee = Gear.weaponScore(bestMelee()) > 0.0D;
        boolean bow = Gear.hasBowAndArrows(npc);
        if (bow && (d2 > 36.0D || !melee)) tickBow(t, d2, see);
        else tickMelee(t, d2, see);
    }

    // ------------------------------------------------------------------ Kampf-Gehirn (Spieler-Modus)

    private LivingEntity brainFoe;
    private int move = -1;
    private int moveTicks;
    private float[] lastState;
    private float pending;
    private float myHp;
    private float foeHp;
    private float dealtRate;
    private float takenRate;
    private int fightTicks;
    private boolean critArmed;
    private int eatTicks;
    private ItemStack eatPrev = ItemStack.EMPTY;
    private float hpTwoSecondsAgo;
    private int lastHitTick;
    /** Fuer die Anzeige: was das Kampf-Gehirn zuletzt gedacht hat. */
    public final float[] lastQ = new float[CombatBrain.OUT];
    public String lastMove = "";

    private void tickBrain(CombatBrain cb, LivingEntity t, double d2, boolean see) {
        if (brainFoe != t) {
            if (brainFoe != null) endFight(false, 0.0F);
            brainFoe = t;
            fightTicks = 0;
            myHp = npc.getHealth();
            foeHp = t.getHealth();
            hpTwoSecondsAgo = myHp;
            dealtRate = takenRate = 0.0F;
            move = -1;
            lastState = null;
            pending = 0.0F;
            cb.fights[CombatBrain.foe(t).ordinal()]++;
        }
        fightTicks++;
        float hp = npc.getHealth(), fhp = t.getHealth();
        float taken = Math.max(0.0F, myHp - hp), dealt = Math.max(0.0F, foeHp - fhp);
        myHp = hp;
        foeHp = fhp;
        if (dealt > 0.0F) lastHitTick = npc.tickCount;
        // Belohnung: austeilen gut, einstecken schlecht (wie Punkte in einem Spiel)
        pending += CombatBrain.dealtReward(dealt, t.getMaxHealth()) - 0.35F * taken;
        dealtRate = dealtRate * 0.95F + dealt;
        takenRate = takenRate * 0.95F + taken;
        if (fightTicks % 40 == 0) hpTwoSecondsAgo = hp;
        if (--moveTicks <= 0 || move < 0) decide(cb, t, d2, see);
        if (move >= 0) execute(CombatBrain.Move.values()[move], t, d2, see);
    }

    private void decide(CombatBrain cb, LivingEntity t, double d2, boolean see) {
        if (eatTicks > 0) {
            moveTicks = 1;
            return;
        }
        float[] s = features(t, d2, see);
        boolean[] ok = allowed(t);
        if (lastState != null && move >= 0) cb.remember(lastState, move, pending, s, ok, false, npc.getRandom());
        pending = 0.0F;
        int m = cb.choose(s, ok, prior(t, d2, ok), npc.getRandom(), lastQ);
        if (m < 0) m = 0;
        CombatBrain.Move mv = CombatBrain.Move.values()[m];
        lastState = s;
        move = m;
        lastMove = mv.title;
        moveTicks = mv == CombatBrain.Move.CRIT ? 14 : 5;
        critArmed = false;
        if (mv != CombatBrain.Move.BLOCK && npc.isUsingItem() && npc.getUseItem().getItem() instanceof ShieldItem) npc.stopUsingItem();
        if (mv == CombatBrain.Move.RETREAT) {
            // Selbst entschieden: weg hier. Zaehlt als Ende des Kampfes (ohne Sieg).
            cb.remember(s, m, CombatBrain.RETREAT_COST, null, null, true, npc.getRandom());
            lastState = null;
            move = -1;
            brainFoe = null;
            npc.flee(t, 100);
        } else if (mv == CombatBrain.Move.EAT) {
            startEating();
        }
    }

    /** Was das Kampf-Gehirn spuert (40 Werte). */
    private float[] features(LivingEntity t, double d2, boolean see) {
        float[] f = new float[CombatBrain.IN];
        f[0] = 1.0F;
        f[1] = npc.getHealth() / npc.getMaxHealth();
        f[2] = npc.hunger.food / 20.0F;
        f[3] = Math.min(1.0F, npc.getArmorValue() / 20.0F);
        f[4] = (float) Math.min(1.0D, npc.getAttributeValue(Attributes.ATTACK_DAMAGE) / 12.0D);
        f[5] = cooldown <= 0 ? 1.0F : 0.0F;
        f[6] = Gear.hasBowAndArrows(npc) ? 1.0F : 0.0F;
        f[7] = npc.getOffhandItem().getItem() instanceof ShieldItem ? 1.0F : 0.0F;
        f[8] = hasFood() ? 1.0F : 0.0F;
        f[9] = npc.onGround() ? 1.0F : 0.0F;
        f[10] = npc.isInWater() ? 1.0F : 0.0F;
        f[11] = t.getHealth() / Math.max(1.0F, t.getMaxHealth());
        f[12] = (float) (Math.log(Math.max(1.0F, t.getMaxHealth())) / Math.log(300.0D));
        f[13] = Math.min(1.0F, t.getArmorValue() / 20.0F);
        f[14] = (float) Math.min(1.0D, Math.sqrt(d2) / 16.0D);
        f[15] = (float) Math.max(-1.0D, Math.min(1.0D, (t.getY() - npc.getY()) / 6.0D));
        f[16] = see ? 1.0F : 0.0F;
        f[17] = t instanceof net.minecraft.world.entity.Mob m && m.getTarget() == npc ? 1.0F : 0.0F;
        f[18] = t.hurtTime > 0 ? 1.0F : 0.0F;
        Vec3 toMe = npc.position().subtract(t.position());
        double len = toMe.length();
        f[19] = len < 1.0E-3D ? 0.0F : (float) Math.max(-1.0D, Math.min(1.0D, t.getDeltaMovement().dot(toMe.scale(1.0D / len)) * 5.0D));
        f[20] = t instanceof Creeper c ? Math.max(0.0F, c.getSwelling(1.0F)) : 0.0F;
        f[21 + CombatBrain.foe(t).ordinal()] = 1.0F;
        int hostiles = 0, allies = 0;
        for (LivingEntity e : npc.level().getEntitiesOfClass(LivingEntity.class, npc.getBoundingBox().inflate(12.0D), e -> e != npc && e.isAlive())) {
            if (e instanceof Enemy) hostiles++;
            else if (e instanceof NpcEntity n && n.isPlayerMode() && npc.mind().isFriendOrAlly(n.getUUID())) allies++;
        }
        f[29] = Math.min(1.0F, hostiles / 5.0F);
        f[30] = Math.min(1.0F, allies / 4.0F);
        f[31] = Math.min(1.0F, fightTicks / 600.0F);
        f[32] = Math.min(1.0F, takenRate / 10.0F);
        f[33] = Math.min(1.0F, dealtRate / 10.0F);
        f[34] = npc.isOnFire() ? 1.0F : 0.0F;
        f[35] = t.isBlocking() ? 1.0F : 0.0F;
        f[36] = npc.level().isNight() ? 1.0F : 0.0F;
        f[37] = Math.min(1.0F, (npc.tickCount - lastHitTick) / 100.0F);
        f[38] = move < 0 ? 0.0F : (move + 1) / (float) CombatBrain.OUT;
        f[39] = Math.max(-1.0F, Math.min(1.0F, (npc.getHealth() - hpTwoSecondsAgo) / 10.0F));
        return f;
    }

    private boolean[] allowed(LivingEntity t) {
        boolean[] ok = new boolean[CombatBrain.OUT];
        ok[CombatBrain.Move.ATTACK.ordinal()] = true;
        ok[CombatBrain.Move.CRIT.ordinal()] = npc.onGround() && !npc.isInWater();
        ok[CombatBrain.Move.STRAFE_LEFT.ordinal()] = true;
        ok[CombatBrain.Move.STRAFE_RIGHT.ordinal()] = true;
        ok[CombatBrain.Move.BACK_OFF.ordinal()] = true;
        ok[CombatBrain.Move.SHOOT.ordinal()] = Gear.hasBowAndArrows(npc);
        ok[CombatBrain.Move.BLOCK.ordinal()] = npc.getOffhandItem().getItem() instanceof ShieldItem;
        ok[CombatBrain.Move.RETREAT.ordinal()] = true;
        ok[CombatBrain.Move.EAT.ordinal()] = hasFood() && (npc.hunger.food < 20 || npc.getHealth() < npc.getMaxHealth());
        return ok;
    }

    /** Angeborenes Bauchgefuehl (nur ganz am Anfang wichtig, die Erfahrung uebernimmt). Keine Rueckzugsregel! */
    private float[] prior(LivingEntity t, double d2, boolean[] ok) {
        float[] p = new float[CombatBrain.OUT];
        boolean reach = d2 <= 6.25D + t.getBbWidth();
        p[CombatBrain.Move.ATTACK.ordinal()] = 0.5F;
        p[CombatBrain.Move.CRIT.ordinal()] = reach && cooldown <= 0 ? 0.3F : 0.0F;
        p[CombatBrain.Move.STRAFE_LEFT.ordinal()] = 0.1F;
        p[CombatBrain.Move.STRAFE_RIGHT.ordinal()] = 0.1F;
        p[CombatBrain.Move.BACK_OFF.ordinal()] = reach && cooldown > 4 ? 0.2F : 0.0F;
        p[CombatBrain.Move.SHOOT.ordinal()] = ok[CombatBrain.Move.SHOOT.ordinal()] && d2 > 36.0D ? 0.6F : 0.0F;
        p[CombatBrain.Move.BLOCK.ordinal()] = 0.05F;
        return p;
    }

    private void execute(CombatBrain.Move mv, LivingEntity t, double d2, boolean see) {
        if (eatTicks > 0) {
            tickEating();
            return;
        }
        double reach = 6.25D + t.getBbWidth();
        boolean inReach = d2 <= reach && see;
        switch (mv) {
            case ATTACK -> tickMelee(t, d2, see);
            case CRIT -> {
                if (npc.getMainHandItem().getItem() instanceof BowItem || npc.tickCount % 10 == 0) Gear.holdWeapon(npc);
                if (!inReach) {
                    approach(t, d2);
                } else if (!critArmed && npc.onGround() && cooldown <= 0) {
                    npc.getNavigation().stop();
                    npc.getJumpControl().jump();
                    critArmed = true;
                } else if (critArmed && !npc.onGround() && npc.getDeltaMovement().y < 0.0D && cooldown <= 0) {
                    npc.critNext = true;
                    npc.doHurtTarget(t);
                    cooldown = attackCooldown();
                    critArmed = false;
                } else if (critArmed && npc.onGround() && npc.getDeltaMovement().y <= 0.0D && moveTicks < 10) {
                    critArmed = false;
                }
            }
            case STRAFE_LEFT, STRAFE_RIGHT -> {
                npc.getNavigation().stop();
                float fwd = d2 > 9.0D ? 0.5F : d2 < 3.0D ? -0.4F : 0.0F;
                strafe(fwd, mv == CombatBrain.Move.STRAFE_LEFT ? -0.7F : 0.7F, 1.0D);
                hitIfReady(t, inReach);
            }
            case BACK_OFF -> {
                npc.getNavigation().stop();
                strafe(-1.0F, 0.0F, 1.1D);
                hitIfReady(t, inReach);
            }
            case SHOOT -> {
                if (d2 < 16.0D) strafe(-0.8F, 0.0F, 1.0D);
                tickBow(t, d2, see);
            }
            case BLOCK -> {
                npc.getNavigation().stop();
                if (!(npc.isUsingItem() && npc.getUseItem().getItem() instanceof ShieldItem)) {
                    if (npc.isUsingItem()) npc.stopUsingItem();
                    npc.startUsingItem(InteractionHand.OFF_HAND);
                }
            }
            default -> {
            }
        }
    }

    private void approach(LivingEntity t, double d2) {
        if (--repath <= 0) {
            repath = 4 + npc.getRandom().nextInt(4);
            boolean far = d2 > 25.0D;
            npc.setSprinting(far);
            npc.getNavigation().moveTo(t, far ? Mover.SPRINT : Mover.WALK);
        }
    }

    private void hitIfReady(LivingEntity t, boolean inReach) {
        if (npc.tickCount % 10 == 0 || npc.getMainHandItem().getItem() instanceof BowItem) Gear.holdWeapon(npc);
        if (inReach && cooldown <= 0) {
            if (npc.isUsingItem()) npc.stopUsingItem();
            npc.doHurtTarget(t);
            cooldown = attackCooldown();
        }
    }

    private void strafe(float fwd, float right, double speed) {
        if (npc.getMoveControl() instanceof NpcMoveControl mc) mc.strafe(fwd, right, speed);
        else npc.getMoveControl().strafe(fwd, right);
    }

    private boolean hasFood() {
        return Inv.findSlot(npc.getInventory(), s -> s.getFoodProperties(npc) != null && !s.is(Items.ROTTEN_FLESH) && !s.is(Items.SPIDER_EYE)
                && !s.is(Items.POISONOUS_POTATO)) >= 0;
    }

    private void startEating() {
        int slot = Inv.findSlot(npc.getInventory(), s -> s.getFoodProperties(npc) != null && !s.is(Items.ROTTEN_FLESH) && !s.is(Items.SPIDER_EYE)
                && !s.is(Items.POISONOUS_POTATO));
        if (slot < 0) return;
        if (npc.isUsingItem()) npc.stopUsingItem();
        eatPrev = npc.getMainHandItem().copy();
        Gear.swapIntoHand(npc, slot);
        npc.startUsingItem(InteractionHand.MAIN_HAND);
        eatTicks = 32;
        moveTicks = 34;
    }

    private void tickEating() {
        npc.getNavigation().stop();
        if (--eatTicks > 0) return;
        ItemStack food = npc.getMainHandItem();
        FoodProperties fp = food.getFoodProperties(npc);
        if (npc.isUsingItem()) npc.stopUsingItem();
        if (fp != null) {
            npc.hunger.eat(fp.getNutrition(), fp.getSaturationModifier());
            food.shrink(1);
            npc.getInventory().setChanged();
            npc.playSound(SoundEvents.PLAYER_BURP, 0.5F, 1.0F);
        }
        Gear.holdWeapon(npc);
        moveTicks = 0;
    }

    /** Kampf vorbei: Sieg, Flucht oder Ziel verloren. */
    private void endFight(boolean died, float extra) {
        CombatBrain cb = SharedBrains.combat();
        LivingEntity foe = brainFoe;
        brainFoe = null;
        if (eatTicks > 0) {
            eatTicks = 0;
            if (npc.isUsingItem()) npc.stopUsingItem();
        }
        if (cb == null || foe == null) return;
        float r = pending + extra;
        CombatBrain.Foe kind = CombatBrain.foe(foe);
        if (died) {
            r -= 10.0F;
            cb.losses[kind.ordinal()]++;
        } else if (foe.isDeadOrDying() && foe.getHealth() <= 0.0F && npc.tickCount - lastHitTick < 200) {
            // Wirklich besiegt (nicht selbst in die Luft gesprengt oder einfach verschwunden)
            // Gewonnen! Je staerker der Gegner, desto groesser die Belohnung
            r += 5.0F + (float) (Math.log(Math.max(20.0F, foe.getMaxHealth()) / 20.0F) / Math.log(2.0D)) * 2.0F;
            cb.wins[kind.ordinal()]++;
            npc.reward(0.5F, "Kampf gewonnen");
        }
        if (lastState != null && move >= 0) cb.remember(lastState, move, r, null, null, true, npc.getRandom());
        lastState = null;
        move = -1;
        pending = 0.0F;
    }

    /** Selbst gestorben: grosse Strafe fuer die letzten Zuege. */
    public void onOwnerDeath() {
        if (brainFoe != null) endFight(true, 0.0F);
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
