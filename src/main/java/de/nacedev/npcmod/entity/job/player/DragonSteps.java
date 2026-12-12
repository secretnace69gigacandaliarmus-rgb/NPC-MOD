package de.nacedev.npcmod.entity.job.player;

import com.mojang.datafixers.util.Pair;
import de.nacedev.npcmod.NpcConfig;
import de.nacedev.npcmod.ai.PlaceMemory;
import de.nacedev.npcmod.ai.WorldMind;
import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.entity.job.Tunneler;
import de.nacedev.npcmod.social.SocialWorld;
import de.nacedev.npcmod.util.BlockRules;
import de.nacedev.npcmod.util.BlockWorker;
import de.nacedev.npcmod.util.Gear;
import de.nacedev.npcmod.util.Inv;
import de.nacedev.npcmod.util.LongWalk;
import de.nacedev.npcmod.util.Mover;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.StructureTags;
import net.minecraft.util.Unit;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.EyeOfEnder;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EndPortalFrameBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.pattern.BlockPattern;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.dimension.end.EndDragonFight;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.EndPodiumFeature;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.structures.StrongholdPieces;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Der Weg zum Ender-Drachen, so wie ihn ein Spieler geht: Lohen in einer Netherfestung jagen,
 * Enderperlen besorgen (Endermen oder Tauschhandel mit Piglins), Enderaugen herstellen, ihnen zur Festung
 * folgen, das Endportal oeffnen, als Team hindurch, die Endkristalle zerstoeren und den Drachen besiegen.
 */
final class DragonSteps {
    private DragonSteps() {}

    /** Haelt die Mitte des Ends geladen, solange NPCs dort kaempfen (sonst wuerde der Drache ohne Spieler einfrieren). */
    private static final TicketType<Unit> END_TICKET = TicketType.create("npcmod_end", (a, b) -> 0, 300);

    // ------------------------------------------------------------------ Hilfen

    @Nullable
    static StructureStart findStart(ServerLevel level, ResourceKey<Structure> key, BlockPos from, int chunkRadius) {
        Registry<Structure> reg = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        Optional<Holder.Reference<Structure>> holder = reg.getHolder(key);
        if (holder.isEmpty()) return null;
        Pair<BlockPos, Holder<Structure>> found = level.getChunkSource().getGenerator()
                .findNearestMapStructure(level, HolderSet.direct(holder.get()), from, chunkRadius, false);
        if (found == null) return null;
        BlockPos p = found.getFirst();
        ChunkAccess chunk = level.getChunk(p.getX() >> 4, p.getZ() >> 4, ChunkStatus.STRUCTURE_STARTS);
        StructureStart start = chunk.getStartForStructure(holder.get().value());
        return start != null && start.isValid() ? start : null;
    }

    static BlockPos center(BoundingBox b) {
        return new BlockPos((b.minX() + b.maxX()) / 2, (b.minY() + b.maxY()) / 2, (b.minZ() + b.maxZ()) / 2);
    }

    /**
     * Minecraft laesst Monster nur in der Naehe echter Spieler spawnen. Ist kein Spieler da, spawnen fuer
     * einen jagenden NPC ab und zu passende Monster - so, als waere er ein Spieler (nur mit den normalen Spawnregeln).
     */
    static <T extends Mob> void huntSpawn(ServerLevel level, NpcEntity npc, EntityType<T> type, int maxNear, Predicate<BlockPos> where) {
        if (!NpcConfig.huntSpawns() || level.getGameTime() % 100L != 0L) return;
        if (level.getNearestPlayer(npc, 128.0D) != null) return;
        if (level.getEntities(type, npc.getBoundingBox().inflate(48.0D), Entity::isAlive).size() >= maxNear) return;
        for (int i = 0; i < 12; i++) {
            double a = npc.getRandom().nextDouble() * Math.PI * 2.0D;
            int r = 14 + npc.getRandom().nextInt(18);
            int x = npc.getBlockX() + (int) (Math.cos(a) * r), z = npc.getBlockZ() + (int) (Math.sin(a) * r);
            int y = BlockRules.standY(level, x, z, npc.getBlockY(), 10, 10);
            if (y == Integer.MIN_VALUE) continue;
            BlockPos p = new BlockPos(x, y, z);
            if (!where.test(p)) continue;
            if (!SpawnPlacements.checkSpawnRules(type, level, MobSpawnType.NATURAL, p, level.random)) continue;
            T mob = type.spawn(level, p, MobSpawnType.NATURAL);
            if (mob != null) return;
        }
    }

