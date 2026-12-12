package de.nacedev.npcmod.ai;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Was die ganze NPC-Zivilisation einer Welt weiss und erreicht hat (gespeichert mit der Welt):
 * das gemeinsame Weltwissen (ein neuronales Netz, in das alle NPCs ihre Erfahrung einbringen und aus dem neue
 * NPCs starten), der Stand im Kampf gegen den Ender-Drachen, Staedte und der Markt.
 */
public final class WorldMind extends SavedData {
    private static final String ID = "npcmod_world";

    public NeuralNet culture;
    public long cultureDecisions;
    public int cultureContributions;

    public boolean dragonDefeated;
    public long dragonDefeatedAt;
    public final List<String> dragonHeroes = new ArrayList<>();
    public int dragonAttempts;
    public int births;

    /** Fortschritt jedes Teams (Buendnis-Id oder eigene Id fuer Einzelgaenger). */
    public static final class Team {
        public int crystalsDestroyed;
        public float dragonDamage;
        @Nullable
        public BlockPos stronghold;
        @Nullable
        public BlockPos endPortal;
        public boolean portalOpen;
        /** Wie viele Rahmen des Endportals noch ein Auge brauchen. */
        public int framesMissing = 12;
        public int townLevel;
        @Nullable
        public BlockPos townCenter;
        public final java.util.Set<String> milestones = new java.util.HashSet<>();

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putInt("Crystals", crystalsDestroyed);
            t.putFloat("DragonDamage", dragonDamage);
            if (stronghold != null) t.putLong("Stronghold", stronghold.asLong());
            if (endPortal != null) t.putLong("EndPortal", endPortal.asLong());
            t.putBoolean("PortalOpen", portalOpen);
            t.putInt("FramesMissing", framesMissing);
            t.putInt("Town", townLevel);
            if (townCenter != null) t.putLong("TownCenter", townCenter.asLong());
            ListTag l = new ListTag();
            for (String s : milestones) l.add(StringTag.valueOf(s));
            t.put("Milestones", l);
            return t;
        }

        static Team load(CompoundTag t) {
            Team team = new Team();
            team.crystalsDestroyed = t.getInt("Crystals");
            team.dragonDamage = t.getFloat("DragonDamage");
            team.stronghold = t.contains("Stronghold") ? BlockPos.of(t.getLong("Stronghold")) : null;
            team.endPortal = t.contains("EndPortal") ? BlockPos.of(t.getLong("EndPortal")) : null;
            team.portalOpen = t.getBoolean("PortalOpen");
            team.framesMissing = t.contains("FramesMissing") ? t.getInt("FramesMissing") : 12;
            team.townLevel = t.getInt("Town");
            team.townCenter = t.contains("TownCenter") ? BlockPos.of(t.getLong("TownCenter")) : null;
            for (Tag x : t.getList("Milestones", Tag.TAG_STRING)) team.milestones.add(x.getAsString());
            return team;
        }
    }

    private final Map<UUID, Team> teams = new HashMap<>();

    /** Markt: Lagerbestand (Gegenstand-Id -> Anzahl). */
    public final Map<String, Integer> stock = new LinkedHashMap<>();
    public long trades;
    public long talerVolume;

    public WorldMind() {
        culture = new NeuralNet(Brain.INPUTS, Brain.HIDDEN, Skill.COUNT, RandomSource.create(42L));
    }

    public static WorldMind get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(WorldMind::load, WorldMind::new, ID);
    }

    public Team team(UUID id) {
        return teams.computeIfAbsent(id, k -> new Team());
    }

    /** Nur fuer Tests: kein gemeinsames Weltwissen (jeder Test startet frisch). */
    public static boolean testMode;

    /** Ein NPC bringt sein Wissen ins Weltwissen ein. */
    public void contribute(Brain brain) {
        if (brain.decisions < 20 || testMode) return;
        float tau = cultureContributions == 0 ? 1.0F : 0.08F;
        culture.blend(brain.net, tau);
        cultureDecisions = Math.max(cultureDecisions, brain.decisions);
        cultureContributions++;
        setDirty();
    }

    public boolean hasCulture() {
        return cultureContributions > 0 && !testMode;
    }

    @Override
    public CompoundTag save(CompoundTag t) {
        t.put("Culture", culture.save());
        t.putLong("CultureDecisions", cultureDecisions);
        t.putInt("CultureContributions", cultureContributions);
        t.putBoolean("DragonDefeated", dragonDefeated);
        t.putLong("DragonDefeatedAt", dragonDefeatedAt);
        ListTag h = new ListTag();
        for (String s : dragonHeroes) h.add(StringTag.valueOf(s));
        t.put("Heroes", h);
        t.putInt("DragonAttempts", dragonAttempts);
        t.putInt("Births", births);
        CompoundTag tt = new CompoundTag();
        for (Map.Entry<UUID, Team> e : teams.entrySet()) tt.put(e.getKey().toString(), e.getValue().save());
        t.put("Teams", tt);
        CompoundTag st = new CompoundTag();
        for (Map.Entry<String, Integer> e : stock.entrySet()) if (e.getValue() > 0) st.putInt(e.getKey(), e.getValue());
        t.put("Stock", st);
        t.putLong("Trades", trades);
        t.putLong("TalerVolume", talerVolume);
        return t;
    }

    public static WorldMind load(CompoundTag t) {
        WorldMind w = new WorldMind();
        if (t.contains("Culture", Tag.TAG_COMPOUND)) w.culture.load(t.getCompound("Culture"));
        w.cultureDecisions = t.getLong("CultureDecisions");
        w.cultureContributions = t.getInt("CultureContributions");
        w.dragonDefeated = t.getBoolean("DragonDefeated");
        w.dragonDefeatedAt = t.getLong("DragonDefeatedAt");
        for (Tag x : t.getList("Heroes", Tag.TAG_STRING)) w.dragonHeroes.add(x.getAsString());
        w.dragonAttempts = t.getInt("DragonAttempts");
        w.births = t.getInt("Births");
        CompoundTag tt = t.getCompound("Teams");
        for (String k : tt.getAllKeys()) {
            try {
                w.teams.put(UUID.fromString(k), Team.load(tt.getCompound(k)));
            } catch (IllegalArgumentException ignored) {
            }
        }
        CompoundTag st = t.getCompound("Stock");
        for (String k : st.getAllKeys()) w.stock.put(k, st.getInt(k));
        w.trades = t.getLong("Trades");
        w.talerVolume = t.getLong("TalerVolume");
        return w;
    }
}
