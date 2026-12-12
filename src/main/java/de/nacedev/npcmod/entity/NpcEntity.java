package de.nacedev.npcmod.entity;

import de.nacedev.npcmod.entity.goal.NpcCombatGoal;
import de.nacedev.npcmod.entity.goal.NpcJobGoal;
import de.nacedev.npcmod.entity.goal.NpcLookAtPlayerGoal;
import de.nacedev.npcmod.entity.goal.NpcTargetGoals;
import de.nacedev.npcmod.item.NpcToolItem;
import de.nacedev.npcmod.network.NpcNetwork;
import de.nacedev.npcmod.network.OpenDialogPacket;
import de.nacedev.npcmod.util.Gear;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.BlockUtil;
import net.minecraft.core.Direction;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.level.block.NetherPortalBlock;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.portal.PortalInfo;
import net.minecraftforge.common.util.ITeleporter;
import de.nacedev.npcmod.entity.job.player.PlayerJob;
import java.util.Optional;
import java.util.function.Function;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Der NPC: sieht aus wie ein Spieler (beliebiger Skin), hat ein Inventar, kann Tueren oeffnen,
 * Werkzeuge benutzen, kaempfen, sprechen und verschiedene Aufgaben erledigen.
 */
public class NpcEntity extends PathfinderMob implements InventoryCarrier {
    private static final EntityDataAccessor<String> DATA_SKIN = SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Byte> DATA_MODEL = SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Integer> DATA_JOB = SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> DATA_SCALE = SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<String> DATA_SPEECH = SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> DATA_STATUS = SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<CompoundTag> DATA_PATH = SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<Byte> DATA_FLAGS = SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.BYTE);

    private static final int FLAG_SHOW_STATUS = 1;

    public final NpcSettings settings = new NpcSettings();
    private final SimpleContainer inventory = new SimpleContainer(27);
    private NpcBrain npcBrain;

    @Nullable
    private UUID owner;
    @Nullable
    private BlockPos home;
    private float homeYaw;

    private int speechTicks;
    @Nullable
    private UUID talkingTo;
    private int talkTicks;
    /** Eigenes Denken ueber andere (Charakter, Beziehungen, Buendnisse). */
    private final de.nacedev.npcmod.social.SocialMind mind = new de.nacedev.npcmod.social.SocialMind(this);
    private final Map<UUID, Long> greeted = new HashMap<>();
    private boolean working;
    private int workingTicks;
    private boolean applyingName;
    private boolean respawnPending;
    /** Ortsgedaechtnis (Rohstoffe, Gefahren, Festungen ...). */
    private final de.nacedev.npcmod.ai.PlaceMemory places = new de.nacedev.npcmod.ai.PlaceMemory();
    /** Lernendes Gehirn (nur Spieler-Modus, wird bei Bedarf angelegt). */
    @Nullable
    private de.nacedev.npcmod.ai.Brain aiBrain;
    /** Kind: so viele Ticks bis zum Erwachsensein (0 = erwachsen). */
    private int childTicks;
    public static final int CHILD_TIME = 24000;
    private long lastSelfTalk = -100000L;
    private int sprintJumpDelay;
    private static final java.util.UUID CRIT_ID = java.util.UUID.fromString("6c3f1a52-6f0e-4d0a-9a51-2d6f7d1b9c21");
    /** Der naechste Schlag soll ein Sprungangriff sein (vom Kampf-Gehirn gesetzt). */
    public boolean critNext;
    public int critHits;
    /** Das Kampfverhalten (fuer das Kampf-Gehirn: Tod = Strafe). */
    @javax.annotation.Nullable
    public de.nacedev.npcmod.entity.goal.NpcCombatGoal combatGoal;
    /** Wie oft er jemandem geantwortet hat (fuer Tests). */
    public int repliesSent;
    /** Hunger wie bei einem Spieler (nur Spieler-Modus). */
    public final de.nacedev.npcmod.ai.Hunger hunger = new de.nacedev.npcmod.ai.Hunger();
    /** Beduerfnisse: worauf er gerade Lust hat (nur Spieler-Modus). */
    public final de.nacedev.npcmod.ai.Needs needs = new de.nacedev.npcmod.ai.Needs();
    private Vec3 lastPosForHunger = Vec3.ZERO;
    private boolean wasOnGround = true;
    private final de.nacedev.npcmod.util.NpcChunks.Hold chunkHold = new de.nacedev.npcmod.util.NpcChunks.Hold();

    public NpcEntity(EntityType<? extends NpcEntity> type, Level level) {
        super(type, level);
        this.moveControl = new NpcMoveControl(this);
        this.setPersistenceRequired();
        this.setCanPickUpLoot(false);
        if (this.getNavigation() instanceof GroundPathNavigation nav) {
            nav.setCanOpenDoors(true);
            nav.setCanFloat(true);
        }
        for (EquipmentSlot slot : EquipmentSlot.values()) this.setDropChance(slot, 2.0F);
        this.xpReward = 0;
        this.inventory.addListener(c -> Gear.markDirty(this));
    }

    /** Grundtempo genau wie bei einem Spieler (gehen 4,3 Bloecke/s). */
    public static final double PLAYER_SPEED = 0.1D;

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0D)
                .add(Attributes.MOVEMENT_SPEED, PLAYER_SPEED)
                .add(Attributes.ATTACK_DAMAGE, 1.0D)
                .add(Attributes.ATTACK_SPEED, 4.0D)
                .add(Attributes.FOLLOW_RANGE, 48.0D);
    }

    // ------------------------------------------------------------------ Daten

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_SKIN, "");
        this.entityData.define(DATA_MODEL, (byte) 0);
        this.entityData.define(DATA_JOB, 0);
        this.entityData.define(DATA_SCALE, 1.0F);
        this.entityData.define(DATA_SPEECH, "");
        this.entityData.define(DATA_STATUS, "");
        this.entityData.define(DATA_PATH, new CompoundTag());
        this.entityData.define(DATA_FLAGS, (byte) FLAG_SHOW_STATUS);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA_SCALE.equals(key)) this.refreshDimensions();
    }

    public NpcBrain npcBrain() {
        if (npcBrain == null) npcBrain = new NpcBrain(this);
        return npcBrain;
    }

    @Override
    public SimpleContainer getInventory() {
        return inventory;
    }

    public String getSkinSource() {
        return this.entityData.get(DATA_SKIN);
    }

    public int getSkinModel() {
        return this.entityData.get(DATA_MODEL);
    }

    public NpcJob getSyncedJob() {
        return NpcJob.byOrdinal(this.entityData.get(DATA_JOB));
    }

    public String getSpeech() {
        return this.entityData.get(DATA_SPEECH);
    }

    public String getStatus() {
        return this.entityData.get(DATA_STATUS);
    }

    public boolean showsStatus() {
        return (this.entityData.get(DATA_FLAGS) & FLAG_SHOW_STATUS) != 0;
    }

    public CompoundTag getSyncedPath() {
        return this.entityData.get(DATA_PATH);
    }

    public void setStatus(String status) {
        if (!status.equals(this.entityData.get(DATA_STATUS))) this.entityData.set(DATA_STATUS, status);
    }

    /** Fuer die Skin-Vorschau im Editor (nur auf dem Client, wird vom Server wieder ueberschrieben). */
    public void previewSkin(String skin, int model) {
        this.entityData.set(DATA_SKIN, skin);
        this.entityData.set(DATA_MODEL, (byte) model);
    }

    @Override
    public float getScale() {
        return this.entityData.get(DATA_SCALE);
    }

    @Override
    protected float getStandingEyeHeight(Pose pose, EntityDimensions dims) {
        return dims.height * 0.9F;
    }

    @Nullable
    public UUID getOwnerId() {
        return owner;
    }

    public void setOwnerId(@Nullable UUID id) {
        this.owner = id;
    }

    @Nullable
    public Player getOwnerPlayer() {
        return owner == null ? null : this.level().getPlayerByUUID(owner);
    }

    public BlockPos getHome() {
        if (home == null) home = this.blockPosition();
        return home;
    }

    public float getHomeYaw() {
        return homeYaw;
    }

    public void setHome(BlockPos pos, float yaw) {
        this.home = pos.immutable();
        this.homeYaw = yaw;
    }

    public boolean isWorking() {
        return working;
    }

    /** Jobs melden jeden Tick, dass sie gerade beschaeftigt sind (dann schaut der NPC keine Spieler an). */
    public void markWorking() {
        this.working = true;
        this.workingTicks = 10;
    }

    public boolean isTalking() {
        return talkingTo != null || mind != null && mind.inConversation();
    }

    public de.nacedev.npcmod.social.SocialMind mind() {
        return mind;
    }

    public boolean isPlayerMode() {
        return settings.job == NpcJob.PLAYER;
    }

    /** Waagerechter Abstand einer Stelle zur Heimat (die Hoehe zaehlt nicht, Minen duerfen tief gehen). */
    public double homeDistXZ(BlockPos p) {
        BlockPos h = getHome();
        double dx = p.getX() - h.getX();
        double dz = p.getZ() - h.getZ();
        return Math.sqrt(dx * dx + dz * dz);
    }

    /**
     * Begrenzter Arbeitsbereich: liegt die Stelle ausserhalb (waagerecht weiter als der Radius plus 'margin' von der Heimat)?
     * Unbegrenzt, bei Aufgaben ohne Arbeitsbereich und fuer Spieler-NPCs ausserhalb der Oberwelt: nie.
     */
    public boolean outsideWorkArea(BlockPos p, double margin) {
        return workAreaActive() && homeDistXZ(p) > settings.radius + margin;
    }

    /** Gilt hier gerade eine Gebietsgrenze? (Begrenzt eingestellt, Aufgabe mit Arbeitsbereich, Spieler-NPCs nur in der Oberwelt.) */
    public boolean workAreaActive() {
        if (!settings.job.usesRadius() || settings.unlimited()) return false;
        return !isPlayerMode() || level().dimension() == net.minecraft.world.level.Level.OVERWORLD;
    }

    public de.nacedev.npcmod.ai.PlaceMemory places() {
        return places;
    }

    public boolean hasAiBrain() {
        return aiBrain != null;
    }

    /** Das lernende Gehirn. Neue NPCs starten mit dem Weltwissen ihrer Zivilisation (falls es schon eins gibt). */
    public de.nacedev.npcmod.ai.Brain aiBrain() {
        if (aiBrain == null) {
            aiBrain = new de.nacedev.npcmod.ai.Brain(this.random);
            MinecraftServer server = this.level().getServer();
            if (server != null) {
                de.nacedev.npcmod.ai.WorldMind world = de.nacedev.npcmod.ai.WorldMind.get(server);
                if (world.hasCulture()) aiBrain.adopt(world.culture, world.cultureDecisions);
            }
        }
        return aiBrain;
    }

    /** Belohnung/Strafe fuer das lernende Gehirn (nur Spieler-Modus). */
    public void reward(float r, String why) {
        if (isPlayerMode() && !this.level().isClientSide) aiBrain().reward(r, why);
    }

    /** Darf hier nichts abgebaut werden (eigenes Haus, Portal, Kisten ...)? */
    public boolean isProtected(BlockPos pos) {
        if (npcBrain().job() instanceof PlayerJob pj) return pj.isProtected(pos);
        return false;
    }

    /** Was der NPC selbst gesetzt hat (damit er es nicht gleich wieder abbaut). */
    private final java.util.LinkedHashMap<Long, Long> placedByMe = new java.util.LinkedHashMap<>();

    public void notePlaced(BlockPos p) {
        placedByMe.put(p.asLong(), this.level().getGameTime());
        if (placedByMe.size() > 96) placedByMe.remove(placedByMe.keySet().iterator().next());
    }

    public boolean recentlyPlaced(BlockPos p) {
        Long t = placedByMe.get(p.asLong());
        return t != null && this.level().getGameTime() - t < 6000L;
    }

    /** Die Wegplanung hat alles abgesucht: dort kommt man (von hier) nicht hin. */
    public void onUnreachable(BlockPos target) {
        if (this.level().isClientSide) return;
        long now = this.level().getGameTime();
        places.remember(de.nacedev.npcmod.ai.PlaceMemory.Kind.STUCK, target, this.level().dimension(), now);
        places.remember(de.nacedev.npcmod.ai.PlaceMemory.Kind.STUCK, target, this.level().dimension(), now);
        reward(-0.3F, "Ziel unerreichbar");
    }

    /** Die Wegfindung kam trotz aller Befreiungsversuche nicht weiter. */
    public void onStuck(BlockPos target) {
        if (this.level().isClientSide) return;
        long now = this.level().getGameTime();
        places.remember(de.nacedev.npcmod.ai.PlaceMemory.Kind.STUCK, target, this.level().dimension(), now);
        places.remember(de.nacedev.npcmod.ai.PlaceMemory.Kind.STUCK, this.blockPosition(), this.level().dimension(), now);
        reward(-0.6F, "festgesteckt");
    }

    public boolean isChild() {
        return childTicks > 0;
    }

    /** Nur fuer Tests: wie lange das Kind noch waechst. */
    public void setChildTicks(int ticks) {
        childTicks = ticks;
        updateGrowth();
    }

    public void makeChild() {
        childTicks = CHILD_TIME;
        updateGrowth();
    }

    /** Groesse: Kinder starten bei gut der Haelfte und wachsen in einem Minecraft-Tag zur vollen Groesse. */
    public float growth() {
        if (childTicks <= 0) return 1.0F;
        return 0.55F + 0.45F * (1.0F - childTicks / (float) CHILD_TIME);
    }

    private void updateGrowth() {
        float want = settings.scale * growth();
        if (Math.abs(this.entityData.get(DATA_SCALE) - want) > 0.004F) this.entityData.set(DATA_SCALE, want);
    }

    // ------------------------------------------------------------------ Einstellungen

    /** Uebernimmt die Einstellungen (Name, Skin, Groesse, Leben ...) in den NPC. */
    public void applySettings(boolean healToFull) {
        settings.clamp();
        this.entityData.set(DATA_SKIN, settings.skin);
        this.entityData.set(DATA_MODEL, (byte) settings.model);
        this.entityData.set(DATA_JOB, settings.job.ordinal());
        this.entityData.set(DATA_SCALE, settings.scale * growth());
        this.entityData.set(DATA_PATH, settings.path.save());
        this.entityData.set(DATA_FLAGS, (byte) (settings.showStatus ? FLAG_SHOW_STATUS : 0));
        int color = NpcSettings.parseColor(settings.nameColor);
        applyingName = true;
        this.setCustomName(Component.literal(settings.name).withStyle(s -> s.withColor(TextColor.fromRgb(color))));
        applyingName = false;
        this.setCustomNameVisible(settings.showName);
        AttributeInstance hp = this.getAttribute(Attributes.MAX_HEALTH);
        if (hp != null && hp.getBaseValue() != settings.maxHealth) {
            hp.setBaseValue(settings.maxHealth);
            if (healToFull || this.getHealth() > this.getMaxHealth()) this.setHealth(this.getMaxHealth());
        }
        float drop = settings.dropItems ? 2.0F : 0.0F;
        for (EquipmentSlot slot : EquipmentSlot.values()) this.setDropChance(slot, drop);
        this.refreshDimensions();
        if (!this.level().isClientSide) npcBrain().onSettingsChanged();
    }

    @Override
    public void setCustomName(@Nullable Component name) {
        super.setCustomName(name);
        // Umbenennen mit Namensschild: Namen in die Einstellungen uebernehmen
        if (!applyingName && name != null && this.isAddedToWorld() && !this.level().isClientSide && !name.getString().equals(settings.name)) {
            settings.name = name.getString();
            applySettings(false);
        }
    }

    // ------------------------------------------------------------------ KI

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(1, new OpenDoorGoal(this, true));
        this.combatGoal = new NpcCombatGoal(this);
        this.goalSelector.addGoal(2, this.combatGoal);
        this.goalSelector.addGoal(3, new NpcJobGoal(this));
        this.goalSelector.addGoal(8, new NpcLookAtPlayerGoal(this));
        this.goalSelector.addGoal(9, new RandomLookAroundGoal(this) {
            @Override
            public boolean canUse() {
                return !NpcEntity.this.isWorking() && !NpcEntity.this.isTalking() && super.canUse();
            }
        });
        NpcTargetGoals.register(this);
    }

    @Override
    public void aiStep() {
        this.updateSwingTime();
        super.aiStep();
        if (!this.level().isClientSide) serverTick();
    }

    private void serverTick() {
        if (respawnPending) {
            respawnPending = false;
            respawn();
            return;
        }
        if (workingTicks > 0 && --workingTicks == 0) working = false;
        if (speechTicks > 0 && --speechTicks == 0) this.entityData.set(DATA_SPEECH, "");

        if (talkingTo != null) {
            Player p = this.level().getPlayerByUUID(talkingTo);
            if (p == null || --talkTicks <= 0 || p.distanceToSqr(this) > 100.0D) {
                talkingTo = null;
            } else {
                this.getNavigation().stop();
                this.getLookControl().setLookAt(p, 30.0F, 30.0F);
            }
        }

        if (childTicks > 0) {
            childTicks--;
            if (childTicks % 100 == 0) updateGrowth();
            if (childTicks == 0) de.nacedev.npcmod.social.Family.grewUp(this);
        }
        sprintJump();
        if (this.tickCount % 20 == 0) de.nacedev.npcmod.util.NpcChunks.update(this, chunkHold);
        if (settings.job == NpcJob.PLAYER) {
            mind.tick();
            if (fleeTicks > 0 && --fleeTicks == 0) this.getNavigation().stop();
            playerBody();
        } else {
            fleeTicks = 0;
        }
        if (this.tickCount % 4 == 0) pickUpNearbyItems();
        if (this.tickCount % 20 == 0) greetPlayers();
        if (settings.job != NpcJob.PLAYER && this.tickCount % 80 == 0 && this.getHealth() < this.getMaxHealth() && this.hurtTime == 0
                && this.tickCount - this.getLastHurtByMobTimestamp() > 200) {
            this.heal(1.0F);
        }
        Gear.tick(this);
    }

    /**
     * Wie ein Spieler: auf langen, geraden Strecken beim Rennen springen (Sprint-Springen ist schneller).
     * Der Schwung kommt von Minecraft selbst (Sprung beim Rennen gibt einen Schub nach vorne).
     */
    private void sprintJump() {
        if (sprintJumpDelay > 0) {
            sprintJumpDelay--;
            return;
        }
        if (!this.isSprinting() || !this.onGround() || this.isInWater() || this.isInLava() || this.isPassenger() || this.isSleeping()) return;
        if (this.getDeltaMovement().horizontalDistanceSqr() < 0.15D * 0.15D) return;
        net.minecraft.world.level.pathfinder.Path path = this.getNavigation().getPath();
        if (path == null || path.isDone()) return;
        int i = path.getNextNodeIndex();
        if (path.getNodeCount() - i < 5) return;
        int y = this.getBlockY();
        for (int k = i; k < i + 4; k++) {
            if (path.getNode(k).y != y) return;
        }
        net.minecraft.world.level.pathfinder.Node a = path.getNode(i), b = path.getNode(i + 3);
        double dx = b.x - a.x, dz = b.z - a.z;
        if (dx * dx + dz * dz < 6.0D) return;
        for (int k = i - 1; k < i + 3; k++) {
            BlockPos head = k < i ? this.blockPosition().above(2) : new BlockPos(path.getNode(k).x, y + 2, path.getNode(k).z);
            if (!this.level().getBlockState(head).getCollisionShape(this.level(), head).isEmpty()) return;
        }
        this.getJumpControl().jump();
        sprintJumpDelay = 3;
    }

    /** Wie ein Spieler: volle Eingabe nach vorne, das Tempo kommt nur aus dem Bewegungsattribut (sonst waeren NPCs viel zu schnell). */
    @Override
    public void setSpeed(float speed) {
        super.setSpeed(speed);
        if (speed > 0.0F) this.setZza(1.0F);
    }

    /** Steuerung in der Luft wie bei einem Spieler (beim Rennen etwas mehr). */
    @Override
    protected float getFlyingSpeed() {
        return this.isSprinting() ? 0.026F : 0.02F;
    }

    private void pickUpNearbyItems() {
        if (!this.isAlive() || this.isTalking()) return;
        AABB box = this.getBoundingBox().inflate(1.0D, 0.5D, 1.0D);
        List<ItemEntity> items = this.level().getEntitiesOfClass(ItemEntity.class, box);
        for (ItemEntity item : items) {
            if (item.isRemoved() || item.getItem().isEmpty() || item.hasPickUpDelay()) continue;
            if (!this.wantsToPickUp(item.getItem())) continue;
            InventoryCarrier.pickUpItem(this, this, item);
        }
    }

    @Override
    public boolean wantsToPickUp(ItemStack stack) {
        return !stack.isEmpty() && this.inventory.canAddItem(stack) && npcBrain().wants(stack);
    }

    private void greetPlayers() {
        if (settings.greeting.isBlank() || isTalking()) return;
        long now = this.level().getGameTime();
        for (Player p : this.level().getEntitiesOfClass(Player.class, this.getBoundingBox().inflate(5.0D))) {
            if (p.isSpectator() || !p.isAlive()) continue;
            Long last = greeted.get(p.getUUID());
            if (last != null && now - last < 1200L) continue;
            greeted.put(p.getUUID(), now);
            String text = fill(settings.greeting, p);
            this.getLookControl().setLookAt(p, 30.0F, 30.0F);
            say(text);
            p.sendSystemMessage(chatLine(text));
            break;
        }
    }

    private void respawn() {
        BlockPos pos = getHome();
        if (npcBrain().job() instanceof PlayerJob pj) pos = pj.respawnPos();
        MinecraftServer server = this.level().getServer();
        if (server != null && this.level().dimension() != Level.OVERWORLD) {
            ServerLevel overworld = server.overworld();
            final BlockPos target = pos;
            Entity moved = this.changeDimension(overworld, new ITeleporter() {
                @Override
                public PortalInfo getPortalInfo(Entity entity, ServerLevel destWorld, Function<ServerLevel, PortalInfo> defaultPortalInfo) {
                    return new PortalInfo(Vec3.atBottomCenterOf(target), Vec3.ZERO, entity.getYRot(), entity.getXRot());
                }
            });
            if (moved instanceof NpcEntity n && n.npcBrain().job() instanceof PlayerJob pj) pj.onRespawn();
            return;
        }
        this.teleportTo(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D);
        this.fallDistance = 0.0F;
        this.getNavigation().stop();
        if (npcBrain().job() instanceof PlayerJob pj) pj.onRespawn();
    }

    // ------------------------------------------------------------------ Portale

    @Override
    public boolean canChangeDimensions() {
        return super.canChangeDimensions() && settings.job == NpcJob.PLAYER;
    }

    @Override
    protected Optional<BlockUtil.FoundRectangle> getExitPortal(ServerLevel dest, BlockPos pos, boolean toNether, WorldBorder border) {
        Optional<BlockUtil.FoundRectangle> found = super.getExitPortal(dest, pos, toNether, border);
        if (found.isPresent() || settings.job != NpcJob.PLAYER) return found;
        // Wie bei Spielern: gibt es auf der anderen Seite kein Portal, wird eins gebaut
        Direction.Axis axis = Direction.Axis.X;
        if (this.portalEntrancePos != null) {
            axis = this.level().getBlockState(this.portalEntrancePos).getOptionalValue(NetherPortalBlock.AXIS).orElse(Direction.Axis.X);
        }
        return dest.getPortalForcer().createPortal(pos, axis);
    }

    // ------------------------------------------------------------------ Sprechen

    /** Sprechblase ueber dem Kopf. */
    public void say(String text) {
        say(text, 100);
    }

    public void say(String text, int ticks) {
        String t = text.replace('\n', ' ');
        if (t.length() > 160) t = t.substring(0, 157) + "...";
        this.entityData.set(DATA_SPEECH, t);
        this.speechTicks = ticks;
    }

    public Component chatLine(String text) {
        return Component.literal("<").append(this.getDisplayName()).append("> ").append(Component.literal(text));
    }

    /**
     * Selbstgespraech: Sprechblase immer, im Chat aber nur fuer Spieler in der Naehe (Einstellung chatRange)
     * und hoechstens alle paar Sekunden (chatPauseSeconds), damit der Chat nicht vollgespammt wird.
     */
    public void chat(String text) {
        if (!settings.chat || this.level().isClientSide) {
            say(text);
            return;
        }
        long now = this.level().getGameTime();
        if (now - lastSelfTalk < de.nacedev.npcmod.NpcConfig.chatPauseTicks()) {
            say(text);
            return;
        }
        // Hoert jemand zu? Dann mit eigenen Worten (Sprachmodell), sonst so wie es ist
        double r = de.nacedev.npcmod.NpcConfig.chatRange();
        boolean listener = false;
        for (Player p : this.level().players()) {
            if (p.distanceToSqr(this) <= r * r) {
                listener = true;
                break;
            }
        }
        if (listener && de.nacedev.npcmod.ai.llm.Voice.reword(this, text, this::chatDirect)) {
            lastSelfTalk = now;
            return;
        }
        chatDirect(text);
    }

    /** Wie chat(), aber genau dieser Text (schon in eigenen Worten). */
    public void chatDirect(String text) {
        say(text);
        if (!settings.chat || this.level().isClientSide) return;
        long now = this.level().getGameTime();
        if (sendNear(chatLine(text), de.nacedev.npcmod.NpcConfig.chatRange())) lastSelfTalk = now;
    }

    /** Antwort an einen bestimmten Spieler (der bekommt sie immer, Umstehende in 8 Bloecken lesen mit). */
    public void chatTo(Player player, String text) {
        repliesSent++;
        say(text);
        if (this.level().isClientSide) return;
        Component line = chatLine(text);
        sendTo(player, line);
        if (!settings.chat) return;
        for (Player p : this.level().players()) {
            if (p != player && p.distanceToSqr(this) <= 64.0D) sendTo(p, line);
        }
    }

    /**
     * Wie {@link #chat}, aber ohne Pause (Gespraeche zwischen NPCs, Rufe). Gespraeche hoert man nur ganz nah
     * (Einstellung talkRange), Rufe etwas weiter (hoechstens chatRange).
     */
    public void chatNear(String text, double range) {
        say(text);
        if (!settings.chat || this.level().isClientSide) return;
        double r = range >= 40.0D ? de.nacedev.npcmod.NpcConfig.talkRange() : Math.min(range, de.nacedev.npcmod.NpcConfig.chatRange());
        sendNear(chatLine(text), r);
    }

    private boolean sendNear(Component line, double range) {
        boolean any = false;
        for (Player p : this.level().players()) {
            if (p.distanceToSqr(this) <= range * range && sendTo(p, line)) any = true;
        }
        return any;
    }

    /** Nachricht an einen Spieler (Test-Spieler ohne Verbindung werden uebersprungen). */
    private static boolean sendTo(Player p, Component line) {
        if (p instanceof ServerPlayer sp && sp.connection == null) return false;
        p.sendSystemMessage(line);
        return true;
    }

    public String fill(String text, Player player) {
        return text.replace("{player}", player.getGameProfile().getName()).replace("{npc}", settings.name);
    }

    // ------------------------------------------------------------------ Dialog

    public void startDialog(ServerPlayer player) {
        openDialogPage(player, 0);
    }

    public void openDialogPage(ServerPlayer player, int page) {
        Dialog dialog = settings.dialog;
        if (page < 0 || page >= dialog.pages.size()) {
            endDialog(player);
            return;
        }
        Dialog.Page p = dialog.pages.get(page);
        String text = fill(p.text, player);
        talkingTo = player.getUUID();
        talkTicks = 1200;
        this.getNavigation().stop();
        say(text, 160);
        String[] labels = new String[p.options.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = fill(p.options.get(i).label, player);
        boolean hasNext = page + 1 < dialog.pages.size();
        NpcNetwork.sendTo(player, new OpenDialogPacket(this.getId(), page, text, labels, hasNext));
    }

    public void endDialog(ServerPlayer player) {
        if (player.getUUID().equals(talkingTo)) talkingTo = null;
        NpcNetwork.sendTo(player, OpenDialogPacket.close(this.getId()));
    }

    public void handleDialogChoice(ServerPlayer player, int page, int option) {
        if (!player.getUUID().equals(talkingTo) || player.distanceToSqr(this) > 100.0D) return;
        Dialog dialog = settings.dialog;
        if (page < 0 || page >= dialog.pages.size()) {
            endDialog(player);
            return;
        }
        if (option == -3) { // Spieler hat das Fenster geschlossen
            talkingTo = null;
            return;
        }
        Dialog.Page p = dialog.pages.get(page);
        int target;
        if (option >= 0 && option < p.options.size()) {
            Dialog.Option o = p.options.get(option);
            if (!o.command.isBlank()) runCommand(o.command, player);
            target = dialog.resolve(page, o.target);
        } else {
            target = dialog.resolve(page, Dialog.TARGET_NEXT);
        }
        if (target >= 0) openDialogPage(player, target);
        else endDialog(player);
    }

    private void runCommand(String command, ServerPlayer player) {
        MinecraftServer server = this.level().getServer();
        if (server == null) return;
        String c = command.trim();
        if (c.startsWith("/")) c = c.substring(1);
        c = fill(c, player);
        CommandSourceStack src = this.createCommandSourceStack().withPermission(2).withSuppressedOutput();
        try {
            server.getCommands().performPrefixedCommand(src, c);
        } catch (Exception e) {
            de.nacedev.npcmod.NpcMod.LOGGER.warn("NPC-Befehl fehlgeschlagen: {}", c, e);
        }
    }

    // ------------------------------------------------------------------ Interaktion

    public boolean canEdit(Player player) {
        return player.isCreative() || player.hasPermissions(2) || (owner != null && owner.equals(player.getUUID()));
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (stack.getItem() instanceof NpcToolItem) {
            if (!this.level().isClientSide && player instanceof ServerPlayer sp) {
                if (canEdit(sp)) {
                    NpcToolItem.stopPathEdit(stack, sp, false);
                    NpcNetwork.openEditor(sp, this);
                } else {
                    sp.displayClientMessage(Component.literal("Du darfst diesen NPC nicht bearbeiten.").withStyle(ChatFormatting.RED), true);
                }
            }
            return InteractionResult.sidedSuccess(this.level().isClientSide);
        }
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        // Schleichen + Gegenstand in der Hand: dem NPC etwas schenken (Spieler-Modus)
        if (player.isShiftKeyDown() && !stack.isEmpty() && settings.job == NpcJob.PLAYER) {
            if (!this.level().isClientSide && player instanceof ServerPlayer sp) {
                ItemStack gift = sp.isCreative() ? stack.copy() : stack.split(stack.getCount());
                int value = de.nacedev.npcmod.social.SocialWorld.value(gift);
                ItemStack rest = de.nacedev.npcmod.util.Inv.give(this, gift);
                if (!rest.isEmpty()) this.spawnAtLocation(rest);
                mind.onGift(sp, value);
                for (de.nacedev.npcmod.social.SocialMind w : de.nacedev.npcmod.social.SocialWorld.witnesses(sp, this, 16.0D)) w.witnessGift(sp, this);
                this.getLookControl().setLookAt(sp, 30.0F, 30.0F);
                String thanks = value >= 10 ? "Wow, danke " + sp.getGameProfile().getName() + "! Das vergesse ich dir nicht."
                        : value > 0 ? "Danke, " + sp.getGameProfile().getName() + "!" : "Äh... danke?";
                chatNear(thanks, 32.0D);
            }
            return InteractionResult.sidedSuccess(this.level().isClientSide);
        }
        if (!this.level().isClientSide && player instanceof ServerPlayer sp) {
            if (this.getTarget() == sp) return InteractionResult.PASS;
            if (!settings.dialog.isEmpty()) {
                startDialog(sp);
            } else {
                this.getLookControl().setLookAt(sp, 30.0F, 30.0F);
                npcBrain().onPlayerInteract(sp);
            }
        }
        return InteractionResult.sidedSuccess(this.level().isClientSide);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (settings.invulnerable && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
        Entity attacker = source.getEntity();
        if (attacker instanceof Player p && p.getMainHandItem().getItem() instanceof NpcToolItem) return false;
        boolean hurt = super.hurt(source, amount);
        if (hurt && settings.job == NpcJob.PLAYER) hunger.addExhaustion(0.1F);
        if (hurt && !this.level().isClientSide && attacker instanceof Player p) npcBrain().onHurtByPlayer(p);
        return hurt;
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        if (settings.invulnerable && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return true;
        return super.isInvulnerableTo(source);
    }

    @Override
    public boolean doHurtTarget(Entity target) {
        this.swing(InteractionHand.MAIN_HAND);
        if (settings.job == NpcJob.PLAYER) hunger.addExhaustion(0.1F);
        // Sprungangriff wie beim Spieler: im Fallen zuschlagen = 50 % mehr Schaden
        boolean crit = critNext && this.fallDistance > 0.0F && !this.onGround() && !this.onClimbable() && !this.isInWater() && !this.isPassenger();
        critNext = false;
        net.minecraft.world.entity.ai.attributes.AttributeInstance dmg = this.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE);
        net.minecraft.world.entity.ai.attributes.AttributeModifier critMod = new net.minecraft.world.entity.ai.attributes.AttributeModifier(CRIT_ID, "npc crit", 0.5D,
                net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.MULTIPLY_TOTAL);
        if (crit && dmg != null && dmg.getModifier(CRIT_ID) == null) dmg.addTransientModifier(critMod);
        boolean ok;
        try {
            ok = super.doHurtTarget(target);
        } finally {
            if (dmg != null) dmg.removeModifier(CRIT_ID);
        }
        if (ok && crit && this.level() instanceof net.minecraft.server.level.ServerLevel sl) {
            sl.getChunkSource().broadcastAndSend(this, new net.minecraft.network.protocol.game.ClientboundAnimatePacket(target, 4));
            this.level().playSound(null, this.getX(), this.getY(), this.getZ(), net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_CRIT, this.getSoundSource(), 1.0F, 1.0F);
            critHits++;
        }
        if (ok) {
            ItemStack weapon = this.getMainHandItem();
            if (!weapon.isEmpty() && weapon.isDamageableItem()) {
                weapon.hurtAndBreak(1, this, e -> e.broadcastBreakEvent(EquipmentSlot.MAINHAND));
            }
        }
        return ok;
    }

    @Override
    public boolean canAttack(LivingEntity target) {
        if (target instanceof NpcEntity) {
            return settings.job == NpcJob.ATTACK || this.getLastHurtByMob() == target
                    || settings.job == NpcJob.PLAYER && mind.isHostileTo(target);
        }
        return super.canAttack(target);
    }

    @Override
    public void die(DamageSource source) {
        if (!this.level().isClientSide && settings.job == NpcJob.PLAYER && !source.is(DamageTypes.GENERIC_KILL) && !this.isRemoved()) {
            // Wie ein echter Spieler: Todesnachricht, alles fallen lassen, am Bett bzw. an der Heimat wieder auftauchen
            MinecraftServer server = this.level().getServer();
            if (server != null && settings.chat) sendNear(this.getCombatTracker().getDeathMessage(), de.nacedev.npcmod.NpcConfig.chatRange() * 2.0D);
            if (combatGoal != null) combatGoal.onOwnerDeath();
            if (npcBrain().job() instanceof PlayerJob pj) pj.onDeath(this.blockPosition(), source);
            de.nacedev.npcmod.event.SocialEvents.onDeath(this, source);
            mind.analyzeDeath(source);
            fleeTicks = 0;
            this.dropAllDeathLoot(source);
            this.setHealth(this.getMaxHealth());
            this.clearFire();
            this.removeAllEffects();
            this.setTarget(null);
            this.getNavigation().stop();
            this.gameEvent(GameEvent.ENTITY_DIE);
            this.respawnPending = true;
            return;
        }
        if (!this.level().isClientSide && settings.chat && (settings.job == NpcJob.PLAYER || settings.job == NpcJob.FOLLOW)) {
            sendNear(this.getCombatTracker().getDeathMessage(), de.nacedev.npcmod.NpcConfig.chatRange() * 2.0D);
        }
        super.die(source);
    }

    @Override
    protected void dropEquipment() {
        super.dropEquipment();
        if (!settings.dropItems) return;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack s = inventory.removeItemNoUpdate(i);
            if (!s.isEmpty() && !EnchantmentHelper.hasVanishingCurse(s)) this.spawnAtLocation(s);
        }
    }

    /**
     * Wie ein Spieler, der an einer Kante vorsichtig ist: der NPC laeuft oder rutscht nie in eine Tiefe,
     * aus der ein Sturz weh tun wuerde (bis 3 Bloecke nach unten sind erlaubt). Rueckstoss bei Treffern wirkt normal.
     */
    @Override
    public void move(net.minecraft.world.entity.MoverType type, Vec3 delta) {
        if (type == net.minecraft.world.entity.MoverType.SELF && !this.level().isClientSide && (delta.x != 0.0D || delta.z != 0.0D)) {
            delta = this.backOffFromDeepDrop(delta);
        }
        super.move(type, delta);
    }

    private int fleeTicks;

    /** Gerade auf dem Rueckzug (zu schwer verletzt zum Kaempfen)? */
    public boolean isFleeing() {
        return fleeTicks > 0;
    }

    /** Flucht aus dem Kampf (vom Kampf-Gehirn selbst entschieden, keine feste Regel). */
    public boolean flee(LivingEntity from, int ticks) {
        Vec3 away = net.minecraft.world.entity.ai.util.DefaultRandomPos.getPosAway(this, 16, 7, from.position());
        if (away == null) return false;
        this.setTarget(null);
        this.getNavigation().moveTo(away.x, away.y, away.z, de.nacedev.npcmod.util.Mover.SPRINT);
        this.setSprinting(true);
        fleeTicks = ticks;
        return true;
    }

    /** Koerper wie ein Spieler: Hunger durch Rennen, Springen, Schwimmen; Beduerfnisse wachsen. */
    private void playerBody() {
        Vec3 pos = this.position();
        double moved = Math.sqrt((pos.x - lastPosForHunger.x) * (pos.x - lastPosForHunger.x) + (pos.z - lastPosForHunger.z) * (pos.z - lastPosForHunger.z));
        if (moved < 2.0D) {
            if (this.isSprinting()) hunger.addExhaustion(0.1F * (float) moved);
            else if (this.isInWater()) hunger.addExhaustion(0.01F * (float) moved);
        }
        lastPosForHunger = pos;
        if (wasOnGround && !this.onGround() && this.getDeltaMovement().y > 0.1D) hunger.addExhaustion(this.isSprinting() ? 0.2F : 0.05F);
        wasOnGround = this.onGround();
        hunger.tick(this);
        if (this.tickCount % 100 == 0) {
            needs.set(de.nacedev.npcmod.ai.Needs.Need.HUNGER, 1.0F - hunger.food / 20.0F);
            needs.personality(mind.traits.values());
        }
    }


    private Vec3 backOffFromDeepDrop(Vec3 d) {
        if (this.fallDistance > 3.0F || this.isInWater() || this.isInLava() || this.isPassenger() || this.isFallFlying()
                || this.isNoGravity() || this.noPhysics || this.hurtTime > 0 || this.isSleeping() || this.onClimbable()) {
            return d;
        }
        if (this.hasGroundBelow(d.x, d.z)) return d;
        // Wenigstens die Richtung behalten, die noch sicher ist (an der Kante entlang)
        boolean x = d.x != 0.0D && this.hasGroundBelow(d.x, 0.0D);
        boolean z = d.z != 0.0D && this.hasGroundBelow(0.0D, d.z);
        return new Vec3(x ? d.x : 0.0D, d.y, z ? d.z : 0.0D);
    }

    /** Liegt unter den Fuessen an dieser Stelle hoechstens 3,5 Bloecke tiefer fester Boden (oder Wasser)? */
    private boolean hasGroundBelow(double dx, double dz) {
        AABB b = this.getBoundingBox();
        double depth = 3.5D;
        AABB probe = new AABB(b.minX + dx, b.minY - depth, b.minZ + dz, b.maxX + dx, b.minY - 1.0E-4D, b.maxZ + dz);
        if (!this.level().noCollision(this, probe)) return true;
        return this.level().containsAnyLiquid(probe) && !this.level().getBlockStates(probe).anyMatch(s -> s.getFluidState().is(net.minecraft.tags.FluidTags.LAVA));
    }

    /** Warum die Aufgabe zuletzt unterbrochen wurde (nur fuer Fehlersuche). */
    public String lastPauseReason = "";

    /** NPCs zertrampeln keine Felder (sonst macht der Bauer seine eigene Ernte kaputt). */
    @Override
    public boolean canTrample(net.minecraft.world.level.block.state.BlockState state, BlockPos pos, float fallDistance) {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.PLAYER_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.PLAYER_DEATH;
    }

    @Override
    public SoundSource getSoundSource() {
        return SoundSource.NEUTRAL;
    }

    @Override
    @Nullable
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, MobSpawnType reason,
                                        @Nullable SpawnGroupData data, @Nullable CompoundTag tag) {
        SpawnGroupData result = super.finalizeSpawn(level, difficulty, reason, data, tag);
        if (home == null) setHome(this.blockPosition(), this.getYRot());
        if ("NPC".equals(settings.name)) settings.name = NpcNames.random(this.random);
        applySettings(true);
        return result;
    }

    @Override
    public void onAddedToWorld() {
        super.onAddedToWorld();
        if (!this.level().isClientSide) {
            if (home == null) setHome(this.blockPosition(), this.getYRot());
            applySettings(false);
        }
    }

    // ------------------------------------------------------------------ Speichern

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.put("NpcSettings", settings.save());
        tag.put("NpcInventory", inventory.createTag());
        if (owner != null) tag.putUUID("NpcOwner", owner);
        if (home != null) tag.putLong("NpcHome", home.asLong());
        tag.putFloat("NpcHomeYaw", homeYaw);
        CompoundTag brainTag = new CompoundTag();
        npcBrain().save(brainTag);
        tag.put("NpcBrain", brainTag);
        tag.put("NpcMind", mind.save());
        tag.put("NpcPlaces", places.save());
        if (aiBrain != null) tag.put("NpcAi", aiBrain.save());
        if (childTicks > 0) tag.putInt("NpcChild", childTicks);
        tag.put("NpcChunks", chunkHold.save());
        tag.put("NpcHunger", hunger.save());
        tag.put("NpcNeeds", needs.save());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("NpcSettings", Tag.TAG_COMPOUND)) settings.load(tag.getCompound("NpcSettings"));
        if (tag.contains("NpcInventory", Tag.TAG_LIST)) inventory.fromTag(tag.getList("NpcInventory", Tag.TAG_COMPOUND));
        owner = tag.hasUUID("NpcOwner") ? tag.getUUID("NpcOwner") : null;
        home = tag.contains("NpcHome") ? BlockPos.of(tag.getLong("NpcHome")) : null;
        homeYaw = tag.getFloat("NpcHomeYaw");
        npcBrain().load(tag.getCompound("NpcBrain"));
        if (tag.contains("NpcMind", Tag.TAG_COMPOUND)) mind.load(tag.getCompound("NpcMind"));
        if (tag.contains("NpcPlaces", Tag.TAG_COMPOUND)) places.load(tag.getCompound("NpcPlaces"));
        if (tag.contains("NpcAi", Tag.TAG_COMPOUND)) {
            aiBrain = new de.nacedev.npcmod.ai.Brain(this.random);
            aiBrain.load(tag.getCompound("NpcAi"));
        }
        childTicks = tag.getInt("NpcChild");
        chunkHold.load(tag.getCompound("NpcChunks"));
        hunger.load(tag.getCompound("NpcHunger"));
        needs.load(tag.getCompound("NpcNeeds"));
        // NPCs aus aelteren Versionen waren viel zu schnell: Tempo auf Spielerwert setzen
        AttributeInstance speed = this.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null && speed.getBaseValue() != PLAYER_SPEED) speed.setBaseValue(PLAYER_SPEED);
        if (this.level() instanceof ServerLevel) applySettings(false);
    }

    @Override
    public void remove(RemovalReason reason) {
        // Wird der NPC entfernt oder wechselt die Dimension: gehaltene Chunks freigeben
        if (!this.level().isClientSide && (reason.shouldDestroy() || reason == RemovalReason.CHANGED_DIMENSION)) {
            de.nacedev.npcmod.util.NpcChunks.release(this, chunkHold);
        }
        // Endgueltig weg (getoetet oder entfernt): aus seinem Buendnis austragen
        if (!this.level().isClientSide && reason.shouldDestroy() && this.level().getServer() != null) {
            de.nacedev.npcmod.social.AllianceData data = de.nacedev.npcmod.social.AllianceData.get(this.level().getServer());
            de.nacedev.npcmod.social.AllianceData.Alliance a = data.of(this.getUUID());
            if (a != null) data.remove(a, this.getUUID());
        }
        super.remove(reason);
    }

    /** Kopie dieses NPCs (fuer "Kopieren" im Editor). */
    @Nullable
    public NpcEntity duplicate() {
        if (!(this.level() instanceof ServerLevel level)) return null;
        NpcEntity copy = de.nacedev.npcmod.registry.ModEntities.NPC.get().create(level);
        if (copy == null) return null;
        CompoundTag tag = new CompoundTag();
        this.addAdditionalSaveData(tag);
        tag.remove("NpcInventory");
        tag.remove("NpcBrain");
        tag.remove("NpcMind");
        tag.remove("NpcAi");
        tag.remove("NpcChild");
        tag.remove("NpcPlaces");
        tag.remove("NpcChunks");
        tag.remove("ArmorItems");
        tag.remove("HandItems");
        copy.readAdditionalSaveData(tag);
        copy.setUUID(UUID.randomUUID());
        copy.moveTo(this.getX() + 1.0D, this.getY(), this.getZ(), this.getYRot(), 0.0F);
        copy.setHome(copy.blockPosition(), this.getYRot());
        copy.applySettings(true);
        level.addFreshEntity(copy);
        return copy;
    }
}
