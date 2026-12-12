package de.nacedev.npcmod.ai;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Das Ortsgedaechtnis eines NPCs: wo es Baeume, Erze, Doerfer, Festungen gibt, wo es gefaehrlich war,
 * wo er festgesteckt hat oder gestorben ist. Erinnerungen verblassen mit der Zeit und werden
 * unter Freunden weitererzaehlt.
 */
public final class PlaceMemory {
    public enum Kind {
        TREES("Wald", 24000L * 5),
        IRON("Eisenerz", 24000L * 10),
        DIAMOND("Diamanten", 24000L * 20),
        GOLD("Golderz", 24000L * 10),
        LAVA("Lava", 24000L * 5),
        DANGER("Gefahr", 24000L * 2),
        STUCK("festgesteckt", 24000L),
        DEATH("gestorben", 24000L * 3),
        VILLAGE("Dorf", 24000L * 100),
        FORTRESS("Netherfestung", 24000L * 100),
        STRONGHOLD("Festung mit Endportal", 24000L * 1000),
        END_PORTAL("Endportal", 24000L * 1000),
        SAND("Sand", 24000L * 10),
        ENDERMEN("Endermen", 24000L * 3),
        MARKET("Markt", 24000L * 1000);

        public final String title;
        public final long lifetime;

        Kind(String title, long lifetime) {
            this.title = title;
            this.lifetime = lifetime;
        }
    }

    public static final class Place {
        public final BlockPos pos;
        public final ResourceKey<Level> dim;
        public long time;
        public int count;
        /** Selbst gesehen oder nur davon gehoert. */
        public boolean heard;

        Place(BlockPos pos, ResourceKey<Level> dim, long time, boolean heard) {
            this.pos = pos.immutable();
            this.dim = dim;
            this.time = time;
            this.count = 1;
            this.heard = heard;
        }
    }

    private static final int MAX_PER_KIND = 12;
    private final Map<Kind, List<Place>> places = new EnumMap<>(Kind.class);

    public void remember(Kind kind, BlockPos pos, ResourceKey<Level> dim, long now) {
        remember(kind, pos, dim, now, false);
    }

    public void remember(Kind kind, BlockPos pos, ResourceKey<Level> dim, long now, boolean heard) {
        List<Place> list = places.computeIfAbsent(kind, k -> new ArrayList<>());
        int merge = kind == Kind.STRONGHOLD || kind == Kind.FORTRESS || kind == Kind.VILLAGE ? 48 : 6;
        for (Place p : list) {
            if (p.dim == dim && p.pos.distSqr(pos) <= merge * merge) {
                p.time = Math.max(p.time, now);
                p.count++;
                if (!heard) p.heard = false;
                return;
            }
        }
        if (list.size() >= MAX_PER_KIND) {
            Place oldest = list.get(0);
            for (Place p : list) if (p.time < oldest.time) oldest = p;
            list.remove(oldest);
        }
        list.add(new Place(pos, dim, now, heard));
    }

    public void forget(Kind kind, BlockPos pos, int radius) {
        List<Place> list = places.get(kind);
        if (list != null) list.removeIf(p -> p.pos.distSqr(pos) <= (long) radius * radius);
    }

    @Nullable
    public Place nearest(Kind kind, BlockPos from, ResourceKey<Level> dim, long now) {
        List<Place> list = places.get(kind);
        if (list == null) return null;
        Place best = null;
        double bestD = Double.MAX_VALUE;
        for (Iterator<Place> it = list.iterator(); it.hasNext(); ) {
            Place p = it.next();
            if (now - p.time > kind.lifetime) {
                it.remove();
                continue;
            }
            if (p.dim != dim) continue;
            double d = p.pos.distSqr(from);
            if (d < bestD) {
                bestD = d;
                best = p;
            }
        }
        return best;
    }

    /** Gab es hier in letzter Zeit Aerger (festgesteckt, gestorben, Gefahr)? */
    public boolean isBad(BlockPos pos, ResourceKey<Level> dim, long now, int radius) {
        for (Kind k : new Kind[]{Kind.STUCK, Kind.DEATH, Kind.DANGER, Kind.LAVA}) {
            List<Place> list = places.get(k);
            if (list == null) continue;
            for (Place p : list) {
                if (p.dim != dim || now - p.time > k.lifetime) continue;
                int need = k == Kind.STUCK ? 2 : 1;
                if (p.count >= need && p.pos.distSqr(pos) <= (long) radius * radius) return true;
            }
        }
        return false;
    }

    public int count(Kind kind) {
        List<Place> list = places.get(kind);
        return list == null ? 0 : list.size();
    }

    public boolean knows(Kind kind) {
        return count(kind) > 0;
    }

    /** Erzaehlt einem anderen von guten Orten (Rohstoffe, Festungen ...). Gibt die Anzahl neuer Orte zurueck. */
    public int tellTo(PlaceMemory other, long now) {
        int told = 0;
        for (Map.Entry<Kind, List<Place>> e : places.entrySet()) {
            Kind k = e.getKey();
            if (k == Kind.STUCK) continue;
            for (Place p : e.getValue()) {
                if (now - p.time > k.lifetime) continue;
                int before = other.count(k);
                other.remember(k, p.pos, p.dim, p.time, true);
                if (other.count(k) > before) told++;
            }
        }
        return told;
    }

    public String summary() {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<Kind, List<Place>> e : places.entrySet()) {
            if (e.getValue().isEmpty() || e.getKey() == Kind.STUCK) continue;
            if (b.length() > 0) b.append(", ");
            b.append(e.getKey().title).append(" ").append(e.getValue().size()).append("x");
        }
        return b.toString();
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        for (Map.Entry<Kind, List<Place>> e : places.entrySet()) {
            ListTag l = new ListTag();
            for (Place p : e.getValue()) {
                CompoundTag c = new CompoundTag();
                c.putLong("P", p.pos.asLong());
                c.putString("D", p.dim.location().toString());
                c.putLong("T", p.time);
                c.putInt("N", p.count);
                c.putBoolean("H", p.heard);
                l.add(c);
            }
            t.put(e.getKey().name(), l);
        }
        return t;
    }

    public void load(CompoundTag t) {
        places.clear();
        for (Kind k : Kind.values()) {
            if (!t.contains(k.name(), Tag.TAG_LIST)) continue;
            List<Place> list = new ArrayList<>();
            for (Tag x : t.getList(k.name(), Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) x;
                ResourceLocation loc = ResourceLocation.tryParse(c.getString("D"));
                if (loc == null) continue;
                Place p = new Place(BlockPos.of(c.getLong("P")), ResourceKey.create(Registries.DIMENSION, loc), c.getLong("T"), c.getBoolean("H"));
                p.count = Math.max(1, c.getInt("N"));
                list.add(p);
            }
            places.put(k, list);
        }
    }
}
