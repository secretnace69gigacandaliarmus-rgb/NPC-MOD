package de.nacedev.npcmod.entity.job.player;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.entity.job.ItemCollector;
import de.nacedev.npcmod.entity.job.Job;
import de.nacedev.npcmod.entity.job.MinerJob;
import de.nacedev.npcmod.entity.job.TreeCutter;
import de.nacedev.npcmod.entity.job.Tunneler;
import de.nacedev.npcmod.util.BlockWorker;
import de.nacedev.npcmod.util.Inv;
import de.nacedev.npcmod.util.Mover;
import net.minecraft.core.BlockPos;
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

    NpcEntity npc() {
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
                && a.base.distSqr(home()) < 300 * 300) {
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
        if (steal != null) {
            m.socialCooldown();
            return new SocialSteps.Steal(this, steal);
        }
        LivingEntity gift = m.chooseGiftReceiver();
        if (gift != null) {
            m.socialCooldown();
            return new SocialSteps.Gift(this, gift);
        }
        LivingEntity partner = m.choosePartner();
        if (partner != null) return new SocialSteps.Talk(this, partner);
        de.nacedev.npcmod.social.AllianceData.Alliance a = m.alliance();
        if (a != null && a.base != null && !npc.getUUID().equals(a.leader) && npc.blockPosition().distSqr(a.base) > 24 * 24
                && a.base.distSqr(npc.blockPosition()) < 200 * 200 && npc.getRandom().nextInt(4) == 0) {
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
        for (int i = 0; i < 8; i++) {
            double a = npc.getRandom().nextDouble() * Math.PI * 2.0D;
            int x = npc.getBlockX() + (int) (Math.cos(a) * dist);
            int z = npc.getBlockZ() + (int) (Math.sin(a) * dist);
            if ((x - h.getX()) * (x - h.getX()) + (z - h.getZ()) * (z - h.getZ()) > 120 * 120) continue;
            if (!level().hasChunk(x >> 4, z >> 4)) continue;
            int y = level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            BlockPos p = new BlockPos(x, y, z);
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

    private int ironArmorPieces() {
        int n = 0;
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            ItemStack s = npc.getItemBySlot(slot);
            if (s.getItem() instanceof ArmorItem a && a.getDefense() >= 2) n++;
        }
        return n;
    }

    private boolean hasFood() {
        return count(s -> PlayerSteps.isFood(s, npc)) > 0;
    }

    private boolean hasTable() {
        return (baseTable != null && level().getBlockState(baseTable).is(Blocks.CRAFTING_TABLE)) || has(Items.CRAFTING_TABLE);
    }

    private boolean hasFurnace() {
        return (baseFurnace != null && level().getBlockState(baseFurnace).getBlock() instanceof FurnaceBlock) || has(Items.FURNACE);
    }

    private boolean chestOk() {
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

    @Override
    public void tick() {
        // Gelernte Vorsicht beim Graben
        de.nacedev.npcmod.social.Experience xp = npc.mind().xp;
        mine.noBridges = xp.cautionFall >= 0.5F;
        mine.lavaRadius = xp.cautionLava >= 0.4F ? 2 : 1;
        if (pausedAt != 0L) {
            long away = level().getGameTime() - pausedAt;
            pausedAt = 0L;
            if (current != null && (away < 0L || away > 600L)) {
                current.abort();
                current = null;
            }
        }
        chatter();
        if (npc.isSleeping()) {
            if (!level().isNight()) {
                npc.stopSleeping();
                chatMaybe(pick(new String[]{"Guten Morgen!", "Ausgeschlafen. Weiter geht's!", "Morgen! Heute finde ich Diamanten."}));
            } else {
                status("Schläft");
                return;
            }
        }
        if (current != null) {
            int r = current.tick();
            if (r == Step.RUNNING) return;
            finished(current, r);
            current = null;
            return;
        }
        if (--think > 0) return;
        think = 10;
        current = npc.level().dimension() == Level.NETHER ? decideNether() : decideOverworld();
        if (current == null) {
            status(goal);
            if (!mover.isStuck()) mover.stand(home(), false);
        } else {
            goal = current.name();
        }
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
                think = 200;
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
            } else if (!hb.missing.isEmpty()) {
                chatMaybe("Mir fehlen " + hb.missing + " für mein Haus. Ich hole mehr.");
            }
        }
        if (step instanceof CraftStep cs && cs.crafted > 0) onCrafted();
        if (step instanceof PlayerSteps.Deposit) npc.mind().recordOwnChest();
        if (step instanceof PlayerSteps.BuildPortal && portalBuilt) milestone("portal", "Das Netherportal steht! Gleich geht's los.");
    }

    private void onCrafted() {
        int pick = pickTier();
        if (pick >= 0) milestone("wpick", "Meine erste Spitzhacke!");
        if (pick >= 1) milestone("spick", "Steinwerkzeuge sind fertig.");
        if (pick >= 2) milestone("ipick", "Eisenspitzhacke! Jetzt kann ich nach Diamanten suchen.");
        if (pick >= 3) milestone("dpick", "Diamantspitzhacke!!! Jetzt fehlt nur noch Obsidian.");
        if (ironArmorPieces() >= 4) milestone("armor", "Volle Eisenrüstung! Mir kann keiner was.");
    }

    @Nullable
    private Step decideOverworld() {
        ServerLevel level = level();
        long now = level.getGameTime();
        if (netherPortal != null) {
            netherTrips++;
            lastNetherTrip = now;
            netherPortal = null;
            npc.chat(pick(new String[]{"Zurück aus dem Nether! Das war heiß.", "Wieder in der Oberwelt. Der Nether ist verrückt!", "Puh, zurück. Schaut mal, was ich mitgebracht habe!"}));
        }
        // Zu den Verbuendeten ziehen (wer treu und gesellig ist)
        BlockPos moveTo = npc.mind().settleTarget(base());
        if (moveTo != null) relocate(moveTo);
        // 0) Gesundheit
        de.nacedev.npcmod.social.Experience xp = npc.mind().xp;
        if (npc.getHealth() < npc.getMaxHealth() * xp.eatAt && hasFood()) return new PlayerSteps.Eat(this);
        // 1) Nachts schlafen
        if (level.isNight() && bedPos != null && level.getBlockState(bedPos).getBlock() instanceof BedBlock
                && npc.blockPosition().distSqr(bedPos) < 64 * 64) {
            return new PlayerSteps.Sleep(this, bedPos);
        }
        // 1b) Gelernt: nachts nicht draussen herumlaufen
        if (level.isNight() && xp.cautionNight >= 0.35F && houseBuilt && houseOrigin != null
                && npc.blockPosition().distSqr(houseOrigin) < 96 * 96 && npc.getBlockY() >= houseOrigin.getY() - 3) {
            return new SocialSteps.Shelter(this, houseOrigin.offset(HouseBuilder.SIZE / 2, 0, HouseBuilder.SIZE / 2));
        }
        // 1c) Gelernt: nach einem Tod in Lava immer einen Wassereimer dabeihaben
        if (xp.cautionLava >= 0.4F && has(Items.BUCKET) && !has(Items.WATER_BUCKET) && now - lastBucketTry > 6000L) {
            lastBucketTry = now;
            return new PlayerSteps.FillBucket(this);
        }
        // 2) Nach dem Tod: Ausruestung aus der Kiste holen
        if (respawned && chestOk()) {
            respawned = false;
            return new PlayerSteps.Deposit(this, baseChest,
                    s -> s.getItem() instanceof TieredItem || s.getItem() instanceof ArmorItem || PlayerSteps.isFood(s, npc));
        }
        respawned = false;
        // 2b) Nach dem Tod: zur Todesstelle laufen und die Sachen einsammeln (wie ein Spieler)
        if (deathPos != null) {
            BlockPos d = deathPos;
            deathPos = null;
            if (now - deathTime < 5000L && d.distSqr(npc.blockPosition()) < 96 * 96 && !level.isNight() && d.getY() >= npc.getBlockY() - 4) {
                chatMaybe("Ich hole meine Sachen zurück!");
                return new PlayerSteps.Recover(this, d);
            }
        }
        // 3) Platz im Inventar
        if (Inv.freeSlots(npc.getInventory()) <= 3) {
            dropJunk();
            if (Inv.freeSlots(npc.getInventory()) <= 3 && chestOk()) return new PlayerSteps.Deposit(this, baseChest, null);
        }
        // 3b) Eigenes Sozialleben
        Step social = socialStep();
        if (social != null) return social;
        if (debugSocialOnly) return new PlayerSteps.Stroll(this, base());
        // 4) Schnelles Craften ohne Werkbank
        quickCraft();
        if (!hasTable() && count(s -> s.is(ItemTags.PLANKS)) >= 4) return new CraftStep(this, Recipes.CRAFTING_TABLE, 1);
        Recipes.Recipe r = nextCraft();
        if (r != null && hasTable()) return new CraftStep(this, r, 1);
        // 5) Schmelzen
        if (count(s -> s.is(Items.RAW_IRON)) >= 3 && hasFurnace() && hasFuel()) return new SmeltStep(this, s -> s.is(Items.RAW_IRON), "Eisen");
        if (count(PlayerJob::isRawMeat) >= 4 && hasFurnace() && hasFuel() && count(s -> PlayerSteps.isFood(s, npc) && !isRawMeat(s)) < 6) {
            return new SmeltStep(this, PlayerJob::isRawMeat, "Fleisch");
        }
        // 6) Essen besorgen
        if (!hasFood() && npc.getHealth() < npc.getMaxHealth()) {
            LivingEntity prey = findPrey(false);
            if (prey != null) return new PlayerSteps.Hunt(this, prey);
        }
        // 7) Fortschritt
        int pick = pickTier();
        int logs = count(s -> s.is(ItemTags.LOGS));
        int planks = count(s -> s.is(ItemTags.PLANKS));
        int cobble = count(s -> s.is(ItemTags.STONE_CRAFTING_MATERIALS));
        if (pick < 0) {
            if (logs * 4 + planks < 12) return new PlayerSteps.GatherWood(this, 1);
            return null;
        }
        if (pick == 0 || cobble < 3 && pick < 1) {
            if (cobble < 12) return new PlayerSteps.Mine(this, Math.max(level.getMinBuildHeight() + 8, home().getY() - 8),
                    () -> count(s -> s.is(ItemTags.STONE_CRAFTING_MATERIALS)) >= 20, "Baut Stein ab", false);
        }
        if (pick <= 1 && count(s -> s.is(Items.STICK)) < 2 && logs + planks == 0) return new PlayerSteps.GatherWood(this, 1);
        // Eisen fuer Werkzeug und Ruestung
        int ironNeed = ironStillNeeded();
        int ironHave = count(s -> s.is(Tags.Items.INGOTS_IRON)) + count(s -> s.is(Items.RAW_IRON));
        if (pick >= 1 && ironNeed > 0 && ironHave < Math.min(ironNeed, 24)) {
            if (!hasFurnace() && cobble < 8) {
                // braucht erst Bruchstein fuer den Ofen
            }
            int need = Math.min(ironNeed, 24);
            return new PlayerSteps.Mine(this, 16, () -> count(s -> s.is(Tags.Items.INGOTS_IRON)) + count(s -> s.is(Items.RAW_IRON)) >= need
                    && count(s -> s.is(ItemTags.COALS)) >= 4, "Sucht Eisen (Y 16)", false);
        }
        // Haus bauen
        if (!houseBuilt && pick >= 1 && now >= noHouseSiteUntil) {
            if (houseOrigin == null) {
                BlockPos center = settleCenter();
                houseOrigin = HouseBuilder.findSite(level, center, center.equals(home()) ? home() : center);
                if (houseOrigin == null) {
                    noHouseSiteUntil = now + 12000;
                    chatMaybe("Hier ist kein guter Platz für ein Haus...");
                }
            }
            if (houseOrigin != null) {
                HouseBuilder hb = new HouseBuilder(this, houseOrigin, houseIndex);
                if (hb.done()) {
                    houseBuilt = true;
                } else {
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
            }
        }
        // Diamanten
        if (pick == 2) {
            return new PlayerSteps.Mine(this, -54, () -> count(s -> s.is(Tags.Items.GEMS_DIAMOND)) >= 3, "Sucht Diamanten (Y -54)", false);
        }
        // Nether
        if (pick >= 3 && (netherTrips == 0 || now - lastNetherTrip > 36000L)) {
            if (!portalBuilt) {
                if (count(s -> s.is(Items.OBSIDIAN)) < 10) {
                    if (!has(Items.WATER_BUCKET)) {
                        if (has(Items.BUCKET)) return new PlayerSteps.FillBucket(this);
                        if (count(s -> s.is(Tags.Items.INGOTS_IRON)) + count(s -> s.is(Items.RAW_IRON)) < 3) {
                            return new PlayerSteps.Mine(this, 16, () -> count(s -> s.is(Tags.Items.INGOTS_IRON)) + count(s -> s.is(Items.RAW_IRON)) >= 3,
                                    "Sucht Eisen für einen Eimer", false);
                        }
                        return null;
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
            if (portalBase != null) {
                npc.chat(pick(new String[]{"Ich gehe jetzt in den Nether. Wünscht mir Glück!", "Auf in den Nether!", "Bis gleich, ich bin im Nether."}));
                return new PlayerSteps.EnterPortal(this, portalBase);
            }
        }
        // Freizeit
        int roll = npc.getRandom().nextInt(4);
        if (roll == 0 && logs < 32) return new PlayerSteps.GatherWood(this, 1);
        if (roll == 1 && pick >= 2) {
            int d = count(s -> s.is(Tags.Items.GEMS_DIAMOND));
            return new PlayerSteps.Mine(this, -54, () -> count(s -> s.is(Tags.Items.GEMS_DIAMOND)) >= d + 2, "Sucht mehr Diamanten", false);
        }
        if (chestOk() && Inv.freeSlots(npc.getInventory()) < 12) return new PlayerSteps.Deposit(this, baseChest, null);
        return new PlayerSteps.Stroll(this, base());
    }

    @Nullable
    private Step decideNether() {
        ServerLevel level = level();
        long now = level.getGameTime();
        if (netherPortal == null) {
            netherPortal = npc.blockPosition();
            netherSince = now;
            milestone("nether", "Ich bin im Nether! Hier ist es ganz schön heiß.");
        }
        boolean timeUp = now - netherSince > 3600L;
        if (timeUp || npc.getHealth() < npc.getMaxHealth() * 0.5F || Inv.freeSlots(npc.getInventory()) <= 2) {
            if (timeUp) chatMaybe("Genug Nether für heute. Ich gehe zurück.");
            return new PlayerSteps.EnterPortal(this, netherPortal);
        }
        if (npc.getHealth() < npc.getMaxHealth() * 0.7F && hasFood()) return new PlayerSteps.Eat(this);
        return new PlayerSteps.NetherExplore(this, netherPortal);
    }

    private static boolean isRawMeat(ItemStack s) {
        return s.is(Items.BEEF) || s.is(Items.PORKCHOP) || s.is(Items.CHICKEN) || s.is(Items.MUTTON);
    }

    private boolean hasAnyDoor() {
        return count(s -> s.is(ItemTags.WOODEN_DOORS)) > 0;
    }

    private boolean hasFuel() {
        return count(SmeltStep::isFuel) > 0;
    }

    @Nullable
    private LivingEntity findPrey(boolean wool) {
        List<LivingEntity> list = level().getEntitiesOfClass(LivingEntity.class, npc.getBoundingBox().inflate(20.0D, 6.0D, 20.0D),
                e -> e.isAlive() && PlayerSteps.Hunt.isPrey(e, wool));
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
    private int ironStillNeeded() {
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
        milestones.clear();
        ListTag ms = t.getList("Milestones", Tag.TAG_STRING);
        for (int i = 0; i < ms.size(); i++) milestones.add(ms.getString(i));
        mine.load(t.getCompound("Mine"));
    }
}