    static LivingEntity nearest(ServerLevel level, NpcEntity npc, Class<? extends LivingEntity> cls, double r, Predicate<LivingEntity> ok) {
        LivingEntity best = null;
        double bestD = Double.MAX_VALUE;
        for (LivingEntity e : level.getEntitiesOfClass(cls, npc.getBoundingBox().inflate(r, r / 2.0D, r), e -> e.isAlive() && ok.test(e))) {
            double d = e.distanceToSqr(npc);
            if (d < bestD) {
                bestD = d;
                best = e;
            }
        }
        return best;
    }

    /** Pfeil auf ein beliebiges Ziel schiessen (z.B. einen Endkristall). Gibt false zurueck, wenn kein Pfeil da ist. */
    static boolean shootAt(NpcEntity npc, Entity target, float power) {
        int slot = Inv.findSlot(npc.getInventory(), s -> s.getItem() instanceof ArrowItem);
        if (slot < 0) return false;
        ItemStack arrowStack = npc.getInventory().getItem(slot);
        AbstractArrow arrow = ProjectileUtil.getMobArrow(npc, arrowStack, power);
        double dx = target.getX() - npc.getX();
        double dy = target.getY(0.5D) - arrow.getY();
        double dz = target.getZ() - npc.getZ();
        double dh = Math.sqrt(dx * dx + dz * dz);
        arrow.shoot(dx, dy + dh * 0.12D, dz, 1.0F + power * 2.0F, 1.0F);
        arrow.pickup = AbstractArrow.Pickup.ALLOWED;
        npc.playSound(SoundEvents.ARROW_SHOOT, 1.0F, 1.0F);
        npc.level().addFreshEntity(arrow);
        arrowStack.shrink(1);
        npc.getInventory().setChanged();
        ItemStack bow = npc.getMainHandItem();
        if (bow.getItem() instanceof BowItem) bow.hurtAndBreak(1, npc, e -> e.broadcastBreakEvent(net.minecraft.world.entity.EquipmentSlot.MAINHAND));
        return true;
    }

    /** Blaze-Pulver und Enderaugen herstellen (ohne Werkbank). */
    @Nullable
    static Step craftEyes(PlayerJob job) {
        if (job.powder() == 0 && job.rods() > 0) return new CraftStep(job, Recipes.BLAZE_POWDER, Math.min(job.rods(), Math.max(1, (job.pearls() + 1) / 2)));
        int n = Math.min(job.powder(), job.pearls());
        if (n <= 0) return null;
        return new CraftStep(job, Recipes.EYE_OF_ENDER, n);
    }

    // ------------------------------------------------------------------ Lohen jagen (Nether)

    static final class BlazeHunt implements Step {
        private final PlayerJob job;
        private final NpcEntity npc;
        private final LongWalk walk;
        @Nullable
        private BlockPos fortress;
        @Nullable
        private BoundingBox box;
        @Nullable
        private Structure structure;
        @Nullable
        private LivingEntity blaze;
        private int timer;
        private int phase;
        private final int startRods;

        BlazeHunt(PlayerJob job) {
            this.job = job;
            this.npc = job.npc();
            this.walk = new LongWalk(npc, job.mover(), job.worker());
            this.startRods = job.rods();
        }

        @Override
        public String name() {
            return phase == 0 ? "Sucht eine Netherfestung" : "Jagt Lohen";
        }

        @Override
        public int tick() {
            ServerLevel level = job.level();
            if (level.dimension() != Level.NETHER) return FAILED;
            npc.setStatus(name() + " (Lohenruten: " + job.rods() + ")");
            if (++timer > 9600) return job.rods() > startRods ? DONE : FAILED;
            if (job.rods() >= startRods + 4 || job.rods() * 2 + job.powder() >= job.eyesStillNeeded() + 2) return DONE;
            if (fortress == null) {
                PlaceMemory.Place known = npc.places().nearest(PlaceMemory.Kind.FORTRESS, npc.blockPosition(), level.dimension(), level.getGameTime());
                StructureStart start = findStart(level, BuiltinStructures.FORTRESS, known != null ? known.pos : npc.blockPosition(), 10);
                if (start == null) {
                    npc.say("Hier in der Nähe gibt es keine Netherfestung...");
                    return FAILED;
                }
                box = start.getBoundingBox();
                structure = start.getStructure();
                fortress = center(box);
                npc.places().remember(PlaceMemory.Kind.FORTRESS, fortress, level.dimension(), level.getGameTime());
                walk.setGoal(fortress, 10, 12);
            }
            if (phase == 0) {
                int r = walk.tick();
                if (r == LongWalk.FAILED) return FAILED;
                if (r == LongWalk.ARRIVED || box != null && box.isInside(npc.blockPosition())) {
                    phase = 1;
                    job.milestone("fortress", "Eine Netherfestung! Jetzt brauchen wir Lohenruten.");
                    job.teamReward(3.0F, "Netherfestung gefunden");
                }
                return RUNNING;
            }
            // In der Festung: Lohen suchen und bekaempfen, Ruten einsammeln
            if (structure != null) {
                Structure st = structure;
                huntSpawn(level, npc, EntityType.BLAZE, 3, p -> level.structureManager().getStructureWithPieceAt(p, st).isValid());
            }
            if (blaze == null || !blaze.isAlive()) {
                blaze = nearest(level, npc, Blaze.class, 32.0D, e -> true);
                if (blaze == null) {
                    if (!job.collector().tick(10.0D)) {
                        if (npc.getRandom().nextInt(80) == 0 && box != null) {
                            BlockPos c = center(box).offset(npc.getRandom().nextInt(31) - 15, 0, npc.getRandom().nextInt(31) - 15);
                            walk.setGoal(c, 4, 10);
                        }
                        if (walk.goal() != null) walk.tick();
                    }
                    return RUNNING;
                }
            }
            npc.setTarget(blaze);
            return RUNNING;
        }

