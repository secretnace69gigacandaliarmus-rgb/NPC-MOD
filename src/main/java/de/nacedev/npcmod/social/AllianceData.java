package de.nacedev.npcmod.social;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Alle Buendnisse der Welt (gespeichert mit der Welt). */
public final class AllianceData extends SavedData {
    private static final String ID = "npcmod_alliances";

    public static final class Alliance {
        public final UUID id;
        public String name;
        public UUID leader;
        /** Mitglieder (UUID -> Name), Spieler und NPCs. */
        public final LinkedHashMap<UUID, String> members = new LinkedHashMap<>();
        public final java.util.Set<UUID> players = new java.util.HashSet<>();
        @Nullable
        public BlockPos base;
        @Nullable
        public BlockPos chest;
        /** Zuletzt bekannter Wert der Buendniskiste (um Diebstahl zu bemerken). */
        public int chestValue = -1;
        public long founded;
        /** Buendnisse, mit denen Krieg herrscht (Id -> seit). */
        public final Map<UUID, Long> wars = new HashMap<>();
        public int goodDeeds;
        public int badDeeds;

        Alliance(UUID id, String name) {
            this.id = id;
            this.name = name;
        }

        public boolean has(UUID who) {
            return members.containsKey(who);
        }

        public String leaderName() {
            return members.getOrDefault(leader, "?");
        }

        public boolean atWar(UUID other) {
            return wars.containsKey(other);
        }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putUUID("Id", id);
            t.putString("Name", name);
            if (leader != null) t.putUUID("Leader", leader);
            ListTag m = new ListTag();
            for (Map.Entry<UUID, String> e : members.entrySet()) {
                CompoundTag c = new CompoundTag();
                c.putUUID("Id", e.getKey());
                c.putString("Name", e.getValue());
                c.putBoolean("Player", players.contains(e.getKey()));
                m.add(c);
            }
            t.put("Members", m);
            if (base != null) t.putLong("Base", base.asLong());
            if (chest != null) t.putLong("Chest", chest.asLong());
            t.putInt("ChestValue", chestValue);
            t.putLong("Founded", founded);
            ListTag w = new ListTag();
            for (Map.Entry<UUID, Long> e : wars.entrySet()) {
                CompoundTag c = new CompoundTag();
                c.putUUID("Id", e.getKey());
                c.putLong("Since", e.getValue());
                w.add(c);
            }
            t.put("Wars", w);
            t.putInt("Good", goodDeeds);
            t.putInt("Bad", badDeeds);
            return t;
        }

        static Alliance load(CompoundTag t) {
            Alliance a = new Alliance(t.getUUID("Id"), t.getString("Name"));
            if (t.hasUUID("Leader")) a.leader = t.getUUID("Leader");
            for (Tag x : t.getList("Members", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) x;
                a.members.put(c.getUUID("Id"), c.getString("Name"));
                if (c.getBoolean("Player")) a.players.add(c.getUUID("Id"));
            }
            if (t.contains("Base")) a.base = BlockPos.of(t.getLong("Base"));
            if (t.contains("Chest")) a.chest = BlockPos.of(t.getLong("Chest"));
            a.chestValue = t.getInt("ChestValue");
            a.founded = t.getLong("Founded");
            for (Tag x : t.getList("Wars", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) x;
                a.wars.put(c.getUUID("Id"), c.getLong("Since"));
            }
            a.goodDeeds = t.getInt("Good");
            a.badDeeds = t.getInt("Bad");
            return a;
        }
    }

    private final LinkedHashMap<UUID, Alliance> alliances = new LinkedHashMap<>();

    public static AllianceData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(AllianceData::load, AllianceData::new, ID);
    }

    public static AllianceData load(CompoundTag t) {
        AllianceData d = new AllianceData();
        for (Tag x : t.getList("Alliances", Tag.TAG_COMPOUND)) {
            Alliance a = Alliance.load((CompoundTag) x);
            d.alliances.put(a.id, a);
        }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag t) {
        ListTag l = new ListTag();
        for (Alliance a : alliances.values()) l.add(a.save());
        t.put("Alliances", l);
        return t;
    }

    public Collection<Alliance> all() {
        return alliances.values();
    }

    @Nullable
    public Alliance get(@Nullable UUID id) {
        return id == null ? null : alliances.get(id);
    }

    @Nullable
    public Alliance of(UUID member) {
        for (Alliance a : alliances.values()) if (a.has(member)) return a;
        return null;
    }

    public Alliance create(UUID leader, String leaderName, boolean leaderIsPlayer, RandomSource r, long now) {
        Alliance a = new Alliance(UUID.randomUUID(), uniqueName(r));
        a.leader = leader;
        a.founded = now;
        alliances.put(a.id, a);
        add(a, leader, leaderName, leaderIsPlayer);
        setDirty();
        return a;
    }

    public void add(Alliance a, UUID who, String name, boolean isPlayer) {
        // Niemand ist in zwei Buendnissen gleichzeitig
        Alliance old = of(who);
        if (old != null && old != a) remove(old, who);
        a.members.put(who, name);
        if (isPlayer) a.players.add(who);
        setDirty();
    }

    /** Entfernt ein Mitglied; gibt true zurueck, wenn das Buendnis dadurch aufgeloest wurde. */
    public boolean remove(Alliance a, UUID who) {
        a.members.remove(who);
        a.players.remove(who);
        boolean dissolved = false;
        if (a.members.size() < 2) {
            alliances.remove(a.id);
            for (Alliance o : alliances.values()) o.wars.remove(a.id);
            dissolved = true;
        } else if (who.equals(a.leader)) {
            // Neuer Anfuehrer: bevorzugt ein NPC (Spieler fuehren nur, wenn sie gegruendet haben)
            a.leader = a.members.keySet().stream().filter(m -> !a.players.contains(m)).findFirst().orElse(a.members.keySet().iterator().next());
        }
        setDirty();
        return dissolved;
    }

    public void declareWar(Alliance a, Alliance b, long now) {
        a.wars.put(b.id, now);
        b.wars.put(a.id, now);
        setDirty();
    }

    public void makePeace(Alliance a, Alliance b) {
        a.wars.remove(b.id);
        b.wars.remove(a.id);
        setDirty();
    }

    private static final String[] PREFIX = {"Bund der", "Clan der", "Orden der", "Stamm der", "Kreis der", "Pakt der"};
    private static final String[] NOUN = {"Eichen", "Wölfe", "Raben", "Füchse", "Bären", "Adler", "Schatten", "Klingen", "Flammen",
            "Steine", "Sterne", "Löwen", "Falken", "Birken", "Berge", "Fluten", "Kristalle", "Hämmer"};

    private String uniqueName(RandomSource r) {
        for (int i = 0; i < 40; i++) {
            String n = PREFIX[r.nextInt(PREFIX.length)] + " " + NOUN[r.nextInt(NOUN.length)];
            boolean used = false;
            for (Alliance a : alliances.values()) used |= a.name.equals(n);
            if (!used) return n;
        }
        return "Bund Nr. " + (alliances.size() + 1);
    }

    public List<Alliance> list() {
        return new ArrayList<>(alliances.values());
    }
}
