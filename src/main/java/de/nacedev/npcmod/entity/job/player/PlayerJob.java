package de.nacedev.npcmod.entity.job.player;

import de.nacedev.npcmod.ai.Skill;
import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.entity.job.ItemCollector;
import de.nacedev.npcmod.entity.job.Job;
import de.nacedev.npcmod.entity.job.MinerJob;
import de.nacedev.npcmod.entity.job.TreeCutter;
import de.nacedev.npcmod.entity.job.Tunneler;
import de.nacedev.npcmod.util.BlockWorker;
import de.nacedev.npcmod.util.BlockRules;
import de.nacedev.npcmod.util.Inv;
import de.nacedev.npcmod.util.Mover;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.FurnaceBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.Tags;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Spieler-Modus: der NPC spielt Minecraft wie ein echter Spieler.
 * Holz hacken -> Werkbank und Holzspitzhacke -> Stein -> Steinwerkzeuge und Ofen -> Eisen abbauen und schmelzen
 * -> Eisenwerkzeuge und Ruestung -> Haus bauen -> Diamanten -> Obsidian (Lava mit Wassereimer loeschen) -> Netherportal
 * -> Ausflug in den Nether und zurueck. Unterwegs schreibt er im Chat, isst, jagt, schlaeft nachts im Bett.
 */
public class PlayerJob extends Job {
    // ------------------------------------------------------------------ Gedaechtnis (wird gespeichert)
    @Nullable
    BlockPos baseTable;
    @Nullable
    BlockPos baseFurnace;
    @Nullable
    BlockPos baseChest;
    @Nullable
    BlockPos bedPos;
    @Nullable
    BlockPos houseOrigin;
    @Nullable
    BlockPos portalBase;
    @Nullable
    BlockPos netherPortal;
    boolean houseBuilt;
    boolean portalBuilt;
    int houseIndex;
    int netherTrips;
    long netherSince;
    long lastNetherTrip;
    long noHouseSiteUntil;
    boolean respawned;
    @Nullable
    BlockPos deathPos;
    long deathTime;
    @Nullable
    BlockPos mineEntrance;
    /** Wie oft ein Stollen aufgegeben und neu angefangen wurde (dreht die Richtung). */
    int mineRestarts;
    private int mineBlockedStreak;
    final Set<String> milestones = new HashSet<>();
    /** Seit wann der aktuelle Schritt unterbrochen ist (0 = nicht unterbrochen). */
    private long pausedAt;
    /** Die letzten Schritte (nur fuer Fehlersuche). */
    private final java.util.ArrayDeque<String> history = new java.util.ArrayDeque<>();
    final Tunneler mine;

    // ------------------------------------------------------------------ Laufzeit
    final Set<BlockPos> badTrees = new HashSet<>();
    @Nullable
    private Step current;
    private final TreeCutter cutter;
    private final ItemCollector collector;
    private int think;
    private long lastChat;
    private boolean wasNight;
    private String goal = "Schaut sich um";
    private int failures;

    public PlayerJob(NpcEntity npc) {
        super(npc);
        this.mine = new Tunneler(npc, mover, worker);
        this.cutter = new TreeCutter(npc, mover, worker);
        this.collector = new ItemCollector(npc, mover);
    }

    public NpcEntity npc() {
        return npc;
    }

    Mover mover() {
        return mover;
    }

    BlockWorker worker() {
        return worker;
    }

    TreeCutter cutter() {
        return cutter;
    }

    ItemCollector collector() {
        return collector;
    }

    @Override
    public ServerLevel level() {
        return super.level();
    }

    @Override
    public BlockPos home() {
        return super.home();
    }

    BlockPos base() {
        return houseOrigin != null ? houseOrigin : home();
    }

    /** Mittelpunkt des eigenen Lebens (Haus, sonst Heimat). */
    public BlockPos basePos() {
        return base();
    }

    /** Die eigene Kiste, falls es sie (noch) gibt. */
    @Nullable
    public BlockPos chestPos() {
        return chestOk() ? baseChest : null;
    }

    private long lastBucketTry;

    /** Nur fuer Tests: eigene Kiste festlegen. */
    public void debugSetChest(BlockPos pos) {
        baseChest = pos;
    }

    /** Nur fuer Tests: nur Sozialleben, kein Fortschritt (bleibt in der Naehe). */
    public boolean debugSocialOnly;

    /** Wo das Haus hin soll: beim eigenen Buendnis, sonst an der Heimat. */
    private BlockPos settleCenter() {
        de.nacedev.npcmod.social.AllianceData.Alliance a = npc.mind().alliance();
        if (a != null && a.base != null && !npc.getUUID().equals(a.leader) && level().dimension() == Level.OVERWORLD
                && a.base.distSqr(home()) < 300 * 300 && inArea(a.base)) {
            return a.base;
        }
        return home();
    }

    /** Eigene Entscheidungen im Zusammenleben: reden, schenken, stehlen, das Buendnis besuchen. */
    @Nullable
    private Step socialStep() {
        de.nacedev.npcmod.social.SocialMind m = npc.mind();
        if (!m.socialAllowed() || npc.getHealth() < npc.getMaxHealth() * 0.4F) return null;
        BlockPos steal = m.chooseTheft();
        if (steal != null && inArea(steal)) {
            m.socialCooldown();
            return new SocialSteps.Steal(this, steal);
        }
        LivingEntity gift = m.chooseGiftReceiver();
        if (gift != null && inArea(gift.blockPosition())) {
            m.socialCooldown();
            return new SocialSteps.Gift(this, gift);
        }
        LivingEntity partner = m.choosePartner();
        if (partner != null && inArea(partner.blockPosition())) return new SocialSteps.Talk(this, partner);
        de.nacedev.npcmod.social.AllianceData.Alliance a = m.alliance();
        if (a != null && a.base != null && !npc.getUUID().equals(a.leader) && npc.blockPosition().distSqr(a.base) > 24 * 24
                && a.base.distSqr(npc.blockPosition()) < 200 * 200 && inArea(a.base) && npc.getRandom().nextInt(4) == 0) {
            m.socialCooldown();
            return new SocialSteps.Visit(this, a.base, a.name);
        }
        return null;
    }

