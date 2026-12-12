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
            onPlaced();
            return RUNNING;
        }

        /** Ein Block steht. */
        void onPlaced() {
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

    // ------------------------------------------------------------------ Feld bestellen

    /**
     * Ein eigenes Weizenfeld (5 x 5) neben dem Haus: Samen aus Gras sammeln, mit der Hacke Ackerboden machen, mit
     * Wasser in der Mitte bewaessern (wenn ein Wassereimer da ist), saeen, reifen Weizen ernten und gleich neu saeen.
     * Aus dem Weizen backt er Brot (beim Herstellen). So hat er Essen, ohne immer weiter jagen zu muessen.
     */
    static final class Farm implements Step {
        static final int R = 2;
        private final PlayerJob job;
        private final NpcEntity npc;
        private int timer;
        private int grassSearch;
        @Nullable
        private BlockPos target;
        private int phase;
        int tilled;
        int planted;
        int harvested;

        Farm(PlayerJob job) {
            this.job = job;
            this.npc = job.npc();
        }

        @Nullable
        static Step create(PlayerJob job) {
            if (job.houseOrigin() == null || !job.hasHoe()) return null;
            if (job.field == null) {
                BlockPos site = FreeBuild.findSiteFor(job, job.level(), job.houseOrigin(), R * 2 + 3, job.npc().getRandom());
                if (site == null) return null;
                job.field = site.immutable();
            }
            return new Farm(job);
        }

        @Override
        public String name() {
            return "Bestellt sein Feld";
        }

        static boolean seeds(ItemStack s) {
            return s.is(Items.WHEAT_SEEDS);
        }

        @Override
        public int tick() {
            ServerLevel level = job.level();
            BlockPos c = job.field;
            if (c == null) return FAILED;
            npc.setStatus(name() + (harvested > 0 ? " · " + harvested + " geerntet" : planted > 0 ? " · " + planted + " gesät" : ""));
            if (++timer > 3000) return done();
            if (target != null) return work(level, target);
            int seedCount = job.count(Farm::seeds);
            // 1. Reifen Weizen ernten (bringt auch neue Samen)
            BlockPos ripe = find(level, c, p -> {
                BlockState st = level.getBlockState(p);
                return st.getBlock() instanceof net.minecraft.world.level.block.CropBlock crop && crop.isMaxAge(st);
            });
            if (ripe != null) return go(ripe, 1);
            // 2. Zu dunkel? Weizen braucht Licht (sonst geht er ein) - Fackeln an die Ecken
            if (dark(level, c) && job.count(st -> st.is(Items.TORCH)) > 0) {
                BlockPos spot = torchSpot(level, c);
                if (spot != null) return go(spot, 6);
            }
            // 3. Wasser in die Mitte (wenn ein Wassereimer da ist)
            if (job.count(s -> s.is(Items.WATER_BUCKET)) > 0 && !level.getFluidState(c.below()).is(net.minecraft.tags.FluidTags.WATER)) return go(c.below(), 2);
            // 3. Ackerboden machen
            BlockPos dirt = find(level, c, p -> bright(level, p) && tillable(level, p.below()) && level.getBlockState(p).canBeReplaced() && level.getFluidState(p).isEmpty());
            if (dirt != null && (seedCount > 0 || tilled < 4)) return go(dirt.below(), 3);
            // 4. Saeen
            if (seedCount > 0) {
                BlockPos empty = find(level, c, p -> bright(level, p) && level.getBlockState(p.below()).is(Blocks.FARMLAND) && level.getBlockState(p).isAir());
                if (empty != null) return go(empty, 4);
            }
            // 5. Keine Samen mehr: Gras abernten (Samen fallen manchmal heraus)
            if (seedCount == 0 && grassSearch < 40) {
                BlockPos grass = nearestGrass(level, npc.blockPosition(), 12);
                if (grass != null) {
                    grassSearch++;
                    return go(grass, 5);
                }
            }
            return done();
        }

        private int go(BlockPos p, int ph) {
            target = p.immutable();
            phase = ph;
            return RUNNING;
        }

        private int work(ServerLevel level, BlockPos p) {
            if (Mover.eyeDistSqr(npc, p) > 4.0D * 4.0D) {
                int r = job.mover().near(p, 3.0D, false);
                if (r == Mover.FAILED) target = null;
                return RUNNING;
            }
            job.mover().stop();
            switch (phase) {
                case 1, 5 -> {
                    int r = job.worker().breakBlock(p);
                    if (r == RUNNING) return RUNNING;
                    if (r == BlockWorker.DONE && phase == 1) {
                        harvested++;
                        npc.reward(0.1F, null);
                        // gleich neu saeen
                        if (level.getBlockState(p.below()).is(Blocks.FARMLAND) && level.getBlockState(p).isAir() && Inv.take(npc.getInventory(), Farm::seeds, 1)) {
                            level.setBlockAndUpdate(p, Blocks.WHEAT.defaultBlockState());
                            planted++;
                        }
                    }
                }
                case 2 -> {
                    BlockState st = level.getBlockState(p);
                    if (!st.isAir() && !st.canBeReplaced()) {
                        int r = job.worker().breakBlock(p);
                        if (r == RUNNING) return RUNNING;
                    }
                    if (level.getBlockState(p).isAir() || level.getBlockState(p).canBeReplaced()) {
                        int slot = Inv.findSlot(npc.getInventory(), s -> s.is(Items.WATER_BUCKET));
                        if (slot >= 0) {
                            npc.getInventory().setItem(slot, new ItemStack(Items.BUCKET));
                            level.setBlockAndUpdate(p, Blocks.WATER.defaultBlockState());
                            level.playSound(null, p, net.minecraft.sounds.SoundEvents.BUCKET_EMPTY, net.minecraft.sounds.SoundSource.NEUTRAL, 1.0F, 1.0F);
                        }
                    }
                }
                case 3 -> {
                    if (tillable(level, p) && level.getBlockState(p.above()).canBeReplaced()) {
                        if (!level.getBlockState(p.above()).isAir()) level.destroyBlock(p.above(), true, npc);
                        npc.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                        level.setBlockAndUpdate(p, Blocks.FARMLAND.defaultBlockState());
                        level.playSound(null, p, net.minecraft.sounds.SoundEvents.HOE_TILL, net.minecraft.sounds.SoundSource.BLOCKS, 1.0F, 1.0F);
                        job.useHoe();
                        tilled++;
                    }
                }
                case 6 -> {
                    if (level.getBlockState(p).isAir() && Inv.take(npc.getInventory(), st -> st.is(Items.TORCH), 1)) {
                        level.setBlockAndUpdate(p, Blocks.TORCH.defaultBlockState());
                        npc.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                    }
                }
                case 4 -> {
                    if (level.getBlockState(p.below()).is(Blocks.FARMLAND) && level.getBlockState(p).isAir() && Inv.take(npc.getInventory(), Farm::seeds, 1)) {
                        level.setBlockAndUpdate(p, Blocks.WHEAT.defaultBlockState());
                        level.playSound(null, p, net.minecraft.sounds.SoundEvents.CROP_PLANTED, net.minecraft.sounds.SoundSource.BLOCKS, 1.0F, 1.0F);
                        planted++;
                    }
                }
                default -> {
                }
            }
            target = null;
            return RUNNING;
        }

        private int done() {
            return tilled + planted + harvested > 0 ? DONE : FAILED;
        }

        /** Genug Licht fuer Weizen? (sonst waechst nichts und junge Pflanzen gehen ein) */
        static boolean bright(ServerLevel level, BlockPos p) {
            return level.getRawBrightness(p, 0) >= 9 || level.canSeeSky(p);
        }

        private static boolean dark(ServerLevel level, BlockPos c) {
            for (int dx = -R; dx <= R; dx++) {
                for (int dz = -R; dz <= R; dz++) {
                    if (!bright(level, c.offset(dx, 0, dz))) return true;
                }
            }
            return false;
        }

        /** Ein freier Platz am Feldrand (Ecken und Seitenmitten) fuer eine Fackel. */
        @Nullable
        private static BlockPos torchSpot(ServerLevel level, BlockPos c) {
            int e = R + 1;
            int[][] spots = {{-e, -e}, {e, e}, {-e, e}, {e, -e}, {0, -e}, {0, e}, {-e, 0}, {e, 0}};
            for (int[] o : spots) {
                BlockPos g = FreeBuild.groundAt(level, c.getX() + o[0], c.getZ() + o[1], c.getY());
                if (g != null && level.getBlockState(g).isAir() && !level.getBlockState(g.below()).is(Blocks.FARMLAND)
                        && level.getBlockState(g.below()).isSolid()) return g;
            }
            return null;
        }

        static boolean tillable(ServerLevel level, BlockPos p) {
            BlockState st = level.getBlockState(p);
            return st.is(Blocks.GRASS_BLOCK) || st.is(Blocks.DIRT) || st.is(Blocks.DIRT_PATH);
        }

        /** Naechste Stelle im Feld (Pflanz-Ebene), die passt. */
        @Nullable
        private BlockPos find(ServerLevel level, BlockPos c, Predicate<BlockPos> test) {
            BlockPos best = null;
            double bd = Double.MAX_VALUE;
            for (int dx = -R; dx <= R; dx++) {
                for (int dz = -R; dz <= R; dz++) {
                    if (dx == 0 && dz == 0 && level.getFluidState(c.below()).is(net.minecraft.tags.FluidTags.WATER)) continue;
                    BlockPos p = c.offset(dx, 0, dz);
                    if (!test.test(p)) continue;
                    double d = p.distSqr(npc.blockPosition());
                    if (d < bd) {
                        bd = d;
                        best = p;
                    }
                }
            }
            return best;
        }

        @Nullable
        private static BlockPos nearestGrass(ServerLevel level, BlockPos from, int r) {
            BlockPos best = null;
            double bd = Double.MAX_VALUE;
            for (BlockPos p : BlockPos.betweenClosed(from.offset(-r, -3, -r), from.offset(r, 3, r))) {
                BlockState st = level.getBlockState(p);
                if (!st.is(Blocks.GRASS) && !st.is(Blocks.TALL_GRASS) && !st.is(Blocks.FERN)) continue;
                double d = p.distSqr(from);
                if (d < bd) {
                    bd = d;
                    best = p.immutable();
                }
            }
            return best;
        }

        @Override
        public void abort() {
            job.mover().stop();
        }
    }

    // ------------------------------------------------------------------ Gezielt abbauen

    /**
     * Zu einem bekannten Erz gehen (selbst gesehen oder von Freunden gehoert) und die ganze Ader abbauen - statt blind
     * einen Stollen zu graben. Ob sich das lohnt, misst er selbst (Effizienz-Lernen).
     */
    static final class OreTrip implements Step {
        private final PlayerJob job;
        private final NpcEntity npc;
        private final PlaceMemory.Kind kind;
        private final Predicate<BlockState> ore;
        private final String title;
        private final BlockPos spot;
        private final java.util.ArrayDeque<BlockPos> vein = new java.util.ArrayDeque<>();
        private final java.util.Set<BlockPos> seen = new java.util.HashSet<>();
        private int timer;
        private int fails;
        private boolean started;
        int mined;

        private OreTrip(PlayerJob job, PlaceMemory.Kind kind, Predicate<BlockState> ore, String title, BlockPos spot) {
            this.job = job;
            this.npc = job.npc();
            this.kind = kind;
            this.ore = ore;
            this.title = title;
            this.spot = spot;
        }

        @Nullable
        static OreTrip create(PlayerJob job, PlaceMemory.Kind kind, Predicate<BlockState> ore, String title, int tier) {
            if (job.pickTier() < tier) return null;
            ServerLevel level = job.level();
            PlaceMemory.Place p = job.npc().places().nearest(kind, job.npc().blockPosition(), level.dimension(), level.getGameTime());
            if (p == null || p.pos.distSqr(job.npc().blockPosition()) > 96 * 96 || !job.inArea(p.pos)) return null;
            return new OreTrip(job, kind, ore, title, p.pos);
        }

        @Override
        public String name() {
            return title + " (bekannte Stelle)";
        }

        @Override
        public int tick() {
            ServerLevel level = job.level();
            npc.setStatus(name() + (mined > 0 ? " · " + mined + " abgebaut" : ""));
            if (++timer > 4800) return end(mined > 0 ? DONE : FAILED);
            if (!started) {
                started = true;
                BlockPos found = null;
                for (BlockPos q : BlockPos.betweenClosed(spot.offset(-2, -2, -2), spot.offset(2, 2, 2))) {
                    if (ore.test(level.getBlockState(q)) && (found == null || q.distSqr(spot) < found.distSqr(spot))) found = q.immutable();
                }
                if (found == null) {
                    // Schon weg (abgebaut, falsch gemerkt): vergessen
                    npc.places().forget(kind, spot, 4);
                    return FAILED;
                }
                vein.add(found);
                seen.add(found);
            }
            while (!vein.isEmpty() && !ore.test(level.getBlockState(vein.peek()))) vein.poll();
            if (vein.isEmpty()) return end(mined > 0 ? DONE : FAILED);
            BlockPos target = vein.peek();
            if (Mover.eyeDistSqr(npc, target) > 4.2D * 4.2D) {
                int r = job.mover().near(target, 3.5D, false);
                if (r == Mover.FAILED && ++fails > 4) {
                    npc.places().forget(kind, spot, 4);
                    return end(mined > 0 ? DONE : FAILED);
                }
                return RUNNING;
            }
            int r = job.worker().breakBlock(target);
            if (r == BlockWorker.DONE) {
                mined++;
                vein.poll();
                // Die Ader weiterverfolgen: alle angrenzenden Erze derselben Art
                for (BlockPos n : BlockPos.betweenClosed(target.offset(-1, -1, -1), target.offset(1, 1, 1))) {
                    BlockPos im = n.immutable();
                    if (seen.size() < 48 && !seen.contains(im) && ore.test(level.getBlockState(im))) {
                        seen.add(im);
                        vein.add(im);
                    }
                }
            } else if (r == BlockWorker.FAILED) {
                vein.poll();
            }
            return RUNNING;
        }

        private int end(int result) {
            if (mined > 0) npc.places().forget(kind, spot, 4);
            return result;
        }

        @Override
        public void abort() {
            job.mover().stop();
        }
    }

    // ------------------------------------------------------------------ Freies Bauen

    /**
     * Bauen, worauf er gerade Lust hat: einen Turm, einen Garten, einen Weg oder eine Skulptur - mit eigenen,
     * zufaellig entworfenen Massen. Welche Art ihm Spass macht, lernt er selbst (eigener Geschmack je nach Charakter
     * plus Neuheit); die Vorlieben stehen in job.style.
     */
    static final class FreeBuild extends Builder {
        static final String[] KINDS = {"Turm", "Garten", "Weg", "Skulptur"};
        private final int kind;
        private final BlockPos site;

        FreeBuild(PlayerJob job, List<Put> puts, int kind, BlockPos site) {
            super(job, puts);
            this.kind = kind;
            this.site = site;
        }

        @Override
        public String name() {
            return "Baut sich einen " + KINDS[kind] + " (eigene Idee)";
        }

        /** Eingebauter Geschmack (Charakter): wer was schoen findet. */
        static float taste(NpcEntity npc, int kind) {
            de.nacedev.npcmod.social.Personality t = npc.mind().traits;
            return switch (kind) {
                case 0 -> 0.4F + t.aggression * 0.5F + t.courage * 0.3F;
                case 1 -> 0.4F + t.kindness * 0.6F;
                case 2 -> 0.4F + t.sociability * 0.6F;
                default -> 0.4F + (1.0F - t.aggression) * 0.3F + t.honesty * 0.2F;
            };
        }

        private boolean finished;

        @Override
        void onPlaced() {
            job.freeBuildBlocks++;
        }

        /** Unterbrochen (z.B. beim Nachdenken): was schon steht, zaehlt trotzdem. */
        @Override
        public void abort() {
            if (!finished && placedCount() > 0) finish(job.level());
        }

        @Override
        void finish(ServerLevel level) {
            if (finished) return;
            finished = true;
            int done = placedCount();
            float completion = puts.isEmpty() ? 0.0F : (float) done / puts.size();
            float novelty = job.lastFreeBuildKind == kind ? 0.0F : 0.4F;
            float joy = completion * taste(npc, kind) + novelty * completion;
            // Geschmack lernen: wie viel Freude hat diese Art gemacht?
            job.style[kind] += 0.3F * (joy - job.style[kind]);
            job.lastFreeBuildKind = kind;
            if (done > 0) {
                job.freeBuilds.add(site.immutable());
                if (job.freeBuilds.size() > 24) job.freeBuilds.remove(0);
                npc.reward(joy * 1.5F, "Etwas Eigenes gebaut");
                npc.needs.add(de.nacedev.npcmod.ai.Needs.Need.CREATIVITY, -0.6F * completion);
                if (completion > 0.8F) job.chatMaybe("Fertig - mein " + KINDS[kind] + " gefällt mir!");
            }
        }

        @Nullable
        static Step create(PlayerJob job) {
            NpcEntity npc = job.npc();
            ServerLevel level = job.level();
            BlockPos o = job.houseOrigin();
            if (o == null) return why(job, "kein Haus");
            // Material: das, wovon er am meisten hat
            Predicate<ItemStack>[] mats = materialChoices();
            Predicate<ItemStack> mat = null;
            int best = 0;
            for (Predicate<ItemStack> m : mats) {
                int c = job.count(m);
                if (c > best) {
                    best = c;
                    mat = m;
                }
            }
            if (mat == null || best < 12) return why(job, "zu wenig Material (" + best + ")");
            int slot = Inv.findSlot(npc.getInventory(), mat);
            if (slot < 0) return why(job, "Material nicht gefunden");
            ItemStack sample = npc.getInventory().getItem(slot);
            if (sample.isEmpty() || !(sample.getItem() instanceof BlockItem bi)) return why(job, "kein Block: " + sample);
            net.minecraft.world.level.block.Block block = bi.getBlock();
            Predicate<ItemStack> item = st -> st.is(sample.getItem());
            Predicate<BlockState> isMat = st -> st.is(block);
            int have = job.count(item);
            // Art waehlen: gelernte Vorliebe + etwas Laune (Softmax)
            net.minecraft.util.RandomSource rnd = npc.getRandom();
            float[] w = new float[KINDS.length];
            float sum = 0.0F;
            for (int k = 0; k < w.length; k++) {
                float pref = job.style[k] == 0.0F ? taste(npc, k) : job.style[k];
                if (k == job.lastFreeBuildKind) pref -= 0.2F;
                w[k] = (float) Math.exp(pref * 3.0F);
                sum += w[k];
            }
            float pick = rnd.nextFloat() * sum;
            int kind = 0;
            for (int k = 0; k < w.length; k++) {
                pick -= w[k];
                if (pick <= 0.0F) {
                    kind = k;
                    break;
                }
            }
            StringBuilder fails = new StringBuilder();
            for (int tries = 0; tries < 2; tries++) {
                Step s = design(job, level, o, kind, item, isMat, have, rnd, fails);
                if (s != null) return s;
                kind = (kind + 1 + rnd.nextInt(KINDS.length - 1)) % KINDS.length;
            }
            // Wenn kein Platz fuer die Wunsch-Idee da ist: wenigstens einen Weg anlegen
            Step s = design(job, level, o, 2, item, isMat, have, rnd, fails);
            return s != null ? s : why(job, fails.toString());
        }

        @Nullable
        private static Step why(PlayerJob job, String reason) {
            job.freeBuildWhy = reason;
            return null;
        }

        @SuppressWarnings("unchecked")
        private static Predicate<ItemStack>[] materialChoices() {
            return new Predicate[]{s -> ((ItemStack) s).is(ItemTags.PLANKS), s -> ((ItemStack) s).is(Tags.Items.COBBLESTONE),
                    s -> ((ItemStack) s).is(Items.STONE_BRICKS), s -> ((ItemStack) s).is(ItemTags.LOGS)};
        }

        @Nullable
        private static Step design(PlayerJob job, ServerLevel level, BlockPos o, int kind, Predicate<ItemStack> item, Predicate<BlockState> isMat,
                                   int have, net.minecraft.util.RandomSource rnd, StringBuilder fails) {
            List<Put> puts = new ArrayList<>();
            boolean torches = job.count(s -> s.is(Items.TORCH)) >= 2;
            Predicate<ItemStack> torch = s -> s.is(Items.TORCH);
            if (kind == 2) {
                // Weg vor der Haustuer hinaus (zum Markt, zur Stadt oder einfach in die Landschaft)
                Direction dir = Direction.NORTH;
                BlockPos start = o.offset(HouseBeauty.S / 2, 0, -2);
                BlockPos target = job.marketPos();
                if (target != null && target.distSqr(start) > 16) {
                    int dx = target.getX() - start.getX(), dz = target.getZ() - start.getZ();
                    dir = Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? Direction.EAST : Direction.WEST) : (dz > 0 ? Direction.SOUTH : Direction.NORTH);
                }
                int len = Math.min(have, 8 + rnd.nextInt(10));
                BlockPos cur = start;
                int lastY = o.getY();
                for (int i = 0; i < len; i++) {
                    BlockPos stand = groundAt(level, cur.getX(), cur.getZ(), lastY);
                    if (stand == null || Math.abs(stand.getY() - lastY) > 1) break;
                    lastY = stand.getY();
                    BlockPos top = stand.below();
                    if (!level.getFluidState(top).isEmpty()) break;
                    if (inHouse(o, top)) {
                        cur = cur.relative(dir);
                        continue;
                    }
                    puts.add(new Put(top, item, null, isMat));
                    cur = cur.relative(dir);
                }
                if (puts.size() < 4) {
                    fails.append("Weg zu kurz (").append(puts.size()).append(") ");
                    return null;
                }
                return new FreeBuild(job, puts, kind, start.relative(dir, len / 2));
            }
            int size = kind == 1 ? 5 + rnd.nextInt(3) : 3;
            BlockPos site = findSite(job, level, o, size + 2, rnd);
            if (site == null) {
                fails.append("kein Platz für ").append(KINDS[kind]).append(" ");
                return null;
            }
            switch (kind) {
                case 0 -> {
                    // Turm: hohler 3x3-Ring, oben Zinnen und Fackeln
                    int h = Math.max(3, Math.min(4 + rnd.nextInt(4), (have - 4) / 8));
                    for (int y = 0; y < h; y++) {
                        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                            if (dx == 0 && dz == 0) continue;
                            puts.add(new Put(site.offset(dx, y, dz), item, null, isMat));
                        }
                    }
                    for (int dx = -1; dx <= 1; dx += 2) for (int dz = -1; dz <= 1; dz += 2) puts.add(new Put(site.offset(dx, h, dz), item, null, isMat));
                    if (torches) {
                        puts.add(new Put(site.offset(-1, h + 1, -1), torch, null, HouseBeauty::isLight));
                        puts.add(new Put(site.offset(1, h + 1, 1), torch, null, HouseBeauty::isLight));
                    }
                }
                case 1 -> {
                    // Garten: niedrige Einfassung, Fackeln an den Ecken, Blumen innen (wenn vorhanden)
                    int r = size / 2;
                    for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
                        boolean edge = Math.abs(dx) == r || Math.abs(dz) == r;
                        if (!edge) continue;
                        if (dz == -r && dx == 0) continue; // Eingang
                        puts.add(new Put(site.offset(dx, 0, dz), item, null, isMat));
                    }
                    if (torches) {
                        puts.add(new Put(site.offset(-r, 1, -r), torch, null, HouseBeauty::isLight));
                        puts.add(new Put(site.offset(r, 1, r), torch, null, HouseBeauty::isLight));
                    }
                    int flowers = job.count(s -> s.is(ItemTags.SMALL_FLOWERS));
                    for (int i = 0; i < flowers && i < 6; i++) {
                        BlockPos f = site.offset(rnd.nextInt(2 * r - 1) - r + 1, 0, rnd.nextInt(2 * r - 1) - r + 1);
                        if (level.getBlockState(f.below()).is(BlockTags.DIRT)) puts.add(new Put(f, s -> s.is(ItemTags.SMALL_FLOWERS), null, HouseBeauty::isDeco));
                    }
                }
                default -> {
                    // Skulptur: eigener, spiegelsymmetrischer Entwurf (3 breit, 3-6 hoch)
                    int h = 3 + rnd.nextInt(4);
                    boolean[][][] v = new boolean[3][h][3];
                    for (int y = 0; y < h; y++) {
                        v[1][y][1] = y < h - 1 || rnd.nextBoolean();
                        for (int dz = 0; dz < 3; dz++) {
                            boolean side = rnd.nextFloat() < (y == 0 ? 0.7F : 0.35F);
                            v[0][y][dz] = side;
                            v[2][y][dz] = side; // Spiegelachse
                        }
                        if (rnd.nextFloat() < 0.4F) v[1][y][0] = v[1][y][2] = true;
                    }
                    for (int y = 0; y < h; y++) for (int x = 0; x < 3; x++) for (int z = 0; z < 3; z++) {
                        // nur Bloecke, die auf etwas stehen (keine schwebenden Teile)
                        if (v[x][y][z] && (y == 0 || v[x][y - 1][z] || v[1][y - 1][1] && (x == 1 || z == 1))) puts.add(new Put(site.offset(x - 1, y, z - 1), item, null, isMat));
                    }
                    if (torches) puts.add(new Put(site.offset(0, h, 0), torch, null, HouseBeauty::isLight));
                }
            }
            int need = (int) puts.stream().filter(p -> p.item() == item).count();
            if (need > have + 2 || puts.size() < 4) {
                fails.append(KINDS[kind]).append(": braucht ").append(need).append(" hat ").append(have).append(" ");
                return null;
            }
            return new FreeBuild(job, puts, kind, site);
        }

        /**
         * Wo man an dieser Stelle steht: der erste Luftblock (2 hoch) ueber festem Boden, gesucht von etwas ueber
         * 'nearY' nach unten. Keine Heightmap - die zaehlt auch Daecher, Ueberhaenge und Absperrungen mit.
         */
        @Nullable
        static BlockPos groundAt(ServerLevel level, int x, int z, int nearY) {
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            if (!level.hasChunk(x >> 4, z >> 4)) return null;
            for (int y = nearY + 4; y >= nearY - 6; y--) {
                p.set(x, y - 1, z);
                BlockState below = level.getBlockState(p);
                if (!below.isSolid() || !below.getFluidState().isEmpty()) continue;
                p.set(x, y, z);
                BlockState feet = level.getBlockState(p);
                p.set(x, y + 1, z);
                BlockState head = level.getBlockState(p);
                if ((feet.isAir() || feet.canBeReplaced()) && feet.getFluidState().isEmpty() && (head.isAir() || head.canBeReplaced())) {
                    return new BlockPos(x, y, z);
                }
            }
            return null;
        }

        private static boolean inHouse(BlockPos o, BlockPos p) {
            return p.getX() >= o.getX() - 2 && p.getX() < o.getX() + HouseBeauty.S + 2 && p.getZ() >= o.getZ() - 2 && p.getZ() < o.getZ() + HouseBeauty.S + 2;
        }

        static BlockPos findSiteFor(PlayerJob job, ServerLevel level, BlockPos o, int size, net.minecraft.util.RandomSource rnd) {
            BlockPos site = findSite(job, level, o, size, rnd);
            // Das Feld nicht spaeter zubauen
            if (site != null) job.freeBuilds.add(site.immutable());
            return site;
        }

        /** Ein ebener, freier Platz in der Naehe des Hauses (nicht im Haus, nicht auf frueheren Bauten, nicht im Wasser). */
        @Nullable
        private static BlockPos findSite(PlayerJob job, ServerLevel level, BlockPos o, int size, net.minecraft.util.RandomSource rnd) {
            int r = size / 2;
            for (int tries = 0; tries < 24; tries++) {
                int dist = 7 + rnd.nextInt(14);
                double ang = rnd.nextDouble() * Math.PI * 2.0D;
                BlockPos c = o.offset(HouseBeauty.S / 2 + (int) (Math.cos(ang) * dist), 0, HouseBeauty.S / 2 + (int) (Math.sin(ang) * dist));
                BlockPos ground = groundAt(level, c.getX(), c.getZ(), o.getY());
                if (ground == null || Math.abs(ground.getY() - o.getY()) > 4 || !job.inArea(ground)) continue;
                boolean ok = true;
                for (BlockPos f : job.freeBuilds) {
                    if (f.distSqr(ground) < (size + 3) * (size + 3)) {
                        ok = false;
                        break;
                    }
                }
                for (int dx = -r; ok && dx <= r; dx++) for (int dz = -r; ok && dz <= r; dz++) {
                    BlockPos p = ground.offset(dx, 0, dz);
                    BlockPos top = groundAt(level, p.getX(), p.getZ(), ground.getY());
                    if (top == null || inHouse(o, p) || Math.abs(top.getY() - ground.getY()) > 1 || !level.getFluidState(top.below()).isEmpty()
                            || level.getBlockState(top.below()).is(BlockTags.LEAVES)) ok = false;
                }
                if (ok) return ground;
            }
            return null;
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
                target = scanner.step(level, (l, p, s) -> job.inArea(p) && (what.test(s) && BlockRules.passableAir(l.getBlockState(p.above()))
                        || what.test(s) && !s.blocksMotion()), 600);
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
            // Begrenztes Gebiet: nur bis kurz vor die Grenze
            if (npc.workAreaActive()) d = Math.min(d, Math.max(4, npc.settings.radius - 3));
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
            this(job, to, title, 6);
        }

        Travel(PlayerJob job, BlockPos to, String title, int arrive) {
            this.job = job;
            this.npc = job.npc();
            this.title = title;
            this.walk = new LongWalk(npc, job.mover(), job.worker());
            this.walk.setGoal(to, arrive, 8);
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