        @Override
        public void abort() {
            walk.stop();
        }
    }

    // ------------------------------------------------------------------ Enderperlen: Endermen jagen (nachts)

    static final class EndermanHunt implements Step {
        private final PlayerJob job;
        private final NpcEntity npc;
        @Nullable
        private LivingEntity target;
        private int timer;
        private final int startPearls;
        @Nullable
        private BlockPos roam;

        EndermanHunt(PlayerJob job) {
            this.job = job;
            this.npc = job.npc();
            this.startPearls = job.pearls();
        }

        @Override
        public String name() {
            return "Jagt Endermen (Perlen: " + job.pearls() + ")";
        }

        @Override
        public int tick() {
            ServerLevel level = job.level();
            npc.setStatus(name());
            if (++timer > 4800 || (!level.isNight() && level.dimension() == Level.OVERWORLD && target == null)) return job.pearls() > startPearls ? DONE : FAILED;
            if (job.pearls() >= startPearls + 4) return DONE;
            huntSpawn(level, npc, EntityType.ENDERMAN, 2, p -> level.canSeeSky(p));
            if (target == null || !target.isAlive()) {
                target = nearest(level, npc, EnderMan.class, 40.0D, e -> true);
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

    // ------------------------------------------------------------------ Enderperlen: Tauschhandel mit Piglins

    static final class Barter implements Step {
        private final PlayerJob job;
        private final NpcEntity npc;
        @Nullable
        private Piglin piglin;
        private int timer;
        private int wait;

        Barter(PlayerJob job) {
            this.job = job;
            this.npc = job.npc();
        }

        @Override
        public String name() {
            return "Tauscht Gold mit Piglins";
        }

        @Override
        public int tick() {
            ServerLevel level = job.level();
            npc.setStatus(name());
            if (++timer > 4800) return DONE;
            if (wait > 0) {
                wait--;
                if (wait == 0) piglin = null;
                return RUNNING;
            }
            if (job.collector().tick(10.0D)) return RUNNING;
            if (job.count(s -> s.is(Items.GOLD_INGOT)) == 0) return DONE;
            if (piglin == null || !piglin.isAlive()) {
                LivingEntity p = nearest(level, npc, Piglin.class, 32.0D, e -> !((Piglin) e).isBaby());
                if (p == null) return timer > 600 ? FAILED : RUNNING;
                piglin = (Piglin) p;
            }
            int r = job.mover().near(piglin.blockPosition(), 3.5D, false);
            if (r == Mover.FAILED) return FAILED;
            if (r == Mover.ARRIVED) {
                Inv.remove(npc.getInventory(), s -> s.is(Items.GOLD_INGOT), 1);
                Vec3 eye = npc.getEyePosition();
                ItemEntity gold = new ItemEntity(level, eye.x, eye.y - 0.3D, eye.z, new ItemStack(Items.GOLD_INGOT));
                Vec3 v = piglin.position().subtract(npc.position()).normalize().scale(0.25D);
                gold.setDeltaMovement(v.x, 0.15D, v.z);
                gold.setThrower(npc.getUUID());
                gold.setPickUpDelay(40);
                level.addFreshEntity(gold);
                npc.swing(InteractionHand.MAIN_HAND);
                wait = 180;
            }
            return RUNNING;
        }
    }

    // ------------------------------------------------------------------ Festung finden (Enderaugen folgen)

    static final class FindStronghold implements Step {
        private final PlayerJob job;
        private final NpcEntity npc;
        private final LongWalk walk;
        @Nullable
        private BlockPos target;
        @Nullable
        private BlockPos room;
        private int phase;
        private int timer;
        private int wait;
        private int throwsDone;

        FindStronghold(PlayerJob job) {
            this.job = job;
            this.npc = job.npc();
            this.walk = new LongWalk(npc, job.mover(), job.worker());
        }

        @Override
        public String name() {
            return "Folgt den Enderaugen zur Festung";
        }

        @Override
        public int tick() {
            ServerLevel level = job.level();
            npc.setStatus(name());
            if (level.dimension() != Level.OVERWORLD) return FAILED;
            if (++timer > 36000) return FAILED;
            if (target == null) {
                target = level.findNearestMapStructure(StructureTags.EYE_OF_ENDER_LOCATED, npc.blockPosition(), 100, false);
                if (target == null) {
                    npc.chat("Mein Enderauge fliegt nirgendwohin. In dieser Welt gibt es keine Festung.");
                    return FAILED;
                }
                StructureStart start = findStart(level, BuiltinStructures.STRONGHOLD, target, 2);
                if (start != null) {
                    for (StructurePiece piece : start.getPieces()) {
                        if (piece instanceof StrongholdPieces.PortalRoom) room = center(piece.getBoundingBox());
                    }
                }
            }
            double dx = target.getX() + 0.5D - npc.getX(), dz = target.getZ() + 0.5D - npc.getZ();
            double h = Math.sqrt(dx * dx + dz * dz);
            if (h < 28.0D) {
                BlockPos found = room != null ? room : new BlockPos(target.getX(), 30, target.getZ());
                WorldMind.Team team = job.team();
                team.stronghold = found;
                npc.places().remember(PlaceMemory.Kind.STRONGHOLD, found, level.dimension(), level.getGameTime());
                if (level.getServer() != null) WorldMind.get(level.getServer()).setDirty();
                npc.chat("Das Auge fliegt nach unten - die Festung ist genau hier unter uns!");
                job.teamReward(6.0F, "Festung gefunden");
                SocialWorld.announceNear(npc, npc.mind().name() + " hat eine Festung mit Endportal gefunden!");
                return DONE;
            }
            switch (phase) {
                case 0 -> {
                    if (job.eyes() == 0) return throwsDone > 0 ? DONE : FAILED;
                    // Auge werfen: es fliegt Richtung Festung
                    Inv.remove(npc.getInventory(), s -> s.is(Items.ENDER_EYE), 1);
                    Vec3 eye = npc.getEyePosition();
                    EyeOfEnder e = new EyeOfEnder(level, eye.x, eye.y - 0.2D, eye.z);
                    e.setItem(new ItemStack(Items.ENDER_EYE));
                    e.signalTo(target);
                    level.addFreshEntity(e);
                    level.playSound(null, npc.getX(), npc.getY(), npc.getZ(), SoundEvents.ENDER_EYE_LAUNCH, npc.getSoundSource(), 0.5F, 0.4F);
                    npc.getLookControl().setLookAt(target.getX(), npc.getEyeY() + 4.0D, target.getZ());
                    npc.swing(InteractionHand.MAIN_HAND);
                    throwsDone++;
                    wait = 90;
                    phase = 1;
                }
                case 1 -> {
                    // Zuschauen, wohin es fliegt, und es (falls es nicht zerplatzt) wieder aufheben
                    if (--wait > 0) return RUNNING;
                    List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, npc.getBoundingBox().inflate(20.0D, 10.0D, 20.0D),
                            i -> i.getItem().is(Items.ENDER_EYE));
                    if (!drops.isEmpty() && job.mover().near(drops.get(0).blockPosition(), 1.5D, false) == Mover.MOVING && wait > -200) return RUNNING;
                    double len = Math.max(1.0D, h);
                    int step = (int) Math.min(h - 10.0D, 48.0D + npc.getRandom().nextInt(32));
                    int x = npc.getBlockX() + (int) (dx / len * step), z = npc.getBlockZ() + (int) (dz / len * step);
                    int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                    walk.setGoal(new BlockPos(x, y, z), 6, 24);
                    phase = 2;
                }
                default -> {
                    int r = walk.tick();
                    if (r == LongWalk.ARRIVED || r == LongWalk.FAILED) phase = 0;
                }
            }
            return RUNNING;
        }

        @Override
        public void abort() {
            walk.stop();
        }
    }

    // ------------------------------------------------------------------ Endportal oeffnen und als Team hindurch

    static final class OpenEndPortal implements Step {
        private final PlayerJob job;
        private final NpcEntity npc;
        private final LongWalk walk;
        private final List<BlockPos> frames = new ArrayList<>();
        @Nullable
        private BlockPos target;
        @Nullable
        private BlockPos portal;
        private int phase;
        private int timer;
        private int waitTicks;
        private int fillIndex;

        OpenEndPortal(PlayerJob job) {
            this.job = job;
            this.npc = job.npc();
            this.walk = new LongWalk(npc, job.mover(), job.worker());
        }

        @Override
        public String name() {
            return switch (phase) {
                case 0, 1 -> "Geht zum Endportal";
                case 2 -> "Setzt Enderaugen ein";
                case 3 -> "Wartet auf sein Team am Endportal";
                default -> "Springt ins Endportal";
            };
        }

        boolean waiting() {
            return phase == 3;
        }

        @Override
        public int tick() {
            ServerLevel level = job.level();
            npc.setStatus(name());
            if (level.dimension() != Level.OVERWORLD) return level.dimension() == Level.END ? DONE : FAILED;
            if (++timer > 30000) return FAILED;
            WorldMind.Team team = job.team();
            switch (phase) {
                case 0 -> {
                    target = team.endPortal != null ? team.endPortal : team.stronghold;
                    if (target == null) {
                        PlaceMemory.Place p = npc.places().nearest(PlaceMemory.Kind.END_PORTAL, npc.blockPosition(), level.dimension(), level.getGameTime());
                        if (p == null) p = npc.places().nearest(PlaceMemory.Kind.STRONGHOLD, npc.blockPosition(), level.dimension(), level.getGameTime());
                        if (p == null) return FAILED;
                        target = p.pos;
                    }
                    walk.setGoal(target, 5, 3);
                    phase = 1;
                }
                case 1 -> {
                    int r = walk.tick();
                    if (r == LongWalk.FAILED) return FAILED;
                    if (r != LongWalk.ARRIVED) return RUNNING;
                    if (!scanFrames(level)) {
                        npc.say("Hier ist kein Endportal...");
                        npc.places().forget(PlaceMemory.Kind.STRONGHOLD, target, 32);
                        if (target.equals(team.stronghold)) team.stronghold = null;
                        return FAILED;
                    }
                    BlockPos c = BlockPos.ZERO;
                    for (BlockPos f : frames) c = c.offset(f);
                    c = new BlockPos(c.getX() / frames.size(), c.getY() / frames.size(), c.getZ() / frames.size());
                    team.endPortal = c;
                    npc.places().remember(PlaceMemory.Kind.END_PORTAL, c, level.dimension(), level.getGameTime());
                    team.framesMissing = (int) frames.stream().filter(f -> !level.getBlockState(f).getValue(EndPortalFrameBlock.HAS_EYE)).count();
                    if (job.milestones.add("portalroom")) job.teamReward(4.0F, "Endportal gefunden");
                    portal = findPortalBlock(level, c);
                    if (portal != null) team.portalOpen = true;
                    phase = team.portalOpen ? 3 : 2;
                    fillIndex = 0;
                    if (level.getServer() != null) WorldMind.get(level.getServer()).setDirty();
                }
                case 2 -> {
                    // Augen einsetzen, Rahmen fuer Rahmen
                    while (fillIndex < frames.size() && level.getBlockState(frames.get(fillIndex)).getValue(EndPortalFrameBlock.HAS_EYE)) fillIndex++;
                    if (fillIndex >= frames.size()) {
                        openPortal(level, team);
                        phase = 3;
                        return RUNNING;
                    }
                    if (job.eyes() == 0) {
                        npc.chat("Mir sind die Enderaugen ausgegangen. Es fehlen noch " + team.framesMissing + "!");
                        return DONE;
                    }
                    BlockPos f = frames.get(fillIndex);
                    int r = job.mover().near(f, 4.0D, false);
                    if (r == Mover.FAILED) npc.moveTo(f.getX() + 0.5D, f.getY() + 1.0D, f.getZ() + 0.5D, npc.getYRot(), 0.0F);
                    if (r != Mover.ARRIVED && Mover.eyeDistSqr(npc, f) > 30.0D) return RUNNING;
                    BlockState s = level.getBlockState(f);
                    level.setBlock(f, s.setValue(EndPortalFrameBlock.HAS_EYE, true), 2);
                    level.levelEvent(1503, f, 0);
                    Inv.remove(npc.getInventory(), st -> st.is(Items.ENDER_EYE), 1);
                    npc.swing(InteractionHand.MAIN_HAND);
                    team.framesMissing = Math.max(0, team.framesMissing - 1);
                    npc.reward(0.5F, "Auge eingesetzt");
                    fillIndex++;
                }
                case 3 -> {
                    // Gemeinsam ins End: auf die Verbuendeten warten (hoechstens 3 Minuten)
                    if (portal == null) portal = findPortalBlock(level, team.endPortal != null ? team.endPortal : npc.blockPosition());
                    if (portal == null) return FAILED;
                    if (waitTicks == 0) {
                        npc.chat("Das Endportal ist offen! Alle zu mir, wir besiegen den Drachen gemeinsam!");
                        de.nacedev.npcmod.social.AllianceData.Alliance a = npc.mind().alliance();
                        if (a != null) for (java.util.UUID id : a.members.keySet()) {
                            LivingEntity e = SocialWorld.find(level, id);
                            if (e instanceof NpcEntity n && n != npc) n.say("Ich komme zum Endportal!");
                        }
                    }
                    waitTicks++;
                    job.mover().around(portal, 4.0D, false);
                    if (waitTicks > 3600 || teamGathered(level)) phase = 4;
                }
                default -> {
                    int r = job.mover().stand(portal, false);
                    if (r == Mover.FAILED || waitTicks++ > 4000) npc.moveTo(portal.getX() + 0.5D, portal.getY() + 0.5D, portal.getZ() + 0.5D, npc.getYRot(), 0.0F);
                    if (waitTicks > 4400) return FAILED;
                }
            }
            return RUNNING;
        }

        private boolean teamGathered(ServerLevel level) {
            de.nacedev.npcmod.social.AllianceData.Alliance a = npc.mind().alliance();
            if (a == null) return true;
            int total = 0, here = 0;
            for (java.util.UUID id : a.members.keySet()) {
                LivingEntity e = SocialWorld.find(level, id);
                if (!(e instanceof NpcEntity n) || n.isChild()) continue;
                total++;
                if (n.distanceToSqr(npc) < 16.0D * 16.0D) here++;
            }
            return here >= total;
        }

        private boolean scanFrames(ServerLevel level) {
            frames.clear();
            for (BlockPos p : BlockPos.betweenClosed(target.offset(-12, -8, -12), target.offset(12, 8, 12))) {
                if (level.getBlockState(p).is(Blocks.END_PORTAL_FRAME)) frames.add(p.immutable());
            }
            if (frames.size() < 12) {
                // Etwas weiter suchen (der Portalraum ist gross)
                for (BlockPos p : BlockPos.betweenClosed(target.offset(-28, -12, -28), target.offset(28, 12, 28))) {
                    if (level.getBlockState(p).is(Blocks.END_PORTAL_FRAME) && !frames.contains(p)) frames.add(p.immutable());
                }
            }
            frames.sort(Comparator.comparingDouble(f -> f.distSqr(npc.blockPosition())));
            return frames.size() >= 12;
        }

        private void openPortal(ServerLevel level, WorldMind.Team team) {
            BlockPattern.BlockPatternMatch match = frames.isEmpty() ? null : EndPortalFrameBlock.getOrCreatePortalShape().find(level, frames.get(0));
            if (match != null) {
                BlockPos corner = match.getFrontTopLeft().offset(-3, 0, -3);
                for (int i = 0; i < 3; i++) {
                    for (int j = 0; j < 3; j++) level.setBlock(corner.offset(i, 0, j), Blocks.END_PORTAL.defaultBlockState(), 2);
                }
                level.globalLevelEvent(1038, corner.offset(1, 0, 1), 0);
                portal = corner.offset(1, 0, 1);
            } else {
                portal = findPortalBlock(level, team.endPortal != null ? team.endPortal : npc.blockPosition());
            }
            team.portalOpen = true;
            team.framesMissing = 0;
            job.teamReward(8.0F, "Endportal geöffnet");
            SocialWorld.announce(level.getServer(), npc.mind().name() + " hat das Endportal geöffnet! Der Kampf gegen den Ender-Drachen beginnt.");
            if (level.getServer() != null) WorldMind.get(level.getServer()).setDirty();
        }

        @Nullable
        private static BlockPos findPortalBlock(ServerLevel level, BlockPos around) {
            for (BlockPos p : BlockPos.betweenClosed(around.offset(-6, -4, -6), around.offset(6, 4, 6))) {
                if (level.getBlockState(p).is(Blocks.END_PORTAL)) return p.immutable();
            }
            return null;
        }

        @Override
        public void abort() {
            walk.stop();
        }
    }

    // ------------------------------------------------------------------ Kampf im End

    static final class EndFight implements Step {
        private final PlayerJob job;
        private final NpcEntity npc;
        private final LongWalk walk;
        private final BlockWorker worker;
        @Nullable
        private EndCrystal crystal;
        private int timer;
        private int charge;
        @Nullable
        private BlockPos pillarAt;
        private int noSight;
        private int crystalsAtStart = -1;

        EndFight(PlayerJob job) {
            this.job = job;
            this.npc = job.npc();
            this.walk = new LongWalk(npc, job.mover(), job.worker());
            this.worker = job.worker();
        }

        @Override
        public String name() {
            return crystal != null ? "Zerstört Endkristalle" : "Kämpft gegen den Ender-Drachen";
        }

        @Override
        public int tick() {
            ServerLevel level = job.level();
            if (level.dimension() != Level.END) return FAILED;
            npc.setStatus(name());
            if (++timer > 14400) return DONE;
            if (timer % 40 == 1) level.getChunkSource().addRegionTicket(END_TICKET, new ChunkPos(0, 0), 9, Unit.INSTANCE);
            EndDragonFight fight = level.getDragonFight();
            List<? extends EnderDragon> dragons = level.getDragons();
            EnderDragon dragon = dragons.isEmpty() ? null : dragons.get(0);
            WorldMind world = level.getServer() != null ? WorldMind.get(level.getServer()) : null;
            if (dragon == null) {
                boolean killed = fight != null && fight.hasPreviouslyKilledDragon() || world != null && world.dragonDefeated;
                if (killed) return DONE;
                // Noch nie ein Spieler hier gewesen: der Drache erwacht, wenn die NPCs ankommen
                if (timer % 600 == 1) wakeDragon(level, fight);
            }
            List<EndCrystal> crystals = level.getEntitiesOfClass(EndCrystal.class, new AABB(-80, 0, -80, 80, 160, 80), Entity::isAlive);
            if (crystalsAtStart < 0) crystalsAtStart = crystals.size();
            // Erst zur Insel (Mitte)
            double h = Math.sqrt(npc.getX() * npc.getX() + npc.getZ() * npc.getZ());
            if (h > 50.0D && pillarAt == null) {
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, 0, 30);
                walk.setGoal(new BlockPos(0, Math.max(50, y), 30), 30, 40);
                walk.tick();
                return RUNNING;
            }
            if (crystal != null && !crystal.isAlive()) {
                job.teamReward(3.0F, "Endkristall zerstört");
                job.team().crystalsDestroyed++;
                crystal = null;
                pillarAt = null;
                npc.chat("Kristall kaputt! Weiter so!");
            }
            if (!crystals.isEmpty()) {
                if (crystal == null) {
                    // Lieber einen, den man sieht
                    crystals.sort(Comparator.comparingDouble(c -> c.distanceToSqr(npc) * (npc.hasLineOfSight(c) ? 1.0D : 4.0D)));
                    crystal = crystals.get(0);
                    noSight = 0;
                }
                return fightCrystal(level, crystal);
            }
            pillarAt = null;
            if (dragon != null && dragon.isAlive()) {
                boolean sitting = dragon.getPhaseManager().getCurrentPhase().isSitting();
                if (sitting || Gear.hasBowAndArrows(npc)) {
                    npc.setTarget(dragon);
                } else {
                    // Auf die Landung warten, nahe am Brunnen
                    BlockPos fountain = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, EndPodiumFeature.getLocation(BlockPos.ZERO));
                    job.mover().around(fountain, 6.0D, false);
                }
            }
            return RUNNING;
        }

