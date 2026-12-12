package de.nacedev.npcmod.entity.job;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.util.Mover;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;

import javax.annotation.Nullable;

/**
 * Sucht Arbeit (Baeume, reife Pflanzen ...) im Arbeitsbereich eines Arbeiters.
 * <ul>
 *     <li>Begrenzt bis 64 Bloecke: von der Heimat aus, die naechsten Stellen zuerst (wie bisher).</li>
 *     <li>Unbegrenzt oder groesser: rund um sich selbst. Ist dort nichts mehr zu tun, zieht er weiter
 *     (unbegrenzt ungefaehr geradeaus, begrenzt nur innerhalb seines Gebiets).</li>
 * </ul>
 */
public final class WorkSearch {
    /** Bis zu diesem Radius wird von der Heimat aus gesucht. */
    public static final int HOME_SCAN = 64;
    /** Suchradius rund um den NPC, wenn er umherzieht. */
    static final int ROAM_SCAN = 40;
    /** So oft hintereinander darf er ohne Fund weiterziehen, dann gibt er fuer eine Weile auf. */
    private static final int MAX_EMPTY_ROAMS = 8;

    private final NpcEntity npc;
    private final Mover mover;
    private final AreaScanner scanner = new AreaScanner();
    private final int down;
    private final int up;
    @Nullable
    private BlockPos roamTo;
    private int roamTicks;
    private int emptyRoams;
    private double heading = Double.NaN;
    private boolean exhausted;
    /** Wie oft er schon weitergezogen ist (Statistik/Tests). */
    public int roams;

    public WorkSearch(NpcEntity npc, Mover mover, int down, int up) {
        this.npc = npc;
        this.mover = mover;
        this.down = down;
        this.up = up;
    }

    /** Zieht er umher (unbegrenzt oder groesser als HOME_SCAN)? */
    public boolean roaming() {
        return npc.settings.unlimited() || npc.settings.radius > HOME_SCAN;
    }

    /** Wurde gerade alles abgesucht, ohne etwas zu finden? (Dann darf der Job eine Pause machen.) */
    public boolean exhausted() {
        return exhausted;
    }

    public void stop() {
        scanner.stop();
        roamTo = null;
    }

    /** Ein Suchschritt: gibt eine Stelle mit Arbeit zurueck, sonst null (weiter suchen oder - siehe exhausted() - nichts da). */
    @Nullable
    public BlockPos step(AreaScanner.Test test, int budget, String roamStatus) {
        exhausted = false;
        ServerLevel level = (ServerLevel) npc.level();
        if (roamTo != null) {
            npc.setStatus(roamStatus);
            int r = mover.stand(roamTo, false);
            if (r == Mover.MOVING && ++roamTicks < 1200) return null;
            roamTo = null;
            scanner.stop();
        }
        boolean roam = roaming();
        if (!scanner.active()) {
            scanner.start(roam ? npc.blockPosition() : npc.getHome(), roam ? ROAM_SCAN : npc.settings.radius, down, up);
        }
        // Beim Umherziehen in einem begrenzten Gebiet nur Stellen drinnen (von der Heimat aus liegt ohnehin alles drin)
        AreaScanner.Test t = roam && npc.workAreaActive() ? (l, p, s) -> !npc.outsideWorkArea(p, 0.0D) && test.test(l, p, s) : test;
        BlockPos hit = scanner.step(level, t, budget);
        if (hit != null) {
            scanner.stop();
            emptyRoams = 0;
            return hit;
        }
        if (scanner.active()) return null;
        // Alles abgesucht, nichts gefunden: weiterziehen (wenn er darf), sonst Pause
        if (roam && emptyRoams < MAX_EMPTY_ROAMS) {
            BlockPos next = roamTarget(level);
            if (next != null) {
                emptyRoams++;
                roams++;
                roamTo = next;
                roamTicks = 0;
                return null;
            }
        }
        emptyRoams = 0;
        heading = Double.NaN;
        exhausted = true;
        return null;
    }

    /** Die naechste Stelle zum Suchen: gleich hinter dem abgesuchten Kreis, moeglichst in der bisherigen Richtung. */
    @Nullable
    private BlockPos roamTarget(ServerLevel level) {
        BlockPos me = npc.blockPosition();
        BlockPos h = npc.getHome();
        boolean limited = !npc.settings.unlimited();
        if (Double.isNaN(heading)) heading = npc.getRandom().nextDouble() * Math.PI * 2.0D;
        for (int i = 0; i < 12; i++) {
            double a = heading + (i == 0 ? 0.0D : (npc.getRandom().nextDouble() - 0.5D) * Math.min(Math.PI * 2.0D, 0.8D + i * 0.5D));
            if (limited && i >= 6) {
                // Begrenzt und am Rand angekommen: irgendwo anders im eigenen Gebiet weitersuchen
                double rr = npc.settings.radius * Math.sqrt(npc.getRandom().nextDouble());
                BlockPos p = spot(level, h.getX() + (int) (Math.cos(a) * rr), h.getZ() + (int) (Math.sin(a) * rr), me, limited);
                if (p != null) return p;
                continue;
            }
            // Gleich hinter den abgesuchten Kreis; ist es dort (noch) nicht geladen, etwas naeher
            for (int d : new int[]{ROAM_SCAN + 8, ROAM_SCAN / 2 + 4, 12}) {
                BlockPos p = spot(level, me.getX() + (int) (Math.cos(a) * d), me.getZ() + (int) (Math.sin(a) * d), me, limited);
                if (p != null) return p;
            }
        }
        return null;
    }

    @Nullable
    private BlockPos spot(ServerLevel level, int x, int z, BlockPos me, boolean limited) {
        if (limited && npc.outsideWorkArea(new BlockPos(x, me.getY(), z), 0.0D)) return null;
        if (!level.hasChunk(x >> 4, z >> 4)) return null;
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        BlockPos p = new BlockPos(x, y, z);
        if (!level.getFluidState(p.below()).isEmpty()) return null;
        heading = Math.atan2(z - me.getZ(), x - me.getX());
        return p;
    }
}
