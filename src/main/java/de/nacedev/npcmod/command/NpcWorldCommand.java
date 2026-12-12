package de.nacedev.npcmod.command;

import com.mojang.brigadier.arguments.StringArgumentType;
import de.nacedev.npcmod.NpcMod;
import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.entity.NpcJob;
import de.nacedev.npcmod.social.AllianceData;
import de.nacedev.npcmod.social.Relation;
import de.nacedev.npcmod.social.SocialMind;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** /npcwelt - Ueberblick ueber Buendnisse, Kriege und NPCs; /npcwelt <Name> - was ein NPC denkt. */
@Mod.EventBusSubscriber(modid = NpcMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class NpcWorldCommand {
    private NpcWorldCommand() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("npcwelt")
                .executes(ctx -> overview(ctx.getSource()))
                .then(Commands.argument("name", StringArgumentType.greedyString())
                        .executes(ctx -> info(ctx.getSource(), StringArgumentType.getString(ctx, "name")))));
    }

    private static void send(CommandSourceStack src, Component c) {
        src.sendSuccess(() -> c, false);
    }

    private static int overview(CommandSourceStack src) {
        MinecraftServer server = src.getServer();
        AllianceData data = AllianceData.get(server);
        send(src, Component.literal("=== NPC-Welt ===").withStyle(ChatFormatting.GOLD));
        de.nacedev.npcmod.ai.WorldMind world = de.nacedev.npcmod.ai.WorldMind.get(server);
        send(src, Component.literal(world.dragonDefeated ? "Ender-Drache: BESIEGT von " + String.join(", ", world.dragonHeroes) : "Ender-Drache: lebt noch")
                .withStyle(world.dragonDefeated ? ChatFormatting.GREEN : ChatFormatting.LIGHT_PURPLE));
        send(src, Component.literal("Weltwissen: " + world.cultureContributions + " Beiträge · Geburten: " + world.births
                + " · Markt: " + world.trades + " Handel, " + world.talerVolume + " Taler umgesetzt").withStyle(ChatFormatting.GRAY));
        if (data.all().isEmpty()) send(src, Component.literal("Noch keine Bündnisse.").withStyle(ChatFormatting.GRAY));
        for (AllianceData.Alliance a : data.all()) {
            List<String> wars = new ArrayList<>();
            for (UUID w : a.wars.keySet()) {
                AllianceData.Alliance o = data.get(w);
                if (o != null) wars.add(o.name);
            }
            send(src, Component.literal(a.name).withStyle(ChatFormatting.YELLOW)
                    .append(Component.literal(" - Anführer: " + a.leaderName() + " · Mitglieder: " + String.join(", ", a.members.values())
                            + (wars.isEmpty() ? "" : " · Krieg mit: " + String.join(", ", wars))).withStyle(ChatFormatting.WHITE)));
        }
        int n = 0;
        for (NpcEntity npc : players(server)) {
            SocialMind m = npc.mind();
            AllianceData.Alliance a = m.alliance();
            send(src, Component.literal("• " + npc.settings.name).withStyle(ChatFormatting.AQUA)
                    .append(Component.literal(" (" + m.alignment() + ", Stufe " + m.xp.level() + ") " + m.traits.describe()
                            + (a != null ? " · " + a.name : "") + " · " + m.friends().size() + " Freunde, " + m.enemies().size() + " Feinde"
                            + (npc.npcBrain().job() instanceof de.nacedev.npcmod.entity.job.player.PlayerJob pj ? " · Drache " + pj.dragonStageText() : "")
                            + (npc.isChild() ? " · Kind" : ""))
                            .withStyle(ChatFormatting.GRAY)));
            if (++n >= 20) break;
        }
        if (n == 0) send(src, Component.literal("Keine NPCs im Spieler-Modus geladen.").withStyle(ChatFormatting.GRAY));
        return 1;
    }

    private static int info(CommandSourceStack src, String name) {
        for (NpcEntity npc : players(src.getServer())) {
            if (!npc.settings.name.equalsIgnoreCase(name.trim())) continue;
            SocialMind m = npc.mind();
            send(src, Component.literal("=== " + npc.settings.name + " ===").withStyle(ChatFormatting.GOLD));
            send(src, Component.literal("Charakter: " + m.traits.describe() + " · Gesinnung: " + m.alignment() + " · Erfahrungsstufe " + m.xp.level()));
            AllianceData.Alliance a = m.alliance();
            if (a != null) send(src, Component.literal("Bündnis: " + a.name + " (Anführer: " + a.leaderName() + ")").withStyle(ChatFormatting.YELLOW));
            if (npc.npcBrain().job() instanceof de.nacedev.npcmod.entity.job.player.PlayerJob pj) {
                de.nacedev.npcmod.ai.Brain b = npc.aiBrain();
                send(src, Component.literal("Ziel: " + pj.dragonStageText() + " · Macht: " + npc.getStatus()).withStyle(ChatFormatting.LIGHT_PURPLE));
                send(src, Component.literal("Gehirn: " + b.decisions + " Entscheidungen, " + b.learnedPercent() + "% Gelerntes, Belohnung gesamt "
                        + Math.round(b.lifetimeReward) + " · lohnt sich: " + pj.skillRanking(true)).withStyle(ChatFormatting.AQUA));
                send(src, Component.literal("Gedächtnis: " + npc.places().summary() + " · Haus: " + (pj.beauty() < 0 ? "?" : pj.beauty() + "/100")
                        + " · Taler: " + m.taler).withStyle(ChatFormatting.GRAY));
            }
            if (m.family.partner != null || !m.family.children.isEmpty()) {
                send(src, Component.literal("Familie: " + (m.family.partner != null ? "Partner " + m.family.partnerName : "")
                        + (m.family.children.isEmpty() ? "" : " · Kinder: " + String.join(", ", m.family.children))).withStyle(ChatFormatting.LIGHT_PURPLE));
            }
            send(src, Component.literal("Freunde: " + names(m.friends())).withStyle(ChatFormatting.GREEN));
            send(src, Component.literal("Feinde: " + names(m.enemies())).withStyle(ChatFormatting.RED));
            if (m.xp.lastDeath != null) send(src, Component.literal("Zuletzt gestorben: " + m.xp.lastDeath + " (insgesamt " + m.xp.totalDeaths() + ")"));
            for (String l : m.xp.lessons()) send(src, Component.literal("Gelernt: " + l).withStyle(ChatFormatting.GOLD));
            String w = m.learnedSummary();
            if (!w.isBlank()) send(src, Component.literal(w).withStyle(ChatFormatting.AQUA));
            List<de.nacedev.npcmod.social.Memory> mem = m.memories();
            for (int i = Math.max(0, mem.size() - 3); i < mem.size(); i++) send(src, Component.literal("Gedanke: " + mem.get(i).thought()).withStyle(ChatFormatting.GRAY));
            return 1;
        }
        src.sendFailure(Component.literal("Kein geladener NPC im Spieler-Modus heißt \"" + name + "\"."));
        return 0;
    }

    private static String names(List<Relation> l) {
        if (l.isEmpty()) return "-";
        List<String> out = new ArrayList<>();
        for (int i = 0; i < Math.min(6, l.size()); i++) out.add(l.get(i).name + " (" + l.get(i).label() + ")");
        return String.join(", ", out);
    }

    private static List<NpcEntity> players(MinecraftServer server) {
        List<NpcEntity> out = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity e : level.getAllEntities()) {
                if (e instanceof NpcEntity n && n.isAlive() && n.settings.job == NpcJob.PLAYER) out.add(n);
            }
        }
        return out;
    }
}