        private int fightCrystal(ServerLevel level, EndCrystal c) {
            boolean see = npc.hasLineOfSight(c);
            double d2 = npc.distanceToSqr(c);
            boolean bow = Gear.hasBowAndArrows(npc);
            if (see && bow && d2 < 48.0D * 48.0D) {
                npc.getNavigation().stop();
                npc.getLookControl().setLookAt(c, 30.0F, 30.0F);
                if (!(npc.getMainHandItem().getItem() instanceof BowItem)) Gear.holdBest(npc, s -> s.getItem() instanceof BowItem ? 1.0D : 0.0D);
                if (!npc.isUsingItem()) {
                    npc.startUsingItem(InteractionHand.MAIN_HAND);
                    charge = 0;
                } else if (++charge >= 20) {
                    npc.stopUsingItem();
                    shootAt(npc, c, 1.0F);
                    charge = 0;
                }
                return RUNNING;
            }
            if (see && d2 < 9.0D) {
                // Ohne Bogen: hinhauen (gefaehrlich - Explosion!)
                npc.swing(InteractionHand.MAIN_HAND);
                c.hurt(npc.damageSources().mobAttack(npc), 1.0F);
                return RUNNING;
            }
            // Kein freier Blick (Kaefig oder zu hoch): neben dem Turm hochbauen und Gitter abbauen
            noSight++;
            BlockPos base = new BlockPos(c.getBlockX() + 4, 0, c.getBlockZ());
            int groundY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, base.getX(), base.getZ());
            if (pillarAt == null) {
                BlockPos stand = new BlockPos(base.getX(), groundY, base.getZ());
                int r = job.mover().stand(stand, false);
                if (r == Mover.ARRIVED || r == Mover.FAILED && npc.blockPosition().distSqr(stand) < 25.0D) pillarAt = npc.blockPosition();
                else if (r == Mover.FAILED) {
                    crystal = null;
                }
                return RUNNING;
            }
            if (npc.getY() < c.getY() - 1.0D) {
                if (Inv.count(npc.getInventory(), Tunneler::isFiller) == 0) {
                    crystal = null;
                    pillarAt = null;
                    npc.chat("Mir fehlen Blöcke zum Hochbauen.");
                    return DONE;
                }
                if (npc.onGround()) {
                    npc.getJumpControl().jump();
                    pillarAt = npc.blockPosition();
                } else if (npc.getY() >= pillarAt.getY() + 0.95D) {
                    worker.place(pillarAt, Tunneler::isFiller, null);
                }
                return RUNNING;
            }
            // Oben: Eisengitter zwischen mir und dem Kristall abbauen
            for (BlockPos p : BlockPos.betweenClosed(c.blockPosition().offset(-2, -1, -2), c.blockPosition().offset(2, 2, 2))) {
                if (level.getBlockState(p).is(Blocks.IRON_BARS) && Mover.eyeDistSqr(npc, p) < 25.0D) {
                    worker.breakBlock(p.immutable());
                    return RUNNING;
                }
            }
            if (noSight > 1200) crystal = null;
            return RUNNING;
        }

