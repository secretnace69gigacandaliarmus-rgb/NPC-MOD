package de.nacedev.npcmod.util;

import de.nacedev.npcmod.NpcConfig;
import de.nacedev.npcmod.NpcMod;
import de.nacedev.npcmod.entity.NpcEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.world.ForgeChunkManager;

import javax.annotation.Nullable;

/**
 * Spieler-NPCs halten die Chunks um sich herum geladen - genau wie ein echter Spieler. Sonst wuerden sie
 * einfrieren, sobald kein Spieler in der Naehe ist (z.B. allein im Nether oder im End).
 * Gespeichert wird, welche Chunks gerade gehalten werden, damit nach einem Neustart nichts liegen bleibt.
 */
public final class NpcChunks {
    private NpcChunks() {}

    private static final int R = 1;

    /** Je NPC: gehaltener Mittelpunkt (wird im NPC gespeichert). */
    public static final class Hold {
        @Nullable
        ResourceKey<Level> dim;
        @Nullable
        ChunkPos center;

        public CompoundTag save() {
            CompoundTag t = new CompoundTag();
            if (dim != null && center != null) {
                t.putString("Dim", dim.location().toString());
                t.putLong("Pos", center.toLong());
            }
            return t;
        }

        public void load(CompoundTag t) {
            ResourceLocation loc = ResourceLocation.tryParse(t.getString("Dim"));
            if (loc == null || !t.contains("Pos")) return;
            dim = ResourceKey.create(Registries.DIMENSION, loc);
            center = new ChunkPos(t.getLong("Pos"));
        }
    }

    public static void update(NpcEntity npc, Hold hold) {
        if (!(npc.level() instanceof ServerLevel level)) return;
        if (!NpcConfig.loadChunks() || !npc.isPlayerMode() || !npc.isAlive()) {
            release(npc, hold);
            return;
        }
        ChunkPos c = npc.chunkPosition();
        if (level.dimension() == hold.dim && c.equals(hold.center)) return;
        release(npc, hold);
        for (int dx = -R; dx <= R; dx++) {
            for (int dz = -R; dz <= R; dz++) {
                ForgeChunkManager.forceChunk(level, NpcMod.MODID, npc, c.x + dx, c.z + dz, true, true);
            }
        }
        hold.dim = level.dimension();
        hold.center = c;
    }

    public static void release(NpcEntity npc, Hold hold) {
        if (hold.dim == null || hold.center == null || npc.level().getServer() == null) return;
        ServerLevel level = npc.level().getServer().getLevel(hold.dim);
        if (level != null) {
            for (int dx = -R; dx <= R; dx++) {
                for (int dz = -R; dz <= R; dz++) {
                    ForgeChunkManager.forceChunk(level, NpcMod.MODID, npc, hold.center.x + dx, hold.center.z + dz, false, true);
                }
            }
        }
        hold.dim = null;
        hold.center = null;
    }
}
