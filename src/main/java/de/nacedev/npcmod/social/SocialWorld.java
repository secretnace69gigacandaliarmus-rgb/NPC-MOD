package de.nacedev.npcmod.social;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.entity.NpcJob;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.common.Tags;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Hilfen rund ums Zusammenleben: wer ist eine "Person", Namen, Zeugen, Ankuendigungen, Werte von Dingen. */
public final class SocialWorld {
    private SocialWorld() {}

    /** Spieler und NPCs im Spieler-Modus haben ein Sozialleben. */
    public static boolean isPerson(@Nullable Entity e) {
        return e instanceof Player p && !p.isSpectator() || e instanceof NpcEntity n && n.settings.job == NpcJob.PLAYER;
    }

    /** Nur NPCs im Spieler-Modus denken selbst ueber andere nach. */
    @Nullable
    public static SocialMind mind(@Nullable Entity e) {
        return e instanceof NpcEntity n && n.settings.job == NpcJob.PLAYER && n.isAlive() ? n.mind() : null;
    }

    public static String nameOf(Entity e) {
        if (e instanceof NpcEntity n) return n.settings.name;
        if (e instanceof Player p) return p.getGameProfile().getName();
        return e.getName().getString();
    }

    @Nullable
    public static LivingEntity find(ServerLevel level, @Nullable UUID id) {
        if (id == null) return null;
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(id);
        if (p != null) return p.level() == level ? p : null;
        Entity e = level.getEntity(id);
        return e instanceof LivingEntity l && l.isAlive() ? l : null;
    }

    /** NPCs mit eigenem Kopf, die {@code actor} gerade sehen koennen. */
    public static List<SocialMind> witnesses(LivingEntity actor, @Nullable LivingEntity victim, double range) {
        List<SocialMind> out = new ArrayList<>();
        for (NpcEntity n : actor.level().getEntitiesOfClass(NpcEntity.class, actor.getBoundingBox().inflate(range))) {
            if (n == actor || n == victim) continue;
            if (n.distanceToSqr(actor) > range * range) continue;
            SocialMind m = mind(n);
            if (m == null || n.isSleeping()) continue;
            if (!n.hasLineOfSight(actor)) continue;
            out.add(m);
        }
        return out;
    }

    /** Alle Geister in Hoerweite (fuer Gerede und Rufe). */
    public static List<SocialMind> listeners(Entity speaker, double range) {
        List<SocialMind> out = new ArrayList<>();
        for (NpcEntity n : speaker.level().getEntitiesOfClass(NpcEntity.class, speaker.getBoundingBox().inflate(range))) {
            if (n == speaker || n.distanceToSqr(speaker) > range * range) continue;
            SocialMind m = mind(n);
            if (m != null) out.add(m);
        }
        return out;
    }

    /** Wichtige Ereignisse (Buendnisse, Krieg, Verrat) gehen an alle Spieler. */
    /** Grosses Ereignis fuer alle Spieler (abschaltbar mit worldNews=false). */
    public static void announce(@Nullable MinecraftServer server, String text) {
        if (server == null || !de.nacedev.npcmod.NpcConfig.worldNews()) return;
        server.getPlayerList().broadcastSystemMessage(newsLine(text), false);
    }

    /** Kleineres Ereignis: nur Spieler in der Naehe erfahren davon. */
    public static void announceNear(net.minecraft.world.entity.Entity source, String text) {
        double r = de.nacedev.npcmod.NpcConfig.chatRange() * 2.0D;
        Component line = newsLine(text);
        for (net.minecraft.world.entity.player.Player p : source.level().players()) {
            if (p.distanceToSqr(source) <= r * r) p.sendSystemMessage(line);
        }
    }

    private static Component newsLine(String text) {
        return Component.literal("[NPC-Welt] ").withStyle(ChatFormatting.GOLD).append(Component.literal(text).withStyle(ChatFormatting.YELLOW));
    }

    /** Ungefaehrer Wert eines Gegenstands (fuer Geschenke und Diebstahl). */
    public static int value(ItemStack s) {
        if (s.isEmpty()) return 0;
        int each;
        if (s.is(Items.DIAMOND) || s.is(Items.DIAMOND_BLOCK) || s.is(Items.EMERALD) || s.is(Items.NETHERITE_INGOT)) each = 12;
        else if (s.is(Tags.Items.INGOTS_GOLD) || s.is(Tags.Items.INGOTS_IRON) || s.is(Items.RAW_IRON) || s.is(Items.RAW_GOLD)) each = 4;
        else if (s.getItem().isEdible()) each = 2;
        else if (s.is(ItemTags.COALS) || s.is(Items.OBSIDIAN) || s.is(Items.ENDER_PEARL)) each = 2;
        else if (s.isDamageableItem()) each = 6;
        else each = 0;
        if (each == 0) return s.getCount() / 16;
        return each * s.getCount();
    }

    public static int value(Container c) {
        int v = 0;
        for (int i = 0; i < c.getContainerSize(); i++) v += value(c.getItem(i));
        return v;
    }

    public static boolean valuable(ItemStack s) {
        return value(s) >= 4 && !s.isDamageableItem();
    }
}
