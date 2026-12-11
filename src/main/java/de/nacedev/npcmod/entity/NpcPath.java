package de.nacedev.npcmod.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

/**
 * Ein selbst gesetzter Weg aus Wegpunkten.
 */
public final class NpcPath {
    public static final int MAX_POINTS = 256;

    public enum Mode {
        LOOP("Schleife"), PINGPONG("Hin und zurück"), ONCE("Einmal");

        public final String title;

        Mode(String title) {
            this.title = title;
        }
    }

    public final List<BlockPos> points = new ArrayList<>();
    public Mode mode = Mode.LOOP;
    /** Wartezeit an jedem Wegpunkt in Sekunden. */
    public int waitSeconds = 0;

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        long[] arr = new long[points.size()];
        for (int i = 0; i < arr.length; i++) arr[i] = points.get(i).asLong();
        t.put("Points", new LongArrayTag(arr));
        t.putString("Mode", mode.name());
        t.putInt("Wait", waitSeconds);
        return t;
    }

    public void load(CompoundTag t) {
        points.clear();
        if (t.contains("Points", Tag.TAG_LONG_ARRAY)) {
            for (long l : t.getLongArray("Points")) {
                if (points.size() >= MAX_POINTS) break;
                points.add(BlockPos.of(l));
            }
        }
        try {
            mode = Mode.valueOf(t.getString("Mode"));
        } catch (IllegalArgumentException e) {
            mode = Mode.LOOP;
        }
        waitSeconds = Math.max(0, Math.min(600, t.getInt("Wait")));
    }

    public void copyFrom(NpcPath o) {
        points.clear();
        points.addAll(o.points);
        mode = o.mode;
        waitSeconds = o.waitSeconds;
    }
}