    /** Zum Buendnis ziehen: dort ein neues Haus bauen. */
    private void relocate(BlockPos allianceBase) {
        int dx = npc.getRandom().nextInt(2) == 0 ? -12 : 12;
        int dz = npc.getRandom().nextInt(2) == 0 ? -12 : 12;
        BlockPos target = allianceBase.offset(dx, 0, dz);
        target = new BlockPos(target.getX(), level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, target.getX(), target.getZ()), target.getZ());
        npc.setHome(target, npc.getYRot());
        houseBuilt = false;
        houseOrigin = null;
        houseIndex = 0;
        noHouseSiteUntil = 0L;
        mineEntrance = null;
        mine.cursor = null;
        mine.trail.clear();
        npc.chat(pick(new String[]{"Ich ziehe zu meinem Bündnis! Neues Haus, neues Glück.", "Ich baue mir ein Haus bei meinen Verbündeten."}));
    }

    boolean isNearBase(BlockPos p, int r) {
        return p.distSqr(base()) <= (double) r * r;
    }

    /** Wohin er nach dem Tod wieder auftaucht (am Bett, sonst an der Heimat). */
    public BlockPos respawnPos() {
        if (bedPos != null && npc.level().getBlockState(bedPos).getBlock() instanceof BedBlock) return bedPos.north();
        return home();
    }

    /** Merkt sich, wo er gestorben ist (um seine Sachen wieder einzusammeln). */
    private int recentDeaths;
    private long firstRecentDeath;

    public void onDeath(BlockPos pos, net.minecraft.world.damagesource.DamageSource source) {
        long now = npc.level().getGameTime();
        // Tod = grosse Strafe fuer das, was er gerade gemacht hat (Ende einer "Runde" wie beim KI-Training)
        de.nacedev.npcmod.ai.Brain brain = npc.aiBrain();
        brain.reward(-6.0F, "gestorben");
        if (skill != null) {
            finishDecision(true);
            skill = null;
        }
        npc.places().remember(de.nacedev.npcmod.ai.PlaceMemory.Kind.DEATH, pos, npc.level().dimension(), now);
        if (now - firstRecentDeath > 6000L) {
            firstRecentDeath = now;
            recentDeaths = 0;
        }
        recentDeaths++;
        deathPos = null;
        remember("gestorben (" + source.getMsgId() + ")");
        // Nicht zurueck in Lava, in die Tiefe oder ins Nichts laufen - und nach mehreren Toden aufgeben
        boolean dangerous = source.is(net.minecraft.tags.DamageTypeTags.IS_FALL) || source.is(net.minecraft.tags.DamageTypeTags.IS_FIRE)
                || source.is(net.minecraft.world.damagesource.DamageTypes.FELL_OUT_OF_WORLD) || source.is(net.minecraft.tags.DamageTypeTags.IS_DROWNING)
                || source.is(net.minecraft.world.damagesource.DamageTypes.LAVA);
        if (npc.level().dimension() == Level.OVERWORLD && !dangerous && recentDeaths <= 2) {
            deathPos = pos.immutable();
            deathTime = now;
        }
        if (recentDeaths == 3) chatMaybe("Ich bin zu oft gestorben. Ich passe jetzt besser auf.");
    }

    public void onRespawn() {
        respawned = true;
        current = null;
        mine.interrupt();
        npc.chat(pick(new String[]{"Ich bin wieder da. Meine Sachen sind weg...", "Das war knapp. Neuer Versuch!", "Autsch. Zurück zur Basis."}));
    }

    // ------------------------------------------------------------------ Hilfen fuer die Schritte

    void milestone(String id, String text) {
        if (milestones.add(id)) {
            npc.chat(text);
            npc.mind().reward(0.5F, null);
            npc.needs.add(de.nacedev.npcmod.ai.Needs.Need.AMBITION, -0.4F);
        }
    }

    void chatMaybe(String text) {
        long now = npc.level().getGameTime();
        if (now - lastChat > 400) {
            lastChat = now;
            npc.chat(text);
        }
    }

    private String pick(String[] lines) {
        return lines[npc.getRandom().nextInt(lines.length)];
    }

    void onSmelted(ItemStack out, int n) {
        if (out.is(Items.IRON_INGOT)) milestone("ingot", "Mein erstes Eisen ist geschmolzen!");
    }

    boolean wantsGravel() {
        return portalBuilt ? false : pickTier() >= 3 && count(s -> s.is(Items.FLINT)) == 0 && !has(Items.FLINT_AND_STEEL)
                && count(s -> s.is(Items.GRAVEL)) < 4;
    }

    /** Ein Platz fuer den Mineneingang in der Naehe der Heimat, wo natuerlicher Boden ist (nicht im Haus des Spielers). */
    /** Richtung des Stollens: Blickrichtung an der Heimat, nach gescheiterten Stollen jeweils eine Vierteldrehung weiter. */
    net.minecraft.core.Direction mineDirection() {
        net.minecraft.core.Direction d = net.minecraft.core.Direction.fromYRot(npc.getHomeYaw());
        for (int i = 0; i < (mineRestarts & 3); i++) d = d.getClockWise();
        return d;
    }

    BlockPos mineEntrance() {
        if (mineEntrance != null) return mineEntrance;
        ServerLevel level = level();
        net.minecraft.core.Direction dir = mineDirection();
        BlockPos h = home();
        for (int r = 0; r <= 16; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    int x = h.getX() + dx, z = h.getZ() + dz;
                    if (!level.hasChunk(x >> 4, z >> 4)) continue;
                    int y = de.nacedev.npcmod.util.BlockRules.standY(level, x, z, h.getY(), 3, 4);
                    if (y == Integer.MIN_VALUE) continue;
                    BlockPos p = new BlockPos(x, y, z);
                    if (okEntrance(level, p, dir)) {
                        mineEntrance = p;
                        return p;
                    }
                }
            }
        }
        mineEntrance = h;
        return h;
    }

    private static boolean okEntrance(ServerLevel level, BlockPos p, net.minecraft.core.Direction dir) {
        if (!de.nacedev.npcmod.util.BlockRules.passableAir(level.getBlockState(p))) return false;
        if (!de.nacedev.npcmod.util.BlockRules.passableAir(level.getBlockState(p.above()))) return false;
        for (int i = 0; i <= 3; i++) {
            BlockPos g = p.relative(dir, i).below(i == 0 ? 1 : i);
            net.minecraft.world.level.block.state.BlockState st = level.getBlockState(g);
            if (!de.nacedev.npcmod.util.BlockRules.natural(level, g, st) || de.nacedev.npcmod.util.BlockRules.isFluid(st)) return false;
        }
        return true;
    }

    @Nullable
    BlockPos exploreTarget(int dist) {
        BlockPos h = home();
        boolean fence = npc.workAreaActive();
        int lim = fence ? Math.max(2, npc.settings.radius - 2) : 120;
        for (int i = 0; i < 8; i++) {
            double a = npc.getRandom().nextDouble() * Math.PI * 2.0D;
            int x = npc.getBlockX() + (int) (Math.cos(a) * dist);
            int z = npc.getBlockZ() + (int) (Math.sin(a) * dist);
            long ddx = x - h.getX(), ddz = z - h.getZ();
            if (ddx * ddx + ddz * ddz > (long) lim * lim) {
                if (!fence) continue;
                // Begrenztes Gebiet: an den Rand des Gebiets statt darueber hinaus
                double f = lim / Math.sqrt(ddx * ddx + ddz * ddz);
                x = h.getX() + (int) (ddx * f);
                z = h.getZ() + (int) (ddz * f);
            }
            if (!level().hasChunk(x >> 4, z >> 4)) continue;
            int y = level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            BlockPos p = new BlockPos(x, y, z);
            // Steht er schon unter freiem Himmel und liegt die "Oberflaeche" dort viel hoeher (Ueberhang, Bauwerk, Baumkrone),
            // lieber auf seiner Hoehe bleiben statt hochzubauen
            if (y > npc.getBlockY() + 8 && de.nacedev.npcmod.util.BlockPlanner.openAbove(level(), npc.blockPosition(), 24)) {
                BlockPos g = CivSteps.FreeBuild.groundAt(level(), x, z, npc.getBlockY());
                if (g == null) continue;
                p = g;
            }
            if (!level().getBlockState(p.below()).getFluidState().isEmpty()) continue;
            return p;
        }
        return null;
    }

    int count(Predicate<ItemStack> p) {
        return Inv.countAll(npc, p);
    }

    boolean has(Item item) {
        return count(s -> s.is(item)) > 0 || hasEquipped(item);
    }

    private boolean hasEquipped(Item item) {
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (npc.getItemBySlot(slot).is(item)) return true;
        }
        return false;
    }

    private int tier(Predicate<ItemStack> kind) {
        int best = -1;
        for (int i = 0; i < npc.getInventory().getContainerSize(); i++) best = Math.max(best, tierOf(npc.getInventory().getItem(i), kind));
        best = Math.max(best, tierOf(npc.getMainHandItem(), kind));
        best = Math.max(best, tierOf(npc.getOffhandItem(), kind));
        return best;
    }

    private static int tierOf(ItemStack s, Predicate<ItemStack> kind) {
        if (s.isEmpty() || !kind.test(s) || !(s.getItem() instanceof TieredItem t)) return -1;
        int lvl = t.getTier().getLevel();
        // Gold zaehlt wie Holz
        return t.getTier() == net.minecraft.world.item.Tiers.GOLD ? 0 : lvl;
    }

    int pickTier() {
        return tier(s -> s.is(ItemTags.PICKAXES));
    }

    int swordTier() {
        return tier(s -> s.is(ItemTags.SWORDS));
    }

    int axeTier() {
        return tier(s -> s.is(ItemTags.AXES));
    }

    private boolean hasArmor(EquipmentSlot slot) {
        if (npc.getItemBySlot(slot).getItem() instanceof ArmorItem) return true;
        return Inv.findSlot(npc.getInventory(), s -> s.getItem() instanceof ArmorItem a && a.getEquipmentSlot() == slot) >= 0;
    }

    int ironArmorPieces() {
        int n = 0;
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            ItemStack s = npc.getItemBySlot(slot);
            if (s.getItem() instanceof ArmorItem a && a.getDefense() >= 2) n++;
        }
        return n;
    }

    boolean hasFood() {
        return count(s -> PlayerSteps.isFood(s, npc)) > 0;
    }

    /** Das eigene Feld (Mitte), falls schon angelegt. */
    @Nullable
    public BlockPos field;

    boolean hasHoe() {
        return Inv.countAll(npc, s -> s.getItem() instanceof net.minecraft.world.item.HoeItem) > 0;
    }

    /** Die Hacke nutzt sich ab wie beim Spieler. */
    void useHoe() {
        int slot = Inv.findSlot(npc.getInventory(), s -> s.getItem() instanceof net.minecraft.world.item.HoeItem);
        if (slot < 0) return;
        ItemStack hoe = npc.getInventory().getItem(slot);
        if (hoe.isDamageableItem() && hoe.hurt(1, npc.getRandom(), null)) {
            hoe.shrink(1);
            npc.getInventory().setChanged();
        }
    }

    private boolean diamondArmor(EquipmentSlot slot) {
        return npc.getItemBySlot(slot).getItem() instanceof ArmorItem a && a.getMaterial() == net.minecraft.world.item.ArmorMaterials.DIAMOND
                || Inv.count(npc.getInventory(), st -> st.getItem() instanceof ArmorItem a && a.getEquipmentSlot() == slot
                && a.getMaterial() == net.minecraft.world.item.ArmorMaterials.DIAMOND) > 0;
    }

    boolean hasTable() {
        return (baseTable != null && level().getBlockState(baseTable).is(Blocks.CRAFTING_TABLE)) || has(Items.CRAFTING_TABLE);
    }

    boolean hasFurnace() {
        return (baseFurnace != null && level().getBlockState(baseFurnace).getBlock() instanceof FurnaceBlock) || has(Items.FURNACE);
    }

    boolean chestOk() {
        return baseChest != null && level().getBlockState(baseChest).getBlock() instanceof ChestBlock;
    }

    /** Was beim Einlagern behalten wird. */
    int keepCount(ItemStack s) {
        if (s.getItem() instanceof TieredItem || s.getItem() instanceof ArmorItem || s.getItem() instanceof ShieldItem) return 64;
        if (s.is(Items.FLINT_AND_STEEL) || s.is(Items.WATER_BUCKET) || s.is(Items.BUCKET) || s.is(Items.CRAFTING_TABLE)) return 64;
        if (s.is(Items.TORCH)) return 32;
        if (PlayerSteps.isFood(s, npc)) return 16;
        if (s.is(Items.STICK)) return 16;
        if (s.is(ItemTags.PLANKS)) return 32;
        if (s.is(ItemTags.LOGS)) return 16;
        if (s.is(Items.COBBLESTONE) || s.is(Items.COBBLED_DEEPSLATE)) return 64;
        if (s.is(Items.COAL) || s.is(Items.CHARCOAL)) return 32;
        if (s.is(Tags.Items.INGOTS_IRON) || s.is(Items.RAW_IRON) || s.is(Tags.Items.GEMS_DIAMOND) || s.is(Items.OBSIDIAN) || s.is(Items.FLINT)) return 64;
        if (s.is(ItemTags.WOOL) || s.is(ItemTags.BEDS) || s.is(Items.OAK_DOOR) || s.is(Items.CHEST) || s.is(Items.FURNACE)) return 8;
        return 0;
    }

    /** Wirft unnuetzes Zeug weg (wie Spieler es tun). */
    void dropJunk() {
        SimpleContainer inv = npc.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty() && (MinerJob.isJunk(s) || s.is(Items.ROTTEN_FLESH) || s.is(Items.POISONOUS_POTATO))) {
                if (s.is(Items.GRAVEL) && wantsGravel()) continue;
                ItemEntity e = npc.spawnAtLocation(inv.removeItemNoUpdate(i));
                if (e != null) e.setPickUpDelay(200);
            }
        }
        inv.setChanged();
    }

    @Override
    public boolean wants(ItemStack s) {
        if (MinerJob.isJunk(s) && !(s.is(Items.GRAVEL) && wantsGravel())) return false;
        return !s.is(Items.ROTTEN_FLESH);
    }

    // ------------------------------------------------------------------ Ablauf

    private boolean idle;
    /** Nachdenken, wenn etwas nicht klappt. */
    final Thinking thinking = new Thinking(this);
    /** Faehigkeiten, die nach schlechter Erfahrung eine Weile gesperrt sind. */
    private final long[] bannedUntil = new long[Skill.COUNT];
    @Nullable
    private Skill lastSkill;
    private int lastResult;
    /** Faehigkeit des laufenden Schritts (null = Reflex wie Essen oder Schlafen, darueber wird nicht gelernt). */
    @Nullable
    private Skill skill;
    private float wealthAtStart;
    /** Wann die laufende Taetigkeit begonnen hat (fuer den Ertrag pro Minute). */
    private long skillStart;
    private String lastChoice = "";
    /** Waechter: merkt, wenn ein Schritt nicht mehr vorankommt. */
    private long stepStart;
    private BlockPos watchPos = BlockPos.ZERO;
    private int watchWork;
    private int watchItems;
    private int watchStill;
    /** Wie schoen das eigene Haus ist (0..100, -1 = noch nicht angesehen). */
    int beauty = -1;
    String beautyFlaws = "";
    long beautyCheckedAt;
    /** Wie hoch die eigenen Ansprueche an das Aussehen sind. */
    int ambition() {
        de.nacedev.npcmod.social.Personality t = npc.mind().traits;
        return 45 + Math.round(30.0F * t.sociability + 15.0F * (1.0F - t.greed));
    }

    @Override
    public void tick() {
        long now = level().getGameTime();
        if (now % 100L == 0L) {
            npc.aiBrain().tickDay(level().getDayTime() / 24000L);
            shapeRewards(now);
        }
        if (pausedAt != 0L) {
            long away = now - pausedAt;
            pausedAt = 0L;
            if (current != null && (away < 0L || away > 600L)) {
                current.abort();
                current = null;
                endSkill(Step.FAILED);
            }
        }
        chatter();
        if (now % 20L == 0L) de.nacedev.npcmod.ai.llm.Thoughts.tick(this, now);
        if (npc.isSleeping()) {
            if (!level().isNight()) {
                npc.stopSleeping();
                chatMaybe(pick(new String[]{"Guten Morgen!", "Ausgeschlafen. Weiter geht's!", "Morgen! Heute schaffen wir was."}));
            } else {
                status("Schläft");
                return;
            }
        }
        if (npc.isChild()) {
            childLife();
            return;
        }
        // Nachdenken: haengt er fest oder dreht sich im Kreis?
        Step remedy = thinking.tick(now, current, idle && current == null);
        if (thinking.consumeTrigger()) {
            if (current != null) {
                current.abort();
                finished(current, Step.FAILED);
                endSkill(Step.FAILED);
            }
            mover.stop();
            current = remedy;
            skill = null;
            idle = false;
            if (remedy != null) {
                goal = remedy.name();
                stepStart = now;
                watchStill = 0;
            } else {
                think = 1;
            }
            return;
        }
        if (current != null && skill != null && npc.settings.skillDisabled(skill.name())) {
            // Mit dem Zauberstab gesperrt: sofort aufhoeren
            current.abort();
            finished(current, Step.FAILED);
            skill = null;
            npc.aiBrain().cancel(senses(), allowedSkills(), now, npc.getRandom());
            bigState = null;
            current = null;
            think = 1;
            return;
        }
        // Begrenzter Arbeitsbereich: zu weit draussen (Kampf, Sturz, Grenze gerade erst eingestellt)? Zurueck in sein Gebiet
        if (now % 20L == 0L && current != areaReturn && npc.outsideWorkArea(npc.blockPosition(), 6.0D)) {
            returnToArea(now);
            return;
        }
        if (current != null) {
            int r = current.tick();
            if (r == Step.RUNNING) {
                if (!watchdog(now)) return;
                remember(current.name() + " hing fest");
                current.abort();
                npc.reward(-1.0F, "kam nicht weiter");
                r = Step.FAILED;
            }
            finished(current, r);
            endSkill(r);
            current = null;
            return;
        }
        if (--think > 0) {
            // Nichts zu tun: zur Heimat gehen (jeden Tick, damit Laufen und Befreien fluessig gehen)
            if (idle) mover.stand(home(), false);
            return;
        }
        think = 10;
        current = decide();
        idle = current == null;
        if (current == null) {
            status(goal);
            mover.stand(home(), false);
        } else {
            goal = current.name();
            stepStart = now;
            watchStill = 0;
            watchPos = npc.blockPosition();
        }
    }

    /** Der Rueckweg ins eigene Gebiet (nicht gelernt, keine Belohnung oder Strafe). */
    @Nullable
    private Step areaReturn;
    /** Wie oft er schon in sein Gebiet zurueckgekehrt ist (Statistik/Tests). */
    public int areaReturns;

    private void returnToArea(long now) {
        if (current != null) {
            current.abort();
            remember(current.name() + " (außerhalb seines Gebiets)");
            if (skill != null) {
                skill = null;
                npc.aiBrain().cancel(senses(), allowedSkills(), now, npc.getRandom());
                bigState = null;
            }
        }
        mover.stop();
        areaReturns++;
        areaReturn = new CivSteps.Travel(this, home(), "Geht zurück in sein Gebiet", Math.max(2, Math.min(6, npc.settings.radius / 2)));
        current = areaReturn;
        goal = current.name();
        stepStart = now;
        watchStill = 0;
        watchPos = npc.blockPosition();
        idle = false;
    }

    /** Liegt die Stelle in seinem Gebiet? (Unbegrenzt oder ausserhalb der Oberwelt: immer.) */
    boolean inArea(BlockPos p) {
        return !npc.outsideWorkArea(p, 0.0D);
    }

    /** Ist sein Arbeitsbereich begrenzt? */
    boolean limited() {
        return !npc.settings.unlimited();
    }

    /** Alten Stollen aufgeben und einen neuen anfangen. */
    void restartMine() {
        mineRestarts++;
        mine.cursor = null;
        mine.trail.clear();
        mineEntrance = null;
        remember("neuer Stollen");
    }

    // ------------------------------------------------------------------ Mehr Belohnungen (kleine, haeufige Signale)

    private final java.util.Set<String> seenItems = new java.util.HashSet<>();
    private final it.unimi.dsi.fastutil.longs.LongOpenHashSet visitedChunks = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
    private int lastFreed;

    boolean canEat() {
        return hasFood() && (npc.hunger.food < 20 || npc.getHealth() < npc.getMaxHealth());
    }

    boolean canSleep() {
        ServerLevel level = level();
        return (level.isNight() || level.isThundering()) && bedPos != null && level.getBlockState(bedPos).getBlock() instanceof BedBlock
                && npc.blockPosition().distSqr(bedPos) < 96 * 96;
    }

    int buildMaterial() {
        return count(s -> s.is(ItemTags.PLANKS) || s.is(ItemTags.LOGS) || s.is(Tags.Items.COBBLESTONE) || s.is(Items.STONE_BRICKS));
    }

    /** Stil-Vorlieben beim freien Bauen (gelernt: was hat Spass gemacht und gut ausgesehen?). */
    final float[] style = new float[4];
    int lastFreeBuildKind = -1;
    /** Wie viele Bloecke er schon nach eigenen Ideen gesetzt hat. */
    public int freeBuildBlocks;
    /** Warum zuletzt nichts Eigenes gebaut wurde (Fehlersuche). */
    public String freeBuildWhy = "";
    final List<BlockPos> freeBuilds = new ArrayList<>();
    @Nullable
    private Skill prevSkill1, prevSkill2;
    private float wealthSample = -1.0F;
    private int placedSample;
    private int itemsKnownSample;
    private int placesSample;
    private float healthSample = 20.0F;

    /** Beduerfnisse aktualisieren: was hat sich in den letzten 5 Sekunden getan? */
    private void updateNeeds(long now) {
        de.nacedev.npcmod.ai.Needs n = npc.needs;
        ServerLevel level = level();
        boolean night = level.isNight();
        de.nacedev.npcmod.social.Personality t = npc.mind().traits;
        // Energie
        if (npc.isSleeping()) n.add(de.nacedev.npcmod.ai.Needs.Need.ENERGY, -0.08F);
        else n.add(de.nacedev.npcmod.ai.Needs.Need.ENERGY, (night ? 0.006F : 0.0025F) * (current instanceof PlayerSteps.Mine ? 1.5F : 1.0F));
        // Sicherheit
        int monsters = level.getEntitiesOfClass(net.minecraft.world.entity.monster.Monster.class, npc.getBoundingBox().inflate(16.0D)).size();
        float hurtNow = Math.max(0.0F, healthSample - npc.getHealth()) / 6.0F;
        healthSample = npc.getHealth();
        float danger = 0.7F * (1.0F - npc.getHealth() / npc.getMaxHealth()) + 0.12F * Math.min(4, monsters) + Math.min(0.4F, hurtNow);
        BlockPos feet = npc.blockPosition();
        for (BlockPos p : BlockPos.betweenClosed(feet.offset(-2, -1, -2), feet.offset(2, 1, 2))) {
            if (BlockRules.isLava(level.getBlockState(p))) {
                danger += 0.3F;
                break;
            }
        }
        n.set(de.nacedev.npcmod.ai.Needs.Need.SAFETY, danger);
        // Gesellschaft
        n.add(de.nacedev.npcmod.ai.Needs.Need.SOCIAL, 0.004F * (0.5F + t.sociability));
        if (npc.mind().inConversation()) n.add(de.nacedev.npcmod.ai.Needs.Need.SOCIAL, -0.08F);
        int close = 0;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, npc.getBoundingBox().inflate(8.0D), de.nacedev.npcmod.social.SocialWorld::isPerson)) {
            if (e != npc && npc.mind().isFriendOrAlly(e.getUUID())) close++;
        }
        n.add(de.nacedev.npcmod.ai.Needs.Need.SOCIAL, -0.02F * Math.min(3, close));
        // Neugier und Langeweile
        n.add(de.nacedev.npcmod.ai.Needs.Need.CURIOSITY, 0.004F);
        n.add(de.nacedev.npcmod.ai.Needs.Need.BOREDOM, 0.002F);
        int known = seenItems.size();
        if (known > itemsKnownSample) n.add(de.nacedev.npcmod.ai.Needs.Need.CURIOSITY, -0.1F * (known - itemsKnownSample));
        itemsKnownSample = known;
        int places = 0;
        for (de.nacedev.npcmod.ai.PlaceMemory.Kind k : de.nacedev.npcmod.ai.PlaceMemory.Kind.values()) places += npc.places().count(k);
        if (places > placesSample) n.add(de.nacedev.npcmod.ai.Needs.Need.CURIOSITY, -0.05F * Math.min(4, places - placesSample));
        placesSample = places;
        // Ehrgeiz und Gier: Reichtum waechst?
        float w = de.nacedev.npcmod.ai.Economy.wealth(npc);
        if (wealthSample >= 0.0F && w > wealthSample) {
            n.add(de.nacedev.npcmod.ai.Needs.Need.GREED, -0.01F * (w - wealthSample) / 5.0F);
            n.add(de.nacedev.npcmod.ai.Needs.Need.AMBITION, -0.005F * (w - wealthSample) / 5.0F);
        }
        wealthSample = w;
        n.add(de.nacedev.npcmod.ai.Needs.Need.GREED, 0.002F);
        n.add(de.nacedev.npcmod.ai.Needs.Need.AMBITION, 0.003F);
        // Kreativitaet: Bloecke gesetzt (Haus, Stadt, Verschoenern, freies Bauen)
        int placed = worker.placed;
        n.add(de.nacedev.npcmod.ai.Needs.Need.CREATIVITY, 0.003F - 0.01F * Math.max(0, placed - placedSample));
        placedSample = placed;
        // Heimweh: nachts weit weg von zu Hause
        double home = Math.sqrt(feet.distSqr(home()));
        if (night && home > 48) n.add(de.nacedev.npcmod.ai.Needs.Need.COMFORT, 0.02F);
        else if (home < 16) n.add(de.nacedev.npcmod.ai.Needs.Need.COMFORT, -0.03F - (beauty > 60 ? 0.01F : 0.0F));
        else n.add(de.nacedev.npcmod.ai.Needs.Need.COMFORT, 0.002F);
        StringBuilder why = new StringBuilder();
        float r = n.reward(why);
        if (Math.abs(r) > 0.001F) npc.aiBrain().reward(r, r > 0.3F && why.length() > 0 ? why.toString() : (r > 0 ? "Bedürfnis gestillt" : "Bedürfnisse"));
    }

    /** Langeweile durch Wiederholung: immer wieder dieselbe Taetigkeit (wird bei jeder Entscheidung geprueft). */
    private void boredomFrom(Skill chosen) {
        if (chosen == prevSkill1 && chosen == prevSkill2) npc.needs.add(de.nacedev.npcmod.ai.Needs.Need.BOREDOM, 0.08F);
        else if (chosen != prevSkill1) npc.needs.add(de.nacedev.npcmod.ai.Needs.Need.BOREDOM, -0.06F);
        prevSkill2 = prevSkill1;
        prevSkill1 = chosen;
    }

    /** Alle 5 Sekunden: Neues entdeckt? Neue Gegend? Gefahr? Stillstand? Selbst einen Weg gefunden? */
    private void shapeRewards(long now) {
        de.nacedev.npcmod.ai.Brain b = npc.aiBrain();
        updateNeeds(now);
        for (int i = 0; i < npc.getInventory().getContainerSize(); i++) {
            ItemStack st = npc.getInventory().getItem(i);
            if (st.isEmpty()) continue;
            String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem()).toString();
            if (seenItems.add(id) && seenItems.size() > 3) {
                b.reward(0.3F, "Neues Item: " + st.getHoverName().getString());
                break;
            }
        }
        long chunk = npc.chunkPosition().toLong() ^ ((long) level().dimension().location().hashCode() << 40);
        if (visitedChunks.size() < 4096 && visitedChunks.add(chunk) && visitedChunks.size() > 1) {
            b.reward(0.05F, null);
            npc.needs.add(de.nacedev.npcmod.ai.Needs.Need.CURIOSITY, -0.03F);
            npc.needs.add(de.nacedev.npcmod.ai.Needs.Need.BOREDOM, -0.04F);
        } else if (current instanceof CivSteps.Explore || current instanceof CivSteps.Travel) {
            // Immer wieder dieselbe Strecke laufen ist langweilig
            npc.needs.add(de.nacedev.npcmod.ai.Needs.Need.BOREDOM, 0.004F);
        }
        if (thinking.stillSince >= 0L && now - thinking.stillSince > 1200L && current != null && !(current instanceof PlayerSteps.Sleep)
                && !(current instanceof SocialSteps.Shelter) && !(current instanceof HouseBuilder) && !(current instanceof CivSteps.Builder)
                && !(current instanceof SmeltStep) && !(current instanceof SocialSteps.Talk)) {
            b.reward(-0.15F, "Stillstand");
        }
        BlockPos feet = npc.blockPosition();
        for (BlockPos p : BlockPos.betweenClosed(feet.offset(-1, -1, -1), feet.offset(1, 1, 1))) {
            if (BlockRules.isLava(level().getBlockState(p))) {
                b.reward(-0.2F, "zu nah an der Lava");
                break;
            }
        }
        if (mover.freedCount > lastFreed) {
            b.reward(0.3F * Math.min(3, mover.freedCount - lastFreed), "selbst befreit");
            lastFreed = mover.freedCount;
        }
        if (npc.isSleeping() && level().isNight()) b.reward(0.02F, null);
    }

    /** Stillstand erkennen: zwei Minuten ohne Bewegung, ohne Arbeit am Block und ohne neue Sachen = haengt fest. */
    private boolean watchdog(long now) {
        if ((now - stepStart) % 600L != 599L) return false;
        if (current instanceof PlayerSteps.Sleep || current instanceof SocialSteps.Shelter || current instanceof SmeltStep
                || current instanceof SocialSteps.Talk || current instanceof DragonSteps.OpenEndPortal o && o.waiting()) return now - stepStart > 24000L;
        int work = worker.broken + worker.placed + mover.freedCount;
        int items = Inv.countAll(npc, s -> true);
        boolean still = npc.blockPosition().distSqr(watchPos) < 4.0D && work == watchWork && items == watchItems;
        watchPos = npc.blockPosition();
        watchWork = work;
        watchItems = items;
        watchStill = still ? watchStill + 1 : 0;
        return watchStill >= 4 || now - stepStart > 36000L;
    }

    /** Die letzten Erlebnisse (fuer das eigene Nachdenken). */
    public String recentEvents() {
        List<String> out = new ArrayList<>();
        for (String h : history) {
            int at = h.lastIndexOf('@');
            String t = at > 0 ? h.substring(0, at) : h;
            out.add(t.replace(" FEHL", " (ging schief)").replace(" ok", " (geschafft)"));
        }
        return String.join("; ", out.subList(Math.max(0, out.size() - 4), out.size()));
    }

    public boolean[] allowedSkillsPublic() {
        return allowedSkills();
    }

    public String currentSkillTitle() {
        return skill != null ? skill.title : current != null ? current.name() : goal;
    }

    public long secondsInSkill() {
        return Math.max(0L, (level().getGameTime() - stepStart) / 20L);
    }

    public int problemCount() {
        return thinking.problems;
    }

    public String problemsText() {
        StringBuilder b = new StringBuilder();
        if (!thinking.lastThought.isEmpty()) b.append(thinking.lastThought);
        if (npc.needs.get(de.nacedev.npcmod.ai.Needs.Need.BOREDOM) > 0.6F) {
            if (b.length() > 0) b.append(" ");
            b.append("Du machst seit einer Weile immer das Gleiche.");
        }
        if (npc.hunger.food <= 6 && !hasFood()) {
            if (b.length() > 0) b.append(" ");
            b.append("Du hast Hunger und nichts zu essen.");
        }
        if (npc.mind().xp.fightsLost >= 2) {
            if (b.length() > 0) b.append(" ");
            b.append("Du hast schon ").append(npc.mind().xp.fightsLost).append(" Kämpfe verloren.");
        }
        return b.toString();
    }

    private void remember(String what) {
        if (history.size() >= 8) history.pollFirst();
        history.addLast(what + "@" + (level().getGameTime() % 100000L));
    }

    private void finished(Step step, int result) {
        remember(step.name() + (result == Step.DONE ? " ok" : " FEHL"));
        if (step instanceof PlayerSteps.Mine m) {
            if (m.blockedWithoutProgress()) {
                // Zweimal hintereinander festgefahren: neuen Stollen an anderer Stelle in andere Richtung anfangen
                if (++mineBlockedStreak >= 2) {
                    mineBlockedStreak = 0;
                    mineRestarts++;
                    mine.cursor = null;
                    mine.trail.clear();
                    mineEntrance = null;
                    remember("neuer Stollen");
                }
            } else if (mine.dug > m.dugAtStart) {
                mineBlockedStreak = 0;
            }
        }
        if (result == Step.FAILED) {
            failures++;
            if (failures > 3) {
                think = 100;
                failures = 0;
            }
        } else {
            failures = 0;
        }
        if (step instanceof HouseBuilder hb) {
            houseIndex = hb.index;
            if (result == Step.DONE && hb.done()) {
                houseBuilt = true;
                milestone("house", "Mein Haus ist fertig! Kommt mich besuchen bei " + hb.origin.toShortString() + ".");
                npc.reward(4.0F, "Haus fertig");
            } else if (!hb.missing.isEmpty()) {
                chatMaybe("Mir fehlen " + hb.missing + " für mein Haus. Ich hole mehr.");
            }
        }
        if (step instanceof CraftStep cs && cs.crafted > 0) onCrafted();
        if (step instanceof PlayerSteps.Deposit) npc.mind().recordOwnChest();
        if (step instanceof PlayerSteps.BuildPortal && portalBuilt) {
            milestone("portal", "Das Netherportal steht! Gleich geht's los.");
            npc.reward(4.0F, "Netherportal gebaut");
        }
    }

    private void onCrafted() {
        int pick = pickTier();
        if (pick >= 0 && milestones.add("wpick")) {
            npc.chat("Meine erste Spitzhacke!");
            npc.reward(1.0F, "erste Spitzhacke");
        }
        if (pick >= 1 && milestones.add("spick")) {
            npc.chat("Steinwerkzeuge sind fertig.");
            npc.reward(1.5F, "Steinwerkzeug");
        }
        if (pick >= 2 && milestones.add("ipick")) {
            npc.chat("Eisenspitzhacke! Jetzt kann ich nach Diamanten suchen.");
            npc.reward(2.5F, "Eisenspitzhacke");
        }
        if (pick >= 3 && milestones.add("dpick")) {
            npc.chat("Diamantspitzhacke!!! Jetzt fehlt nur noch Obsidian.");
            npc.reward(4.0F, "Diamantspitzhacke");
        }
        if (ironArmorPieces() >= 4 && milestones.add("armor")) {
            npc.chat("Volle Rüstung! Mir kann keiner was.");
            npc.reward(3.0F, "volle Rüstung");
        }
        if (count(s -> s.is(Items.ENDER_EYE)) > 0 && milestones.add("eye")) {
            teamReward(3.0F, "erstes Enderauge");
            npc.chat("Mein erstes Enderauge! Damit finden wir die Festung.");
        }
    }

    /** Belohnung fuer mich und (halb so viel) fuer mein ganzes Team - Teamgeist. */
    void teamReward(float r, String why) {
        npc.reward(r, why);
        de.nacedev.npcmod.social.AllianceData.Alliance a = npc.mind().alliance();
        if (a == null) return;
        for (java.util.UUID id : a.members.keySet()) {
            if (id.equals(npc.getUUID())) continue;
            LivingEntity e = de.nacedev.npcmod.social.SocialWorld.find(level(), id);
            if (e instanceof NpcEntity n) n.reward(r * 0.5F, "Team: " + why);
        }
    }

    // ------------------------------------------------------------------ Entscheiden

    @Nullable
    private Step decide() {
        net.minecraft.resources.ResourceKey<Level> dim = level().dimension();
        Step reflex = dim == Level.NETHER ? reflexNether() : dim == Level.END ? reflexEnd() : reflexOverworld();
        if (reflex != null) {
            skill = null;
            return reflex;
        }
        if (debugSocialOnly) {
            Step s = socialStep();
            skill = null;
            return s;
        }
        if (debugForce != null) {
            Step s = make(debugForce);
            if (s != null) {
                npc.aiBrain().begin(debugForce.ordinal(), senses(), level().getGameTime());
                skill = debugForce;
                wealthAtStart = de.nacedev.npcmod.ai.Economy.wealth(npc);
                skillStart = level().getGameTime();
            }
            return s;
        }
        return deliberate();
    }

    /**
     * Das Gehirn waehlt eine Faehigkeit. Moeglich ist nur, was gerade geht (wie bei einem Spieler, der ohne
     * Spitzhacke keinen Stein abbauen kann). Was davon am meisten bringt, hat der NPC aus Erfahrung gelernt.
     */
    @Nullable
    private Step deliberate() {
        de.nacedev.npcmod.ai.Brain brain = npc.aiBrain();
        long now = level().getGameTime();
        float[] s = senses();
        boolean[] ok = allowedSkills();
        float[] inst = instinct(ok);
        de.nacedev.npcmod.ai.BigBrain big = de.nacedev.npcmod.ai.SharedBrains.big();
        de.nacedev.npcmod.ai.BigBrain.State bs = big != null ? perceive(s) : null;
        brain.external = big != null ? big.q(bs) : null;
        brain.externalWeight = big != null ? big.weight() : 0.0F;
        brain.advice = thoughts.advice(ok, now);
        int a = brain.choose(s, ok, inst, npc.getRandom());
        if (a < 0) return null;
        Step step = make(Skill.byIndex(a));
        if (step == null) {
            // Ging doch nicht: daraus lernen, dann dem Instinkt folgen
            brain.begin(a, s, now);
            brain.reward(-0.3F, null);
            float r0 = brain.finish(s, ok, false, now, npc.getRandom());
            if (big != null) big.remember(bs, a, r0, bs, ok, false, new float[de.nacedev.npcmod.ai.BigBrain.PRED]);
            if (brain.followedAdvice) thoughts.adviceResult(false, r0, brain.avgReward);
            ok[a] = false;
            a = -1;
            float best = 0.0F;
            for (int i = 0; i < ok.length; i++) {
                if (ok[i] && inst[i] > best) {
                    best = inst[i];
                    a = i;
                }
            }
            if (a < 0) return null;
            step = make(Skill.byIndex(a));
            if (step == null) return null;
            brain.lastWhy = "Instinkt";
        }
        brain.begin(a, s, now);
        bigState = bs;
        followingAdvice = brain.followedAdvice;
        skill = Skill.byIndex(a);
        boredomFrom(skill);
        wealthAtStart = de.nacedev.npcmod.ai.Economy.wealth(npc);
        skillStart = now;
        lastChoice = skill.title + " (" + brain.lastWhy + ")";
        return step;
    }

    // ------------------------------------------------------------------ Effizienz

    /** Was sich lohnt (Ertrag pro Minute je Taetigkeit und Weg) - selbst gemessen und von Freunden gehoert. */
    public final de.nacedev.npcmod.ai.Efficiency efficiency = new de.nacedev.npcmod.ai.Efficiency();
    /** Welcher Weg fuer die laufende Taetigkeit gewaehlt wurde (z.B. "IRON:stelle"). */
    @Nullable
    private String method;

    static boolean gathering(Skill s) {
        return switch (s) {
            case WOOD, STONE, IRON, DIAMOND, GOLD, FOOD, BLAZE, PEARL, ARCHERY, FARM -> true;
            default -> false;
        };
    }

    /**
     * Erz holen: bekannte Stelle oder Stollen? Gewaehlt nach dem, was sich bisher gelohnt hat. Gibt den Ausflug zur
     * bekannten Stelle zurueck oder null (dann wird ein Stollen gegraben).
     */
    @Nullable
    private Step oreMethod(Skill sk, de.nacedev.npcmod.ai.PlaceMemory.Kind kind, Predicate<net.minecraft.world.level.block.state.BlockState> ore, String title, int tier) {
        CivSteps.OreTrip trip = CivSteps.OreTrip.create(this, kind, ore, title, tier);
        if (trip == null) {
            method = sk.name() + ":stollen";
            return null;
        }
        // Erste Schaetzung (bevor er es selbst probiert hat): eine bekannte Ader ist meist schneller
        float guess = sk == Skill.DIAMOND ? 40.0F : sk == Skill.GOLD ? 15.0F : 12.0F;
        int m = efficiency.choose(sk.name(), new String[]{"stelle", "stollen"}, new float[]{guess, guess * 0.5F}, npc.getRandom());
        if (m == 0) {
            method = sk.name() + ":stelle";
            return trip;
        }
        method = sk.name() + ":stollen";
        return null;
    }

    /** Am Ende einer Sammel-Taetigkeit: Ertrag pro Minute messen, mit dem Ueblichen vergleichen, daraus lernen. */
    private void measureEfficiency(Skill sk, float gained, long ticks) {
        if (!gathering(sk) || ticks < 60L) {
            method = null;
            return;
        }
        de.nacedev.npcmod.ai.Efficiency e = efficiency;
        float minutes = Math.max(100L, ticks) / 1200.0F;
        float rate = gained / minutes;
        if (e.samples >= 3) {
            float bonus = net.minecraft.util.Mth.clamp((rate - e.avgRate) / Math.max(2.0F, Math.abs(e.avgRate)), -1.0F, 1.0F) * 0.6F;
            npc.aiBrain().reward(bonus, bonus > 0.3F ? "Effizient gearbeitet" : bonus < -0.3F ? "Uneffizient" : null);
        }
        e.record(sk.name(), gained, ticks, true);
        if (method != null && method.startsWith(sk.name() + ":")) e.record(method, gained, ticks, false);
        method = null;
    }

    /** Was er gerade sieht und spuert, fuer das Grosshirn. */
    de.nacedev.npcmod.ai.BigBrain.State perceive(float[] s) {
        return new de.nacedev.npcmod.ai.BigBrain.State(de.nacedev.npcmod.ai.Perception.capture(npc), s.clone());
    }

    @Nullable
    private de.nacedev.npcmod.ai.BigBrain.State bigState;
    private boolean followingAdvice;
    /** Letzte Ueberraschung (wie falsch das Grosshirn den Ausgang vorhergesagt hat). */
    public float lastSurprise;
    /** Eigenes Nachdenken mit dem Sprachmodell. */
    public final de.nacedev.npcmod.ai.llm.Thoughts thoughts = new de.nacedev.npcmod.ai.llm.Thoughts();

    /**
     * Entscheidung abschliessen: Ueberraschung (Neugier) bewerten, persoenliches Gehirn lernen lassen und die
     * Erfahrung ans Grosshirn weitergeben.
     */
    private void finishDecision(boolean end) {
        de.nacedev.npcmod.ai.Brain brain = npc.aiBrain();
        int action = brain.currentAction();
        long now = level().getGameTime();
        float[] s2 = senses();
        boolean[] ok2 = allowedSkills();
        de.nacedev.npcmod.ai.BigBrain big = de.nacedev.npcmod.ai.SharedBrains.big();
        de.nacedev.npcmod.ai.BigBrain.State bs = bigState, bs2 = null;
        float[] change = null;
        if (big != null && bs != null && action >= 0) {
            bs2 = perceive(s2);
            change = de.nacedev.npcmod.ai.BigBrain.change(bs.senses(), s2);
            float sur = big.surprise(bs, action, change);
            lastSurprise = sur;
            // Neugier: was anders kam als erwartet, war lehrreich
            if (sur > 0.03F && !end) brain.reward(Math.min(0.8F, sur * 2.0F), "Neues verstanden");
        }
        float r = brain.finish(s2, ok2, end, now, npc.getRandom());
        if (big != null && bs != null && action >= 0) big.remember(bs, action, r, end ? null : bs2, ok2, end, change);
        if (followingAdvice) thoughts.adviceResult(true, r, brain.avgReward);
        followingAdvice = false;
        bigState = null;
    }

    /** Aufgabe vorbei: Belohnung abrechnen und lernen. */
    private void endSkill(int result) {
        if (skill == null) return;
        de.nacedev.npcmod.ai.Brain brain = npc.aiBrain();
        float dw = de.nacedev.npcmod.ai.Economy.wealth(npc) - wealthAtStart;
        brain.reward(net.minecraft.util.Mth.clamp(dw * 0.03F, -3.0F, 3.0F), dw >= 30.0F ? "reicher geworden" : dw <= -30.0F ? "Sachen verloren" : null);
        measureEfficiency(skill, dw, level().getGameTime() - skillStart);
        if (result == Step.DONE) brain.reward(0.2F, null);
        else brain.reward(-0.4F, skill.title + " ging schief");
        thinking.onSkillEnd(skill, result == Step.DONE);
        lastSkill = skill;
        lastResult = result == Step.DONE ? 1 : -1;
        finishDecision(false);
        skill = null;
        if (brain.decisions % 25 == 0 && level().getServer() != null) de.nacedev.npcmod.ai.WorldMind.get(level().getServer()).contribute(brain);
    }

    // ------------------------------------------------------------------ Reflexe (werden nicht gelernt)

    @Nullable
    private Step reflexOverworld() {
        ServerLevel level = level();
        long now = level.getGameTime();
        if (netherPortal != null) {
            netherTrips++;
            lastNetherTrip = now;
            netherPortal = null;
            npc.chat(pick(new String[]{"Zurück aus dem Nether! Das war heiß.", "Wieder in der Oberwelt.", "Puh, zurück. Schaut mal, was ich mitgebracht habe!"}));
        }
        // Zu den Verbuendeten ziehen (wer treu und gesellig ist)
        BlockPos moveTo = limited() ? null : npc.mind().settleTarget(base());
        if (moveTo != null) relocate(moveTo);
        if (respawned && chestOk()) {
            respawned = false;
            return new PlayerSteps.Deposit(this, baseChest,
                    s -> s.getItem() instanceof TieredItem || s.getItem() instanceof ArmorItem || PlayerSteps.isFood(s, npc));
        }
        respawned = false;
        if (deathPos != null) {
            BlockPos d = deathPos;
            deathPos = null;
            if (now - deathTime < 5000L && d.distSqr(npc.blockPosition()) < 96 * 96 && !level.isNight() && d.getY() >= npc.getBlockY() - 4) {
                chatMaybe("Ich hole meine Sachen zurück!");
                return new PlayerSteps.Recover(this, d);
            }
        }
        if (Inv.freeSlots(npc.getInventory()) <= 3) {
            dropJunk();
            if (Inv.freeSlots(npc.getInventory()) <= 3 && chestOk()) return new PlayerSteps.Deposit(this, baseChest, null);
        }
        quickCraft();
        if (!hasTable() && count(s -> s.is(ItemTags.PLANKS)) >= 4) return new CraftStep(this, Recipes.CRAFTING_TABLE, 1);
        return null;
    }

    @Nullable
    private Step reflexNether() {
        ServerLevel level = level();
        long now = level.getGameTime();
        if (netherPortal == null) {
            netherPortal = npc.blockPosition();
            netherSince = now;
            if (milestones.add("nether")) {
                npc.chat("Ich bin im Nether! Hier ist es ganz schön heiß.");
                teamReward(3.0F, "im Nether");
            }
        }
        boolean timeUp = now - netherSince > 12000L;
        if (timeUp || npc.getHealth() < npc.getMaxHealth() * 0.4F || Inv.freeSlots(npc.getInventory()) <= 2) {
            if (timeUp) chatMaybe("Genug Nether für heute. Ich gehe zurück.");
            return new PlayerSteps.EnterPortal(this, netherPortal);
        }
        return null;
    }

    boolean endVisited;
    private boolean inEndNow;

    @Nullable
    private Step reflexEnd() {
        if (!endVisited) {
            endVisited = true;
            teamReward(6.0F, "im End angekommen");
            npc.chat("Wir sind im End! Jetzt holen wir uns den Drachen!");
        }
        inEndNow = true;
        return null;
    }

    /** Nachts lieber Endermen jagen als schlafen (wenn noch Perlen fehlen und er sich das zutraut). */
    private boolean wantsNightHunt() {
        return dragonStage() >= 3 && eyesStillNeeded() > pearls() && swordTier() >= 2 && ironArmorPieces() >= 3
                && npc.getHealth() > npc.getMaxHealth() * 0.7F;
    }

    // ------------------------------------------------------------------ Sinne

    private static float log(int n, float scale) {
        return (float) (Math.log1p(Math.max(0, n)) / Math.log1p(scale));
    }

    /** Was der NPC ueber seine Lage weiss - die Eingaben fuer sein neuronales Netz. */
    float[] senses() {
        float[] s = new float[de.nacedev.npcmod.ai.Brain.INPUTS];
        ServerLevel level = level();
        net.minecraft.resources.ResourceKey<Level> dim = level.dimension();
        de.nacedev.npcmod.ai.WorldMind world = level.getServer() != null ? de.nacedev.npcmod.ai.WorldMind.get(level.getServer()) : null;
        de.nacedev.npcmod.ai.WorldMind.Team team = team();
        s[0] = 1.0F;
        s[1] = npc.getHealth() / npc.getMaxHealth();
        s[2] = level.isNight() ? 1.0F : 0.0F;
        s[3] = dim == Level.OVERWORLD ? 1.0F : 0.0F;
        s[4] = dim == Level.NETHER ? 1.0F : 0.0F;
        s[5] = dim == Level.END ? 1.0F : 0.0F;
        s[6] = (pickTier() + 1) / 5.0F;
        s[7] = (swordTier() + 1) / 5.0F;
        s[8] = ironArmorPieces() / 4.0F;
        s[9] = log(count(st -> PlayerSteps.isFood(st, npc)), 16);
        s[10] = log(count(st -> st.is(ItemTags.LOGS)) * 4 + count(st -> st.is(ItemTags.PLANKS)), 64);
        s[11] = log(count(st -> st.is(ItemTags.STONE_CRAFTING_MATERIALS)), 64);
        s[12] = log(count(st -> st.is(Tags.Items.INGOTS_IRON) || st.is(Items.RAW_IRON)), 24);
        s[13] = log(count(st -> st.is(Tags.Items.GEMS_DIAMOND)), 8);
        s[14] = Math.min(1.0F, count(st -> st.is(Items.OBSIDIAN)) / 10.0F);
        s[15] = houseBuilt ? 1.0F : 0.0F;
        s[16] = portalBuilt ? 1.0F : 0.0F;
        s[17] = Inv.freeSlots(npc.getInventory()) / (float) npc.getInventory().getContainerSize();
        s[18] = Math.min(1.0F, (rods() * 2 + powder()) / 12.0F);
        s[19] = Math.min(1.0F, pearls() / 12.0F);
        s[20] = Math.min(1.0F, eyes() / 12.0F);
        s[21] = strongholdKnown() ? 1.0F : 0.0F;
        s[22] = team.portalOpen ? 1.0F : 0.0F;
        s[23] = world != null && world.dragonDefeated ? 1.0F : 0.0F;
        de.nacedev.npcmod.social.AllianceData.Alliance a = npc.mind().alliance();
        s[24] = a == null ? 0.0F : Math.min(1.0F, a.members.size() / 6.0F);
        s[25] = log(npc.mind().taler, 200);
        s[26] = beauty < 0 ? 0.0F : beauty / 100.0F;
        s[27] = bedPos != null ? 1.0F : 0.0F;
        s[28] = npc.mind().family.hasPartner() ? 1.0F : 0.0F;
        s[29] = Math.min(1.0F, npc.mind().family.childIds.size() / 3.0F);
        s[30] = npc.places().isBad(npc.blockPosition(), dim, level.getGameTime(), 12) ? 1.0F : 0.0F;
        s[31] = Math.min(1.0F, level.getEntitiesOfClass(net.minecraft.world.entity.monster.Monster.class, npc.getBoundingBox().inflate(16.0D)).size() / 4.0F);
        s[32] = Math.min(1.0F, recentDeaths / 3.0F);
        s[33] = Math.min(1.0F, npc.mind().friends().size() / 5.0F);
        s[34] = de.nacedev.npcmod.util.Gear.hasBowAndArrows(npc) ? 1.0F : 0.0F;
        s[35] = log(gold(), 16);
        s[36] = Math.min(1.0F, team.townLevel / 4.0F);
        s[37] = dim == Level.NETHER ? Math.min(1.0F, (level.getGameTime() - netherSince) / 12000.0F) : 0.0F;
        s[38] = dragonStage() / 9.0F;
        s[39] = failures / 4.0F;
        // ---- Gelaende rund um ihn herum (wo kann er hin?)
        BlockPos feet = npc.blockPosition();
        int i = 40;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            s[i] = BlockRules.passableAir(level.getBlockState(feet.relative(d))) ? 1.0F : 0.0F;
            s[i + 4] = BlockRules.passableAir(level.getBlockState(feet.relative(d).above())) ? 1.0F : 0.0F;
            i++;
        }
        int open = 0;
        for (BlockPos p : BlockPos.betweenClosed(feet.offset(-1, -1, -1), feet.offset(1, 1, 1))) {
            if (BlockRules.passableAir(level.getBlockState(p))) open++;
        }
        s[48] = open / 27.0F;
        s[49] = level.canSeeSky(feet.above()) ? 1.0F : 0.0F;
        int surface = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, feet.getX(), feet.getZ());
        s[50] = Math.max(0.0F, Math.min(1.0F, (surface - feet.getY()) / 64.0F));
        s[51] = npc.isInWater() ? 1.0F : 0.0F;
        boolean lava = false;
        for (BlockPos p : BlockPos.betweenClosed(feet.offset(-3, -2, -3), feet.offset(3, 2, 3))) {
            if (BlockRules.isLava(level.getBlockState(p))) {
                lava = true;
                break;
            }
        }
        s[52] = lava ? 1.0F : 0.0F;
        s[53] = level.getMaxLocalRawBrightness(feet) / 15.0F;
        // ---- Wie laeuft es gerade?
        long now = level.getGameTime();
        s[54] = thinking.stillSince < 0L ? 0.0F : Math.min(1.0F, (now - thinking.stillSince) / 6000.0F);
        s[55] = (float) Math.min(1.0D, thinking.recentRadius() / 16.0D);
        s[56] = now - mover.lastUnreachable < 2400L ? 1.0F : 0.0F;
        s[57] = Math.min(1.0F, thinking.failStreak / 4.0F);
        s[58] = (float) Math.min(1.0D, Math.sqrt(feet.distSqr(home())) / 200.0D);
        s[59] = (feet.getY() + 64) / 384.0F;
        double t = (level.getDayTime() % 24000L) / 24000.0D * Math.PI * 2.0D;
        s[60] = (float) Math.sin(t);
        s[61] = (float) Math.cos(t);
        net.minecraft.world.entity.LivingEntity enemy = level.getNearestEntity(net.minecraft.world.entity.monster.Monster.class,
                net.minecraft.world.entity.ai.targeting.TargetingConditions.forCombat().range(32.0D), npc, npc.getX(), npc.getY(), npc.getZ(), npc.getBoundingBox().inflate(32.0D));
        s[62] = enemy == null ? 1.0F : (float) Math.min(1.0D, enemy.distanceTo(npc) / 32.0D);
        s[63] = Math.max(-1.0F, Math.min(1.0F, thinking.healthTrend() / 20.0F));
        ItemStack hand = npc.getMainHandItem();
        s[64] = hand.isDamageableItem() ? 1.0F - hand.getDamageValue() / (float) hand.getMaxDamage() : 0.0F;
        s[65] = has(Items.WATER_BUCKET) ? 1.0F : 0.0F;
        de.nacedev.npcmod.ai.PlaceMemory pm = npc.places();
        s[66] = Math.min(1.0F, (pm.count(de.nacedev.npcmod.ai.PlaceMemory.Kind.TREES) + pm.count(de.nacedev.npcmod.ai.PlaceMemory.Kind.IRON)
                + pm.count(de.nacedev.npcmod.ai.PlaceMemory.Kind.DIAMOND)) / 12.0F);
        int allies = 0;
        if (a != null) {
            for (java.util.UUID id : a.members.keySet()) {
                LivingEntity e = de.nacedev.npcmod.social.SocialWorld.find(level, id);
                if (e != null && e != npc && e.distanceToSqr(npc) < 32 * 32) allies++;
            }
        }
        s[67] = Math.min(1.0F, allies / 4.0F);
        NpcEntity partner = de.nacedev.npcmod.social.Family.partnerOf(npc);
        s[68] = partner != null && partner.distanceToSqr(npc) < 32 * 32 ? 1.0F : 0.0F;
        s[69] = Math.max(-1.0F, Math.min(1.0F, npc.aiBrain().today() / 50.0F));
        s[70] = lastSkill == null ? 0.0F : (lastSkill.ordinal() + 1) / (float) Skill.COUNT;
        s[71] = lastResult;
        int banned = 0;
        for (long b : bannedUntil) if (b > now) banned++;
        s[72] = Math.min(1.0F, banned / 5.0F);
        s[73] = thinking.busy() ? 1.0F : 0.0F;
        s[74] = mover.planning() ? 1.0F : 0.0F;
        s[75] = log(Inv.count(npc.getInventory(), de.nacedev.npcmod.entity.job.Tunneler::isFiller), 64);
        s[76] = log(count(st -> st.is(Items.ARROW)), 64);
        s[77] = level.isNight() && bedPos == null ? 1.0F : 0.0F;
        s[78] = log((int) de.nacedev.npcmod.ai.Economy.wealth(npc), 1000);
        s[79] = Math.min(1.0F, thinking.problems / 10.0F);
        // Koerper und Beduerfnisse (wie ein Spieler: Hunger, Muedigkeit, Langeweile ...)
        de.nacedev.npcmod.ai.Needs needs = npc.needs;
        for (int ni = 0; ni < de.nacedev.npcmod.ai.Needs.COUNT; ni++) s[80 + ni] = needs.level[ni];
        s[90] = npc.hunger.food / 20.0F;
        s[91] = npc.hunger.saturation / 20.0F;
        s[92] = hasFood() ? 1.0F : 0.0F;
        s[93] = bedPos != null ? 1.0F : 0.0F;
        s[94] = log(buildMaterial(), 64);
        s[95] = Math.min(1.0F, npc.mind().xp.fightsLost / 5.0F);
        return s;
    }

    // ------------------------------------------------------------------ Was gerade moeglich ist

    boolean[] allowedSkills() {
        boolean[] ok = allowedRaw();
        long now = level().getGameTime();
        int left = 0;
        for (int i = 0; i < ok.length; i++) {
            if (ok[i] && bannedUntil[i] > now) ok[i] = false;
            if (ok[i]) left++;
        }
        if (left == 0) ok = allowedRaw();
        return ok;
    }

    @Nullable
    Skill skillNow() {
        return skill;
    }

    void banSkill(Skill s, long ticks) {
        bannedUntil[s.ordinal()] = level().getGameTime() + ticks;
        npc.aiBrain().reward(-1.0F, s.title + " vorerst aufgegeben");
    }

    void dropJunkNow() {
        dropJunk();
    }

    BlockPos baseChestPos() {
        return baseChest;
    }

    @Nullable
    Recipes.Recipe craftWantedNow() {
        return craftWanted();
    }

    private boolean[] allowedRaw() {
        boolean[] ok = new boolean[Skill.COUNT];
        ServerLevel level = level();
        net.minecraft.resources.ResourceKey<Level> dim = level.dimension();
        int pick = pickTier();
        if (dim == Level.NETHER) {
            ok[Skill.BLAZE.ordinal()] = swordTier() >= 1 || de.nacedev.npcmod.util.Gear.hasBowAndArrows(npc);
            ok[Skill.PEARL.ordinal()] = gold() >= 2;
            ok[Skill.GOLD.ordinal()] = pick >= 0;
            ok[Skill.EXPLORE.ordinal()] = true;
            ok[Skill.RETURN.ordinal()] = netherPortal != null;
            ok[Skill.EAT.ordinal()] = canEat();
            if (limited()) onlyReturn(ok);
            return ok;
        }
        if (dim == Level.END) {
            ok[Skill.DRAGON.ordinal()] = !dragonDead();
            ok[Skill.RETURN.ordinal()] = dragonDead();
            ok[Skill.EAT.ordinal()] = canEat();
            if (limited()) onlyReturn(ok);
            return ok;
        }
        ok[Skill.WOOD.ordinal()] = true;
        ok[Skill.STONE.ordinal()] = pick >= 0;
        ok[Skill.IRON.ordinal()] = pick >= 1;
        ok[Skill.DIAMOND.ordinal()] = pick >= 2;
        ok[Skill.GOLD.ordinal()] = pick >= 2;
        ok[Skill.CRAFT.ordinal()] = craftWanted() != null;
        ok[Skill.SMELT.ordinal()] = smeltWanted() != null;
        ok[Skill.FOOD.ordinal()] = count(st -> PlayerSteps.isFood(st, npc)) < 12 && findPrey(false) != null;
        ok[Skill.HOUSE.ordinal()] = !houseBuilt && pick >= 1 && level.getGameTime() >= noHouseSiteUntil;
        ok[Skill.BEAUTIFY.ordinal()] = houseBuilt && houseOrigin != null && (beauty < 0 || beauty < 95);
        ok[Skill.STORE.ordinal()] = chestOk() && Inv.freeSlots(npc.getInventory()) < npc.getInventory().getContainerSize() - 6;
        ok[Skill.SOCIAL.ordinal()] = npc.mind().socialAllowed() && npc.getHealth() >= npc.getMaxHealth() * 0.4F;
        ok[Skill.TRADE.ordinal()] = marketPos() != null;
        ok[Skill.FAMILY.ordinal()] = de.nacedev.npcmod.social.Family.partnerOf(npc) != null;
        ok[Skill.PORTAL.ordinal()] = pick >= 3 && !portalBuilt;
        ok[Skill.NETHER.ordinal()] = portalBuilt && portalBase != null && ironArmorPieces() >= 2;
        ok[Skill.PEARL.ordinal()] = level.isNight() && swordTier() >= 1;
        ok[Skill.EYES.ordinal()] = pearls() > 0 && rods() + powder() > 0;
        ok[Skill.STRONGHOLD.ordinal()] = eyes() > 0 && !strongholdKnown();
        ok[Skill.END.ordinal()] = !dragonDead() && endPortalKnown() && (team().portalOpen || eyes() > 0);
        ok[Skill.ARCHERY.ordinal()] = pick >= 1 && !(has(Items.BOW) && count(st -> st.is(Items.ARROW)) >= 24);
        ok[Skill.TOWN.ordinal()] = houseBuilt && townAllowed();
        ok[Skill.EXPLORE.ordinal()] = true;
        ok[Skill.RETURN.ordinal()] = npc.blockPosition().distSqr(home()) > 160 * 160;
        ok[Skill.EAT.ordinal()] = canEat();
        ok[Skill.SLEEP.ordinal()] = canSleep();
        ok[Skill.BUILD.ordinal()] = houseBuilt && houseOrigin != null && buildMaterial() >= 20;
        ok[Skill.FARM.ordinal()] = houseBuilt && houseOrigin != null && hasHoe();
        if (limited()) {
            // Begrenzter Arbeitsbereich: keine Reisen in andere Dimensionen oder weit weg, nur Ziele im eigenen Gebiet
            ok[Skill.PORTAL.ordinal()] = false;
            ok[Skill.NETHER.ordinal()] = false;
            ok[Skill.STRONGHOLD.ordinal()] = false;
            ok[Skill.END.ordinal()] = false;
            if (npc.settings.radius < 12) ok[Skill.EXPLORE.ordinal()] = false;
            BlockPos market = marketPos();
            if (market != null && !inArea(market)) ok[Skill.TRADE.ordinal()] = false;
            NpcEntity partner = de.nacedev.npcmod.social.Family.partnerOf(npc);
            if (partner != null && !inArea(partner.blockPosition())) ok[Skill.FAMILY.ordinal()] = false;
            BlockPos town = team().townCenter;
            if (town != null && !inArea(town)) ok[Skill.TOWN.ordinal()] = false;
            if (npc.outsideWorkArea(npc.blockPosition(), 3.0D)) ok[Skill.RETURN.ordinal()] = true;
        }
        // Was der Besitzer mit dem Zauberstab gesperrt hat, kommt nicht in Frage
        for (Skill sk : Skill.ALL) if (npc.settings.skillDisabled(sk.name())) ok[sk.ordinal()] = false;
        return ok;
    }

    /** Begrenzt, aber gerade in Nether oder End: nur noch heimkehren (und essen), sobald das geht. */
    private static void onlyReturn(boolean[] ok) {
        if (!ok[Skill.RETURN.ordinal()]) return;
        boolean eat = ok[Skill.EAT.ordinal()];
        java.util.Arrays.fill(ok, false);
        ok[Skill.RETURN.ordinal()] = true;
        ok[Skill.EAT.ordinal()] = eat;
    }

    // ------------------------------------------------------------------ Instinkt (Startwissen, wird mit der Zeit unwichtiger)

    private float[] instinct(boolean[] ok) {
        float[] v = new float[Skill.COUNT];
        Skill main = instinctSkill();
        if (main != null && ok[main.ordinal()]) v[main.ordinal()] = 1.0F;
        // Nebenbei sinnvolle Dinge
        if (ok[Skill.SOCIAL.ordinal()]) v[Skill.SOCIAL.ordinal()] = Math.max(v[Skill.SOCIAL.ordinal()], 0.35F + 0.3F * npc.mind().traits.sociability);
        if (ok[Skill.FAMILY.ordinal()] && de.nacedev.npcmod.social.Family.canHaveChild(npc, de.nacedev.npcmod.social.Family.partnerOf(npc))) {
            v[Skill.FAMILY.ordinal()] = Math.max(v[Skill.FAMILY.ordinal()], 0.8F);
        }
        if (ok[Skill.BEAUTIFY.ordinal()] && beauty >= 0 && beauty < ambition()) v[Skill.BEAUTIFY.ordinal()] = Math.max(v[Skill.BEAUTIFY.ordinal()], 0.6F);
        if (ok[Skill.TRADE.ordinal()] && hasSurplus()) v[Skill.TRADE.ordinal()] = Math.max(v[Skill.TRADE.ordinal()], 0.45F);
        if (ok[Skill.TOWN.ordinal()]) v[Skill.TOWN.ordinal()] = Math.max(v[Skill.TOWN.ordinal()], 0.5F);
        if (ok[Skill.EXPLORE.ordinal()]) v[Skill.EXPLORE.ordinal()] = Math.max(v[Skill.EXPLORE.ordinal()], 0.1F);
        if (ok[Skill.BUILD.ordinal()]) v[Skill.BUILD.ordinal()] = Math.max(v[Skill.BUILD.ordinal()], 0.7F * npc.needs.get(de.nacedev.npcmod.ai.Needs.Need.CREATIVITY));
        // Bauchgefuehl: wer kaum Essen hat und ein Feld bestellen kann, sollte das tun
        if (ok[Skill.FARM.ordinal()] && count(s -> PlayerSteps.isFood(s, npc)) < 4) v[Skill.FARM.ordinal()] = Math.max(v[Skill.FARM.ordinal()], 0.4F);
        return v;
    }

    /** Was ein erfahrener Spieler jetzt tun wuerde (die alte, feste Reihenfolge - jetzt nur noch ein Rat). */
    @Nullable
    private Skill instinctSkill() {
        ServerLevel level = level();
        net.minecraft.resources.ResourceKey<Level> dim = level.dimension();
        // Koerper zuerst: Hunger und Muedigkeit (nur das Startgefuehl - gelernt wird spaeter selbst)
        if (canEat() && (npc.hunger.food <= 14 || npc.getHealth() < npc.getMaxHealth() * 0.5F && npc.hunger.food < 20)) return Skill.EAT;
        if (dim == Level.OVERWORLD && canSleep()) return Skill.SLEEP;
        if (dim == Level.END) return dragonDead() ? Skill.RETURN : Skill.DRAGON;
        if (dim == Level.NETHER) {
            if (rods() * 2 + powder() < eyesStillNeeded()) return Skill.BLAZE;
            if (pearls() < eyesStillNeeded() && gold() >= 4) return Skill.PEARL;
            return Skill.RETURN;
        }
        if (craftWanted() != null) return Skill.CRAFT;
        if (smeltWanted() != null) return Skill.SMELT;
        if (!hasFood() && npc.getHealth() < npc.getMaxHealth() && findPrey(false) != null) return Skill.FOOD;
        int pick = pickTier();
        int logs = count(s -> s.is(ItemTags.LOGS));
        int planks = count(s -> s.is(ItemTags.PLANKS));
        int cobble = count(s -> s.is(ItemTags.STONE_CRAFTING_MATERIALS));
        if (pick < 0) return Skill.WOOD;
        if ((pick == 0 || cobble < 3 && pick < 1) && cobble < 12) return Skill.STONE;
        if (pick <= 1 && count(s -> s.is(Items.STICK)) < 2 && logs + planks == 0) return Skill.WOOD;
        int ironNeed = ironStillNeeded();
        int ironHave = count(s -> s.is(Tags.Items.INGOTS_IRON)) + count(s -> s.is(Items.RAW_IRON));
        if (pick >= 1 && ironNeed > 0 && ironHave < Math.min(ironNeed, 24)) return Skill.IRON;
        if (!houseBuilt && pick >= 1 && level.getGameTime() >= noHouseSiteUntil) return Skill.HOUSE;
        if (pick == 2) return Skill.DIAMOND;
        if (pick >= 3) {
            Skill d = dragonInstinct();
            if (d != null) return d;
        }
        if (houseBuilt && beauty >= 0 && beauty < ambition()) return Skill.BEAUTIFY;
        if (townAllowed() && houseBuilt) return Skill.TOWN;
        int roll = npc.getRandom().nextInt(4);
        if (roll == 0 && logs < 32) return Skill.WOOD;
        if (roll == 1 && pick >= 2) return Skill.DIAMOND;
        if (chestOk() && Inv.freeSlots(npc.getInventory()) < 12) return Skill.STORE;
        return Skill.EXPLORE;
    }

    /** Der Plan gegen den Ender-Drachen (so wuerde ihn ein Spieler angehen). */
    @Nullable
    private Skill dragonInstinct() {
        de.nacedev.npcmod.ai.WorldMind.Team team = team();
        if (dragonDead()) return null;
        if (!portalBuilt) return Skill.PORTAL;
        if (team.portalOpen) return Skill.END;
        int need = eyesStillNeeded();
        int eyes = eyes();
        if (eyes > 0 && !strongholdKnown()) return Skill.STRONGHOLD;
        int makeable = Math.min(pearls(), powder() + rods() * 2);
        if (makeable > 0) return Skill.EYES;
        if (endPortalKnown() && eyes > 0) return Skill.END;
        if (rods() * 2 + powder() < need - eyes) return Skill.NETHER;
        if (!(has(Items.BOW) && count(s -> s.is(Items.ARROW)) >= 16)) return Skill.ARCHERY;
        if (pearls() < need - eyes) return level().isNight() ? Skill.PEARL : gold() >= 8 ? Skill.NETHER : Skill.GOLD;
        return endPortalKnown() ? Skill.END : Skill.STRONGHOLD;
    }

    // ------------------------------------------------------------------ Faehigkeiten ausfuehren

    @Nullable
    private Step make(Skill sk) {
        ServerLevel level = level();
        int pick = pickTier();
        switch (sk) {
            case WOOD:
                return new PlayerSteps.GatherWood(this, pick < 0 || count(s -> s.is(ItemTags.LOGS)) < 8 ? 1 : 2);
            case STONE: {
                int want = count(s -> s.is(ItemTags.STONE_CRAFTING_MATERIALS)) + 24;
                return new PlayerSteps.Mine(this, Math.max(level.getMinBuildHeight() + 8, home().getY() - 8),
                        () -> count(s -> s.is(ItemTags.STONE_CRAFTING_MATERIALS)) >= want, "Baut Stein ab", false);
            }
            case IRON: {
                int need = Math.max(6, Math.min(ironStillNeeded(), 24));
                int have = count(s -> s.is(Tags.Items.INGOTS_IRON)) + count(s -> s.is(Items.RAW_IRON));
                int want = have + need;
                Step trip = oreMethod(Skill.IRON, de.nacedev.npcmod.ai.PlaceMemory.Kind.IRON, st -> st.is(net.minecraft.tags.BlockTags.IRON_ORES), "Holt Eisen", 1);
                if (trip != null) return trip;
                return new PlayerSteps.Mine(this, 16, () -> count(s -> s.is(Tags.Items.INGOTS_IRON)) + count(s -> s.is(Items.RAW_IRON)) >= want
                        && count(s -> s.is(ItemTags.COALS)) >= 4, "Sucht Eisen (Y 16)", false);
            }
            case DIAMOND: {
                int d = count(s -> s.is(Tags.Items.GEMS_DIAMOND));
                Step trip = oreMethod(Skill.DIAMOND, de.nacedev.npcmod.ai.PlaceMemory.Kind.DIAMOND, st -> st.is(net.minecraft.tags.BlockTags.DIAMOND_ORES), "Holt Diamanten", 2);
                if (trip != null) return trip;
                return new PlayerSteps.Mine(this, -54, () -> count(s -> s.is(Tags.Items.GEMS_DIAMOND)) >= Math.max(3, d + 2), "Sucht Diamanten (Y -54)", false);
            }
            case GOLD: {
                if (level.dimension() == Level.NETHER) return netherPortal != null ? new PlayerSteps.NetherExplore(this, netherPortal) : null;
                int g = gold();
                Step trip = oreMethod(Skill.GOLD, de.nacedev.npcmod.ai.PlaceMemory.Kind.GOLD, st -> st.is(net.minecraft.tags.BlockTags.GOLD_ORES), "Holt Gold", 2);
                if (trip != null) return trip;
                return new PlayerSteps.Mine(this, -20, () -> gold() >= g + 8, "Sucht Gold (Y -20)", false);
            }
            case CRAFT: {
                Recipes.Recipe r = craftWanted();
                if (r == null) return null;
                if (r.table() && !hasTable()) return null;
                return new CraftStep(this, r, 1);
            }
            case SMELT: {
                Predicate<ItemStack> in = smeltWanted();
                if (in == null) return null;
                return new SmeltStep(this, in, smeltTitle);
            }
            case FOOD: {
                LivingEntity prey = findPrey(false);
                return prey == null ? null : new PlayerSteps.Hunt(this, prey);
            }
            case HOUSE:
                return houseStep();
            case BEAUTIFY:
                return houseOrigin == null ? null : CivSteps.Beautify.create(this);
            case STORE:
                return chestOk() ? new PlayerSteps.Deposit(this, baseChest, null) : null;
            case SOCIAL:
                return socialStep();
            case TRADE: {
                BlockPos m = marketPos();
                return m == null ? null : new CivSteps.Market(this, m);
            }
            case FAMILY: {
                NpcEntity partner = de.nacedev.npcmod.social.Family.partnerOf(npc);
                return partner == null ? null : new CivSteps.FamilyTime(this, partner);
            }
            case PORTAL:
                return portalStep();
            case NETHER:
                if (portalBase == null) return null;
                npc.chat(pick(new String[]{"Ich gehe in den Nether, Lohen jagen. Wünscht mir Glück!", "Auf in den Nether!", "Bis gleich, ich bin im Nether."}));
                return new PlayerSteps.EnterPortal(this, portalBase);
            case BLAZE:
                return new DragonSteps.BlazeHunt(this);
            case PEARL:
                if (level.dimension() == Level.NETHER) return new DragonSteps.Barter(this);
                return new DragonSteps.EndermanHunt(this);
            case EYES:
                return DragonSteps.craftEyes(this);
            case STRONGHOLD:
                return new DragonSteps.FindStronghold(this);
            case END:
                return new DragonSteps.OpenEndPortal(this);
            case DRAGON:
                return new DragonSteps.EndFight(this);
            case ARCHERY:
                return CivSteps.Archery.create(this);
            case TOWN:
                return CivSteps.BuildTown.create(this);
            case EXPLORE:
                if (level.dimension() == Level.NETHER) return netherPortal != null ? new PlayerSteps.NetherExplore(this, netherPortal) : null;
                return new CivSteps.Explore(this);
            case EAT:
                return hasFood() ? new PlayerSteps.Eat(this) : null;
            case SLEEP:
                return bedPos != null ? new PlayerSteps.Sleep(this, bedPos) : null;
            case BUILD:
                return CivSteps.FreeBuild.create(this);
            case FARM:
                return CivSteps.Farm.create(this);
            case RETURN:
                if (level.dimension() == Level.NETHER) return netherPortal != null ? new PlayerSteps.EnterPortal(this, netherPortal) : null;
                if (level.dimension() == Level.END) return new DragonSteps.LeaveEnd(this);
                return new CivSteps.Travel(this, home(), "Geht nach Hause");
            default:
                return null;
        }
    }

    @Nullable
    private Step houseStep() {
        ServerLevel level = level();
        long now = level.getGameTime();
        if (houseOrigin == null) {
            BlockPos center = settleCenter();
            houseOrigin = HouseBuilder.findSite(level, center, center.equals(home()) ? home() : center);
            if (houseOrigin != null && !inArea(houseOrigin.offset(HouseBuilder.SIZE / 2, 0, HouseBuilder.SIZE / 2))) houseOrigin = null;
            if (houseOrigin == null) {
                noHouseSiteUntil = now + 12000;
                chatMaybe("Hier ist kein guter Platz für ein Haus...");
                return null;
            }
        }
        HouseBuilder hb = new HouseBuilder(this, houseOrigin, houseIndex);
        if (hb.done()) {
            houseBuilt = true;
            return null;
        }
        int planks = count(s -> s.is(ItemTags.PLANKS));
        int logs = count(s -> s.is(ItemTags.LOGS));
        int wallNeed = hb.wallBlocksLeft() + 8;
        int roofNeed = hb.roofBlocksLeft() + 12;
        if (count(HouseBuilder::isWallMaterial) < wallNeed) {
            return new PlayerSteps.Mine(this, Math.max(level.getMinBuildHeight() + 8, Math.min(16, home().getY() - 8)),
                    () -> count(HouseBuilder::isWallMaterial) >= wallNeed, "Sammelt Stein für sein Haus", false);
        }
        if (planks + logs * 4 < roofNeed) return new PlayerSteps.GatherWood(this, 3);
        if (planks < roofNeed && logs > 0) Recipes.makePlanks(npc, Math.min(logs, (roofNeed - planks + 3) / 4));
        if (!has(Items.OAK_DOOR) && !hasAnyDoor() && count(s -> s.is(ItemTags.PLANKS)) >= 6) return new CraftStep(this, Recipes.DOOR, 1);
        if (!has(Items.CHEST) && !chestOk() && count(s -> s.is(ItemTags.PLANKS)) >= 8 + roofNeed / 2) return new CraftStep(this, Recipes.CHEST, 1);
        if (count(s -> s.is(ItemTags.WOOL)) < 3 && !has(Items.WHITE_BED) && bedPos == null) {
            LivingEntity sheep = findPrey(true);
            if (sheep != null) return new PlayerSteps.Hunt(this, sheep);
        }
        return hb;
    }

    @Nullable
    private Step portalStep() {
        ServerLevel level = level();
        if (count(s -> s.is(Items.OBSIDIAN)) < 10) {
            if (!has(Items.WATER_BUCKET)) {
                if (has(Items.BUCKET)) return new PlayerSteps.FillBucket(this);
                if (count(s -> s.is(Tags.Items.INGOTS_IRON)) >= 3 && hasTable()) return new CraftStep(this, Recipes.BUCKET, 1);
                return new PlayerSteps.Mine(this, 16, () -> count(s -> s.is(Tags.Items.INGOTS_IRON)) + count(s -> s.is(Items.RAW_IRON)) >= 3,
                        "Sucht Eisen für einen Eimer", false);
            }
            return new PlayerSteps.Mine(this, -54, () -> count(s -> s.is(Items.OBSIDIAN)) >= 10, "Macht Obsidian (Lava + Wasser)", true);
        }
        if (!has(Items.FLINT_AND_STEEL)) {
            if (count(s -> s.is(Items.FLINT)) == 0) {
                if (count(s -> s.is(Items.GRAVEL)) > 0) return new PlayerSteps.Flint(this);
                return new PlayerSteps.Mine(this, Math.max(-50, mine.targetY), () -> count(s -> s.is(Items.GRAVEL)) >= 3 || count(s -> s.is(Items.FLINT)) > 0,
                        "Sucht Kies für Feuerstein", false);
            }
            if (count(s -> s.is(Tags.Items.INGOTS_IRON)) == 0) return null;
            return new CraftStep(this, Recipes.FLINT_AND_STEEL, 1);
        }
        if (portalBase == null) portalBase = PlayerSteps.BuildPortal.findSite(level, base().offset(HouseBuilder.SIZE / 2 - 1, 0, -6));
        if (portalBase == null) portalBase = PlayerSteps.BuildPortal.findSite(level, home());
        if (portalBase == null) return null;
        return new PlayerSteps.BuildPortal(this, portalBase);
    }

    // ------------------------------------------------------------------ Kind sein

    private int childThink;

    /** Kinder spielen in der Naehe ihrer Eltern, schauen ihnen zu und lernen dabei. */
    private void childLife() {
        status("Spielt (Kind)");
        de.nacedev.npcmod.social.Family f = npc.mind().family;
        NpcEntity parent = null;
        for (java.util.UUID id : f.parentIds) {
            LivingEntity e = de.nacedev.npcmod.social.SocialWorld.find(level(), id);
            if (e instanceof NpcEntity p && p.level() == npc.level()) {
                parent = p;
                break;
            }
        }
        if (++childThink % 1200 == 0 && parent != null) {
            // Zuschauen und nachmachen: Erfahrungen der Eltern uebernehmen
            parent.aiBrain().teach(npc.aiBrain(), 8, npc.getRandom());
            parent.places().tellTo(npc.places(), level().getGameTime());
        }
        if (parent != null && npc.distanceToSqr(parent) > 36.0D) {
            mover.around(parent.blockPosition(), 3.0D, npc.distanceToSqr(parent) > 400.0D);
        } else if (current == null || !(current instanceof PlayerSteps.Stroll)) {
            current = new PlayerSteps.Stroll(this, parent != null ? parent.blockPosition() : home());
        } else if (current.tick() != Step.RUNNING) {
            current = null;
        }
    }

    // ------------------------------------------------------------------ Hilfen fuer Ziele

    int rods() {
        return count(s -> s.is(Items.BLAZE_ROD));
    }

    int powder() {
        return count(s -> s.is(Items.BLAZE_POWDER));
    }

    int pearls() {
        return count(s -> s.is(Items.ENDER_PEARL));
    }

    int eyes() {
        return count(s -> s.is(Items.ENDER_EYE));
    }

    int gold() {
        return count(s -> s.is(Tags.Items.INGOTS_GOLD) || s.is(Items.RAW_GOLD));
    }

    /** Team-Fortschritt: das Buendnis, sonst der NPC allein. */
    de.nacedev.npcmod.ai.WorldMind.Team team() {
        de.nacedev.npcmod.social.AllianceData.Alliance a = npc.mind().alliance();
        java.util.UUID id = a != null ? a.id : npc.getUUID();
        if (level().getServer() == null) return new de.nacedev.npcmod.ai.WorldMind.Team();
        return de.nacedev.npcmod.ai.WorldMind.get(level().getServer()).team(id);
    }

    boolean strongholdKnown() {
        return team().stronghold != null || npc.places().knows(de.nacedev.npcmod.ai.PlaceMemory.Kind.STRONGHOLD)
                || npc.places().knows(de.nacedev.npcmod.ai.PlaceMemory.Kind.END_PORTAL);
    }

    boolean endPortalKnown() {
        return team().endPortal != null || npc.places().knows(de.nacedev.npcmod.ai.PlaceMemory.Kind.END_PORTAL);
    }

    /** Wie viele Enderaugen noch gebraucht werden (zum Suchen und fuer die leeren Rahmen). */
    int eyesStillNeeded() {
        de.nacedev.npcmod.ai.WorldMind.Team team = team();
        if (team.portalOpen) return 0;
        if (team.endPortal != null) return Math.max(0, team.framesMissing);
        return 14;
    }

    /** Ist der Ender-Drache in dieser Welt schon besiegt? */
    boolean dragonDead() {
        return level().getServer() != null && de.nacedev.npcmod.ai.WorldMind.get(level().getServer()).dragonDefeated;
    }

    public void dragonHit(float amount) {
        team().dragonDamage += amount;
    }

    public void markDragonDefeated() {
        team().milestones.add("dragon");
        milestones.add("dragon");
    }

    /** Fortschritt auf dem Weg zum Drachen (0..9). */
    public int dragonStage() {
        de.nacedev.npcmod.ai.WorldMind.Team team = team();
        if (dragonDead()) return 9;
        if (endVisited || team.milestones.contains("end")) return 8;
        if (team.portalOpen) return 7;
        if (strongholdKnown()) return 6;
        if (eyes() >= 12) return 5;
        if (pearls() + eyes() >= 12) return 4;
        if (rods() * 2 + powder() + eyes() >= 12) return 3;
        if (portalBuilt) return 2;
        if (pickTier() >= 3) return 1;
        return 0;
    }

    public String dragonStageText() {
        String[] t = {"Ausrüstung sammeln", "Diamantwerkzeug fertig", "Netherportal gebaut", "Lohenruten gesammelt", "Enderperlen gesammelt",
                "Enderaugen hergestellt", "Festung gefunden", "Endportal geöffnet", "Im End gewesen", "Drache besiegt!"};
        int s = dragonStage();
        return s + "/9 " + t[s];
    }

    private boolean townAllowed() {
        if (level().getServer() == null) return false;
        de.nacedev.npcmod.ai.WorldMind world = de.nacedev.npcmod.ai.WorldMind.get(level().getServer());
        de.nacedev.npcmod.social.AllianceData.Alliance a = npc.mind().alliance();
        // Nach dem Drachen gruendet jeder eine Zivilisation - groessere Buendnisse fangen schon vorher damit an
        return world.dragonDefeated || a != null && a.members.size() >= 3;
    }

    /** Wo gehandelt wird: Stadtmitte, sonst Buendnisbasis. */
    @Nullable
    BlockPos marketPos() {
        de.nacedev.npcmod.ai.WorldMind.Team team = team();
        if (team.townCenter != null && level().dimension() == Level.OVERWORLD) return team.townCenter;
        de.nacedev.npcmod.social.AllianceData.Alliance a = npc.mind().alliance();
        if (a != null && a.base != null && level().dimension() == Level.OVERWORLD && a.members.size() >= 2) return a.base;
        return null;
    }

    boolean hasSurplus() {
        for (int i = 0; i < npc.getInventory().getContainerSize(); i++) {
            ItemStack s = npc.getInventory().getItem(i);
            if (!s.isEmpty() && s.getCount() > keepCount(s) + 8) return true;
        }
        return npc.mind().taler >= 20;
    }

    private String smeltTitle = "";

    @Nullable
    private Predicate<ItemStack> smeltWanted() {
        if (!hasFurnace() || !hasFuel()) return null;
        if (count(s -> s.is(Items.RAW_IRON)) >= 3) {
            smeltTitle = "Eisen";
            return s -> s.is(Items.RAW_IRON);
        }
        if (count(s -> s.is(Items.RAW_GOLD)) >= 3) {
            smeltTitle = "Gold";
            return s -> s.is(Items.RAW_GOLD);
        }
        if (count(PlayerJob::isRawMeat) >= 4 && count(s -> PlayerSteps.isFood(s, npc) && !isRawMeat(s)) < 6) {
            smeltTitle = "Fleisch";
            return PlayerJob::isRawMeat;
        }
        if (count(s -> s.is(Items.SAND)) >= 6 && houseBuilt && count(s -> s.is(Items.GLASS) || s.is(Items.GLASS_PANE)) < 8) {
            smeltTitle = "Glas";
            return s -> s.is(Items.SAND);
        }
        return null;
    }

    @Nullable
    private Recipes.Recipe craftWanted() {
        if (!hasTable()) return count(s -> s.is(ItemTags.PLANKS)) >= 4 || count(s -> s.is(ItemTags.LOGS)) > 0 ? Recipes.CRAFTING_TABLE : null;
        Recipes.Recipe r = nextCraft();
        if (r != null) return r;
        if (pickTier() >= 2 && !has(Items.BOW) && count(s -> s.is(Items.STRING)) >= 3 && count(s -> s.is(Items.STICK)) >= 3 && Recipes.BOW.canCraft(npc)) return Recipes.BOW;
        if (count(s -> s.is(Items.ARROW)) < 32 && Recipes.ARROWS.canCraft(npc)) return Recipes.ARROWS;
        return null;
    }

    /** Eigenes Haus, Portal, Kisten und die Stadtmitte werden beim Befreien nie abgebaut. */
    public boolean isProtected(BlockPos p) {
        if (houseOrigin != null) {
            int dx = p.getX() - houseOrigin.getX(), dy = p.getY() - houseOrigin.getY(), dz = p.getZ() - houseOrigin.getZ();
            if (dx >= -2 && dx <= HouseBuilder.SIZE + 1 && dz >= -2 && dz <= HouseBuilder.SIZE + 1 && dy >= -1 && dy <= HouseBuilder.WALL_H + 2) return true;
        }
        if (portalBase != null && p.distSqr(portalBase) <= 16) return true;
        de.nacedev.npcmod.ai.WorldMind.Team team = team();
        if (team.townCenter != null && p.distSqr(team.townCenter) <= 12 * 12) return true;
        return p.equals(baseChest) || p.equals(baseTable) || p.equals(baseFurnace) || p.equals(bedPos);
    }

    /** Alles ueber das lernende Gehirn fuer den Editor ("Gehirn"-Tab). */
    public CompoundTag aiSummary() {
        CompoundTag t = new CompoundTag();
        de.nacedev.npcmod.ai.Brain b = npc.aiBrain();
        t.putString("Goal", dragonStageText());
        t.putString("Doing", current != null ? current.name() : goal);
        t.putString("Choice", lastChoice.isEmpty() ? "-" : lastChoice);
        t.putInt("Learned", b.learnedPercent());
        t.putLong("Decisions", b.decisions);
        t.putLong("Explored", b.explored);
        t.putInt("Freed", mover.freedCount);
        float[] curve = b.learningCurve();
        int[] c = new int[curve.length];
        for (int i = 0; i < c.length; i++) c[i] = Math.round(curve[i]);
        t.putIntArray("Curve", c);
        t.putInt("Today", Math.round(b.today()));
        ListTag rec = new ListTag();
        for (String r : b.recentRewards()) rec.add(StringTag.valueOf(r));
        t.put("Recent", rec);
        t.putString("Best", skillRanking(true));
        t.putString("Worst", skillRanking(false));
        t.putString("Places", npc.places().summary());
        t.putInt("Beauty", beauty);
        t.putString("Flaws", beautyFlaws);
        t.putInt("Ambition", ambition());
        t.putInt("Town", team().townLevel);
        t.putBoolean("Child", npc.isChild());
        t.putInt("Params", b.parameters());
        t.putString("Think", thinking.lastThought.isEmpty() ? thinking.summary() : thinking.lastThought + " (" + thinking.summary() + ")");
        t.putString("Fixes", thinking.learnedFixes());
        StringBuilder k = new StringBuilder();
        for (de.nacedev.npcmod.ai.Brain.Kind kind : de.nacedev.npcmod.ai.Brain.Kind.values()) {
            float v = b.byKind[kind.ordinal()];
            if (Math.abs(v) < 0.5F) continue;
            if (k.length() > 0) k.append(" · ");
            k.append(kind.title).append(v > 0 ? " +" : " ").append(Math.round(v));
        }
        t.putString("Kinds", k.toString());
        de.nacedev.npcmod.util.PlanWalker w = mover.walker();
        t.putString("Plans", w.plansMade + "x selbst geplant, " + w.blocksBroken + " abgebaut, " + w.blocksPlaced + " gesetzt");
        // 1.4: Denken, Beduerfnisse, Grosshirn, Kampf-Gehirn
        t.putString("Thought", thoughts.thought);
        t.putLong("ThoughtAge", thoughts.thoughtAt < 0 ? -1L : (level().getGameTime() - thoughts.thoughtAt) / 20L);
        t.putString("Suggest", thoughts.suggestion == null ? "" : thoughts.suggestion.title);
        t.putFloat("Trust", thoughts.trust);
        t.putInt("Followed", thoughts.followed);
        t.putInt("FollowedGood", thoughts.followedGood);
        t.putString("Llm", de.nacedev.npcmod.ai.llm.Llm.state());
        int[] nd = new int[de.nacedev.npcmod.ai.Needs.COUNT];
        for (int i = 0; i < nd.length; i++) nd[i] = Math.round(npc.needs.level[i] * 100.0F);
        t.putIntArray("Needs", nd);
        t.putInt("Food", npc.hunger.food);
        t.putFloat("Saturation", npc.hunger.saturation);
        de.nacedev.npcmod.ai.BigBrain big = de.nacedev.npcmod.ai.SharedBrains.bigAny();
        t.putLong("BigParams", de.nacedev.npcmod.ai.BigBrain.parameters());
        if (big != null) {
            t.putString("BigStatus", big.ready ? big.status : "lädt ...");
            t.putLong("BigSteps", big.trainSteps.get());
            t.putLong("BigExp", big.experiences.get());
            t.putFloat("BigWeight", big.weight());
            t.putFloat("BigQErr", big.lastQError);
            t.putFloat("BigPredErr", big.lastPredError);
        } else {
            t.putString("BigStatus", de.nacedev.npcmod.NpcConfig.bigBrain() ? "startet ..." : "aus (Config)");
        }
        t.putFloat("Surprise", lastSurprise);
        de.nacedev.npcmod.ai.CombatBrain cb = de.nacedev.npcmod.ai.SharedBrains.combat();
        if (cb != null) {
            t.putInt("CombatParams", cb.parameters());
            t.putLong("CombatDecisions", cb.decisions);
            t.putString("Combat", cb.summary());
            t.putLong("SimFights", cb.simFights);
            t.putFloat("SimWin", cb.simWinRate);
        }
        if (npc.combatGoal != null) t.putString("LastMove", npc.combatGoal.lastMove);
        t.putInt("Crits", npc.critHits);
        StringBuilder st = new StringBuilder();
        for (int i = 0; i < style.length; i++) {
            if (style[i] == 0.0F) continue;
            if (st.length() > 0) st.append(", ");
            st.append(CivSteps.FreeBuild.KINDS[i]).append(" ").append(Math.round(style[i] * 100.0F)).append("%");
        }
        t.putString("Style", st.toString());
        t.putInt("Disabled", npc.settings.disabledSkills.size());
        t.putString("Efficiency", efficiency.top(3));
        return t;
    }

    /** Nur fuer Tests. */
    public void debugFastThinking() {
        thinking.fast = true;
    }

    public int debugProblems() {
        return thinking.problems;
    }

    public String thinkingText() {
        String fixes = thinking.learnedFixes();
        return (thinking.lastThought.isEmpty() ? "Alles gut, kein Problem gerade." : thinking.lastThought) + " Bisher: " + thinking.summary() + "."
                + (fixes.isEmpty() ? "" : " Gelernt: " + fixes + ".");
    }

    /** Die (gelernt) besten bzw. schlechtesten Faehigkeiten. */
    public String skillRanking(boolean best) {
        de.nacedev.npcmod.ai.Brain b = npc.aiBrain();
        java.util.List<Skill> used = new java.util.ArrayList<>();
        for (Skill s : Skill.ALL) if (b.skillUse[s.ordinal()] >= 3) used.add(s);
        used.sort((x, y) -> Float.compare(b.skillValue[y.ordinal()], b.skillValue[x.ordinal()]));
        if (!best) java.util.Collections.reverse(used);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(3, used.size()); i++) {
            float v = b.skillValue[used.get(i).ordinal()];
            if (best ? v <= 0.0F : v >= 0.0F) break;
            if (sb.length() > 0) sb.append(", ");
            sb.append(used.get(i).title);
        }
        return sb.toString();
    }

    /** Nur fuer Tests: immer diese Faehigkeit ausfuehren. */
    @Nullable
    public Skill debugForce;

    public de.nacedev.npcmod.ai.WorldMind.Team debugTeam() {
        return team();
    }

    /** Nur fuer Tests: hier steht schon ein fertiges Haus. */
    /** Wie viele eigene Bauwerke (Turm, Garten, Weg, Skulptur) er schon gebaut hat. */
    public int freeBuildCount() {
        return freeBuilds.size();
    }

    public String lastFreeBuildName() {
        return lastFreeBuildKind < 0 ? "-" : CivSteps.FreeBuild.KINDS[lastFreeBuildKind];
    }

    public void debugSetHouse(BlockPos origin) {
        houseOrigin = origin.immutable();
        houseBuilt = true;
        milestones.add("house");
    }

    public String lastChoice() {
        return lastChoice;
    }

    @Nullable
    public BlockPos houseOrigin() {
        return houseOrigin;
    }

    public int beauty() {
        return beauty;
    }

    public String beautyFlaws() {
        return beautyFlaws;
    }

    private static boolean isRawMeat(ItemStack s) {
        return s.is(Items.BEEF) || s.is(Items.PORKCHOP) || s.is(Items.CHICKEN) || s.is(Items.MUTTON);
    }

    private boolean hasAnyDoor() {
        return count(s -> s.is(ItemTags.WOODEN_DOORS)) > 0;
    }

    boolean hasFuel() {
        return count(SmeltStep::isFuel) > 0;
    }

    @Nullable
    LivingEntity findPrey(boolean wool) {
        List<LivingEntity> list = level().getEntitiesOfClass(LivingEntity.class, npc.getBoundingBox().inflate(20.0D, 6.0D, 20.0D),
                e -> e.isAlive() && PlayerSteps.Hunt.isPrey(e, wool) && inArea(e.blockPosition()));
        LivingEntity best = null;
        double bestD = Double.MAX_VALUE;
        for (LivingEntity e : list) {
            double d = e.distanceToSqr(npc);
            if (d < bestD) {
                bestD = d;
                best = e;
            }
        }
        return best;
    }

    /** Wie viel Eisen noch fuer Werkzeug und Ruestung fehlt. */
    int ironStillNeeded() {
        int n = 0;
        if (pickTier() < 2) n += 3;
        if (swordTier() < 2) n += 2;
        if (!hasArmor(EquipmentSlot.CHEST)) n += 8;
        if (!hasArmor(EquipmentSlot.HEAD)) n += 5;
        if (!hasArmor(EquipmentSlot.LEGS)) n += 7;
        if (!hasArmor(EquipmentSlot.FEET)) n += 4;
        if (!has(Items.SHIELD)) n += 1;
        return n;
    }

    /** Bretter, Stoecke und Fackeln (ohne Werkbank). */
    private void quickCraft() {
        int logs = count(s -> s.is(ItemTags.LOGS));
        int planks = count(s -> s.is(ItemTags.PLANKS));
        if (planks < 12 && logs > 0) {
            Recipes.makePlanks(npc, Math.min(logs, 3));
            npc.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        }
        if (count(s -> s.is(Items.STICK)) < 4 && count(s -> s.is(ItemTags.PLANKS)) >= 2) Recipes.STICKS.craft(npc);
        if (count(s -> s.is(Items.TORCH)) < 16 && count(s -> s.is(ItemTags.COALS)) > 1 && count(s -> s.is(Items.STICK)) > 0
                && Recipes.TORCH.canCraft(npc)) {
            Recipes.TORCH.craft(npc);
        }
    }

    @Nullable
    private Recipes.Recipe nextCraft() {
        int pick = pickTier();
        int sword = swordTier();
        int axe = axeTier();
        int cobble = count(s -> s.is(ItemTags.STONE_TOOL_MATERIALS));
        int iron = count(s -> s.is(Tags.Items.INGOTS_IRON));
        int diamonds = count(s -> s.is(Tags.Items.GEMS_DIAMOND));
        Recipes.Recipe[] order = {
                pick < 0 ? Recipes.WOODEN_PICKAXE : null,
                pick < 1 && cobble >= 3 ? Recipes.STONE_PICKAXE : null,
                pick >= 1 && sword < 1 && cobble >= 2 ? Recipes.STONE_SWORD : null,
                pick >= 1 && axe < 1 && cobble >= 3 ? Recipes.STONE_AXE : null,
                pick >= 1 && !hasFurnace() && count(s -> s.is(ItemTags.STONE_CRAFTING_MATERIALS)) >= 8 ? Recipes.FURNACE : null,
                pick < 2 && iron >= 3 ? Recipes.IRON_PICKAXE : null,
                pick >= 2 && sword < 2 && iron >= 2 ? Recipes.IRON_SWORD : null,
                pick >= 2 && !hasArmor(EquipmentSlot.CHEST) && iron >= 8 ? Recipes.IRON_CHESTPLATE : null,
                pick >= 2 && !hasArmor(EquipmentSlot.HEAD) && iron >= 5 ? Recipes.IRON_HELMET : null,
                pick >= 2 && !hasArmor(EquipmentSlot.LEGS) && iron >= 7 ? Recipes.IRON_LEGGINGS : null,
                pick >= 2 && !hasArmor(EquipmentSlot.FEET) && iron >= 4 ? Recipes.IRON_BOOTS : null,
                pick >= 2 && !has(Items.SHIELD) && iron >= 1 ? Recipes.SHIELD : null,
                pick < 3 && diamonds >= 3 ? Recipes.DIAMOND_PICKAXE : null,
                pick >= 3 && sword < 3 && diamonds >= 2 ? Recipes.DIAMOND_SWORD : null,
                // Diamantruestung: wer genug Diamanten hat, ruestet auf (das Wichtigste zuerst)
                pick >= 3 && sword >= 3 && !diamondArmor(EquipmentSlot.CHEST) && diamonds >= 8 ? Recipes.DIAMOND_CHESTPLATE : null,
                pick >= 3 && sword >= 3 && !diamondArmor(EquipmentSlot.LEGS) && diamonds >= 7 ? Recipes.DIAMOND_LEGGINGS : null,
                pick >= 3 && sword >= 3 && !diamondArmor(EquipmentSlot.HEAD) && diamonds >= 5 ? Recipes.DIAMOND_HELMET : null,
                pick >= 3 && sword >= 3 && !diamondArmor(EquipmentSlot.FEET) && diamonds >= 4 ? Recipes.DIAMOND_BOOTS : null,
                // Fuers eigene Feld: eine Hacke, und aus Weizen wird Brot
                houseBuilt && !hasHoe() && cobble >= 2 && pick >= 0 ? Recipes.STONE_HOE : null,
                houseBuilt && !hasHoe() ? Recipes.WOODEN_HOE : null,
                count(s -> s.is(Items.WHEAT)) >= 3 && count(s -> s.is(Items.BREAD)) < 16 ? Recipes.BREAD : null,
                pick >= 3 && !has(Items.BUCKET) && !has(Items.WATER_BUCKET) && iron >= 3 ? Recipes.BUCKET : null,
                bedPos == null && !has(Items.WHITE_BED) && count(s -> s.is(ItemTags.WOOL)) >= 3 ? Recipes.BED : null,
        };
        for (Recipes.Recipe r : order) {
            if (r != null && r.canCraft(npc)) return r;
        }
        return null;
    }

    // ------------------------------------------------------------------ Chat

    private void chatter() {
        ServerLevel level = level();
        boolean night = level.isNight();
        if (night && !wasNight && npc.level().dimension() == Level.OVERWORLD) {
            chatMaybe(pick(new String[]{"Es wird dunkel. Jetzt kommen die Monster raus!", "Nacht... ich sollte vorsichtig sein.", "Schon wieder Nacht."}));
        }
        wasNight = night;
        if (level.players().isEmpty() || npc.getRandom().nextInt(6000) != 0) return;
        String[] lines = {
                "Gerade: " + goal + ".",
                "Hat jemand Diamanten gesehen?",
                "Ich liebe dieses Spiel.",
                "Weiß jemand, wo es Eisen gibt?",
                "Wenn ihr mich braucht: schreibt einfach meinen Namen in den Chat.",
                "Kleiner Tipp: Nie direkt nach unten graben!"
        };
        chatMaybe(pick(lines));
    }

    @Override
    public void onHurtByPlayer(Player player) {
        chatMaybe(pick(new String[]{"Hey! Lass das, " + player.getGameProfile().getName() + "!", "Aua! Wofür war das denn?", "Willst du Ärger?"}));
    }

    @Override
    public void onPlayerInteract(ServerPlayer player) {
        npc.say("Hi " + player.getGameProfile().getName() + "! Ich: " + goal + ".");
        if (npc.settings.chat) player.sendSystemMessage(npc.chatLine("Hi " + player.getGameProfile().getName() + "! Gerade: " + goal + ". " + describe()));
    }

    // ------------------------------------------------------------------ Fuer automatische Tests

    /** Nur fuer Tests: sofort an dieser Stelle ein Haus bauen. */
    public void debugBuildHouse(BlockPos origin) {
        houseOrigin = origin.immutable();
        houseIndex = 0;
        houseBuilt = false;
        current = new HouseBuilder(this, origin, 0);
        goal = current.name();
    }

    /** Nur fuer Tests: so tun, als waere das Haus schon gebaut. */
    public void debugSkipHouse() {
        houseBuilt = true;
    }

    public boolean isPortalBuilt() {
        return portalBuilt;
    }

    public boolean isHouseBuilt() {
        return houseBuilt;
    }

    @Nullable
    public BlockPos debugChest() {
        return baseChest;
    }

    @Nullable
    public BlockPos debugBed() {
        return bedPos;
    }

    public String debugGoal() {
        return goal + (current != null ? " [" + current.name() + "]" : "")
                + (cutter.active() ? " Baum=" + cutter.base().toShortString() : "")
                + (badTrees.isEmpty() ? "" : " Fehlbäume=" + badTrees.size())
                + (mine.started() ? " Mine=" + mine.cursor.toShortString() : "")
                + (current != null && !current.debug().isEmpty() ? " Schritt={" + current.debug() + "}" : "")
                + (mine.started() ? " Stollen={" + mine.debug() + "}" : "")
                + " Verlauf=" + history;
    }

    // ------------------------------------------------------------------ Verwaltung

    /**
     * Kampf oder Gespraech unterbricht nur kurz: wie ein Spieler macht der NPC danach mit dem weiter,
     * was er gerade getan hat. Erst nach laengerer Pause wird neu ueberlegt.
     */
    @Override
    public void pause() {
        super.pause();
        if (current != null) {
            remember(current.name() + " unterbrochen (" + npc.lastPauseReason + ")");
            current.interrupted();
            if (pausedAt == 0L) pausedAt = level().getGameTime();
        }
        collector.reset();
    }

    @Override
    public void reset() {
        if (current != null) current.abort();
        current = null;
        baseTable = baseFurnace = baseChest = bedPos = houseOrigin = portalBase = netherPortal = null;
        houseBuilt = portalBuilt = false;
        houseIndex = 0;
        netherTrips = 0;
        milestones.clear();
        mine.cursor = null;
        mine.trail.clear();
        mineEntrance = null;
        deathPos = null;
    }

    @Override
    public String describe() {
        String[] tiers = {"Holz", "Stein", "Eisen", "Diamant", "Netherit"};
        int pick = pickTier();
        return "Spitzhacke: " + (pick < 0 ? "keine" : tiers[Math.min(4, pick)])
                + " · Rüstung: " + ironArmorPieces() + "/4"
                + " · Haus: " + (houseBuilt ? "fertig" : houseOrigin != null ? "im Bau" : "noch nicht")
                + " · Nether: " + netherTrips + "x";
    }

    private static void putPos(CompoundTag t, String key, @Nullable BlockPos p) {
        if (p != null) t.putLong(key, p.asLong());
    }

    @Nullable
    private static BlockPos getPos(CompoundTag t, String key) {
        return t.contains(key) ? BlockPos.of(t.getLong(key)) : null;
    }

    @Override
    public void save(CompoundTag t) {
        putPos(t, "Table", baseTable);
        putPos(t, "Furnace", baseFurnace);
        putPos(t, "Chest", baseChest);
        putPos(t, "Bed", bedPos);
        putPos(t, "House", houseOrigin);
        putPos(t, "Portal", portalBase);
        putPos(t, "NetherPortal", netherPortal);
        t.putBoolean("HouseBuilt", houseBuilt);
        t.putBoolean("PortalBuilt", portalBuilt);
        t.putInt("HouseIndex", houseIndex);
        t.putInt("NetherTrips", netherTrips);
        t.putLong("NetherSince", netherSince);
        t.putLong("LastNether", lastNetherTrip);
        t.putBoolean("Respawned", respawned);
        putPos(t, "Death", deathPos);
        t.putLong("DeathTime", deathTime);
        putPos(t, "MineEntrance", mineEntrance);
        t.putInt("MineRestarts", mineRestarts);
        t.putBoolean("EndVisited", endVisited);
        int[] st = new int[style.length];
        for (int i = 0; i < st.length; i++) st[i] = Float.floatToIntBits(style[i]);
        t.putIntArray("Style", st);
        t.putLongArray("FreeBuilds", freeBuilds.stream().mapToLong(BlockPos::asLong).toArray());
        t.putInt("LastFreeBuild", lastFreeBuildKind);
        t.put("Efficiency", efficiency.save());
        if (field != null) t.putLong("Field", field.asLong());
        t.putInt("Beauty", beauty);
        t.putString("BeautyFlaws", beautyFlaws);
        ListTag ms = new ListTag();
        for (String m : milestones) ms.add(StringTag.valueOf(m));
        t.put("Milestones", ms);
        CompoundTag mt = new CompoundTag();
        mine.save(mt);
        t.put("Mine", mt);
    }

    @Override
    public void load(CompoundTag t) {
        baseTable = getPos(t, "Table");
        baseFurnace = getPos(t, "Furnace");
        baseChest = getPos(t, "Chest");
        bedPos = getPos(t, "Bed");
        houseOrigin = getPos(t, "House");
        portalBase = getPos(t, "Portal");
        netherPortal = getPos(t, "NetherPortal");
        houseBuilt = t.getBoolean("HouseBuilt");
        portalBuilt = t.getBoolean("PortalBuilt");
        houseIndex = t.getInt("HouseIndex");
        netherTrips = t.getInt("NetherTrips");
        netherSince = t.getLong("NetherSince");
        lastNetherTrip = t.getLong("LastNether");
        respawned = t.getBoolean("Respawned");
        deathPos = getPos(t, "Death");
        deathTime = t.getLong("DeathTime");
        mineEntrance = getPos(t, "MineEntrance");
        mineRestarts = t.getInt("MineRestarts");
        endVisited = t.getBoolean("EndVisited");
        int[] st = t.getIntArray("Style");
        if (st.length == style.length) for (int i = 0; i < st.length; i++) style[i] = Float.intBitsToFloat(st[i]);
        freeBuilds.clear();
        for (long l : t.getLongArray("FreeBuilds")) freeBuilds.add(BlockPos.of(l));
        lastFreeBuildKind = t.contains("LastFreeBuild") ? t.getInt("LastFreeBuild") : -1;
        efficiency.load(t.getCompound("Efficiency"));
        field = t.contains("Field") ? BlockPos.of(t.getLong("Field")) : null;
        beauty = t.contains("Beauty") ? t.getInt("Beauty") : -1;
        beautyFlaws = t.getString("BeautyFlaws");
        milestones.clear();
        ListTag ms = t.getList("Milestones", Tag.TAG_STRING);
        for (int i = 0; i < ms.size(); i++) milestones.add(ms.getString(i));
        mine.load(t.getCompound("Mine"));
    }
}