        @Override
        public void abort() {
            walk.stop();
            if (npc.isUsingItem()) npc.stopUsingItem();
        }
    }

    /** Erweckt den Drachen, falls noch nie ein Spieler im End war (sonst gaebe es keinen). */
    static void wakeDragon(ServerLevel level, @Nullable EndDragonFight fight) {
        if (fight == null || fight.hasPreviouslyKilledDragon() || !level.getDragons().isEmpty()) return;
        if (level.getServer() != null && WorldMind.get(level.getServer()).dragonDefeated) return;
        EnderDragon d = EntityType.ENDER_DRAGON.create(level);
        if (d == null) return;
        d.setDragonFight(fight);
        d.setFightOrigin(BlockPos.ZERO);
        d.getPhaseManager().setPhase(EnderDragonPhase.HOLDING_PATTERN);
        d.moveTo(0.0D, 128.0D, 0.0D, level.random.nextFloat() * 360.0F, 0.0F);
        level.addFreshEntity(d);
        SocialWorld.announce(level.getServer(), "Der Ender-Drache ist erwacht!");
    }

    /** Nach dem Sieg: gibt es das Ausgangsportal noch nicht (Drache ohne Spieler besiegt), wird es wie in Minecraft gebaut. */
    static void ensureExitPortal(ServerLevel level) {
        BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, EndPodiumFeature.getLocation(BlockPos.ZERO));
        for (BlockPos p : BlockPos.betweenClosed(top.offset(-4, -6, -4), top.offset(4, 2, 4))) {
            if (level.getBlockState(p).is(Blocks.END_PORTAL)) return;
        }
        BlockPos at = top.below();
        while (level.getBlockState(at).is(Blocks.BEDROCK) && at.getY() > level.getSeaLevel()) at = at.below();
        new EndPodiumFeature(true).place(FeatureConfiguration.NONE, level, level.getChunkSource().getGenerator(), level.random, at);
    }

    // ------------------------------------------------------------------ Zurueck aus dem End

    static final class LeaveEnd implements Step {
        private final PlayerJob job;
        private final NpcEntity npc;
        private int timer;
        @Nullable
        private BlockPos portal;

        LeaveEnd(PlayerJob job) {
            this.job = job;
            this.npc = job.npc();
        }

        @Override
        public String name() {
            return "Geht durchs Ausgangsportal nach Hause";
        }

        @Override
        public int tick() {
            ServerLevel level = job.level();
            if (level.dimension() != Level.END) return DONE;
            npc.setStatus(name());
            if (++timer > 6000) return FAILED;
            WorldMind world = level.getServer() != null ? WorldMind.get(level.getServer()) : null;
            boolean won = world != null && world.dragonDefeated || level.getDragonFight() != null && level.getDragonFight().hasPreviouslyKilledDragon();
            if (!won) return FAILED;
            if (timer % 200 == 1 && portal == null) {
                if (world != null && level.getGameTime() - world.dragonDefeatedAt > 240L) ensureExitPortal(level);
                BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, EndPodiumFeature.getLocation(BlockPos.ZERO));
                for (BlockPos p : BlockPos.betweenClosed(top.offset(-4, -6, -4), top.offset(4, 2, 4))) {
                    if (level.getBlockState(p).is(Blocks.END_PORTAL)) {
                        portal = p.immutable();
                        break;
                    }
                }
            }
            if (portal == null) {
                job.mover().around(level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.ZERO), 6.0D, false);
                return RUNNING;
            }
            int r = job.mover().stand(portal, false);
            if (r == Mover.FAILED || timer > 3000) npc.moveTo(portal.getX() + 0.5D, portal.getY() + 0.5D, portal.getZ() + 0.5D, npc.getYRot(), 0.0F);
            return RUNNING;
        }
    }
}
