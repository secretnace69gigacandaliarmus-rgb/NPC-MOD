package de.nacedev.npcmod.util;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.entity.job.Tunneler;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.PriorityQueue;

/**
 * Eigene Wegplanung der Spieler-NPCs (A*-Suche ueber die Bloecke), so wie ein Spieler denkt:
 * gehen, eine Stufe hoch, herunterspringen, Bloecke abbauen (Kosten je nach Haerte und Werkzeug),
 * Bruecken bauen, hochbauen, nach unten graben, schwimmen - und dabei Lava, Abgruende und das eigene Haus meiden.
 * Findet sie keinen Weg, obwohl alles abgesucht ist, weiss der NPC sofort: dort komme ich nicht hin.
 */
public final class BlockPlanner {
    /** Ist ueber dieser Stelle (ab Kopfhoehe) 'h' Bloecke lang nichts, was den Weg nach oben versperrt? */
    public static boolean openAbove(ServerLevel level, BlockPos feet, int h) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dy = 2; dy <= h; dy++) {
            p.set(feet.getX(), feet.getY() + dy, feet.getZ());
            if (p.getY() >= level.getMaxBuildHeight()) return true;
            net.minecraft.world.level.block.state.BlockState st = level.getBlockState(p);
            if (st.blocksMotion() && !st.is(net.minecraft.tags.BlockTags.LEAVES)) return false;
        }
        return true;
    }

    public enum Kind { WALK, UP, DOWN, PILLAR, DIG_DOWN, SWIM }

    /** Ein Schritt: wohin (Fuesse), was vorher abgebaut und was gesetzt werden muss. */
    public record Move(Kind kind, BlockPos to, List<BlockPos> breaks, @Nullable BlockPos place) {
    }

    /** Wann ist man angekommen, und wie weit ist es noch (Schaetzung)? */
    public interface Goal {
        boolean reached(int x, int y, int z);

        double estimate(int x, int y, int z);

        static Goal stand(BlockPos p) {
            return new Goal() {
                public boolean reached(int x, int y, int z) {
                    return x == p.getX() && z == p.getZ() && Math.abs(y - p.getY()) <= 0;
                }

                public double estimate(int x, int y, int z) {
                    return dist(x - p.getX(), y - p.getY(), z - p.getZ());
                }
            };
        }

        static Goal near(BlockPos p, double reach) {
            double r2 = reach * reach;
            return new Goal() {
                public boolean reached(int x, int y, int z) {
                    double dx = x + 0.5D - (p.getX() + 0.5D), dy = y + 1.62D - (p.getY() + 0.5D), dz = z + 0.5D - (p.getZ() + 0.5D);
                    return dx * dx + dy * dy + dz * dz <= r2;
                }

                public double estimate(int x, int y, int z) {
                    return Math.max(0.0D, dist(x - p.getX(), y + 1 - p.getY(), z - p.getZ()) - reach);
                }
            };
        }

        static Goal around(BlockPos p, double d) {
            double d2 = d * d;
            return new Goal() {
                public boolean reached(int x, int y, int z) {
                    double dx = x - p.getX(), dz = z - p.getZ();
                    return dx * dx + dz * dz <= d2 && Math.abs(y - p.getY()) < 3;
                }

                public double estimate(int x, int y, int z) {
                    return Math.max(0.0D, dist(x - p.getX(), y - p.getY(), z - p.getZ()) - d);
                }
            };
        }

        /** Raus unter den freien Himmel (aus Hoehlen, Loechern, Stollen). */
        static Goal sky(ServerLevel level, BlockPos from) {
            return new Goal() {
                public boolean reached(int x, int y, int z) {
                    BlockPos p = new BlockPos(x, y, z);
                    return level.canSeeSky(p.above()) || openAbove(level, p, 24);
                }

                public double estimate(int x, int y, int z) {
                    int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z);
                    return Math.max(0, top - y) * 0.9D;
                }
            };
        }

        /** Irgendwohin, mindestens 'd' Bloecke weg von hier (bevorzugt Richtung 'hint'). */
        static Goal away(BlockPos from, int d, BlockPos hint) {
            return new Goal() {
                public boolean reached(int x, int y, int z) {
                    double dx = x - from.getX(), dz = z - from.getZ();
                    return dx * dx + dz * dz >= (double) d * d;
                }

                public double estimate(int x, int y, int z) {
                    return dist(x - hint.getX(), 0, z - hint.getZ()) * 0.5D;
                }
            };
        }
    }

    static double dist(int dx, int dy, int dz) {
        return Math.sqrt(dx * dx + dy * dy * 1.5D + dz * dz);
    }

    public static final int SEARCHING = 0;
    public static final int FOUND = 1;
    public static final int PARTIAL = 2;
    public static final int UNREACHABLE = 3;

    private static final class Node implements Comparable<Node> {
        final int x, y, z;
        float g, f;
        int placed;
        Node parent;
        Move move;
        boolean closed;

        Node(int x, int y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        @Override
        public int compareTo(Node o) {
            return Float.compare(f, o.f);
        }
    }

    private final ServerLevel level;
    private final NpcEntity npc;
    private final Goal goal;
    private final BlockPos start;
    private final PriorityQueue<Node> open = new PriorityQueue<>();
    private final Long2ObjectOpenHashMap<Node> nodes = new Long2ObjectOpenHashMap<>();
    private final int maxNodes;
    private final int fillers;
    private final int maxDrop;
    private final boolean pickaxe, shovel, axe;
    private int expanded;
    private Node best;
    private double bestH = Double.MAX_VALUE;
    private int status = SEARCHING;
    private List<Move> result = List.of();
    private static final int RANGE = 40;

    public BlockPlanner(NpcEntity npc, Goal goal, int maxNodes) {
        this.npc = npc;
        this.level = (ServerLevel) npc.level();
        this.goal = goal;
        this.maxNodes = maxNodes;
        BlockPos s = npc.blockPosition();
        // Steht er halb in einem Block (Stufe, Erde unter den Fuessen)? Dann zaehlt der Block darueber
        if (!bodyFree(s) && bodyFree(s.above())) s = s.above();
        this.start = s;
        this.fillers = Inv.count(npc.getInventory(), Tunneler::isFiller);
        this.maxDrop = 3;
        boolean p = false, sh = false, ax = false;
        for (int i = -1; i < npc.getInventory().getContainerSize(); i++) {
            ItemStack st = i < 0 ? npc.getMainHandItem() : npc.getInventory().getItem(i);
            if (!(st.getItem() instanceof TieredItem)) continue;
            if (st.is(net.minecraft.tags.ItemTags.PICKAXES)) p = true;
            if (st.is(net.minecraft.tags.ItemTags.SHOVELS)) sh = true;
            if (st.is(net.minecraft.tags.ItemTags.AXES)) ax = true;
        }
        pickaxe = p;
        shovel = sh;
        axe = ax;
        Node n = new Node(start.getX(), start.getY(), start.getZ());
        n.f = (float) goal.estimate(n.x, n.y, n.z);
        nodes.put(BlockPos.asLong(n.x, n.y, n.z), n);
        open.add(n);
    }

    public int status() {
        return status;
    }

    public List<Move> moves() {
        return result;
    }

    public int expanded() {
        return expanded;
    }

    /** Sucht weiter (hoechstens 'budget' Knoten in diesem Tick). */
    public int step(int budget) {
        if (status != SEARCHING) return status;
        int done = 0;
        while (!open.isEmpty() && done < budget) {
            Node n = open.poll();
            if (n.closed) continue;
            n.closed = true;
            done++;
            expanded++;
            if (goal.reached(n.x, n.y, n.z)) {
                finish(n, FOUND);
                return status;
            }
            double h = goal.estimate(n.x, n.y, n.z);
            if (h < bestH) {
                bestH = h;
                best = n;
            }
            if (expanded >= maxNodes) {
                partialOrFail();
                return status;
            }
            expand(n);
        }
        if (open.isEmpty()) {
            // Alles abgesucht, nirgends ein Weg: das Ziel ist (von hier) nicht erreichbar
            status = UNREACHABLE;
            if (best != null && best.parent != null && bestH < goal.estimate(start.getX(), start.getY(), start.getZ()) - 2.0D) {
                result = build(best);
            }
        }
        return status;
    }

    private void partialOrFail() {
        double h0 = goal.estimate(start.getX(), start.getY(), start.getZ());
        if (best != null && best.parent != null && bestH < h0 - 2.0D) finish(best, PARTIAL);
        else status = UNREACHABLE;
    }

    private void finish(Node n, int st) {
        result = build(n);
        status = st;
    }

    private static List<Move> build(Node n) {
        List<Move> l = new ArrayList<>();
        while (n.parent != null) {
            l.add(n.move);
            n = n.parent;
        }
        Collections.reverse(l);
        return l;
    }

    // ------------------------------------------------------------------ Nachbarn

    private void expand(Node n) {
        int x = n.x, y = n.y, z = n.z;
        boolean inWater = isWater(new BlockPos(x, y, z));
        for (Direction d : Direction.Plane.HORIZONTAL) {
            int tx = x + d.getStepX(), tz = z + d.getStepZ();
            if (Math.abs(tx - start.getX()) > RANGE || Math.abs(tz - start.getZ()) > RANGE) continue;
            if (!level.hasChunk(tx >> 4, tz >> 4)) continue;
            walk(n, tx, y, tz);
            up(n, tx, y, tz);
            down(n, tx, y, tz);
        }
        pillar(n);
        digDown(n);
        if (inWater) {
            BlockPos up = new BlockPos(x, y + 1, z);
            if (bodyFree(up) || isWater(up)) add(n, x, y + 1, z, 1.5F, Kind.SWIM, List.of(), null, 0);
        }
    }

    private void walk(Node n, int tx, int y, int tz) {
        BlockPos feet = new BlockPos(tx, y, tz), head = feet.above(), floor = feet.below();
        List<BlockPos> br = new ArrayList<>(2);
        float c = 1.0F;
        float bf = clearCost(feet, br), bh = clearCost(head, br);
        if (bf < 0 || bh < 0) return;
        c += bf + bh;
        BlockPos place = null;
        int placed = 0;
        if (!floorOk(floor)) {
            if (isWater(feet)) {
                c += 2.5F;
            } else if (fluidOrAir(floor) && !BlockRules.isLava(level.getBlockState(floor)) && n.placed < fillers && !npc.isProtected(floor)) {
                // Bruecke: einen Block unter den naechsten Schritt setzen (nur, wenn darunter wirklich Leere ist)
                if (floorOk(floor.below()) || floorOk(floor.below(2))) return;
                place = floor;
                placed = 1;
                c += 3.0F;
            } else {
                return;
            }
        }
        c += danger(feet);
        add(n, tx, y, tz, c, Kind.WALK, br, place, placed);
    }

    private void up(Node n, int tx, int y, int tz) {
        BlockPos above = new BlockPos(n.x, y + 2, n.z);
        BlockPos feet = new BlockPos(tx, y + 1, tz), head = feet.above(), floor = new BlockPos(tx, y, tz);
        if (!floorOk(floor)) return;
        List<BlockPos> br = new ArrayList<>(3);
        float a = clearCost(above, br), bf = clearCost(feet, br), bh = clearCost(head, br);
        if (a < 0 || bf < 0 || bh < 0) return;
        add(n, tx, y + 1, tz, 2.0F + a + bf + bh + danger(feet), Kind.UP, br, null, 0);
    }

    private void down(Node n, int tx, int y, int tz) {
        BlockPos feet = new BlockPos(tx, y, tz), head = feet.above(), below = feet.below();
        List<BlockPos> br = new ArrayList<>(3);
        float bf = clearCost(feet, br), bh = clearCost(head, br);
        if (bf < 0 || bh < 0) return;
        if (!floorOk(below)) {
            // Herunterspringen: wie tief geht es?
            for (int k = 1; k <= maxDrop + 1; k++) {
                BlockPos p = new BlockPos(tx, y - k, tz);
                if (BlockRules.isLava(level.getBlockState(p))) return;
                if (isWater(p)) {
                    add(n, tx, y - k, tz, 2.0F + k * 0.5F + bf + bh, Kind.DOWN, br, null, 0);
                    return;
                }
                if (bodyFree(p)) continue;
                if (!floorOk(p)) return;
                int fall = k - 1;
                if (fall < 1) return;
                BlockPos land = new BlockPos(tx, y - k + 1, tz);
                add(n, tx, land.getY(), tz, 1.0F + fall * 0.6F + bf + bh + danger(land), Kind.DOWN, br, null, 0);
                return;
            }
            return;
        }
        // Treppe nach unten graben: den Boden vorne abbauen und eine Stufe tiefer gehen
        if (!floorOk(below.below())) return;
        List<BlockPos> br2 = new ArrayList<>(br);
        float bl = clearCost(below, br2);
        if (bl < 0 || br2.size() == br.size()) return;
        add(n, tx, y - 1, tz, 2.5F + bf + bh + bl + danger(below), Kind.DOWN, br2, null, 0);
    }

    private void pillar(Node n) {
        if (n.placed >= fillers) return;
        BlockPos feet = new BlockPos(n.x, n.y, n.z);
        boolean onPillar = n.move != null && n.move.kind() == Kind.PILLAR;
        if (isWater(feet) || !onPillar && !floorOk(feet.below()) && !isWater(feet.below())) return;
        if (npc.isProtected(feet)) return;
        List<BlockPos> br = new ArrayList<>(1);
        float a = clearCost(feet.above(2), br);
        if (a < 0) return;
        add(n, n.x, n.y + 1, n.z, 4.0F + a, Kind.PILLAR, br, feet, 1);
    }

    private void digDown(Node n) {
        BlockPos floor = new BlockPos(n.x, n.y - 1, n.z);
        if (!floorOk(floor.below())) return;
        BlockState s = level.getBlockState(floor);
        if (s.isAir()) return;
        List<BlockPos> br = new ArrayList<>(1);
        float c = clearCost(floor, br);
        if (c < 0 || br.isEmpty()) return;
        add(n, n.x, n.y - 1, n.z, 2.0F + c + danger(floor), Kind.DIG_DOWN, br, null, 0);
    }

    private void add(Node from, int x, int y, int z, float cost, Kind kind, List<BlockPos> breaks, @Nullable BlockPos place, int placed) {
        if (y < level.getMinBuildHeight() + 1 || y > level.getMaxBuildHeight() - 2) return;
        if (Math.abs(y - start.getY()) > 32) return;
        long key = BlockPos.asLong(x, y, z);
        Node n = nodes.get(key);
        float g = from.g + cost;
        if (n == null) {
            n = new Node(x, y, z);
            nodes.put(key, n);
        } else if (n.closed || g >= n.g) {
            return;
        }
        n.g = g;
        n.parent = from;
        n.placed = from.placed + placed;
        n.move = new Move(kind, new BlockPos(x, y, z), breaks, place);
        n.f = g + (float) (goal.estimate(x, y, z) * 1.3D);
        open.add(n);
    }

    // ------------------------------------------------------------------ Gelaende verstehen

    /** Kann der Koerper hier sein (keine Kollision, keine Lava, kein Feuer)? */
    boolean bodyFree(BlockPos p) {
        BlockState s = level.getBlockState(p);
        if (BlockRules.isLava(s) || s.is(BlockTags.FIRE) || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.POWDER_SNOW)) return false;
        if (s.getBlock() instanceof DoorBlock || s.getBlock() instanceof FenceGateBlock) return true;
        if (s.is(Blocks.COBWEB)) return false;
        return s.getCollisionShape(level, p).isEmpty();
    }

    private boolean isWater(BlockPos p) {
        BlockState s = level.getBlockState(p);
        return !s.getFluidState().isEmpty() && !BlockRules.isLava(s);
    }

    private boolean fluidOrAir(BlockPos p) {
        BlockState s = level.getBlockState(p);
        return s.isAir() || (s.canBeReplaced() && !s.blocksMotion());
    }

    /** Kann man darauf stehen? */
    boolean floorOk(BlockPos p) {
        BlockState s = level.getBlockState(p);
        if (BlockRules.isLava(s) || s.is(Blocks.MAGMA_BLOCK) || s.is(Blocks.CACTUS) || s.is(BlockTags.FIRE)) return false;
        if (s.getBlock() instanceof DoorBlock) return false;
        if (s.getCollisionShape(level, p).isEmpty()) return false;
        return s.getCollisionShape(level, p).max(Direction.Axis.Y) >= 0.5D;
    }

    /**
     * Kosten, um diesen Block fuer den Koerper frei zu machen (0 = schon frei, -1 = geht nicht).
     * Abzubauende Bloecke kommen in 'br'.
     */
    private float clearCost(BlockPos p, List<BlockPos> br) {
        if (bodyFree(p)) return isWater(p) ? 1.5F : 0.0F;
        BlockState s = level.getBlockState(p);
        if (BlockRules.isLava(s)) return -1.0F;
        if (!BlockRules.breakable(level, p, s) || npc.isProtected(p)) return -1.0F;
        if (s.getBlock() instanceof DoorBlock || s.is(BlockTags.BEDS)) return -1.0F;
        float hard = s.getDestroySpeed(level, p);
        if (hard < 0.0F || hard > 20.0F) return -1.0F;
        float cost = 1.0F;
        boolean tool = s.is(BlockTags.MINEABLE_WITH_PICKAXE) ? pickaxe : s.is(BlockTags.MINEABLE_WITH_SHOVEL) ? shovel || hard <= 1.0F
                : s.is(BlockTags.MINEABLE_WITH_AXE) ? axe || hard <= 2.0F : true;
        if (s.is(BlockTags.MINEABLE_WITH_PICKAXE) && !pickaxe && hard >= 1.5F) return -1.0F;
        cost += hard * (tool ? 1.2F : 3.5F);
        // Nicht abbauen, was er gerade selbst gesetzt hat (sonst endlos hin und her)
        if (npc.recentlyPlaced(p)) cost += 25.0F;
        // Flussigkeit daneben: Lava nie, Wasser ungern
        for (Direction d : Direction.values()) {
            if (d == Direction.DOWN) continue;
            BlockState n = level.getBlockState(p.relative(d));
            if (BlockRules.isLava(n)) return -1.0F;
            if (!n.getFluidState().isEmpty()) cost += 6.0F;
        }
        if (level.getBlockState(p.above()).getBlock() instanceof FallingBlock) cost += 3.0F;
        br.add(p);
        return cost;
    }

    /** Gefahr: Lava oder Feuer in der Naehe, tiefe Abgruende daneben. */
    private float danger(BlockPos feet) {
        float d = 0.0F;
        for (Direction dir : Direction.values()) {
            BlockState s = level.getBlockState(feet.relative(dir));
            if (BlockRules.isLava(s) || s.is(BlockTags.FIRE)) d += 8.0F;
            BlockState h = level.getBlockState(feet.above().relative(dir));
            if (BlockRules.isLava(h)) d += 8.0F;
        }
        if (npc.places().isBad(feet, level.dimension(), level.getGameTime(), 1)) d += 4.0F;
        return d;
    }
}
