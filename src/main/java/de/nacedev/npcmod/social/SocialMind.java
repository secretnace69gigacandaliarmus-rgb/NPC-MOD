package de.nacedev.npcmod.social;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.entity.job.player.PlayerJob;
import de.nacedev.npcmod.social.AllianceData.Alliance;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Das "Sozial-Gehirn" eines NPCs im Spieler-Modus. Es nimmt wahr, wer in der Naehe ist, erinnert sich an Erlebnisse,
 * bildet sich eine Meinung (Sympathie und Vertrauen) und entscheidet selbst: reden, schenken, Buendnisse schliessen,
 * sich raechen, stehlen oder verraten. Nichts davon ist fest vorgegeben - es ergibt sich aus Charakter und Erlebnissen.
 */
public final class SocialMind {
    private static final int MAX_RELATIONS = 48;
    private static final int MAX_MEMORIES = 30;
    private static final long DAY = 24000L;

    final NpcEntity npc;
    public Personality traits;
    /** Was er aus Erfahrung gelernt hat (Belohnungen, Strafen, Lehren aus dem Tod). */
    public final Experience xp = new Experience();
    /** Partner, Kinder, Eltern. */
    public final Family family = new Family();
    /** Geld fuer den Markt. */
    public int taler;
    @Nullable
    UUID lastInsulted;
    final LinkedHashMap<UUID, Relation> relations = new LinkedHashMap<>();
    final ArrayDeque<Memory> memories = new ArrayDeque<>();
    public int goodDeeds;
    public int badDeeds;
    float socialNeed = 0.6F;
    float betrayalUrge;
    long nextThink;
    long nextSocial;
    int thinkCount;

    /** Geplanter Angriff (Rache, Ueberfall, Verrat). */
    @Nullable
    UUID hostile;
    long hostileUntil;
    /** Gerade dabei, jemanden zu verteidigen. */
    @Nullable
    UUID defendAgainst;
    long defendUntil;

    /** Im Gespraech mit ... */
    @Nullable
    UUID talkPartner;
    long talkUntil;

    @Nullable
    UUID lastAttacker;
    long lastAttackedAt;
    final Map<UUID, Long> provokedBy = new HashMap<>();
    final Map<UUID, Long> attackedByMe = new HashMap<>();
    /** Wann ich zuletzt einen Angriff von ... beobachtet habe (damit nicht jeder Schlag einzeln zaehlt). */
    final Map<UUID, Long> witnessed = new HashMap<>();

    /** Offene Frage an einen Spieler (z.B. Einladung ins Buendnis). */
    @Nullable
    UUID askedPlayer;
    Conversation.Topic askedTopic;
    long askedUntil;

    /** Heimlich gestohlen (damit ein Verdacht stimmen kann). */
    @Nullable
    BlockPos stolenFrom;
    long stolenAt;
    /** Will (aus Gier oder Verrat) bei jemandem stehlen. */
    boolean planSteal;
    /** Eigene Kiste zuletzt gezaehlt. */
    int ownChestValue = -1;
    @Nullable
    BlockPos ownChest;
    /** Schon zum Buendnis umgezogen? */
    @Nullable
    UUID settledWith;

    /** Nur fuer Tests: denkt viel schneller. */
    public boolean debugFast;

    public SocialMind(NpcEntity npc) {
        this.npc = npc;
        this.traits = Personality.random(npc.getRandom());
    }

    // ------------------------------------------------------------------ Grundlagen

    long now() {
        return npc.level().getGameTime();
    }

    int speed() {
        return debugFast ? 6 : 1;
    }

    @Nullable
    MinecraftServer server() {
        return npc.level().getServer();
    }

    public String name() {
        return npc.settings.name;
    }

    public UUID id() {
        return npc.getUUID();
    }

    public NpcEntity npc() {
        return npc;
    }

    @Nullable
    public Relation get(UUID id) {
        return relations.get(id);
    }

    public Relation relation(LivingEntity e) {
        Relation r = relation(e.getUUID(), SocialWorld.nameOf(e), e instanceof NpcEntity);
        r.name = SocialWorld.nameOf(e);
        return r;
    }

    public Relation relation(UUID id, String name, boolean isNpc) {
        Relation r = relations.get(id);
        if (r != null) return r;
        r = new Relation(id, name, isNpc);
        long now = npc.level() == null ? 0L : now();
        r.firstMet = now;
        r.lastSeen = now;
        // Erster Eindruck: aehnliche Charaktere moegen sich eher
        if (npc.level() instanceof ServerLevel level) {
            LivingEntity e = SocialWorld.find(level, id);
            SocialMind other = SocialWorld.mind(e);
            if (other != null) r.affinity = (traits.compatibility(other.traits) - 0.55F) * 30.0F;
        }
        relations.put(id, r);
        if (relations.size() > MAX_RELATIONS) forgetLeastImportant(now);
        return r;
    }

    private void forgetLeastImportant(long now) {
        relations.values().stream().filter(r -> !isAlly(r.id)).min(Comparator.comparingDouble(r -> r.importance(now)))
                .ifPresent(r -> relations.remove(r.id));
    }

    public float opinion(UUID id) {
        Relation r = relations.get(id);
        return r == null ? 0.0F : r.opinion();
    }

    void remember(Memory.Kind kind, UUID who, String whoName, @Nullable UUID other, String otherName) {
        long now = now();
        for (Memory m : memories) {
            if (m.kind == kind && m.who.equals(who) && now - m.time < 600L) return;
        }
        memories.addLast(new Memory(kind, who, whoName, other, otherName, now));
        while (memories.size() > MAX_MEMORIES) memories.pollFirst();
    }

    boolean remembers(Memory.Kind kind, UUID who, long within) {
        long now = now();
        for (Memory m : memories) if (m.kind == kind && m.who.equals(who) && now - m.time <= within) return true;
        return false;
    }

    @Nullable
    Memory strongestMemoryAbout(UUID who) {
        Memory best = null;
        for (Memory m : memories) {
            if (!m.who.equals(who)) continue;
            if (best == null || weight(m.kind) > weight(best.kind)) best = m;
        }
        return best;
    }

    private static int weight(Memory.Kind k) {
        return switch (k) {
            case KILLED_ME, BETRAYED_ME -> 10;
            case STOLE_FROM_ME, SAW_KILL -> 8;
            case HURT_ME, SAW_THEFT -> 6;
            case SAW_ATTACK, ACCUSED_ME, INSULTED_ME -> 4;
            case HELPED_ME, GIFT_TO_ME -> 5;
            default -> 1;
        };
    }

    // ------------------------------------------------------------------ Lernen

    /** Belohnung/Strafe: verstaerkt oder schwaecht die Entscheidungen der letzten Zeit. */
    public void reward(float r, @Nullable Experience.Action direct) {
        xp.reward(r, now(), direct);
    }

    public void did(Experience.Action a) {
        xp.used(a, now());
    }

    /** Der Charakter veraendert sich langsam durch Erlebnisse. */
    void drift(int trait, float delta) {
        float[] v = traits.values();
        v[trait] = Mth.clamp(v[trait] + delta, 0.02F, 0.98F);
        traits.set(v);
    }

