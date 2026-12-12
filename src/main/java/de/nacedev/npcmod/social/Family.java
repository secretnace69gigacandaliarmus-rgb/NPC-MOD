package de.nacedev.npcmod.social;

import de.nacedev.npcmod.NpcConfig;
import de.nacedev.npcmod.ai.WorldMind;
import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.entity.NpcJob;
import de.nacedev.npcmod.entity.NpcNames;
import de.nacedev.npcmod.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Liebe und Familie: Spieler-NPCs, die sich sehr moegen und vertrauen, verlieben sich, werden ein Paar und
 * koennen ein Kind bekommen. Das Kind erbt den Charakter (Mischung beider Eltern mit etwas Zufall) und das
 * Gehirn (Mittel beider Netze, dazu Erinnerungen der Eltern), waechst in einem Minecraft-Tag heran und
 * lernt danach selbst weiter - als Nachfolger seiner Eltern.
 */
public final class Family {
    /** So sehr muessen sich beide moegen bzw. vertrauen. */
    public static final float LOVE_AFFINITY = 70.0F;
    public static final float LOVE_TRUST = 35.0F;
    public static final long CHILD_PAUSE = 24000L * 2;
    public static final int MAX_CHILDREN = 3;

    @Nullable
    public UUID partner;
    public String partnerName = "";
    public long together;
    public final List<UUID> childIds = new ArrayList<>();
    public final List<String> children = new ArrayList<>();
    public String parents = "";
    public final List<UUID> parentIds = new ArrayList<>();
    public long lastChild = -1000000L;

    public boolean hasPartner() {
        return partner != null;
    }

    // ------------------------------------------------------------------ Verlieben

    /** Beim Nachdenken: ist da jemand, in den ich verliebt bin - und liebt er/sie mich auch? */
    static void considerLove(SocialMind m) {
        NpcEntity npc = m.npc();
        if (npc.isChild() || m.family.partner != null || !(npc.level() instanceof ServerLevel level)) return;
        Relation best = null;
        for (Relation r : m.relations.values()) {
            if (!r.isNpc || r.affinity < LOVE_AFFINITY || r.trust < LOVE_TRUST) continue;
            if (m.family.parentIds.contains(r.id) || m.family.childIds.contains(r.id)) continue;
            if (best == null || r.affinity + r.trust > best.affinity + best.trust) best = r;
        }
        if (best == null) return;
        LivingEntity e = SocialWorld.find(level, best.id);
        if (!(e instanceof NpcEntity other) || other.settings.job != NpcJob.PLAYER || other.isChild()) return;
        SocialMind om = other.mind();
        if (om.family.partner != null || om.family.parentIds.contains(m.id())) return;
        Relation back = om.get(m.id());
        if (back == null || back.affinity < LOVE_AFFINITY - 5.0F || back.trust < LOVE_TRUST - 5.0F) return;
        if (npc.distanceToSqr(other) > 32.0D * 32.0D) return;
        // Ein Paar!
        long now = level.getGameTime();
        m.family.partner = other.getUUID();
        m.family.partnerName = om.name();
        m.family.together = now;
        om.family.partner = npc.getUUID();
        om.family.partnerName = m.name();
        om.family.together = now;
        best.change(10.0F, 10.0F);
        back.change(10.0F, 10.0F);
        npc.chatNear(Conversation.pick(npc.getRandom(), new String[]{
                om.name() + ", ich habe mich in dich verliebt. Willst du mit mir zusammen sein?",
                om.name() + ", du bist mir das Wichtigste auf der Welt. Bleiben wir zusammen?"}), 48.0D);
        other.chatNear(Conversation.pick(other.getRandom(), new String[]{"Ja! Ich liebe dich auch, " + m.name() + "!",
                "Endlich fragst du! Natürlich, " + m.name() + "!"}), 48.0D);
        level.sendParticles(ParticleTypes.HEART, npc.getX(), npc.getY() + 2.0D, npc.getZ(), 6, 0.4D, 0.3D, 0.4D, 0.0D);
        level.sendParticles(ParticleTypes.HEART, other.getX(), other.getY() + 2.0D, other.getZ(), 6, 0.4D, 0.3D, 0.4D, 0.0D);
        SocialWorld.announce(level.getServer(), m.name() + " und " + om.name() + " sind jetzt ein Paar!");
        npc.reward(3.0F, "verliebt");
        other.reward(3.0F, "verliebt");
        // Wer ein Paar ist, will auch im selben Buendnis sein
        if (m.alliance() == null || om.alliance() == null || !m.alliance().id.equals(om.alliance().id)) m.allyWith(other);
    }

    /** Ist der Partner noch da (und noch Partner)? Sonst loesen. */
    @Nullable
    public static NpcEntity partnerOf(NpcEntity npc) {
        Family f = npc.mind().family;
        if (f.partner == null || !(npc.level() instanceof ServerLevel level)) return null;
        LivingEntity e = SocialWorld.find(level, f.partner);
        if (e instanceof NpcEntity p && p.isAlive()) {
            if (!npc.getUUID().equals(p.mind().family.partner)) {
                f.partner = null;
                f.partnerName = "";
                return null;
            }
            return p;
        }
        return null;
    }

    /** Duerfen die beiden gerade ein Kind bekommen? */
    public static boolean canHaveChild(NpcEntity a, @Nullable NpcEntity b) {
        if (b == null || !NpcConfig.babies() || !(a.level() instanceof ServerLevel level)) return false;
        Family fa = a.mind().family, fb = b.mind().family;
        long now = level.getGameTime();
        if (now - fa.lastChild < CHILD_PAUSE || now - fb.lastChild < CHILD_PAUSE) return false;
        if (fa.childIds.size() >= MAX_CHILDREN) return false;
        if (a.isChild() || b.isChild() || a.getHealth() < a.getMaxHealth() * 0.6F) return false;
        return countPlayerNpcs(level) < NpcConfig.maxPlayerNpcs();
    }

