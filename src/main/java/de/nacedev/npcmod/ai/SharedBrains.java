package de.nacedev.npcmod.ai;

import de.nacedev.npcmod.NpcConfig;
import de.nacedev.npcmod.NpcMod;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.io.File;
import java.nio.file.Path;

/**
 * Die gemeinsamen Gehirne aller Spieler-NPCs einer Welt: das Kampf-Gehirn und das Grosshirn. Beide werden in eigenen
 * Dateien im Welt-Ordner (data/) gespeichert. Das Grosshirn lernt in einem Hintergrund-Thread mit begrenzter
 * Rechenzeit.
 */
@Mod.EventBusSubscriber(modid = NpcMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SharedBrains {
    private static final Logger LOG = com.mojang.logging.LogUtils.getLogger();
    @Nullable
    private static volatile BigBrain big;
    @Nullable
    private static volatile CombatBrain combat;
    @Nullable
    private static volatile Thread trainer;
    private static volatile boolean running;
    @Nullable
    private static Path dataDir;
    private static volatile boolean saveRequested;

    private SharedBrains() {}

    @Nullable
    public static BigBrain big() {
        BigBrain b = big;
        return b != null && b.ready ? b : null;
    }

    /** Auch wenn noch nicht fertig geladen (fuer die Anzeige). */
    @Nullable
    public static BigBrain bigAny() {
        return big;
    }

    @Nullable
    public static CombatBrain combat() {
        return combat;
    }

    @SubscribeEvent
    public static void onStarted(ServerStartedEvent event) {
        start(event.getServer());
    }

    @SubscribeEvent
    public static void onStopping(ServerStoppingEvent event) {
        stop();
    }

    @SubscribeEvent
    public static void onSave(LevelEvent.Save event) {
        if (event.getLevel() instanceof net.minecraft.server.level.ServerLevel sl && sl.dimension() == net.minecraft.world.level.Level.OVERWORLD) {
            saveCombat();
            saveRequested = true;
        }
    }

    static void start(MinecraftServer server) {
        stop();
        dataDir = server.getWorldPath(LevelResource.ROOT).resolve("data");
        CombatBrain cb = new CombatBrain(RandomSource.create(7L));
        try {
            File f = dataDir.resolve("npcmod_kampfgehirn.dat").toFile();
            if (f.exists()) cb.load(NbtIo.readCompressed(f));
        } catch (Exception e) {
            LOG.warn("Kampf-Gehirn konnte nicht geladen werden, fange neu an", e);
        }
        combat = cb;
        if (!NpcConfig.bigBrain()) return;
        running = true;
        Path file = dataDir.resolve("npcmod_grosshirn.bin");
        Thread t = new Thread(() -> trainLoop(file), "NPC-Grosshirn");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        trainer = t;
        t.start();
    }

    private static void trainLoop(Path file) {
        BigBrain b;
        try {
            b = new BigBrain();
            try {
                if (b.load(file)) b.status = "geladen";
                else b.status = "neu";
            } catch (Exception e) {
                LOG.warn("Grosshirn konnte nicht geladen werden, fange neu an", e);
                b.status = "neu";
            }
            b.ready = true;
            big = b;
        } catch (OutOfMemoryError e) {
            LOG.error("Zu wenig Arbeitsspeicher fuer das Grosshirn - es bleibt aus (in der Config abschaltbar).");
            return;
        }
        long lastSave = System.currentTimeMillis();
        long lastRehearse = 0L;
        while (running) {
            try {
                long t0 = System.nanoTime();
                int n = b.trainSome(4);
                long now = System.currentTimeMillis();
                if (n > 0) {
                    long dt = System.nanoTime() - t0;
                    int cpu = Math.max(5, Math.min(100, NpcConfig.bigBrainCpu()));
                    long sleepNs = dt * (100 - cpu) / cpu;
                    Thread.sleep(Math.max(1L, sleepNs / 1_000_000L));
                } else {
                    if (now - lastRehearse > 250L) {
                        b.rehearse();
                        lastRehearse = now;
                    }
                    Thread.sleep(100L);
                }
                if ((saveRequested || now - lastSave > 10 * 60 * 1000L) && b.needsSave()) {
                    saveRequested = false;
                    lastSave = now;
                    b.save(file);
                }
            } catch (InterruptedException e) {
                break;
            } catch (Exception e) {
                LOG.warn("Fehler im Grosshirn", e);
                try {
                    Thread.sleep(5000L);
                } catch (InterruptedException ie) {
                    break;
                }
            }
        }
        Thread.interrupted();
        try {
            if (b.needsSave()) b.save(file);
        } catch (Exception e) {
            LOG.warn("Grosshirn konnte nicht gespeichert werden", e);
        }
    }

    private static void saveCombat() {
        CombatBrain cb = combat;
        Path dir = dataDir;
        if (cb == null || dir == null) return;
        try {
            java.nio.file.Files.createDirectories(dir);
            CompoundTag t = cb.save();
            NbtIo.writeCompressed(t, dir.resolve("npcmod_kampfgehirn.dat").toFile());
        } catch (Exception e) {
            LOG.warn("Kampf-Gehirn konnte nicht gespeichert werden", e);
        }
    }

    static void stop() {
        saveCombat();
        running = false;
        Thread t = trainer;
        trainer = null;
        if (t != null) {
            t.interrupt();
            try {
                t.join(20000L);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }
        big = null;
        combat = null;
    }
}