    /** Nach dem Tod: Was ist passiert, und was mache ich naechstes Mal anders? */
    public void analyzeDeath(net.minecraft.world.damagesource.DamageSource src) {
        net.minecraft.world.entity.Entity attacker = src.getEntity();
        Experience.Cause cause;
        if (src.is(net.minecraft.world.damagesource.DamageTypes.FELL_OUT_OF_WORLD)) cause = Experience.Cause.VOID;
        else if (src.is(net.minecraft.tags.DamageTypeTags.IS_FALL)) cause = Experience.Cause.FALL;
        else if (src.is(net.minecraft.world.damagesource.DamageTypes.LAVA) || npc.isInLava()) cause = Experience.Cause.LAVA;
        else if (src.is(net.minecraft.tags.DamageTypeTags.IS_FIRE)) cause = Experience.Cause.FIRE;
        else if (src.is(net.minecraft.tags.DamageTypeTags.IS_DROWNING)) cause = Experience.Cause.DROWN;
        else if (src.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION)) cause = Experience.Cause.EXPLOSION;
        else if (attacker != null && SocialWorld.isPerson(attacker)) cause = Experience.Cause.PERSON;
        else if (attacker instanceof net.minecraft.world.entity.Mob) cause = Experience.Cause.MONSTER;
        else if (src.is(net.minecraft.world.damagesource.DamageTypes.IN_WALL)) cause = Experience.Cause.SUFFOCATE;
        else if (src.is(net.minecraft.world.damagesource.DamageTypes.STARVE)) cause = Experience.Cause.STARVE;
        else cause = Experience.Cause.OTHER;
        xp.deaths[cause.ordinal()]++;
        int n = xp.deaths(cause);
        boolean night = npc.level().isNight();
        String what;
        String lesson;
        switch (cause) {
            case FALL, VOID -> {
                xp.cautionFall = Math.min(1.0F, xp.cautionFall + 0.35F);
                what = cause == Experience.Cause.VOID ? "in die Leere gefallen" : "zu tief gefallen";
                lesson = "Nicht tiefer als " + (int) Math.floor(xp.allowedDrop()) + " Blöcke springen" + (xp.cautionFall >= 0.5F ? " und keine Brücken über Abgründe bauen." : ".");
            }
            case LAVA, FIRE -> {
                xp.cautionLava = Math.min(1.0F, xp.cautionLava + 0.4F);
                what = cause == Experience.Cause.LAVA ? "in Lava gestorben" : "verbrannt";
                lesson = "Abstand zu Lava halten und einen Wassereimer dabeihaben.";
            }
            case DROWN -> {
                xp.cautionWater = Math.min(1.0F, xp.cautionWater + 0.4F);
                what = "ertrunken";
                lesson = "Tiefes Wasser meiden.";
            }
            case EXPLOSION -> {
                xp.cautionCreeper = Math.min(1.0F, xp.cautionCreeper + 0.4F);
                what = attacker instanceof net.minecraft.world.entity.monster.Creeper ? "von einem Creeper in die Luft gesprengt worden" : "bei einer Explosion gestorben";
                lesson = "Vor Creepern viel früher weglaufen.";
            }
            case MONSTER -> {
                String mob = attacker != null ? attacker.getName().getString() : "einem Monster";
                what = "von " + mob + " getötet worden" + (night ? " (nachts)" : "");
                if (night) {
                    xp.cautionNight = Math.min(1.0F, xp.cautionNight + 0.35F);
                    lesson = "Nachts im Haus bleiben statt draußen herumzulaufen.";
                } else {
                    xp.fleeHealth = Math.min(0.6F, xp.fleeHealth + 0.1F);
                    lesson = "Mich früher zurückziehen, wenn ich schwer verletzt bin.";
                }
            }
            case PERSON -> {
                String who = SocialWorld.nameOf(attacker);
                xp.fightsLost++;
                xp.fleeHealth = Math.min(0.6F, xp.fleeHealth + 0.08F);
                drift(6, -0.02F);
                what = "von " + who + " besiegt worden";
                lesson = "Gegen " + who + " nur kämpfen, wenn ich mindestens so gut ausgerüstet bin.";
            }
            case SUFFOCATE -> {
                what = "erstickt";
                lesson = "Beim Graben auf herabfallenden Kies und Sand achten.";
            }
            case STARVE -> {
                xp.eatAt = Math.min(0.9F, xp.eatAt + 0.15F);
                what = "verhungert";
                lesson = "Immer genug Essen dabeihaben und früher essen.";
            }
            default -> {
                what = "gestorben";
                lesson = "Besser aufpassen - ich weiß nicht genau, was passiert ist.";
            }
        }
        // Hatte ich Essen dabei und war trotzdem zu lange verletzt? Dann frueher essen.
        if (cause != Experience.Cause.STARVE && npc.getInventory().hasAnyMatching(st -> st.getItem().isEdible())) {
            xp.eatAt = Math.min(0.85F, xp.eatAt + 0.05F);
        }
        xp.lastDeath = cause.title + ": " + what;
        xp.learn(lesson);
        drift(6, -0.01F);
        reward(-1.0F, null);
        npc.chat("Ich bin " + what + (n > 1 ? " (schon " + n + " Mal)" : "") + ". Gelernt: " + lesson);
    }

    // ------------------------------------------------------------------ Buendnis

    @Nullable
    public Alliance alliance() {
        MinecraftServer s = server();
        return s == null ? null : AllianceData.get(s).of(id());
    }

    public boolean isAlly(UUID other) {
        Alliance a = alliance();
        return a != null && !other.equals(id()) && a.has(other);
    }

    public boolean atWarWith(LivingEntity e) {
        MinecraftServer s = server();
        if (s == null) return false;
        AllianceData d = AllianceData.get(s);
        Alliance mine = d.of(id());
        Alliance theirs = d.of(e.getUUID());
        return mine != null && theirs != null && mine != theirs && mine.atWar(theirs.id);
    }

    public boolean isFriendOrAlly(UUID other) {
        Relation r = relations.get(other);
        return isAlly(other) || r != null && r.friend();
    }

    // ------------------------------------------------------------------ Gespraech

    public boolean inConversation() {
        return talkPartner != null && now() < talkUntil;
    }

    public void beginTalk(LivingEntity partner, int ticks) {
        talkPartner = partner.getUUID();
        talkUntil = now() + ticks;
    }

    public void endTalk() {
        talkPartner = null;
        talkUntil = 0L;
    }

    /** Wirkung eines freundlichen Gespraechs auf meine Meinung von {@code other}. */
    void talkEffect(LivingEntity other) {
        Relation r = relation(other);
        SocialMind om = SocialWorld.mind(other);
        float compat = om != null ? traits.compatibility(om.traits) : 0.6F;
        float d = 2.0F + (compat - 0.55F) * 14.0F + traits.sociability * 2.0F;
        float trustGain = (1.5F + 1.5F * traits.kindness) * xp.trustFactor;
        UUID oid = other.getUUID();
        if (remembers(Memory.Kind.STOLE_FROM_ME, oid, DAY) || remembers(Memory.Kind.BETRAYED_ME, oid, DAY) || remembers(Memory.Kind.KILLED_ME, oid, DAY)) {
            // Nach Diebstahl, Verrat oder Mord hilft kein nettes Geplauder
            d = Math.min(d, 0.5F);
            trustGain = 0.0F;
        }
        r.change(d, trustGain);
        r.talks++;
        r.lastTalk = now();
        socialNeed = Math.max(0.0F, socialNeed - 0.5F);
        if (d > 3.0F) remember(Memory.Kind.NICE_TALK, other.getUUID(), SocialWorld.nameOf(other), null, "");
        // Wer sich gut versteht, erzaehlt sich gegenseitig, was er gelernt hat und wo es was gibt
        if (d > 1.0F && r.trust > 0.0F && other instanceof NpcEntity o && o.isPlayerMode() && npc.isPlayerMode()) {
            int lessons = o.aiBrain().teach(npc.aiBrain(), 6 + (int) (traits.sociability * 6), npc.getRandom());
            int places = o.places().tellTo(npc.places(), now());
            if (lessons + places > 0) npc.reward(0.05F * lessons + 0.2F * Math.min(places, 5), places > 0 ? "neue Orte erfahren" : null);
        }
    }

    /** Ein Spieler hat sich mit mir unterhalten (hoechstens einmal pro halber Minute zaehlt das). */
    public void noteChat(Player player) {
        Relation r = relation(player);
        if (now() - r.lastTalk > 600L) talkEffect(player);
    }

    public void ask(Player player, Conversation.Topic topic) {
        askedPlayer = player.getUUID();
        askedTopic = topic;
        askedUntil = now() + 1200L;
    }

    @Nullable
    public Conversation.Topic pendingQuestionFor(Player player) {
        if (askedPlayer != null && askedPlayer.equals(player.getUUID()) && now() < askedUntil) return askedTopic;
        return null;
    }

    public void clearQuestion() {
        askedPlayer = null;
        askedTopic = null;
    }

    // ------------------------------------------------------------------ Ereignisse

    /** Jemand hat mich verletzt. */
    public void onHurtBy(LivingEntity attacker, float amount) {
        if (!SocialWorld.isPerson(attacker)) return;
        long now = now();
        endTalk();
        Relation r = relation(attacker);
        boolean retaliation = recently(attackedByMe, attacker.getUUID(), 300L);
        boolean war = atWarWith(attacker);
        boolean wasClose = isAlly(attacker.getUUID()) || r.friend();
        float anger = (8.0F + amount * 2.5F) * (1.15F - traits.kindness * 0.4F);
        if (retaliation || war) anger *= 0.4F;
        if (attacker.getUUID().equals(lastAttacker) && now - lastAttackedAt < 40L) anger *= 0.5F;
        r.change(-anger, retaliation ? -3.0F : -8.0F);
        lastAttacker = attacker.getUUID();
        lastAttackedAt = now;
        boolean firstHit = !recently(provokedBy, attacker.getUUID(), 200L);
        provokedBy.put(attacker.getUUID(), now);
        remember(Memory.Kind.HURT_ME, attacker.getUUID(), r.name, null, "");
        if (attacker.getUUID().equals(lastInsulted) && xp.usedRecently(Experience.Action.INSULT, now, 1200L)) {
            // Beleidigt und dafuer verpruegelt: lohnt sich nicht
            reward(-0.4F, Experience.Action.INSULT);
            lastInsulted = null;
        }
        if (firstHit && wasClose && !retaliation && !war) {
            // Ein Freund oder Verbuendeter greift mich an: das ist Verrat
            reward(-0.5F, null);
            xp.trustFactor = Math.max(0.3F, xp.trustFactor * 0.85F);
            r.change(-30.0F, -40.0F);
            remember(Memory.Kind.BETRAYED_ME, attacker.getUUID(), r.name, null, "");
            shout("Verrat! " + r.name + " greift mich an!", attacker.getUUID(), r.name, -80.0F);
        }
    }

    /** Ich habe jemanden getroffen. */
    public void onAttacked(LivingEntity victim) {
        if (!SocialWorld.isPerson(victim)) return;
        long now = now();
        boolean first = !recently(attackedByMe, victim.getUUID(), 300L);
        attackedByMe.put(victim.getUUID(), now);
        if (first && !wasProvokedBy(victim) && !atWarWith(victim)) {
            badDeeds++;
            if (isAlly(victim.getUUID())) remember(Memory.Kind.I_BETRAYED, victim.getUUID(), SocialWorld.nameOf(victim), null, "");
        }
    }

    public boolean hasAttacked(UUID other) {
        return recently(attackedByMe, other, 600L);
    }

    public boolean lastAttackerIs(UUID who) {
        return who.equals(lastAttacker) && now() - lastAttackedAt < 100L;
    }

    public void giveUpTheft() {
        planSteal = false;
        nextSocial = now() + (debugFast ? 100L : 2400L);
    }

    public void wantCompany() {
        socialNeed = Math.max(socialNeed, 1.2F);
    }

    public void socialCooldown() {
        nextSocial = now() + (debugFast ? 40L : 900L);
    }

    /** Nur fuer Tests. */
    public boolean debugNoSocial;

    public void debugTraits(float... v) {
        traits.set(v);
    }

    public void debugNeed(float v) {
        socialNeed = v;
    }

    public float debugUrge() {
        return betrayalUrge;
    }

    public boolean wasProvokedBy(LivingEntity other) {
        return recently(provokedBy, other.getUUID(), 600L);
    }

    public void onKilledBy(LivingEntity killer) {
        if (!SocialWorld.isPerson(killer)) return;
        Relation r = relation(killer);
        boolean deserved = recently(attackedByMe, killer.getUUID(), 600L);
        r.change(deserved ? -15.0F : -35.0F, deserved ? -10.0F : -30.0F);
        remember(Memory.Kind.KILLED_ME, killer.getUUID(), r.name, null, "");
    }

    public void onKilled(LivingEntity victim) {
        if (!SocialWorld.isPerson(victim)) return;
        remember(Memory.Kind.I_KILLED, victim.getUUID(), SocialWorld.nameOf(victim), null, "");
        xp.fightsWon++;
        drift(6, 0.02F);
        boolean planned = hostile != null && hostile.equals(victim.getUUID());
        boolean provoked = wasProvokedBy(victim) || atWarWith(victim);
        reward(0.6F, planned && provoked ? Experience.Action.REVENGE : !provoked ? Experience.Action.VILLAINY : Experience.Action.FIGHT);
        if (planned) hostile = null;
    }

    /** Ich habe gesehen, wie jemand angegriffen (oder getoetet) wurde. */
    public void witnessAttack(LivingEntity attacker, LivingEntity victim, boolean killed, boolean provoked) {
        if (attacker == npc || victim == npc) return;
        long now = now();
        Long last = witnessed.get(attacker.getUUID());
        if (!killed && last != null && now - last < 100L) return;
        witnessed.put(attacker.getUUID(), now);
        Relation ra = relation(attacker);
        Relation rv = relation(victim);
        float sev = killed ? 2.2F : 1.0F;
        if (provoked) {
            // Wer hat angefangen? Ich halte zu dem, den ich lieber mag
            if (rv.affinity > ra.affinity + 10.0F) ra.change(-2.0F * sev, 0.0F);
        } else if (rv.enemy()) {
            ra.change(3.0F * sev, 1.0F);
        } else {
            float d = (3.0F + 7.0F * traits.kindness) * sev;
            if (rv.friend() || isAlly(victim.getUUID())) d += 12.0F * sev;
            ra.change(-d, -d * 0.6F);
        }
        remember(killed ? Memory.Kind.SAW_KILL : Memory.Kind.SAW_ATTACK, attacker.getUUID(), ra.name, victim.getUUID(), rv.name);
    }

    public void onGift(LivingEntity giver, int value) {
        reward(Math.min(0.5F, 0.05F + value * 0.04F), null);
        Relation r = relation(giver);
        r.change(Math.min(30.0F, 3.0F + value * (0.6F + traits.greed)), Math.min(15.0F, 2.0F + value * 0.3F));
        remember(Memory.Kind.GIFT_TO_ME, giver.getUUID(), r.name, null, "");
    }

    public void witnessGift(LivingEntity giver, LivingEntity receiver) {
        if (giver == npc || receiver == npc) return;
        relation(giver).change(2.0F + 3.0F * traits.kindness, 2.0F);
        remember(Memory.Kind.SAW_GIFT, giver.getUUID(), SocialWorld.nameOf(giver), receiver.getUUID(), SocialWorld.nameOf(receiver));
    }

    public void witnessTheft(LivingEntity thief, @Nullable UUID owner, String ownerName) {
        if (thief == npc) return;
        Relation r = relation(thief);
        boolean mine = owner != null && owner.equals(id());
        boolean friendsStuff = owner != null && isFriendOrAlly(owner);
        r.change(mine ? -30.0F : friendsStuff ? -20.0F : -8.0F - 8.0F * traits.honesty, mine ? -45.0F : -25.0F);
        remember(mine ? Memory.Kind.STOLE_FROM_ME : Memory.Kind.SAW_THEFT, thief.getUUID(), r.name, owner, ownerName);
        if (mine || friendsStuff) shout(r.name + " ist ein Dieb! Ich hab's gesehen!", thief.getUUID(), r.name, -60.0F);
    }

    /** Jemand erzaehlt mir etwas ueber eine dritte Person. */
    public void hearGossip(LivingEntity speaker, UUID about, String aboutName, float opinion) {
        if (speaker == npc) return;
        if (about.equals(id())) {
            // Ueber mich wird geredet
            relation(speaker).change(opinion < 0 ? -6.0F : 3.0F, opinion < 0 ? -4.0F : 1.0F);
            return;
        }
        Relation rs = relation(speaker);
        float credibility = Mth.clamp((rs.trust + 40.0F) / 120.0F, 0.05F, 1.0F);
        Relation ra = relation(about, aboutName, relations.containsKey(about) ? relations.get(about).isNpc : true);
        float own = Math.min(80.0F, Math.abs(ra.affinity));
        float w = 0.3F * credibility * (1.0F - own / 120.0F);
        ra.change(opinion * w, opinion * w * 0.6F);
        remember(Memory.Kind.HEARD, speaker.getUUID(), rs.name, about, aboutName);
    }

    public void onHelped(LivingEntity helper) {
        if (helper == npc) return;
        reward(0.3F, Experience.Action.ALLIANCE);
        Relation r = relation(helper);
        r.change(12.0F, 8.0F);
        remember(Memory.Kind.HELPED_ME, helper.getUUID(), r.name, null, "");
    }

    public enum Words { INSULT, COMPLIMENT, APOLOGY, THREAT, FRIENDLY }

    /** Was jemand zu mir gesagt hat. */
    public void onWords(LivingEntity speaker, Words w) {
        Relation r = relation(speaker);
        switch (w) {
            case INSULT -> {
                r.change(-(5.0F + 7.0F * (1.0F - traits.kindness)), -2.0F);
                remember(Memory.Kind.INSULTED_ME, speaker.getUUID(), r.name, null, "");
                if (traits.aggression >= 0.7F && r.affinity <= -45.0F) planAttack(speaker, 600);
            }
            case COMPLIMENT -> r.change(3.0F + 3.0F * traits.sociability, 1.0F);
            case APOLOGY -> {
                if (r.affinity < 0.0F && traits.kindness > 0.25F) r.change(4.0F + 10.0F * traits.kindness, 3.0F + 5.0F * traits.kindness);
            }
            case THREAT -> {
                r.change(-10.0F, -6.0F);
                if (traits.courage >= 0.6F && traits.aggression >= 0.5F) planAttack(speaker, 600);
            }
            case FRIENDLY -> talkEffect(speaker);
        }
    }

    /** Laut rufen: alle in Hoerweite bekommen es mit (und glauben es mehr oder weniger). */
    public void shout(String text, UUID about, String aboutName, float opinion) {
        npc.chatNear(text, 48.0D);
        for (SocialMind m : SocialWorld.listeners(npc, 32.0D)) m.hearGossip(npc, about, aboutName, opinion);
    }

    public void planAttack(LivingEntity target, int ticks) {
        if (target == npc) return;
        hostile = target.getUUID();
        hostileUntil = now() + ticks;
    }

    // ------------------------------------------------------------------ Kampf

    /** Darf/will ich dieses Wesen gerade angreifen? */
    public boolean isHostileTo(LivingEntity e) {
        long now = now();
        if (hostile != null && hostile.equals(e.getUUID()) && now < hostileUntil) return true;
        if (defendAgainst != null && defendAgainst.equals(e.getUUID()) && now < defendUntil) return true;
        return atWarWith(e);
    }

    /** Wen ich von mir aus angreife (Rache, Verteidigung von Freunden, Krieg). */
    @Nullable
    public LivingEntity pickTarget() {
        if (!(npc.level() instanceof ServerLevel level)) return null;
        long now = now();
        if (hostile != null && now < hostileUntil) {
            LivingEntity h = SocialWorld.find(level, hostile);
            if (h != null && h.distanceToSqr(npc) < 32 * 32 && npc.canAttack(h)) return h;
        }
        // Freunde und Verbuendete verteidigen
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, npc.getBoundingBox().inflate(16.0D), SocialWorld::isPerson)) {
            if (e == npc || !isFriendOrAlly(e.getUUID())) continue;
            UUID att = attackerOf(e, now);
            if (att == null || att.equals(id())) continue;
            LivingEntity a = SocialWorld.find(level, att);
            if (a == null || a == npc || isAlly(att) || a.distanceToSqr(npc) > 20 * 20) continue;
            if (opinion(att) >= opinion(e.getUUID())) continue;
            if (!SocialWorld.isPerson(a) && !(a instanceof net.minecraft.world.entity.monster.Enemy)) continue;
            defendAgainst = att;
            defendUntil = now + 200L;
            if (npc.canAttack(a)) return a;
        }
        // Krieg: Feinde in der Naehe angreifen (wer mutig genug ist)
        if (traits.courage >= 0.35F - 0.1F * xp.value(Experience.Action.FIGHT) && npc.getHealth() > npc.getMaxHealth() * Math.max(0.4F, xp.fleeHealth + 0.1F)) {
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, npc.getBoundingBox().inflate(12.0D), SocialWorld::isPerson)) {
                if (e != npc && atWarWith(e) && npc.hasLineOfSight(e) && npc.canAttack(e)) {
                    did(Experience.Action.FIGHT);
                    return e;
                }
            }
        }
        return null;
    }

    @Nullable
    private static UUID attackerOf(LivingEntity e, long now) {
        SocialMind m = SocialWorld.mind(e);
        if (m != null) return m.lastAttacker != null && now - m.lastAttackedAt < 100L ? m.lastAttacker : null;
        LivingEntity last = e.getLastHurtByMob();
        if (last != null && e.tickCount - e.getLastHurtByMobTimestamp() < 100) return last.getUUID();
        return null;
    }

    // ------------------------------------------------------------------ Denken

    public void tick() {
        long now = now();
        if (talkPartner != null) {
            if (now >= talkUntil) {
                endTalk();
            } else if (npc.level() instanceof ServerLevel level) {
                LivingEntity p = SocialWorld.find(level, talkPartner);
                if (p == null || p.distanceToSqr(npc) > 100.0D) {
                    endTalk();
                } else {
                    npc.getNavigation().stop();
                    npc.getLookControl().setLookAt(p, 30.0F, 30.0F);
                }
            }
        }
        if (now >= nextThink) {
            nextThink = now + (debugFast ? 20 : 160 + npc.getRandom().nextInt(80));
            try {
                think();
            } catch (RuntimeException e) {
                de.nacedev.npcmod.NpcMod.LOGGER.warn("Fehler im Sozialverhalten von {}", name(), e);
            }
        }
    }

    void think() {
        thinkCount++;
        perceive();
        decay();
        socialNeed = Math.min(2.5F, socialNeed + (0.03F + 0.09F * traits.sociability) * speed() * (float) Math.sqrt(xp.bias(Experience.Action.TALK)));
        xp.decay();

        // Unentdeckter Diebstahl: fuer Gierige hat es sich gelohnt, Ehrliche plagt das Gewissen
        if (stolenFrom != null && now() - stolenAt > DAY) {
            reward((traits.greed - traits.honesty) * 0.6F, Experience.Action.STEAL);
            stolenFrom = null;
        }
        long now = now();
        if (hostile != null && now >= hostileUntil) hostile = null;
        provokedBy.values().removeIf(t -> now - t > DAY);
        witnessed.values().removeIf(t -> now - t > 1200L);
        attackedByMe.values().removeIf(t -> now - t > DAY);
        Alliance a = alliance();
        if (a != null) {
            a.members.put(id(), name());
            if (id().equals(a.leader)) leaderDuties(a);
            else memberDuties(a);
        }
        checkOwnChest();
        considerRevenge();
        considerVillainy();
        Family.considerLove(this);
    }

    private void perceive() {
        if (!(npc.level() instanceof ServerLevel level)) return;
        long now = now();
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, npc.getBoundingBox().inflate(16.0D), SocialWorld::isPerson)) {
            if (e == npc) continue;
            Relation r = relation(e);
            r.lastSeen = now;
            // Gemeinsamer Alltag mit Verbuendeten schweisst zusammen
            if (isAlly(e.getUUID())) r.change(0.4F * speed(), 0.3F * speed());
        }
    }

    private long lastDecay;

    private void decay() {
        long now = now();
        // Zeitbasiert (auch im schnellen Testmodus vergeht Groll nur mit der Zeit)
        float dt = lastDecay == 0L ? 1.0F : Mth.clamp((now - lastDecay) / 200.0F, 0.0F, 30.0F);
        lastDecay = now;
        float forgive = (0.15F + 0.6F * traits.kindness) * dt;
        for (Relation r : relations.values()) {
            boolean grudge = remembers(Memory.Kind.KILLED_ME, r.id, DAY) || remembers(Memory.Kind.BETRAYED_ME, r.id, DAY)
                    || remembers(Memory.Kind.STOLE_FROM_ME, r.id, DAY);
            float f = grudge ? forgive * 0.25F : forgive;
            if (r.affinity < 0.0F) r.affinity = Math.min(0.0F, r.affinity + f);
            if (r.trust < 0.0F) r.trust = Math.min(0.0F, r.trust + f * 0.5F);
            if (r.affinity > 20.0F && now - r.lastSeen > DAY) r.affinity -= 0.2F * dt;
        }
        Iterator<Memory> it = memories.iterator();
        while (it.hasNext()) if (now - it.next().time > DAY * 3) it.remove();
    }

    /** Wer mich schwer verletzt hat, bekommt es zurueck - wenn ich mich traue. */
    private void considerRevenge() {
        if (hostile != null || !(npc.level() instanceof ServerLevel level)) return;
        if (npc.getHealth() < npc.getMaxHealth() * 0.6F) return;
        float drive = traits.aggression * 0.6F + traits.courage * 0.4F - traits.kindness * 0.3F + 0.15F * xp.value(Experience.Action.REVENGE);
        if (drive < 0.3F) return;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, npc.getBoundingBox().inflate(24.0D), SocialWorld::isPerson)) {
            if (e == npc || e instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
            Relation r = relations.get(e.getUUID());
            if (r == null) continue;
            boolean wronged = remembers(Memory.Kind.KILLED_ME, r.id, DAY) || remembers(Memory.Kind.BETRAYED_ME, r.id, DAY);
            if (r.affinity <= -55.0F || wronged && r.affinity < -20.0F) {
                // Gelernt: gegen Staerkere erst kaempfen, wenn ich mindestens so gut geruestet bin
                if (xp.fightsLost > 0 && e.getArmorValue() > npc.getArmorValue() + 1) continue;
                planAttack(e, 1200);
                did(Experience.Action.REVENGE);
                npc.chatNear(Conversation.pick(npc.getRandom(), new String[]{
                        "Jetzt bist du dran, " + r.name + "!", r.name + ", das zahle ich dir heim!", "Das vergesse ich dir nicht, " + r.name + "!"}), 48.0D);
                return;
            }
        }
    }

    /** Boeswillige Charaktere ueberfallen manchmal Schwaechere - ganz ohne Grund. */
    private void considerVillainy() {
        if (hostile != null || !(npc.level() instanceof ServerLevel level)) return;
        if (traits.aggression < 0.72F || traits.kindness > 0.3F || traits.greed < 0.45F) return;
        if (npc.getRandom().nextFloat() > (debugFast ? 0.33F : 0.07F) * xp.bias(Experience.Action.VILLAINY)) return;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, npc.getBoundingBox().inflate(16.0D), SocialWorld::isPerson)) {
            if (e == npc || isFriendOrAlly(e.getUUID()) || e instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
            if (e.getHealth() >= npc.getHealth() || opinion(e.getUUID()) > 10.0F) continue;
            planAttack(e, 600);
            did(Experience.Action.VILLAINY);
            npc.chatNear("Her mit deinen Sachen, " + SocialWorld.nameOf(e) + "!", 48.0D);
            return;
        }
    }

    // ------------------------------------------------------------------ Kiste (Diebstahl bemerken)

    /** Merkt sich, was in der eigenen Kiste liegt, und bemerkt, wenn etwas fehlt. */
    private void checkOwnChest() {
        if (!(npc.level() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) return;
        if (!(npc.npcBrain().job() instanceof PlayerJob pj)) return;
        BlockPos chest = pj.chestPos();
        if (chest == null || !level.isLoaded(chest)) return;
        if (!chest.equals(ownChest)) {
            ownChest = chest;
            ownChestValue = -1;
        }
        if (npc.distanceToSqr(chest.getX() + 0.5D, chest.getY(), chest.getZ() + 0.5D) > 48 * 48) return;
        Container c = de.nacedev.npcmod.util.Storage.containerAt(level, chest);
        if (c == null) return;
        int v = SocialWorld.value(c);
        if (ownChestValue >= 0 && v < ownChestValue - 4) noticeTheft(chest);
        ownChestValue = v;
    }

    /** Nach eigenem Ein- oder Ausraeumen: neuen Stand merken. */
    public void recordOwnChest() {
        ownChestValue = -1;
        checkOwnChest();
    }

    private void noticeTheft(BlockPos chest) {
        if (!(npc.level() instanceof ServerLevel level)) return;
        long now = now();
        Alliance a = alliance();
        // Verdacht: wem ich am wenigsten traue (unter denen, die in letzter Zeit da waren)
        Relation suspect = null;
        for (Relation r : relations.values()) {
            if (now - r.lastSeen > DAY) continue;
            if (suspect == null || r.trust + r.affinity * 0.5F < suspect.trust + suspect.affinity * 0.5F) suspect = r;
        }
        if (suspect == null) {
            npc.chatNear("Jemand hat aus meiner Kiste gestohlen! Wer war das?", 48.0D);
            return;
        }
        LivingEntity s = SocialWorld.find(level, suspect.id);
        SocialMind sm = SocialWorld.mind(s);
        boolean guilty = sm != null && chest.equals(sm.stolenFrom) && now - sm.stolenAt < DAY;
        if (guilty) {
            suspect.change(-40.0F, -60.0F);
            // Wer nachweislich bestohlen wurde, sieht im Dieb danach einen Feind – egal wie gut man sich vorher verstand
            if (suspect.affinity > Relation.ENEMY - 5.0F) suspect.change(Relation.ENEMY - 5.0F - suspect.affinity, 0.0F);
            remember(Memory.Kind.STOLE_FROM_ME, suspect.id, suspect.name, null, "");
            shout(suspect.name + " hat mich bestohlen! Ich weiß es genau!", suspect.id, suspect.name, -70.0F);
            sm.caughtStealing();
            if (a != null && a.has(suspect.id) && id().equals(a.leader)) {
                expel(a, suspect.id, suspect.name, suspect.name + " hat aus der Kiste des " + a.name + " gestohlen und wurde verbannt!");
            }
            sm.stolenFrom = null;
        } else {
            suspect.change(-8.0F, -12.0F);
            npc.chatNear(suspect.name + ", hast du aus meiner Kiste gestohlen?!", 48.0D);
            if (sm != null) {
                Relation back = sm.relation(npc);
                back.change(-15.0F, -10.0F);
                sm.remember(Memory.Kind.ACCUSED_ME, id(), name(), null, "");
                sm.npc.chatNear(Conversation.pick(sm.npc.getRandom(), new String[]{
                        "Was? Ich war das nicht, " + name() + "!", "Wie kannst du mir sowas unterstellen?", "Ich schwöre, ich war es nicht!"}), 48.0D);
            }
        }
    }

    // ------------------------------------------------------------------ Buendnis-Leben

    private void leaderDuties(Alliance a) {
        MinecraftServer server = server();
        if (server == null) return;
        AllianceData data = AllianceData.get(server);
        if (npc.npcBrain().job() instanceof PlayerJob pj && npc.level().dimension() == Level.OVERWORLD) {
            BlockPos base = pj.basePos();
            if (!base.equals(a.base)) {
                a.base = base;
                data.setDirty();
            }
            BlockPos chest = pj.chestPos();
            if (chest != null && !chest.equals(a.chest)) {
                a.chest = chest;
                data.setDirty();
            }
        }
        // Mitglieder, die ich nicht mehr ertrage, fliegen raus
        for (Map.Entry<UUID, String> m : new ArrayList<>(a.members.entrySet())) {
            if (m.getKey().equals(id())) continue;
            Relation r = relations.get(m.getKey());
            if (r != null && r.opinion() <= -45.0F) {
                expel(a, m.getKey(), m.getValue(), m.getValue() + " wurde aus dem " + a.name + " geworfen.");
                return;
            }
        }
        // Krieg und Frieden mit anderen Buendnissen - je nachdem, was ich von deren Mitgliedern halte
        long now = now();
        for (Alliance other : data.list()) {
            if (other == a) continue;
            float sum = 0.0F;
            int known = 0;
            for (UUID m : other.members.keySet()) {
                Relation r = relations.get(m);
                if (r != null) {
                    sum += r.opinion();
                    known++;
                }
            }
            if (known == 0) continue;
            float stance = sum / known;
            if (!a.atWar(other.id) && stance <= -35.0F && traits.aggression >= 0.35F) {
                data.declareWar(a, other, now);
                SocialWorld.announce(server, a.name + " erklärt dem " + other.name + " den Krieg! (Anführer: " + name() + ")");
                remember(Memory.Kind.WAR, other.leader != null ? other.leader : id(), other.leaderName(), other.id, other.name);
                return;
            }
            long since = a.wars.getOrDefault(other.id, now);
            if (a.atWar(other.id) && stance >= -8.0F && traits.kindness >= 0.35F && now - since > (debugFast ? 400L : DAY)) {
                data.makePeace(a, other);
                SocialWorld.announce(server, a.name + " und " + other.name + " schließen Frieden.");
                remember(Memory.Kind.PEACE, other.leader != null ? other.leader : id(), other.leaderName(), other.id, other.name);
                return;
            }
        }
    }

    private void memberDuties(Alliance a) {
        MinecraftServer server = server();
        if (server == null) return;
        AllianceData data = AllianceData.get(server);
        Relation leader = a.leader != null ? relations.get(a.leader) : null;
        float leaderOpinion = leader != null ? leader.opinion() : 0.0F;
        float sum = 0.0F;
        int n = 0;
        for (UUID m : a.members.keySet()) {
            if (m.equals(id())) continue;
            Relation r = relations.get(m);
            if (r != null) {
                sum += r.opinion();
                n++;
            }
        }
        float avg = n == 0 ? 0.0F : sum / n;
        // Austreten, wenn es nicht mehr passt
        if (leaderOpinion <= -40.0F || avg <= -25.0F) {
            leave(a, name() + " verlässt den " + a.name + ".");
            return;
        }
        // Machtergreifung: ehrgeizige, mutige Mitglieder stuerzen einen unbeliebten Anfuehrer
        if (traits.aggression >= 0.6F && traits.greed >= 0.5F && traits.courage >= 0.5F && leaderOpinion <= -15.0F
                && npc.getRandom().nextInt(debugFast ? 2 : 5) == 0) {
            UUID old = a.leader;
            String oldName = a.leaderName();
            a.leader = id();
            data.setDirty();
            SocialWorld.announceNear(npc, name() + " hat die Führung des " + a.name + " an sich gerissen! (" + oldName + " ist abgesetzt)");
            if (npc.level() instanceof ServerLevel level) {
                SocialMind om = SocialWorld.mind(SocialWorld.find(level, old));
                if (om != null) om.relation(npc).change(-30.0F, -30.0F);
            }
            return;
        }
        // Untreue: der Drang zum Verrat waechst bei Gier, Angriffslust und Unzufriedenheit
        float drive = (1.0F - traits.loyalty) * (traits.greed * 0.7F + traits.aggression * 0.3F + (leaderOpinion < 0.0F ? 0.4F : 0.0F));
        betrayalUrge = Mth.clamp(betrayalUrge + (drive * 0.12F * xp.bias(Experience.Action.BETRAY) - traits.loyalty * 0.05F - traits.kindness * 0.03F) * speed(), 0.0F, 1.5F);
        if (betrayalUrge >= 1.0F) {
            betrayalUrge = 0.0F;
            did(Experience.Action.BETRAY);
            betray(a, data, server);
        }
    }

    private void betray(Alliance a, AllianceData data, MinecraftServer server) {
        if (traits.greed >= traits.aggression && a.chest != null) {
            planSteal = true;
            return;
        }
        if (traits.aggression >= 0.6F && npc.level() instanceof ServerLevel level) {
            // Den schwaechsten Verbuendeten in der Naehe angreifen, wenn keiner zusieht
            LivingEntity weakest = null;
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, npc.getBoundingBox().inflate(16.0D), SocialWorld::isPerson)) {
                if (e == npc || !a.has(e.getUUID()) || e instanceof Player) continue;
                if (weakest == null || e.getHealth() < weakest.getHealth()) weakest = e;
            }
            if (weakest != null) {
                planAttack(weakest, 600);
                remember(Memory.Kind.I_BETRAYED, weakest.getUUID(), SocialWorld.nameOf(weakest), a.id, a.name);
                return;
            }
        }
        // Ueberlaufen: zu dem Buendnis, dessen Leute ich am meisten mag
        Alliance best = null;
        float bestScore = 20.0F;
        for (Alliance other : data.list()) {
            if (other == a) continue;
            float s = 0.0F;
            int k = 0;
            for (UUID m : other.members.keySet()) {
                Relation r = relations.get(m);
                if (r != null) {
                    s += r.opinion();
                    k++;
                }
            }
            if (k > 0 && s / k > bestScore) {
                bestScore = s / k;
                best = other;
            }
        }
        if (best != null) {
            String from = a.name;
            data.remove(a, id());
            data.add(best, id(), name(), false);
            remember(Memory.Kind.I_BETRAYED, a.leader != null ? a.leader : id(), a.leaderName(), a.id, from);
            badDeeds++;
            SocialWorld.announceNear(npc, name() + " ist vom " + from + " zum " + best.name + " übergelaufen!");
            tellAlliance(a, Memory.Kind.BETRAYED_ME, -40.0F);
        }
    }

    /** Alle (geladenen) Mitglieder eines Buendnisses erfahren etwas ueber mich. */
    private void tellAlliance(Alliance a, Memory.Kind kind, float delta) {
        if (!(npc.level() instanceof ServerLevel level)) return;
        for (UUID m : a.members.keySet()) {
            SocialMind om = SocialWorld.mind(SocialWorld.find(level, m));
            if (om == null || om == this) continue;
            Relation r = om.relation(npc);
            r.change(delta, delta);
            om.remember(kind, id(), name(), a.id, a.name);
        }
    }

    public void leave(Alliance a, String message) {
        MinecraftServer server = server();
        if (server == null) return;
        AllianceData data = AllianceData.get(server);
        String name = a.name;
        boolean dissolved = data.remove(a, id());
        remember(Memory.Kind.LEFT, id(), name(), a.id, name);
        SocialWorld.announceNear(npc, message + (dissolved ? " Der " + name + " löst sich auf." : ""));
        tellAlliance(a, Memory.Kind.LEFT, -10.0F);
    }

    /** Beim Stehlen erwischt: eine Lektion. */
    public void caughtStealing() {
        reward(-0.8F, Experience.Action.STEAL);
        drift(1, 0.03F);
        xp.learn("Stehlen fliegt auf. Es lohnt sich nicht.");
        stolenFrom = null;
    }

    void expel(Alliance a, UUID who, String whoName, String message) {
        MinecraftServer server = server();
        if (server == null) return;
        AllianceData data = AllianceData.get(server);
        boolean dissolved = data.remove(a, who);
        SocialWorld.announceNear(npc, message + (dissolved ? " Der " + a.name + " löst sich auf." : ""));
        if (npc.level() instanceof ServerLevel level) {
            SocialMind om = SocialWorld.mind(SocialWorld.find(level, who));
            if (om != null) {
                om.relation(npc).change(-25.0F, -20.0F);
                om.remember(Memory.Kind.EXPELLED, id(), name(), a.id, a.name);
                om.reward(-0.8F, null);
                om.xp.learn("Wer sein Bündnis hintergeht, fliegt raus.");
            }
        }
    }

    /** Neues Buendnis gruenden oder ein Mitglied aufnehmen (nach einer Zusage im Gespraech). */
    public void allyWith(LivingEntity other) {
        MinecraftServer server = server();
        if (server == null) return;
        AllianceData data = AllianceData.get(server);
        Alliance mine = data.of(id());
        boolean otherIsPlayer = other instanceof Player;
        if (mine == null) {
            Alliance theirs = data.of(other.getUUID());
            if (theirs != null) {
                data.add(theirs, id(), name(), false);
                remember(Memory.Kind.JOINED, id(), name(), theirs.id, theirs.name);
                SocialWorld.announceNear(npc, name() + " tritt dem " + theirs.name + " bei.");
                return;
            }
            mine = data.create(id(), name(), false, npc.getRandom(), now());
            data.add(mine, other.getUUID(), SocialWorld.nameOf(other), otherIsPlayer);
            SocialWorld.announce(server, name() + " und " + SocialWorld.nameOf(other) + " gründen den " + mine.name + "!");
        } else {
            data.add(mine, other.getUUID(), SocialWorld.nameOf(other), otherIsPlayer);
            SocialWorld.announceNear(npc, SocialWorld.nameOf(other) + " tritt dem " + mine.name + " bei.");
        }
        remember(Memory.Kind.JOINED, other.getUUID(), SocialWorld.nameOf(other), mine.id, mine.name);
        reward(0.1F + 0.6F * traits.sociability, Experience.Action.ALLIANCE);
        relation(other).change(10.0F, 15.0F);
        SocialMind om = SocialWorld.mind(other);
        if (om != null) {
            om.relation(npc).change(10.0F, 15.0F);
            om.remember(Memory.Kind.JOINED, id(), name(), mine.id, mine.name);
            om.reward(0.1F + 0.6F * om.traits.sociability, Experience.Action.ALLIANCE);
        }
    }

    // ------------------------------------------------------------------ Was will ich als Naechstes tun?

    /** Moechte ich gerade mit jemandem reden? Wen? */
    @Nullable
    public LivingEntity choosePartner() {
        if (socialNeed < 1.0F || !(npc.level() instanceof ServerLevel level)) return null;
        long now = now();
        List<LivingEntity> options = new ArrayList<>();
        List<Float> weights = new ArrayList<>();
        float total = 0.0F;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, npc.getBoundingBox().inflate(40.0D), SocialWorld::isPerson)) {
            if (e == npc || e.isSleeping()) continue;
            SocialMind om = SocialWorld.mind(e);
            if (om != null && (om.inConversation() || om.npc.isTalking())) continue;
            Relation r = relations.get(e.getUUID());
            float w;
            if (r == null) {
                w = 0.6F + traits.sociability;
            } else {
                if (now - r.lastTalk < (debugFast ? 60L : 2400L)) continue;
                w = 1.0F + Math.max(-0.9F, r.affinity / 40.0F);
                if (r.enemy()) w = traits.aggression >= 0.5F ? 0.6F : 0.05F;
            }
            if (isAlly(e.getUUID())) w += 0.6F;
            if (e instanceof Player) w += 0.3F;
            options.add(e);
            weights.add(w);
            total += w;
        }
        if (options.isEmpty()) return null;
        float roll = npc.getRandom().nextFloat() * total;
        for (int i = 0; i < options.size(); i++) {
            roll -= weights.get(i);
            if (roll <= 0.0F) return options.get(i);
        }
        return options.get(options.size() - 1);
    }

    public void talked() {
        socialNeed = Math.max(0.0F, socialNeed - 1.0F);
        nextSocial = now() + (debugFast ? 40L : 1200L);
    }

    public boolean socialAllowed() {
        return !debugNoSocial && now() >= nextSocial;
    }

    /** Einem Freund etwas schenken (wer gutherzig und nicht geizig ist). */
    @Nullable
    public LivingEntity chooseGiftReceiver() {
        if (traits.kindness - traits.greed * 0.6F < 0.25F - 0.1F * xp.value(Experience.Action.GIFT) || !(npc.level() instanceof ServerLevel level)) return null;
        if (npc.getRandom().nextFloat() > (debugFast ? 0.5F : 0.17F) * xp.bias(Experience.Action.GIFT)) return null;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, npc.getBoundingBox().inflate(32.0D), SocialWorld::isPerson)) {
            if (e == npc) continue;
            Relation r = relations.get(e.getUUID());
            if (r != null && r.affinity >= 45.0F) return e;
        }
        return null;
    }

    /** Gierige, unehrliche Charaktere bestehlen Leute, die sie nicht moegen - oder ihr eigenes Buendnis. */
    @Nullable
    public BlockPos chooseTheft() {
        if (!(npc.level() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) return null;
        Alliance a = alliance();
        if (planSteal && a != null && a.chest != null && !a.chest.equals(ownChest)) return a.chest;
        planSteal = false;
        if (traits.greed < 0.6F || traits.honesty > 0.4F) return null;
        if (npc.getRandom().nextFloat() > (debugFast ? 0.5F : 0.12F) * xp.bias(Experience.Action.STEAL)) return null;
        for (NpcEntity n : level.getEntitiesOfClass(NpcEntity.class, npc.getBoundingBox().inflate(48.0D))) {
            if (n == npc || isFriendOrAlly(n.getUUID()) || opinion(n.getUUID()) > -5.0F) continue;
            if (n.npcBrain().job() instanceof PlayerJob pj && pj.chestPos() != null) return pj.chestPos();
        }
        return null;
    }

    public void onStole(BlockPos chest, @Nullable UUID owner, String ownerName) {
        stolenFrom = chest;
        stolenAt = now();
        planSteal = false;
        badDeeds++;
        did(Experience.Action.STEAL);
        if (owner != null) remember(Memory.Kind.I_STOLE, owner, ownerName, null, "");
    }

    /** Zum Buendnis ziehen (Haus beim Anfuehrer bauen), wenn ich gesellig und treu bin. */
    @Nullable
    public BlockPos settleTarget(BlockPos myBase) {
        Alliance a = alliance();
        if (a == null || a.base == null || id().equals(a.leader) || a.id.equals(settledWith)) return null;
        if (traits.loyalty < 0.45F || traits.sociability < 0.4F) return null;
        if (a.base.distSqr(myBase) < 40 * 40) {
            settledWith = a.id;
            return null;
        }
        if (a.base.distSqr(myBase) > 400 * 400) return null;
        settledWith = a.id;
        return a.base;
    }

    // ------------------------------------------------------------------ Anzeige

    /** Was sich bisher gelohnt hat und was nicht. */
    public String learnedSummary() {
        List<String> good = new ArrayList<>();
        List<String> bad = new ArrayList<>();
        for (Experience.Action a : Experience.Action.values()) {
            float v = xp.value(a);
            if (v >= 0.25F) good.add(a.title);
            else if (v <= -0.25F) bad.add(a.title);
        }
        String s = "";
        if (!good.isEmpty()) s += "Lohnt sich: " + String.join(", ", good);
        if (!bad.isEmpty()) s += (s.isEmpty() ? "" : " · ") + "Lohnt sich nicht: " + String.join(", ", bad);
        return s;
    }

    public String alignment() {
        float g = traits.goodness() + Mth.clamp((goodDeeds - badDeeds * 2) * 0.03F, -0.3F, 0.2F);
        if (g >= 0.62F) return "gut";
        if (g >= 0.47F) return "neutral";
        if (g >= 0.35F) return "zwielichtig";
        return "böse";
    }

    public List<Relation> friends() {
        List<Relation> l = new ArrayList<>();
        for (Relation r : relations.values()) if (r.friend()) l.add(r);
        l.sort(Comparator.comparingDouble(r -> -r.affinity));
        return l;
    }

    public List<Relation> enemies() {
        List<Relation> l = new ArrayList<>();
        for (Relation r : relations.values()) if (r.enemy()) l.add(r);
        l.sort(Comparator.comparingDouble(r -> r.affinity));
        return l;
    }

    @Nullable
    public Relation findByName(String name) {
        for (Relation r : relations.values()) if (r.name.equalsIgnoreCase(name)) return r;
        return null;
    }

    public List<Memory> memories() {
        return new ArrayList<>(memories);
    }

    /** Fuer den Editor: alles Wichtige in einem Paket. */
    public CompoundTag summary() {
        CompoundTag t = new CompoundTag();
        t.put("Traits", traits.save());
        t.putString("Character", traits.describe());
        t.putString("Alignment", alignment());
        t.putInt("Good", goodDeeds);
        t.putInt("Bad", badDeeds);
        Alliance a = alliance();
        if (a != null) {
            t.putString("Alliance", a.name);
            t.putBoolean("Leader", id().equals(a.leader));
            t.putString("LeaderName", a.leaderName());
            t.putString("Members", String.join(", ", a.members.values()));
            List<String> wars = new ArrayList<>();
            MinecraftServer s = server();
            if (s != null) for (UUID w : a.wars.keySet()) {
                Alliance o = AllianceData.get(s).get(w);
                if (o != null) wars.add(o.name);
            }
            t.putString("Wars", String.join(", ", wars));
        }
        ListTag fr = new ListTag();
        for (Relation r : friends().subList(0, Math.min(4, friends().size()))) fr.add(net.minecraft.nbt.StringTag.valueOf(r.name + " (" + r.label() + ")"));
        t.put("Friends", fr);
        ListTag en = new ListTag();
        for (Relation r : enemies().subList(0, Math.min(4, enemies().size()))) en.add(net.minecraft.nbt.StringTag.valueOf(r.name + " (" + r.label() + ")"));
        t.put("Enemies", en);
        ListTag th = new ListTag();
        List<Memory> mem = memories();
        for (int i = mem.size() - 1; i >= 0 && th.size() < 3; i--) th.add(net.minecraft.nbt.StringTag.valueOf(mem.get(i).thought()));
        t.put("Thoughts", th);
        t.putInt("Known", relations.size());
        t.putInt("Level", xp.level());
        t.putInt("Deaths", xp.totalDeaths());
        t.putInt("Won", xp.fightsWon);
        t.putInt("Lost", xp.fightsLost);
        if (xp.lastDeath != null) t.putString("LastDeath", xp.lastDeath);
        ListTag le = new ListTag();
        List<String> ls = xp.lessons();
        for (int i = ls.size() - 1; i >= 0 && le.size() < 3; i--) le.add(net.minecraft.nbt.StringTag.valueOf(ls.get(i)));
        t.put("Lessons", le);
        t.putString("Worth", learnedSummary());
        if (family.partner != null) t.putString("Partner", family.partnerName);
        if (!family.children.isEmpty()) t.putString("Children", String.join(", ", family.children));
        if (!family.parents.isEmpty()) t.putString("Parents", family.parents);
        t.putInt("Taler", taler);
        return t;
    }

    // ------------------------------------------------------------------ Speichern

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.put("Traits", traits.save());
        ListTag rel = new ListTag();
        for (Relation r : relations.values()) rel.add(r.save());
        t.put("Relations", rel);
        ListTag mem = new ListTag();
        for (Memory m : memories) mem.add(m.save());
        t.put("Memories", mem);
        t.putInt("Good", goodDeeds);
        t.putInt("Bad", badDeeds);
        t.putFloat("Need", socialNeed);
        t.putFloat("Urge", betrayalUrge);
        if (stolenFrom != null) {
            t.putLong("StolenFrom", stolenFrom.asLong());
            t.putLong("StolenAt", stolenAt);
        }
        if (settledWith != null) t.putUUID("Settled", settledWith);
        t.put("Xp", xp.save());
        t.put("Family", family.save());
        t.putInt("Taler", taler);
        return t;
    }

    public void load(CompoundTag t) {
        traits = Personality.load(t.getCompound("Traits"), npc.getRandom());
        relations.clear();
        for (Tag x : t.getList("Relations", Tag.TAG_COMPOUND)) {
            Relation r = Relation.load((CompoundTag) x);
            relations.put(r.id, r);
        }
        memories.clear();
        for (Tag x : t.getList("Memories", Tag.TAG_COMPOUND)) {
            Memory m = Memory.load((CompoundTag) x);
            if (m != null) memories.add(m);
        }
        goodDeeds = t.getInt("Good");
        badDeeds = t.getInt("Bad");
        socialNeed = t.contains("Need") ? t.getFloat("Need") : 0.6F;
        betrayalUrge = t.getFloat("Urge");
        stolenFrom = t.contains("StolenFrom") ? BlockPos.of(t.getLong("StolenFrom")) : null;
        stolenAt = t.getLong("StolenAt");
        settledWith = t.hasUUID("Settled") ? t.getUUID("Settled") : null;
        xp.load(t.getCompound("Xp"));
        family.load(t.getCompound("Family"));
        taler = t.getInt("Taler");
    }

    private boolean recently(Map<UUID, Long> map, UUID who, long within) {
        Long t = map.get(who);
        return t != null && now() - t <= within;
    }
}