    private static int countPlayerNpcs(ServerLevel level) {
        int n = 0;
        for (ServerLevel l : level.getServer().getAllLevels()) {
            for (net.minecraft.world.entity.Entity e : l.getAllEntities()) {
                if (e instanceof NpcEntity npc && npc.settings.job == NpcJob.PLAYER) n++;
            }
        }
        return n;
    }

    /** Ein Kind kommt zur Welt. */
    @Nullable
    public static NpcEntity haveChild(NpcEntity mother, NpcEntity father, BlockPos at) {
        if (!(mother.level() instanceof ServerLevel level)) return null;
        NpcEntity child = ModEntities.NPC.get().create(level);
        if (child == null) return null;
        child.moveTo(at.getX() + 0.5D, at.getY(), at.getZ() + 0.5D, mother.getYRot(), 0.0F);
        child.setHome(at, mother.getYRot());
        child.settings.name = NpcNames.random(level.random);
        NpcEntity look = level.random.nextBoolean() ? mother : father;
        child.settings.skin = look.settings.skin;
        child.settings.model = look.settings.model;
        child.settings.job = NpcJob.PLAYER;
        child.settings.chat = mother.settings.chat;
        // Lebt die Familie in einem begrenzten Gebiet, gilt das auch fuer das Kind
        child.settings.area = mother.settings.area;
        child.settings.radius = mother.settings.radius;
        child.makeChild();
        SocialMind cm = child.mind();
        cm.traits = Personality.child(mother.mind().traits, father.mind().traits, level.random);
        child.aiBrain().inherit(mother.aiBrain(), father.aiBrain(), level.random);
        mother.places().tellTo(child.places(), level.getGameTime());
        father.places().tellTo(child.places(), level.getGameTime());
        long now = level.getGameTime();
        for (NpcEntity parent : new NpcEntity[]{mother, father}) {
            Family pf = parent.mind().family;
            pf.childIds.add(child.getUUID());
            pf.children.add(child.settings.name);
            pf.lastChild = now;
            Relation toChild = parent.mind().relation(child);
            toChild.change(90.0F - toChild.affinity, 80.0F - toChild.trust);
            Relation toParent = cm.relation(parent);
            toParent.change(90.0F - toParent.affinity, 80.0F - toParent.trust);
            cm.family.parentIds.add(parent.getUUID());
            parent.reward(5.0F, "Kind bekommen");
        }
        cm.family.parents = mother.mind().name() + " & " + father.mind().name();
        child.applySettings(true);
        level.addFreshEntity(child);
        // Das Kind gehoert zum Buendnis der Eltern
        AllianceData.Alliance a = mother.mind().alliance();
        MinecraftServer server = level.getServer();
        if (a != null) AllianceData.get(server).add(a, child.getUUID(), child.settings.name, false);
        WorldMind world = WorldMind.get(server);
        world.births++;
        world.setDirty();
        level.sendParticles(ParticleTypes.HEART, at.getX() + 0.5D, at.getY() + 1.5D, at.getZ() + 0.5D, 12, 0.6D, 0.4D, 0.6D, 0.0D);
        mother.chatNear("Willkommen auf der Welt, " + child.settings.name + "!", 48.0D);
        SocialWorld.announce(server, mother.mind().name() + " und " + father.mind().name() + " haben ein Kind bekommen: " + child.settings.name + "!");
        return child;
    }

    /** Das Kind ist erwachsen geworden. */
    public static void grewUp(NpcEntity npc) {
        npc.chat("Ich bin jetzt erwachsen! Zeit, mein eigenes Leben anzufangen.");
        npc.reward(2.0F, "erwachsen geworden");
    }

    // ------------------------------------------------------------------ Speichern

    CompoundTag save() {
        CompoundTag t = new CompoundTag();
        if (partner != null) t.putUUID("Partner", partner);
        t.putString("PartnerName", partnerName);
        t.putLong("Together", together);
        ListTag c = new ListTag();
        for (int i = 0; i < childIds.size(); i++) {
            CompoundTag x = new CompoundTag();
            x.putUUID("Id", childIds.get(i));
            x.putString("Name", i < children.size() ? children.get(i) : "?");
            c.add(x);
        }
        t.put("Children", c);
        t.putString("Parents", parents);
        ListTag p = new ListTag();
        for (UUID u : parentIds) {
            CompoundTag x = new CompoundTag();
            x.putUUID("Id", u);
            p.add(x);
        }
        t.put("ParentIds", p);
        t.putLong("LastChild", lastChild);
        return t;
    }

    void load(CompoundTag t) {
        partner = t.hasUUID("Partner") ? t.getUUID("Partner") : null;
        partnerName = t.getString("PartnerName");
        together = t.getLong("Together");
        childIds.clear();
        children.clear();
        for (Tag x : t.getList("Children", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            if (!c.hasUUID("Id")) continue;
            childIds.add(c.getUUID("Id"));
            children.add(c.getString("Name"));
        }
        parents = t.getString("Parents");
        parentIds.clear();
        for (Tag x : t.getList("ParentIds", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            if (c.hasUUID("Id")) parentIds.add(c.getUUID("Id"));
        }
        lastChild = t.contains("LastChild") ? t.getLong("LastChild") : -1000000L;
    }

    static ListTag names(List<String> list) {
        ListTag l = new ListTag();
        for (String s : list) l.add(StringTag.valueOf(s));
        return l;
    }
}
