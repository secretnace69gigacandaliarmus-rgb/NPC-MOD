package de.nacedev.npcmod.social;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;

import java.util.UUID;

/** Was ein NPC von einem anderen (Spieler oder NPC) haelt. */
public final class Relation {
    public static final float FRIEND = 35.0F;
    public static final float BEST_FRIEND = 70.0F;
    public static final float ENEMY = -35.0F;
    public static final float ARCH_ENEMY = -70.0F;

    public final UUID id;
    public String name;
    public boolean isNpc;
    /** Sympathie -100..100 */
    public float affinity;
    /** Vertrauen -100..100 */
    public float trust;
    public long firstMet;
    public long lastSeen;
    public long lastTalk;
    public int talks;

    public Relation(UUID id, String name, boolean isNpc) {
        this.id = id;
        this.name = name;
        this.isNpc = isNpc;
    }

    public void change(float dAffinity, float dTrust) {
        affinity = Mth.clamp(affinity + dAffinity, -100.0F, 100.0F);
        trust = Mth.clamp(trust + dTrust, -100.0F, 100.0F);
    }

    public boolean friend() {
        return affinity >= FRIEND && trust > -20.0F;
    }

    public boolean enemy() {
        return affinity <= ENEMY;
    }

    /** Gesamteindruck aus Sympathie und Vertrauen. */
    public float opinion() {
        return affinity * 0.7F + trust * 0.3F;
    }

    public String label() {
        if (affinity >= BEST_FRIEND && trust > 20.0F) return "bester Freund";
        if (friend()) return "Freund";
        if (affinity <= ARCH_ENEMY) return "Erzfeind";
        if (enemy()) return "Feind";
        if (affinity >= 15.0F) return "mag ich";
        if (affinity <= -15.0F) return "mag ich nicht";
        return "Bekannter";
    }

    /** Wie wichtig diese Beziehung ist (unwichtige werden zuerst vergessen). */
    public float importance(long now) {
        float age = (now - lastSeen) / 24000.0F;
        return Math.abs(affinity) + Math.abs(trust) * 0.5F + talks * 2.0F - age * 5.0F;
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putUUID("Id", id);
        t.putString("Name", name);
        t.putBoolean("Npc", isNpc);
        t.putFloat("A", affinity);
        t.putFloat("T", trust);
        t.putLong("Met", firstMet);
        t.putLong("Seen", lastSeen);
        t.putLong("Talk", lastTalk);
        t.putInt("Talks", talks);
        return t;
    }

    public static Relation load(CompoundTag t) {
        Relation r = new Relation(t.getUUID("Id"), t.getString("Name"), t.getBoolean("Npc"));
        r.affinity = t.getFloat("A");
        r.trust = t.getFloat("T");
        r.firstMet = t.getLong("Met");
        r.lastSeen = t.getLong("Seen");
        r.lastTalk = t.getLong("Talk");
        r.talks = t.getInt("Talks");
        return r;
    }
}
