package de.nacedev.npcmod.entity.job.player;

import de.nacedev.npcmod.ai.Economy;
import de.nacedev.npcmod.ai.PlaceMemory;
import de.nacedev.npcmod.ai.WorldMind;
import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.entity.job.AreaScanner;
import de.nacedev.npcmod.social.AllianceData;
import de.nacedev.npcmod.social.Family;
import de.nacedev.npcmod.social.SocialWorld;
import de.nacedev.npcmod.util.BlockRules;
import de.nacedev.npcmod.util.BlockWorker;
import de.nacedev.npcmod.util.Inv;
import de.nacedev.npcmod.util.LongWalk;
import de.nacedev.npcmod.util.Mover;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.common.Tags;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Zivilisation: das eigene Haus verschoenern, auf dem Markt handeln, Zeit mit dem Partner verbringen,
 * gemeinsam eine Stadt bauen, Bogen und Pfeile besorgen, die Gegend erkunden.
 */
final class CivSteps {
    private CivSteps() {}

    /** Ein Block, der an eine Stelle soll (vorhandenes wird vorher abgebaut). */
    record Put(BlockPos pos, Predicate<ItemStack> item, @Nullable Function<BlockItem, BlockState> state, Predicate<BlockState> done) {
    }

    /** Arbeitet eine Liste von Bloecken ab (fuer Verschoenern und Stadtbau). */
    abstract static class Builder implements Step {
        protected final PlayerJob job;
        protected final NpcEntity npc;
        protected final List<Put> puts;
        private int index;
        private int fails;

        Builder(PlayerJob job, List<Put> puts) {
            this.job = job;
            this.npc = job.npc();
            this.puts = puts;
        }

        abstract void finish(ServerLevel level);

        @Override
        public int tick() {
            ServerLevel level = job.level();
            npc.setStatus(name());
            while (index < puts.size() && puts.get(index).done().test(level.getBlockState(puts.get(index).pos()))) index++;
            if (index >= puts.size()) {
                finish(level);
                return DONE;
            }
            Put p = puts.get(index);
            if (Inv.count(npc.getInventory(), s -> s.getItem() instanceof BlockItem && p.item().test(s)) == 0) {
                finish(level);
                return index > 0 ? DONE : FAILED;
            }
            int r = job.mover().near(p.pos(), 4.5D, false);
            if (r == Mover.FAILED) {
                if (++fails > 3) {
                    index++;
                    fails = 0;
                }
                return RUNNING;
            }
            if (r != Mover.ARRIVED) return RUNNING;
            BlockState cur = level.getBlockState(p.pos());
            if (!cur.isAir() && !cur.canBeReplaced()) {
                int b = job.worker().breakBlock(p.pos());
                if (b == BlockWorker.RUNNING) return RUNNING;
                if (b == BlockWorker.FAILED) {
                    index++;
                    return RUNNING;
                }
            }
            if (npc.getBoundingBox().intersects(new net.minecraft.world.phys.AABB(p.pos()))) {
                // Steht selbst im Weg: einen Schritt zur Seite
                net.minecraft.world.phys.Vec3 away = npc.position().subtract(net.minecraft.world.phys.Vec3.atCenterOf(p.pos()));
                if (away.horizontalDistanceSqr() < 1.0E-3D) away = new net.minecraft.world.phys.Vec3(1.0D, 0.0D, 0.0D);
                away = npc.position().add(away.multiply(1.0D, 0.0D, 1.0D).normalize().scale(1.6D));
                npc.getMoveControl().setWantedPosition(away.x, npc.getY(), away.z, Mover.WALK);
                return RUNNING;
            }
            if (!job.worker().place(p.pos(), p.item(), p.state())) {
                if (++fails > 2) {
                    index++;
                    fails = 0;
                }
                return RUNNING;
            }
            fails = 0;
            index++;
            return RUNNING;
        }

        int placedCount() {
            return index;
        }

        @Override
        public String debug() {
            return index + "/" + puts.size() + (index < puts.size() ? " bei " + puts.get(index).pos().toShortString() : "") + " Fehlversuche " + fails;
        }
    }

    // ------------------------------------------------------------------ Haus verschoenern

    static final class Beautify extends Builder {
        private final int before;
        private final String what;

        Beautify(PlayerJob job, List<Put> puts, int before, String what) {
            super(job, puts);
            this.before = before;
            this.what = what;
        }

        @Override
        public String name() {
            return "Verschönert sein Haus (" + what + ")";
        }

        @Override
        void finish(ServerLevel level) {
            BlockPos o = job.houseOrigin();
            if (o == null) return;
            HouseBeauty.Result r = HouseBeauty.evaluate(level, o);
            job.beauty = r.score;
            job.beautyFlaws = r.describe();
            int gain = r.score - before;
            if (gain > 0) {
                npc.reward(gain * 0.15F, "Haus schöner gemacht");
                npc.chat(gain >= 8 ? "Schon viel schöner! (" + what + ")" : "Ein bisschen schöner ist es jetzt.");
            }
        }

