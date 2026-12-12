package de.nacedev.npcmod.client;

import com.mojang.blaze3d.platform.NativeImage;
import de.nacedev.npcmod.NpcMod;
import de.nacedev.npcmod.client.screen.NpcEditorScreen;
import de.nacedev.npcmod.entity.Dialog;
import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.entity.NpcJob;
import de.nacedev.npcmod.entity.NpcSettings;
import de.nacedev.npcmod.menu.NpcInventoryMenu;
import de.nacedev.npcmod.network.NpcNetwork;
import de.nacedev.npcmod.registry.ModEntities;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkHooks;

import javax.annotation.Nullable;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Nur fuer den automatischen Client-Test auf GitHub (aktiv mit -Dnpcmod.clientTest=true):
 * baut eine kleine Szene mit NPCs, oeffnet Editor, Dialog und Inventar und macht Bildschirmfotos.
 */
@Mod.EventBusSubscriber(modid = NpcMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ClientAutoTest {
    private ClientAutoTest() {}

    private static final boolean ENABLED = Boolean.getBoolean("npcmod.clientTest");
    public static final String TEST_SKIN_URL = "https://raw.githubusercontent.com/secretnace69gigacandaliarmus-rgb/NPC-MOD/main/tools/test_skin.png";

    private static int tick = -1;
    @Nullable
    private static String pendingShot;
    private static final List<UUID> npcs = new ArrayList<>();

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (!ENABLED || event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        MinecraftServer server = mc.getSingleplayerServer();
        if (mc.player == null || mc.level == null || server == null) return;
        tick++;
        try {
            step(mc, server);
        } catch (Exception e) {
            NpcMod.LOGGER.error("[NpcClientTest] Fehler bei Schritt {}", tick, e);
        }
    }

    private static void step(Minecraft mc, MinecraftServer server) {
        UUID playerId = mc.player.getUUID();
        if (tick > 40 && tick % 50 == 0) {
            server.execute(() -> {
                NpcEntity d = npc(server, 3);
                if (d != null && d.npcBrain().job() instanceof de.nacedev.npcmod.entity.job.player.PlayerJob pj) {
                    NpcMod.LOGGER.info("[NpcClientTest] Steve t={} bei {} Status='{}' Ziel={} Info={}", tick, d.blockPosition().toShortString(),
                            d.getStatus(), pj.debugGoal(), pj.describe());
                }
            });
        }
        switch (tick) {
            case 20 -> server.execute(() -> setupScene(server, playerId));
            case 420 -> shot("1_npcs_mit_skins");
            case 430 -> server.execute(() -> {
                ServerPlayer sp = server.getPlayerList().getPlayer(playerId);
                NpcEntity a = npc(server, 0);
                if (sp != null && a != null) NpcNetwork.openEditor(sp, a);
            });
            case 470 -> shot("2_editor_allgemein");
            case 480 -> tab(mc, 1);
            case 560 -> shot("3_editor_skin");
            case 570 -> tab(mc, 2);
            case 600 -> shot("4_editor_aufgabe");
            case 610 -> tab(mc, 3);
            case 640 -> shot("5_editor_dialog");
            case 643 -> tab(mc, 4);
            case 646 -> shot("5b_editor_charakter");
            case 647 -> tab(mc, 5);
            case 649 -> shot("5c_editor_gehirn");
            case 650 -> {
                mc.setScreen(null);
                server.execute(() -> {
                    ServerPlayer sp = server.getPlayerList().getPlayer(playerId);
                    NpcEntity a = npc(server, 0);
                    if (sp != null && a != null) a.startDialog(sp);
                });
            }
            case 760 -> shot("6_dialog");
            case 770 -> {
                mc.setScreen(null);
                server.execute(() -> {
                    ServerPlayer sp = server.getPlayerList().getPlayer(playerId);
                    NpcEntity b = npc(server, 1);
                    if (sp != null && b != null) {
                        NetworkHooks.openScreen(sp, new SimpleMenuProvider((id, inv, pl) -> new NpcInventoryMenu(id, inv, b),
                                Component.literal("Inventar von " + b.settings.name)), buf -> buf.writeVarInt(b.getId()));
                    }
                });
            }
            case 810 -> shot("7_inventar");
            case 820 -> {
                mc.setScreen(null);
                mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
            }
            case 860 -> shot("8_dritte_person");
            case 870 -> {
                mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
                report(mc);
            }
            case 1150 -> shot("9_pfad_und_spieler_modus");
            case 1160 -> report(mc);
            // 1.4: Denken-Seite und Taetigkeiten des Spieler-NPCs
            case 1170 -> server.execute(() -> {
                ServerPlayer sp = server.getPlayerList().getPlayer(playerId);
                NpcEntity d = npc(server, 3);
                if (sp != null && d != null) NpcNetwork.openEditor(sp, d);
            });
            case 1200 -> {
                tab(mc, 5);
                if (mc.screen instanceof NpcEditorScreen s) s.debugBrainPage(1);
            }
            case 1210 -> shot("10_gehirn_denken");
            case 1220 -> {
                if (mc.screen instanceof NpcEditorScreen s) {
                    s.debugBrainPage(0);
                    s.debugOpenSkills();
                }
            }
            case 1230 -> shot("11_taetigkeiten");
            case 1240 -> {
                mc.setScreen(null);
                report(mc);
            }
            case 1260 -> {
                NpcMod.LOGGER.info("[NpcClientTest] fertig, beende Minecraft");
                mc.stop();
            }
            default -> {
            }
        }
    }

    private static void tab(Minecraft mc, int t) {
        if (mc.screen instanceof NpcEditorScreen s) s.debugSelectTab(t);
        else NpcMod.LOGGER.warn("[NpcClientTest] Editor ist nicht offen: {}", mc.screen);
    }

    private static void shot(String name) {
        pendingShot = name;
    }

    @Nullable
    private static NpcEntity npc(MinecraftServer server, int idx) {
        if (idx >= npcs.size()) return null;
        return server.overworld().getEntity(npcs.get(idx)) instanceof NpcEntity n ? n : null;
    }

    private static void setupScene(MinecraftServer server, UUID playerId) {
        ServerLevel level = server.overworld();
        ServerPlayer sp = server.getPlayerList().getPlayer(playerId);
        if (sp == null) return;
        level.setDayTime(6000);
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
        BlockPos c = new BlockPos(0, 120, 0);
        for (int x = -12; x <= 12; x++) {
            for (int z = -12; z <= 12; z++) {
                level.setBlock(c.offset(x, -1, z), Blocks.GRASS_BLOCK.defaultBlockState(), 3);
                level.setBlock(c.offset(x, -2, z), Blocks.DIRT.defaultBlockState(), 3);
                for (int y = -12; y <= -3; y++) level.setBlock(c.offset(x, y, z), Blocks.STONE.defaultBlockState(), 2);
                for (int y = 0; y <= 6; y++) level.setBlock(c.offset(x, y, z), Blocks.AIR.defaultBlockState(), 3);
            }
        }
        for (int x = -4; x <= 4; x++) level.setBlock(c.offset(x, 0, 7), Blocks.OAK_PLANKS.defaultBlockState(), 3);
        level.setBlock(c.offset(-6, 0, 5), Blocks.CHEST.defaultBlockState(), 3);
        sp.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        sp.teleportTo(level, 0.5D, c.getY(), -3.5D, 0.0F, 12.0F);
        sp.getInventory().setItem(0, new ItemStack(de.nacedev.npcmod.registry.ModItems.NPC_TOOL.get()));
        sp.getInventory().selected = 0;

        npcs.clear();
        // A: Skin ueber Spielernamen, mit Sprechblase und Dialog
        NpcEntity a = spawn(level, c.offset(-2, 0, 3), "Max", "#55FF55", "Notch", NpcJob.STAND);
        a.settings.greeting = "";
        Dialog.Page p1 = new Dialog.Page();
        p1.text = "Hallo {player}! Willkommen in unserem Dorf. Ich bin Max, der Schmied. Brauchst du etwas?";
        Dialog.Option o1 = new Dialog.Option();
        o1.label = "Was verkaufst du?";
        Dialog.Option o2 = new Dialog.Option();
        o2.label = "Wo finde ich Diamanten?";
        o2.target = 2;
        Dialog.Option o3 = new Dialog.Option();
        o3.label = "Tschüss!";
        o3.target = Dialog.TARGET_END;
        p1.options.add(o1);
        p1.options.add(o2);
        p1.options.add(o3);
        Dialog.Page p2 = new Dialog.Page();
        p2.text = "Schwerter, Rüstungen und Werkzeuge. Alles selbst geschmiedet!";
        Dialog.Page p3 = new Dialog.Page();
        p3.text = "Tief unten, bei Y -54. Nimm eine Eisenspitzhacke mit!";
        a.settings.dialog.pages.add(p1);
        a.settings.dialog.pages.add(p2);
        a.settings.dialog.pages.add(p3);
        a.applySettings(true);
        a.say("Hallo! Ich bin ein NPC mit dem Skin von Notch.", 2000);
        a.setStatus("Steht am Marktplatz");

        // B: Skin als HTML-Code mit Bild-Link, Ruestung und Schwert
        NpcEntity b = spawn(level, c.offset(0, 0, 4), "Lena", "gold", "<a href=\"#\"><img src=\"" + TEST_SKIN_URL + "\" alt=\"Skin\"></a>", NpcJob.STAND);
        b.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        b.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        b.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        b.getInventory().addItem(new ItemStack(Items.BREAD, 12));
        b.getInventory().addItem(new ItemStack(Items.IRON_PICKAXE));
        b.getInventory().addItem(new ItemStack(Items.TORCH, 32));
        b.setStatus("Hält Wache");

        // C: Standard-Skin, schmal, groesser, mit Bogen
        NpcEntity c3 = spawn(level, c.offset(2, 0, 3), "Riese", "#AA55FF", "", NpcJob.STAND);
        c3.settings.model = NpcSettings.MODEL_SLIM;
        c3.settings.scale = 1.3F;
        c3.applySettings(true);
        c3.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
        c3.setStatus("Ich bin 1,3x so groß");
        // Pfad fuer C (wird mit dem Werkzeug in der Hand als Partikel angezeigt)
        c3.settings.path.points.add(c.offset(2, 0, 3));
        c3.settings.path.points.add(c.offset(6, 0, 3));
        c3.settings.path.points.add(c.offset(6, 0, 8));
        c3.settings.path.points.add(c.offset(-6, 0, 8));
        c3.applySettings(false);

        // D: Spieler-Modus neben einem Baum
        for (int y = 0; y <= 4; y++) level.setBlock(c.offset(7, y, 9), Blocks.OAK_LOG.defaultBlockState(), 3);
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                for (int y = 3; y <= 5; y++) {
                    if (dx == 0 && dz == 0 && y <= 4) continue;
                    level.setBlock(c.offset(7 + dx, y, 9 + dz), Blocks.OAK_LEAVES.defaultBlockState(), 3);
                }
            }
        }
        NpcEntity d = spawn(level, c.offset(4, 0, 5), "Steve", "#55FFFF", "jeb_", NpcJob.PLAYER);
        d.settings.showStatus = true;
        d.applySettings(true);
        npcs.add(a.getUUID());
        npcs.add(b.getUUID());
        npcs.add(c3.getUUID());
        npcs.add(d.getUUID());
        NpcMod.LOGGER.info("[NpcClientTest] Szene aufgebaut");
    }

    private static NpcEntity spawn(ServerLevel level, BlockPos pos, String name, String color, String skin, NpcJob job) {
        NpcEntity n = ModEntities.NPC.get().create(level);
        if (n == null) throw new IllegalStateException("NPC nicht erstellt");
        n.moveTo(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D, 180.0F, 0.0F);
        n.setYHeadRot(180.0F);
        n.yBodyRot = 180.0F;
        n.setHome(pos, 180.0F);
        n.settings.name = name;
        n.settings.nameColor = color;
        n.settings.skin = skin;
        n.settings.job = job;
        n.settings.lookAtPlayers = false;
        n.applySettings(true);
        level.addFreshEntity(n);
        return n;
    }

    private static void report(Minecraft mc) {
        if (mc.level == null) return;
        for (NpcEntity n : mc.level.getEntitiesOfClass(NpcEntity.class, mc.player.getBoundingBox().inflate(32.0D))) {
            NpcSkins.Entry e = NpcSkins.entry(n.getSkinSource());
            String state = e == null ? "Standard" : e.state + " " + e.info + " " + e.error;
            NpcMod.LOGGER.info("[NpcClientTest] {} Skin='{}' -> {} schmal={} Textur={}", n.getName().getString(),
                    n.getSkinSource().length() > 60 ? n.getSkinSource().substring(0, 60) : n.getSkinSource(), state, NpcSkins.slim(n), NpcSkins.texture(n));
        }
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (!ENABLED || event.phase != TickEvent.Phase.END || pendingShot == null) return;
        Minecraft mc = Minecraft.getInstance();
        String name = pendingShot;
        pendingShot = null;
        try (NativeImage img = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            File dir = new File(mc.gameDirectory, "npc-screens");
            dir.mkdirs();
            img.writeToFile(new File(dir, name + ".png"));
            NpcMod.LOGGER.info("[NpcClientTest] Bildschirmfoto {} gespeichert (Screen: {})", name, mc.screen == null ? "-" : mc.screen.getClass().getSimpleName());
        } catch (Exception e) {
            NpcMod.LOGGER.error("[NpcClientTest] Bildschirmfoto fehlgeschlagen", e);
        }
    }
}