        /** Haus ansehen und den naechsten Mangel angehen (oder das Material dafuer besorgen). */
        @Nullable
        static Step create(PlayerJob job) {
            ServerLevel level = job.level();
            BlockPos o = job.houseOrigin();
            if (o == null) return null;
            HouseBeauty.Result r = HouseBeauty.evaluate(level, o);
            boolean first = job.beauty < 0;
            job.beauty = r.score;
            job.beautyFlaws = r.describe();
            job.beautyCheckedAt = level.getGameTime();
            if (first && r.score < job.ambition()) {
                job.npc().chat("Hm, mein Haus sieht ja nicht gerade toll aus (" + r.score + "/100). Das mache ich schöner!");
            }
            for (HouseBeauty.Flaw f : r.flaws) {
                Step s = fix(job, r, f, o);
                if (s != null) return s;
            }
            return null;
        }

        @Nullable
        private static Step fix(PlayerJob job, HouseBeauty.Result r, HouseBeauty.Flaw f, BlockPos o) {
            NpcEntity npc = job.npc();
            List<Put> puts = new ArrayList<>();
            switch (f) {
                case HOLES -> {
                    for (BlockPos p : r.holes) {
                        boolean roof = p.getY() >= o.getY() + HouseBeauty.H;
                        Predicate<ItemStack> mat = roof ? s -> s.is(ItemTags.PLANKS) : HouseBuilder::isWallMaterial;
                        puts.add(new Put(p, mat, null, st -> !st.isAir()));
                    }
                    if (job.count(HouseBuilder::isWallMaterial) + job.count(s -> s.is(ItemTags.PLANKS)) == 0) return null;
                    return new Beautify(job, puts, r.score, "Löcher stopfen");
                }
                case MIXED_WALLS -> {
                    net.minecraft.world.level.block.Block maj = HouseBeauty.ugly(r.majority.defaultBlockState()) ? Blocks.COBBLESTONE : r.majority;
                    net.minecraft.world.item.Item item = maj.asItem();
                    int have = job.count(s -> s.is(item));
                    if (have < Math.min(6, r.oddWalls.size())) {
                        if (item == Items.COBBLESTONE || item == Items.COBBLED_DEEPSLATE) {
                            int want = job.count(s -> s.is(item)) + r.oddWalls.size() + 4;
                            return new PlayerSteps.Mine(job, Math.max(job.level().getMinBuildHeight() + 8, Math.min(16, job.home().getY() - 8)),
                                    () -> job.count(s -> s.is(item)) >= want, "Sammelt Bruchstein für schönere Wände", false);
                        }
                        return null;
                    }
                    for (BlockPos p : r.oddWalls.subList(0, Math.min(have, Math.min(16, r.oddWalls.size())))) {
                        puts.add(new Put(p, s -> s.is(item), null, st -> st.is(maj)));
                    }
                    return new Beautify(job, puts, r.score, "einheitliche Wände");
                }
                case NO_WINDOWS -> {
                    int panes = job.count(s -> s.is(Items.GLASS_PANE));
                    int glass = job.count(s -> s.is(Items.GLASS));
                    if (panes == 0 && glass >= 6 && job.hasTable()) return new CraftStep(job, Recipes.GLASS_PANES, 1);
                    if (panes == 0 && glass == 0) {
                        if (job.count(s -> s.is(Items.SAND)) >= 6 && job.hasFurnace() && job.hasFuel()) return new SmeltStep(job, s -> s.is(Items.SAND), "Glas");
                        return new GatherBlocks(job, st -> st.is(BlockTags.SAND) && !st.is(Blocks.RED_SAND), "Sammelt Sand für Fenster", 8, PlaceMemory.Kind.SAND);
                    }
                    Predicate<ItemStack> mat = panes > 0 ? s -> s.is(Items.GLASS_PANE) : s -> s.is(Items.GLASS);
                    for (BlockPos p : r.windowSpots.subList(0, Math.min(4, r.windowSpots.size()))) {
                        puts.add(new Put(p, mat, null, HouseBeauty::isGlass));
                    }
                    return new Beautify(job, puts, r.score, "Fenster einsetzen");
                }
                case NO_ROOF_EDGE -> {
                    int stairs = job.count(s -> s.is(ItemTags.WOODEN_STAIRS));
                    if (stairs < Math.min(8, r.rimSpots.size())) {
                        if (job.count(s -> s.is(ItemTags.PLANKS)) >= 6 && job.hasTable()) return new CraftStep(job, Recipes.OAK_STAIRS, 4);
                        if (job.count(s -> s.is(ItemTags.LOGS)) > 0) Recipes.makePlanks(npc, 4);
                        return job.count(s -> s.is(ItemTags.PLANKS)) >= 6 ? null : new PlayerSteps.GatherWood(job, 2);
                    }
                    for (BlockPos p : r.rimSpots.subList(0, Math.min(stairs, r.rimSpots.size()))) {
                        Direction in = HouseBeauty.inward(o, p);
                        puts.add(new Put(p, s -> s.is(ItemTags.WOODEN_STAIRS), bi -> bi.getBlock().defaultBlockState().hasProperty(StairBlock.FACING)
                                ? bi.getBlock().defaultBlockState().setValue(StairBlock.FACING, in) : bi.getBlock().defaultBlockState(),
                                st -> st.getBlock() instanceof StairBlock));
                    }
                    return new Beautify(job, puts, r.score, "Dachrand");
                }
                case DARK -> {
                    if (job.count(s -> s.is(Items.TORCH)) < 2) {
                        if (Recipes.TORCH.canCraft(npc)) return new CraftStep(job, Recipes.TORCH, 2);
                        return null;
                    }
                    Direction[] faces = {Direction.EAST, Direction.WEST, Direction.NORTH, Direction.NORTH};
                    BlockPos[] spots = {o.offset(1, 2, HouseBeauty.S / 2), o.offset(HouseBeauty.S - 2, 2, HouseBeauty.S / 2),
                            o.offset(HouseBeauty.S / 2 - 1, 1, -1), o.offset(HouseBeauty.S / 2 + 1, 1, -1)};
                    for (int i = 0; i < spots.length; i++) {
                        Direction face = faces[i];
                        puts.add(new Put(spots[i], s -> s.is(Items.TORCH), bi -> Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, face),
                                HouseBeauty::isLight));
                    }
                    return new Beautify(job, puts, r.score, "mehr Licht");
                }
                case UGLY_FLOOR -> {
                    int planks = job.count(s -> s.is(ItemTags.PLANKS));
                    if (planks < Math.min(8, r.floorSpots.size())) {
                        if (job.count(s -> s.is(ItemTags.LOGS)) > 0) {
                            Recipes.makePlanks(npc, Math.min(job.count(s -> s.is(ItemTags.LOGS)), 6));
                            return null;
                        }
                        return new PlayerSteps.GatherWood(job, 2);
                    }
                    for (BlockPos p : r.floorSpots.subList(0, Math.min(planks, r.floorSpots.size()))) {
                        puts.add(new Put(p, s -> s.is(ItemTags.PLANKS), null, st -> st.is(BlockTags.PLANKS)));
                    }
                    return new Beautify(job, puts, r.score, "Holzboden");
                }
                case NO_CORNERS -> {
                    int logs = job.count(s -> s.is(ItemTags.LOGS));
                    if (logs < Math.min(6, r.cornerSpots.size())) return new PlayerSteps.GatherWood(job, 2);
                    for (BlockPos p : r.cornerSpots.subList(0, Math.min(logs, r.cornerSpots.size()))) {
                        puts.add(new Put(p, s -> s.is(ItemTags.LOGS), null, st -> st.is(BlockTags.LOGS)));
                    }
                    return new Beautify(job, puts, r.score, "Holzbalken an den Ecken");
                }
                case NO_DECORATION -> {
                    int flowers = job.count(s -> s.is(ItemTags.SMALL_FLOWERS));
                    if (flowers > 0) {
                        for (BlockPos p : r.decoSpots.subList(0, Math.min(flowers, r.decoSpots.size()))) {
                            if (!job.level().getBlockState(p.below()).is(BlockTags.DIRT)) continue;
                            puts.add(new Put(p, s -> s.is(ItemTags.SMALL_FLOWERS), null, HouseBeauty::isDeco));
                        }
                        if (!puts.isEmpty()) return new Beautify(job, puts, r.score, "Blumen pflanzen");
                    }
                    if (job.count(s -> s.is(ItemTags.FENCES)) >= 2 && job.count(s -> s.is(Items.TORCH)) >= 2) {
                        BlockPos a = o.offset(HouseBeauty.S / 2 - 2, 0, -2), b = o.offset(HouseBeauty.S / 2 + 2, 0, -2);
                        puts.add(new Put(a, s -> s.is(ItemTags.FENCES), null, st -> st.is(BlockTags.FENCES)));
                        puts.add(new Put(a.above(), s -> s.is(Items.TORCH), null, HouseBeauty::isLight));
                        puts.add(new Put(b, s -> s.is(ItemTags.FENCES), null, st -> st.is(BlockTags.FENCES)));
                        puts.add(new Put(b.above(), s -> s.is(Items.TORCH), null, HouseBeauty::isLight));
                        return new Beautify(job, puts, r.score, "Laternen vor der Tür");
                    }
                    if (job.count(s -> s.is(ItemTags.PLANKS)) >= 4 && job.count(s -> s.is(Items.STICK)) >= 2 && job.hasTable()
                            && job.count(s -> s.is(ItemTags.FENCES)) < 2) {
                        return new CraftStep(job, Recipes.FENCE, 1);
                    }
                    return new GatherBlocks(job, st -> st.is(BlockTags.SMALL_FLOWERS), "Pflückt Blumen für den Vorgarten", 4, null);
                }
                default -> {
                    return null;
                }
            }
        }
    }

    /** Bestimmte Bloecke in der Umgebung suchen und abbauen (Sand, Blumen ...). */
    static final class GatherBlocks implements Step {
        private final PlayerJob job;
        private final NpcEntity npc;
        private final Predicate<BlockState> what;
        private final String title;
        private final int want;
        @Nullable
        private final PlaceMemory.Kind memoryKind;
        private final AreaScanner scanner = new AreaScanner();
        @Nullable
        private BlockPos target;
        private int got;
        private int timer;
        @Nullable
        private BlockPos roam;

        GatherBlocks(PlayerJob job, Predicate<BlockState> what, String title, int want, @Nullable PlaceMemory.Kind memoryKind) {
            this.job = job;
            this.npc = job.npc();
            this.what = what;
            this.title = title;
            this.want = want;
            this.memoryKind = memoryKind;
        }

        @Override
        public String name() {
            return title;
        }

        @Override
        public int tick() {
            ServerLevel level = job.level();
            npc.setStatus(title);
            if (++timer > 4800 || got >= want) return got > 0 ? DONE : FAILED;
            if (target == null) {
                if (!scanner.active()) scanner.start(npc.blockPosition(), 24, 8, 8);
                target = scanner.step(level, (l, p, s) -> what.test(s) && BlockRules.passableAir(l.getBlockState(p.above()))
                        || what.test(s) && !s.blocksMotion(), 600);
                if (target == null) {
                    if (!scanner.active()) {
                        // Hier gibt es nichts: an einen erinnerten Ort gehen oder weiter umsehen
                        if (memoryKind != null) {
                            PlaceMemory.Place p = npc.places().nearest(memoryKind, npc.blockPosition(), level.dimension(), level.getGameTime());
                            if (p != null && p.pos.distSqr(npc.blockPosition()) > 24 * 24) roam = p.pos;
                        }
                        if (roam == null) roam = job.exploreTarget(32);
                        if (roam == null) return FAILED;
                    }
                    if (roam != null && job.mover().stand(roam, false) != Mover.MOVING) roam = null;
                    return RUNNING;
                }
                if (memoryKind != null) npc.places().remember(memoryKind, target, level.dimension(), level.getGameTime());
            }
            if (!what.test(level.getBlockState(target))) {
                target = null;
                return RUNNING;
            }
            int r = job.mover().near(target, 4.0D, false);
            if (r == Mover.FAILED) {
                target = null;
                return RUNNING;
            }
            if (r == Mover.ARRIVED && job.worker().breakBlock(target) != BlockWorker.RUNNING) {
                got++;
                target = null;
            }
            return RUNNING;
        }
    }

    // ------------------------------------------------------------------ Markt

    static final class Market implements Step {
        private final PlayerJob job;
        private final NpcEntity npc;
        private final LongWalk walk;
        private final BlockPos market;
        private int timer;

        Market(PlayerJob job, BlockPos market) {
            this.job = job;
            this.npc = job.npc();
            this.market = market;
            this.walk = new LongWalk(npc, job.mover(), job.worker());
            this.walk.mayDig = false;
            this.walk.setGoal(market, 4, 4);
        }

        @Override
        public String name() {
            return "Handelt auf dem Markt";
        }

        @Override
        public int tick() {
            npc.setStatus(name());
            if (++timer > 4800) return FAILED;
            int r = walk.tick();
            if (r == LongWalk.FAILED) return FAILED;
            if (r != LongWalk.ARRIVED) return RUNNING;
            trade();
            return DONE;
        }

        private void trade() {
            ServerLevel level = job.level();
            if (level.getServer() == null) return;
            WorldMind world = WorldMind.get(level.getServer());
            StringBuilder sold = new StringBuilder(), bought = new StringBuilder();
            // Verkaufen: was ich zu viel habe (pro Sorte gerechnet)
            java.util.Map<net.minecraft.world.item.Item, Integer> totals = new java.util.LinkedHashMap<>();
            for (int i = 0; i < npc.getInventory().getContainerSize(); i++) {
                ItemStack s = npc.getInventory().getItem(i);
                if (!s.isEmpty() && !s.isDamageableItem() && !s.hasTag()) totals.merge(s.getItem(), s.getCount(), Integer::sum);
            }
            for (java.util.Map.Entry<net.minecraft.world.item.Item, Integer> e : totals.entrySet()) {
                ItemStack probe = new ItemStack(e.getKey());
                int surplus = e.getValue() - job.keepCount(probe) - 4;
                if (surplus < 4) continue;
                float price = Economy.price(world, probe);
                if (price < 0.05F) continue;
                int taler = Math.round(price * surplus);
                if (taler <= 0) continue;
                int removed = Inv.remove(npc.getInventory(), st -> st.is(e.getKey()) && !st.hasTag(), surplus);
                if (removed <= 0) continue;
                world.stock.merge(Economy.id(probe), removed, Integer::sum);
                npc.mind().taler += taler;
                world.trades++;
                world.talerVolume += taler;
                if (sold.length() < 80) sold.append(sold.length() > 0 ? ", " : "").append(removed).append(" ").append(probe.getHoverName().getString());
            }
            // Kaufen: was ich brauche
            for (Need n : needs()) {
                int stock = world.stock.getOrDefault(n.id, 0);
                if (stock <= 0) continue;
                ItemStack probe = new ItemStack(n.item);
                float price = Economy.price(world, probe);
                int afford = price <= 0.0F ? stock : (int) (npc.mind().taler / price);
                int amount = Math.min(Math.min(stock, n.count), afford);
                if (amount <= 0) continue;
                int cost = Math.max(1, Math.round(price * amount));
                npc.mind().taler -= cost;
                world.stock.put(n.id, stock - amount);
                ItemStack left = npc.getInventory().addItem(new ItemStack(n.item, amount));
                if (!left.isEmpty()) npc.spawnAtLocation(left);
                world.trades++;
                world.talerVolume += cost;
                npc.reward(0.3F, null);
                if (bought.length() < 80) bought.append(bought.length() > 0 ? ", " : "").append(amount).append(" ").append(probe.getHoverName().getString());
            }
            npc.getInventory().setChanged();
            world.setDirty();
            npc.places().remember(PlaceMemory.Kind.MARKET, market, level.dimension(), level.getGameTime());
            if (sold.length() > 0 || bought.length() > 0) {
                npc.chatNear((sold.length() > 0 ? "Verkauft: " + sold + ". " : "") + (bought.length() > 0 ? "Gekauft: " + bought + ". " : "")
                        + "Ich habe jetzt " + npc.mind().taler + " Taler.", 32.0D);
            }
        }

        private record Need(net.minecraft.world.item.Item item, String id, int count) {
        }

        private List<Need> needs() {
            List<Need> l = new ArrayList<>();
            if (job.ironStillNeeded() > 0) add(l, Items.IRON_INGOT, Math.min(24, job.ironStillNeeded()));
            if (job.count(s -> PlayerSteps.isFood(s, npc)) < 6) add(l, Items.BREAD, 6);
            if (job.count(s -> s.is(ItemTags.COALS)) < 8) add(l, Items.COAL, 8);
            if (job.pickTier() < 3) add(l, Items.DIAMOND, 3);
            int eyesNeed = job.eyesStillNeeded();
            if (eyesNeed > 0 && job.pickTier() >= 3) {
                add(l, Items.ENDER_PEARL, Math.max(0, eyesNeed - job.pearls() - job.eyes()));
                add(l, Items.BLAZE_ROD, Math.max(0, (eyesNeed - job.eyes() + 1) / 2 - job.rods()));
                add(l, Items.ENDER_EYE, Math.max(0, eyesNeed - job.eyes()));
            }
            if (job.has(Items.BOW) && job.count(s -> s.is(Items.ARROW)) < 32) add(l, Items.ARROW, 32);
            if (job.count(s -> s.is(Items.COBBLESTONE)) < 32) add(l, Items.COBBLESTONE, 32);
            if (job.count(s -> s.is(ItemTags.LOGS)) < 8) add(l, Items.OAK_LOG, 8);
            if (job.beauty >= 0 && job.beauty < job.ambition()) add(l, Items.GLASS_PANE, 8);
            return l;
        }

        private static void add(List<Need> l, net.minecraft.world.item.Item item, int count) {
            if (count > 0) l.add(new Need(item, Economy.id(new ItemStack(item)), count));
        }
    }

    // ------------------------------------------------------------------ Familie

    static final class FamilyTime implements Step {
        private final PlayerJob job;
        private final NpcEntity npc;
        private final NpcEntity partner;
        private int together;
        private int timer;

        FamilyTime(PlayerJob job, NpcEntity partner) {
            this.job = job;
            this.npc = job.npc();
            this.partner = partner;
        }

        @Override
        public String name() {
            return "Verbringt Zeit mit " + partner.mind().name();
        }

        @Override
        public int tick() {
            ServerLevel level = job.level();
            npc.setStatus(name());
            if (!partner.isAlive() || partner.level() != npc.level() || ++timer > 2400) return FAILED;
            if (npc.distanceToSqr(partner) > 9.0D) {
                if (job.mover().around(partner.blockPosition(), 2.0D, npc.distanceToSqr(partner) > 400.0D) == Mover.FAILED) return FAILED;
                return RUNNING;
            }
            job.mover().stop();
            npc.getLookControl().setLookAt(partner, 30.0F, 30.0F);
            if (together == 0) {
                partner.mind().beginTalk(npc, 200);
                npc.chatNear(Conversation_pick(npc, new String[]{"Schön, dich zu sehen, " + partner.mind().name() + "!",
                        "Ich hab dich vermisst, " + partner.mind().name() + ".", "Lass uns ein bisschen zusammen sein."}), 48.0D);
            }
            if (++together % 40 == 0) {
                level.sendParticles(ParticleTypes.HEART, npc.getX(), npc.getY() + npc.getBbHeight() + 0.3D, npc.getZ(), 2, 0.3D, 0.2D, 0.3D, 0.0D);
                npc.mind().relation(partner).change(1.0F, 1.0F);
                partner.mind().relation(npc).change(1.0F, 1.0F);
            }
            if (together < 140) return RUNNING;
            npc.reward(0.8F, "Zeit mit Partner");
            // Nur einer von beiden "entscheidet" (sonst gaebe es zwei Kinder)
            if (npc.getUUID().compareTo(partner.getUUID()) < 0 && Family.canHaveChild(npc, partner)) {
                BlockPos at = job.houseOrigin() != null ? job.houseOrigin().offset(HouseBuilder.SIZE / 2, 0, HouseBuilder.SIZE / 2) : npc.blockPosition();
                Family.haveChild(npc, partner, at);
            }
            return DONE;
        }

        private static String Conversation_pick(NpcEntity npc, String[] lines) {
            return lines[npc.getRandom().nextInt(lines.length)];
        }
    }

    // ------------------------------------------------------------------ Stadt bauen

    static final class BuildTown extends Builder {
        private final String what;

        BuildTown(PlayerJob job, List<Put> puts, String what) {
            super(job, puts);
            this.what = what;
        }

        @Override
        public String name() {
            return "Baut die Stadt aus (" + what + ")";
        }

        @Override
        void finish(ServerLevel level) {
            WorldMind.Team team = job.team();
            boolean all = true;
            for (Put p : puts) {
                if (!p.done().test(level.getBlockState(p.pos()))) {
                    all = false;
                    break;
                }
            }
            if (placedCount() > 0) npc.reward(0.05F * placedCount(), null);
            if (!all) return;
            team.townLevel++;
            job.teamReward(4.0F, "Stadt ausgebaut");
            SocialWorld.announceNear(npc, "Die Stadt wächst: " + what + " ist fertig!");
            if (level.getServer() != null) WorldMind.get(level.getServer()).setDirty();
        }

        @Nullable
        static Step create(PlayerJob job) {
            ServerLevel level = job.level();
            WorldMind.Team team = job.team();
            NpcEntity npc = job.npc();
            if (team.townCenter == null) {
                AllianceData.Alliance a = npc.mind().alliance();
                BlockPos c = a != null && a.base != null ? a.base.offset(0, 0, -14) : job.basePos().offset(HouseBuilder.SIZE / 2, 0, -14);
                c = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, c);
                team.townCenter = c;
                if (level.getServer() != null) WorldMind.get(level.getServer()).setDirty();
                String name = a != null ? a.name.replaceFirst("^(Bund|Clan|Orden|Stamm|Kreis|Pakt) der ", "") + "-Stadt" : npc.mind().name() + "s Dorf";
                SocialWorld.announce(level.getServer(), npc.mind().name() + " gründet eine Stadt: " + name + "!");
                npc.chat("Hier bauen wir unsere Stadt! Zuerst einen Dorfplatz.");
            }
            BlockPos c = team.townCenter;
            List<Put> puts = new ArrayList<>();
            Predicate<ItemStack> cobble = s -> s.is(Tags.Items.COBBLESTONE);
            switch (team.townLevel) {
                case 0 -> {
                    // Dorfplatz 7x7 aus Bruchstein
                    for (int dx = -3; dx <= 3; dx++) {
                        for (int dz = -3; dz <= 3; dz++) {
                            BlockPos p = surface(level, c.offset(dx, 0, dz));
                            puts.add(new Put(p, cobble, null, st -> st.is(Tags.Blocks.COBBLESTONE)));
                        }
                    }
                    if (job.count(cobble) < 49) return mineCobble(job, 60);
                    return new BuildTown(job, puts, "Dorfplatz");
                }
                case 1 -> {
                    // Laternen an den Ecken des Platzes
                    if (job.count(s -> s.is(ItemTags.FENCES)) < 4) return craftFences(job);
                    if (job.count(s -> s.is(Items.TORCH)) < 4) return Recipes.TORCH.canCraft(npc) ? new CraftStep(job, Recipes.TORCH, 2) : null;
                    for (int[] d : new int[][]{{-4, -4}, {4, -4}, {-4, 4}, {4, 4}}) {
                        BlockPos p = surface(level, c.offset(d[0], 0, d[1])).above();
                        puts.add(new Put(p, s -> s.is(ItemTags.FENCES), null, st -> st.is(BlockTags.FENCES)));
                        puts.add(new Put(p.above(), s -> s.is(Items.TORCH), null, HouseBeauty::isLight));
                    }
                    return new BuildTown(job, puts, "Laternen am Platz");
                }
                case 2 -> {
                    // Marktstand: vier Pfosten, Dach aus Stufen, eine Kiste
                    if (job.count(s -> s.is(ItemTags.FENCES)) < 8) return craftFences(job);
                    if (job.count(s -> s.is(ItemTags.WOODEN_SLABS)) < 9) {
                        if (job.count(s -> s.is(ItemTags.PLANKS)) >= 6 && job.hasTable()) return new CraftStep(job, Recipes.OAK_SLABS, 2);
                        return new PlayerSteps.GatherWood(job, 2);
                    }
                    if (!job.has(Items.CHEST)) {
                        if (job.count(s -> s.is(ItemTags.PLANKS)) >= 8 && job.hasTable()) return new CraftStep(job, Recipes.CHEST, 1);
                        return new PlayerSteps.GatherWood(job, 2);
                    }
                    BlockPos m = surface(level, c.offset(6, 0, 0)).above();
                    for (int[] d : new int[][]{{-1, -1}, {1, -1}, {-1, 1}, {1, 1}}) {
                        puts.add(new Put(m.offset(d[0], 0, d[1]), s -> s.is(ItemTags.FENCES), null, st -> st.is(BlockTags.FENCES)));
                        puts.add(new Put(m.offset(d[0], 1, d[1]), s -> s.is(ItemTags.FENCES), null, st -> st.is(BlockTags.FENCES)));
                    }
                    for (int dx = -1; dx <= 1; dx++) {
                        for (int dz = -1; dz <= 1; dz++) {
                            puts.add(new Put(m.offset(dx, 2, dz), s -> s.is(ItemTags.WOODEN_SLABS), null, st -> st.is(BlockTags.WOODEN_SLABS)));
                        }
                    }
                    puts.add(new Put(m, s -> s.is(Items.CHEST), null, st -> st.is(Blocks.CHEST)));
                    npc.places().remember(PlaceMemory.Kind.MARKET, m, level.dimension(), level.getGameTime());
                    return new BuildTown(job, puts, "Marktstand");
                }
                default -> {
                    // Wege vom Platz zu den Haeusern der Mitglieder (gepflastert)
                    List<BlockPos> doors = memberDoors(job);
                    for (BlockPos door : doors) {
                        BlockPos from = c;
                        int dx = Integer.signum(door.getX() - from.getX()), dz = Integer.signum(door.getZ() - from.getZ());
                        BlockPos p = from;
                        for (int i = 0; i < 80 && (p.getX() != door.getX() || p.getZ() != door.getZ()); i++) {
                            p = p.getX() != door.getX() ? p.offset(dx, 0, 0) : p.offset(0, 0, dz);
                            if (Math.abs(p.getX() - c.getX()) <= 3 && Math.abs(p.getZ() - c.getZ()) <= 3) continue;
                            BlockPos s = surface(level, p);
                            if (job.isProtected(s) && s.distSqr(door) > 4) continue;
                            BlockState st = level.getBlockState(s);
                            if (st.is(BlockTags.DIRT) || st.is(Blocks.GRASS_BLOCK) || st.is(BlockTags.SAND) || st.is(Blocks.GRAVEL)) {
                                puts.add(new Put(s, cobble, null, x -> x.is(Tags.Blocks.COBBLESTONE)));
                            }
                        }
                    }
                    if (puts.isEmpty()) return null;
                    if (job.count(cobble) < Math.min(puts.size(), 64)) return mineCobble(job, Math.min(puts.size(), 64) + 8);
                    return new BuildTown(job, puts.subList(0, Math.min(puts.size(), 64)), "Wege zu den Häusern");
                }
            }
        }

        private static List<BlockPos> memberDoors(PlayerJob job) {
            List<BlockPos> l = new ArrayList<>();
            AllianceData.Alliance a = job.npc().mind().alliance();
            if (a == null) {
                if (job.houseOrigin() != null) l.add(job.houseOrigin().offset(HouseBuilder.SIZE / 2, 0, -1));
                return l;
            }
            for (UUID id : a.members.keySet()) {
                LivingEntity e = SocialWorld.find(job.level(), id);
                if (e instanceof NpcEntity n && n.npcBrain().job() instanceof PlayerJob pj && pj.houseOrigin() != null && pj.isHouseBuilt()) {
                    l.add(pj.houseOrigin().offset(HouseBuilder.SIZE / 2, 0, -1));
                }
            }
            return l;
        }

        private static BlockPos surface(ServerLevel level, BlockPos p) {
            return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p).below();
        }

        private static Step mineCobble(PlayerJob job, int want) {
            int have = job.count(s -> s.is(Tags.Items.COBBLESTONE));
            int target = have + want;
            return new PlayerSteps.Mine(job, Math.max(job.level().getMinBuildHeight() + 8, Math.min(16, job.home().getY() - 8)),
                    () -> job.count(s -> s.is(Tags.Items.COBBLESTONE)) >= target, "Sammelt Bruchstein für die Stadt", false);
        }

        @Nullable
        private static Step craftFences(PlayerJob job) {
            if (job.count(s -> s.is(ItemTags.PLANKS)) >= 4 && job.count(s -> s.is(Items.STICK)) >= 2 && job.hasTable()) return new CraftStep(job, Recipes.FENCE, 3);
            if (job.count(s -> s.is(ItemTags.PLANKS)) >= 2 && job.count(s -> s.is(Items.STICK)) < 2) {
                Recipes.STICKS.craft(job.npc());
                return null;
            }
            return new PlayerSteps.GatherWood(job, 2);
        }
    }

    // ------------------------------------------------------------------ Bogen und Pfeile

    static final class Archery {
        private Archery() {}

        @Nullable
        static Step create(PlayerJob job) {
            NpcEntity npc = job.npc();
            boolean bow = job.has(Items.BOW);
            int arrows = job.count(s -> s.is(Items.ARROW));
            if (bow && arrows >= 24) return null;
            if (!bow && job.count(s -> s.is(Items.STRING)) >= 3 && job.count(s -> s.is(Items.STICK)) >= 3 && job.hasTable()) return new CraftStep(job, Recipes.BOW, 1);
            if (job.count(s -> s.is(Items.STICK)) < 2 && job.count(s -> s.is(ItemTags.PLANKS)) >= 2) Recipes.STICKS.craft(npc);
            if (Recipes.ARROWS.canCraft(npc) && job.hasTable()) return new CraftStep(job, Recipes.ARROWS, 4);
            ServerLevel level = job.level();
            // Nachts: Skelette (Pfeile, manchmal Boegen) und Spinnen (Faden)
            if (level.isNight()) {
                if (!bow && job.count(s -> s.is(Items.STRING)) < 3) return new HuntMob(job, Spider.class, "Jagt Spinnen (Faden für einen Bogen)", () -> job.count(s -> s.is(Items.STRING)) >= 3);
                return new HuntMob(job, Skeleton.class, "Jagt Skelette (Pfeile)", () -> job.count(s -> s.is(Items.ARROW)) >= 24);
            }
            if (!bow && job.count(s -> s.is(Items.STRING)) < 3) {
                return new GatherBlocks(job, st -> st.is(Blocks.COBWEB), "Sucht Spinnweben (Faden)", 3, null);
            }
            if (job.count(s -> s.is(Items.FEATHER)) == 0) return new HuntMob(job, Chicken.class, "Jagt Hühner (Federn)", () -> job.count(s -> s.is(Items.FEATHER)) >= 4);
            if (job.count(s -> s.is(Items.FLINT)) == 0) {
                if (job.count(s -> s.is(Items.GRAVEL)) > 0) return new PlayerSteps.Flint(job);
                return new GatherBlocks(job, st -> st.is(Blocks.GRAVEL), "Sucht Kies (Feuerstein für Pfeile)", 6, null);
            }
            return null;
        }
    }

    /** Bestimmte Tiere oder Monster jagen, bis das Ziel erreicht ist. */
    static final class HuntMob implements Step {
        private final PlayerJob job;
        private final NpcEntity npc;
        private final Class<? extends LivingEntity> type;
        private final String title;
        private final BooleanSupplier done;
        @Nullable
        private LivingEntity target;
        private int timer;
        @Nullable
        private BlockPos roam;

        HuntMob(PlayerJob job, Class<? extends LivingEntity> type, String title, BooleanSupplier done) {
            this.job = job;
            this.npc = job.npc();
            this.type = type;
            this.title = title;
            this.done = done;
        }

        @Override
        public String name() {
            return title;
        }

        @Override
        public int tick() {
            ServerLevel level = job.level();
            npc.setStatus(title);
            if (done.getAsBoolean()) return DONE;
            if (++timer > 3600) return FAILED;
            if (type == Spider.class) DragonSteps.huntSpawn(level, npc, net.minecraft.world.entity.EntityType.SPIDER, 2, level::canSeeSky);
            if (type == Skeleton.class) DragonSteps.huntSpawn(level, npc, net.minecraft.world.entity.EntityType.SKELETON, 2, level::canSeeSky);
            if (target == null || !target.isAlive()) {
                target = DragonSteps.nearest(level, npc, type, 32.0D, e -> !(e instanceof net.minecraft.world.entity.AgeableMob m && m.isBaby()));
                if (target == null) {
                    if (job.collector().tick(10.0D)) return RUNNING;
                    if (roam == null || job.mover().stand(roam, false) != Mover.MOVING) roam = job.exploreTarget(24);
                    return RUNNING;
                }
            }
            npc.setTarget(target);
            return RUNNING;
        }
    }

    // ------------------------------------------------------------------ Erkunden und Reisen

    /** Losgehen in eine Richtung, unterwegs merken, wo es was gibt. */
    static final class Explore implements Step {
        private final PlayerJob job;
        private final NpcEntity npc;
        private final LongWalk walk;
        private final AreaScanner scanner = new AreaScanner();
        private int timer;
        private int found;

        Explore(PlayerJob job) {
            this.job = job;
            this.npc = job.npc();
            this.walk = new LongWalk(npc, job.mover(), job.worker());
            this.walk.mayDig = false;
            double a = npc.getRandom().nextDouble() * Math.PI * 2.0D;
            int d = 40 + npc.getRandom().nextInt(40);
            BlockPos h = job.home();
            int x = h.getX() + (int) (Math.cos(a) * d), z = h.getZ() + (int) (Math.sin(a) * d);
            walk.setGoal(new BlockPos(x, npc.getBlockY(), z), 6, 40);
        }

        @Override
        public String name() {
            return "Erkundet die Gegend";
        }

        @Override
        public int tick() {
            ServerLevel level = job.level();
            npc.setStatus(name());
            if (++timer > 3600) return DONE;
            if (timer % 40 == 1) scanner.start(npc.blockPosition(), 10, 6, 6);
            if (scanner.active()) {
                BlockPos p = scanner.step(level, (l, pos, s) -> interesting(s), 200);
                if (p != null) {
                    PlaceMemory.Kind k = kindOf(level.getBlockState(p));
                    if (k != null) {
                        int before = npc.places().count(k);
                        npc.places().remember(k, p, level.dimension(), level.getGameTime());
                        if (npc.places().count(k) > before && found++ < 8) npc.reward(0.3F, "Neues entdeckt");
                    }
                }
            }
            int r = walk.tick();
            return r == LongWalk.MOVING ? RUNNING : DONE;
        }

        private static boolean interesting(BlockState s) {
            return kindOf(s) != null;
        }

        @Nullable
        private static PlaceMemory.Kind kindOf(BlockState s) {
            if (s.is(BlockTags.IRON_ORES)) return PlaceMemory.Kind.IRON;
            if (s.is(BlockTags.DIAMOND_ORES)) return PlaceMemory.Kind.DIAMOND;
            if (s.is(BlockTags.GOLD_ORES)) return PlaceMemory.Kind.GOLD;
            if (s.is(Blocks.LAVA)) return PlaceMemory.Kind.LAVA;
            if (s.is(Blocks.BELL)) return PlaceMemory.Kind.VILLAGE;
            if (s.is(BlockTags.SAND) && !s.is(Blocks.RED_SAND)) return PlaceMemory.Kind.SAND;
            if (s.is(BlockTags.LOGS_THAT_BURN)) return PlaceMemory.Kind.TREES;
            return null;
        }

        @Override
        public void abort() {
            walk.stop();
        }
    }

    /** Eine weite Strecke zurueck (z.B. nach Hause nach der Rueckkehr aus dem End). */
    static final class Travel implements Step {
        private final PlayerJob job;
        private final NpcEntity npc;
        private final LongWalk walk;
        private final String title;
        private int timer;

        Travel(PlayerJob job, BlockPos to, String title) {
            this.job = job;
            this.npc = job.npc();
            this.title = title;
            this.walk = new LongWalk(npc, job.mover(), job.worker());
            this.walk.setGoal(to, 6, 8);
        }

        @Override
        public String name() {
            return title;
        }

        @Override
        public int tick() {
            npc.setStatus(title);
            if (++timer > 24000) return FAILED;
            int r = walk.tick();
            if (r == LongWalk.ARRIVED) return DONE;
            return r == LongWalk.FAILED ? FAILED : RUNNING;
        }

        @Override
        public void abort() {
            walk.stop();
        }
    }
}
