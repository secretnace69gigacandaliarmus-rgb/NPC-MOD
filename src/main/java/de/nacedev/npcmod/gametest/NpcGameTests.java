package de.nacedev.npcmod.gametest;

import de.nacedev.npcmod.NpcMod;
import de.nacedev.npcmod.entity.Dialog;
import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.entity.NpcJob;
import de.nacedev.npcmod.entity.NpcPath;
import de.nacedev.npcmod.entity.NpcSettings;
import de.nacedev.npcmod.entity.job.MinerJob;
import de.nacedev.npcmod.entity.job.Tunneler;
import de.nacedev.npcmod.entity.job.PatrolJob;
import de.nacedev.npcmod.entity.job.player.PlayerJob;
import de.nacedev.npcmod.registry.ModEntities;
import de.nacedev.npcmod.util.Inv;
import de.nacedev.npcmod.util.SkinSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.portal.PortalShape;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/**
 * Automatische Tests, die auf GitHub in einer echten Minecraft-Welt laufen.
 * Schicht L einer Teststruktur liegt bei y = L + 1: im "flat"-Test steht der NPC auf y = 3, im "mine"-Test auf y = 20.
 */
@GameTestHolder(NpcMod.MODID)
@PrefixGameTestTemplate(false)
public final class NpcGameTests {
    private NpcGameTests() {}

    private static void keepLoaded(GameTestHelper helper) {
        BlockPos a = helper.absolutePos(new BlockPos(-4, 0, -4));
        BlockPos c = helper.absolutePos(new BlockPos(24, 0, 24));
        int minX = Math.min(a.getX(), c.getX()) >> 4, maxX = Math.max(a.getX(), c.getX()) >> 4;
        int minZ = Math.min(a.getZ(), c.getZ()) >> 4, maxZ = Math.max(a.getZ(), c.getZ()) >> 4;
        for (int cx = minX; cx <= maxX; cx++) {
            for (int cz = minZ; cz <= maxZ; cz++) helper.getLevel().setChunkForced(cx, cz, true);
        }
    }

    private static NpcEntity npc(GameTestHelper helper, BlockPos rel, NpcJob job, float yaw) {
        keepLoaded(helper);
        removeLeftovers(helper);
        NpcEntity npc = helper.spawn(ModEntities.NPC.get(), rel);
        npc.setYRot(yaw);
        npc.setYHeadRot(yaw);
        npc.yBodyRot = yaw;
        npc.setHome(npc.blockPosition(), yaw);
        npc.settings.name = "Test-" + job.id();
        npc.settings.job = job;
        npc.applySettings(true);
        de.nacedev.npcmod.ai.WorldMind.testMode = true;
        if (job == NpcJob.PLAYER) npc.aiBrain().noCuriosity = true;
        return npc;
    }

    /**
     * NPCs aus frueheren (fehlgeschlagenen) Tests leben sonst weiter, laufen durch andere Testflaechen und stoeren dort.
     * Vor jedem Test werden sie deshalb entfernt.
     */
    private static void removeLeftovers(GameTestHelper helper) {
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        for (ServerLevel level : helper.getLevel().getServer().getAllLevels()) {
            for (Entity e : level.getAllEntities()) {
                if (!(e instanceof NpcEntity n) || n.tickCount < 100) continue;
                if (level == helper.getLevel() && n.blockPosition().distSqr(origin) < 48 * 48) continue;
                n.discard();
            }
        }
    }

    private static String info(GameTestHelper helper, NpcEntity npc) {
        BlockPos o = helper.absolutePos(BlockPos.ZERO);
        StringBuilder inv = new StringBuilder();
        for (int i = 0; i < npc.getInventory().getContainerSize(); i++) {
            ItemStack s = npc.getInventory().getItem(i);
            if (!s.isEmpty()) inv.append(s.getCount()).append("x").append(s.getItem()).append(' ');
        }
        String extra = npc.npcBrain().job() instanceof PlayerJob pj ? " Ziel=" + pj.debugGoal()
                : npc.npcBrain().job() instanceof MinerJob mj && mj.tunneler().started() ? " Stollen={" + mj.tunneler().debug() + "}" : "";
        return " | NPC rel " + npc.blockPosition().subtract(o).toShortString() + " Status='" + npc.getStatus() + "' Info='"
                + npc.npcBrain().describe() + "' Fehler=" + npc.npcBrain().errorCount() + " Hand=" + npc.getMainHandItem().getItem()
                + " Leben=" + npc.getHealth() + extra + " Inventar=[" + inv + "]";
    }

    private static void cleanup(Entity... entities) {
        for (Entity e : entities) {
            if (e != null && !e.isRemoved()) e.discard();
        }
    }

    private static void noErrors(GameTestHelper helper, NpcEntity npc) {
        helper.assertTrue(npc.npcBrain().errorCount() == 0, "Fehler in der NPC-KI" + info(helper, npc));
    }

    // ------------------------------------------------------------------ Grundlagen

    @GameTest(template = "flat", timeoutTicks = 100, batch = "basics")
    public static void settingsAndScale(GameTestHelper helper) {
        NpcEntity npc = npc(helper, new BlockPos(5, 3, 5), NpcJob.STAND, 0.0F);
        npc.settings.name = "Testi";
        npc.settings.nameColor = "#FF5555";
        npc.settings.scale = 1.5F;
        npc.settings.maxHealth = 40.0F;
        npc.settings.skin = "<img src=\"https://example.com/skin.png\">";
        npc.applySettings(true);
        helper.runAfterDelay(5, () -> {
            helper.assertTrue(Math.abs(npc.getBbHeight() - 2.7F) < 0.01F, "Größe wird nicht übernommen: " + npc.getBbHeight());
            helper.assertTrue(npc.getMaxHealth() == 40.0F && npc.getHealth() == 40.0F, "Leben falsch: " + npc.getHealth() + "/" + npc.getMaxHealth());
            helper.assertTrue(npc.getCustomName() != null && "Testi".equals(npc.getCustomName().getString()), "Name fehlt");
            helper.assertTrue(npc.getCustomName().getStyle().getColor() != null && npc.getCustomName().getStyle().getColor().getValue() == 0xFF5555, "Namensfarbe falsch");
            helper.assertTrue(npc.getSkinSource().contains("example.com"), "Skin nicht synchronisiert");
            // Speichern und Laden
            CompoundTag tag = new CompoundTag();
            npc.saveWithoutId(tag);
            NpcEntity copy = ModEntities.NPC.get().create(helper.getLevel());
            helper.assertTrue(copy != null, "Kopie nicht erstellt");
            copy.load(tag);
            helper.assertTrue("Testi".equals(copy.settings.name) && copy.settings.scale == 1.5F && copy.settings.maxHealth == 40.0F,
                    "Einstellungen gehen beim Speichern verloren");
            copy.discard();
            noErrors(helper, npc);
            cleanup(npc);
            helper.succeed();
        });
    }

    @GameTest(template = "flat", timeoutTicks = 20, batch = "basics")
    public static void skinSourceParser(GameTestHelper helper) {
        check(helper, "Notch", SkinSource.Kind.PLAYER, "Notch");
        check(helper, "https://i.imgur.com/abc.png", SkinSource.Kind.URL, "https://i.imgur.com/abc.png");
        check(helper, "<img src=\"https://example.com/skin.png\" alt=\"Skin\">", SkinSource.Kind.URL, "https://example.com/skin.png");
        check(helper, "<a href=\"https://namemc.com/skin/0123456789abcdef\"><img src='https://s.namemc.com/i/0123456789abcdef.png'></a>",
                SkinSource.Kind.URL, "https://s.namemc.com/i/0123456789abcdef.png");
        check(helper, "https://namemc.com/skin/0123456789abcdef", SkinSource.Kind.URL, "https://s.namemc.com/i/0123456789abcdef.png");
        check(helper, "https://www.minecraftskins.com/skin/12345678/cool-skin/", SkinSource.Kind.URL, "https://www.minecraftskins.com/skin/download/12345678");
        check(helper, "data:image/png;base64,iVBORw0KGgo=", SkinSource.Kind.DATA, "iVBORw0KGgo=");
        check(helper, "file:ritter", SkinSource.Kind.FILE, "ritter.png");
        check(helper, "i.imgur.com/abc.png", SkinSource.Kind.URL, "https://i.imgur.com/abc.png");
        helper.assertTrue(SkinSource.parse("file:../boese.png").kind() == SkinSource.Kind.INVALID, "Pfad mit .. muss abgelehnt werden");
        helper.assertTrue(SkinSource.parse("").kind() == SkinSource.Kind.DEFAULT, "Leer = Standard-Skin");
        helper.assertTrue(SkinSource.parse("hallo welt").kind() == SkinSource.Kind.INVALID, "Unsinn muss abgelehnt werden");
        helper.assertTrue(NpcSettings.parseColor("#F55") == 0xFF5555, "Kurzer HTML-Farbcode");
        helper.assertTrue(NpcSettings.parseColor("gold") == 0xFFAA00, "Farbname");
        helper.assertTrue(!NpcSettings.isValidColor("#12345"), "Ungültiger Farbcode");
        helper.succeed();
    }

    private static void check(GameTestHelper helper, String in, SkinSource.Kind kind, String value) {
        SkinSource.Parsed p = SkinSource.parse(in);
        helper.assertTrue(p.kind() == kind && p.value().equals(value), "Skin-Eingabe '" + in + "' -> " + p.kind() + " '" + p.value() + "', erwartet " + kind + " '" + value + "'");
    }

    @GameTest(template = "flat", timeoutTicks = 20, batch = "basics")
    public static void dialogAndCommands(GameTestHelper helper) {
        NpcSettings s = new NpcSettings();
        for (int i = 0; i < 3; i++) {
            Dialog.Page p = new Dialog.Page();
            p.text = "Seite " + (i + 1) + " für {player}";
            s.dialog.pages.add(p);
        }
        Dialog.Option o = new Dialog.Option();
        o.label = "Zurück zum Anfang";
        o.target = 0;
        o.command = "/give {player} diamond 1";
        s.dialog.pages.get(1).options.add(o);
        helper.assertTrue(s.dialog.resolve(0, Dialog.TARGET_NEXT) == 1, "Weiter von Seite 1");
        helper.assertTrue(s.dialog.resolve(2, Dialog.TARGET_NEXT) == -1, "Ende nach letzter Seite");
        helper.assertTrue(s.dialog.resolve(1, 0) == 0, "Sprung zu Seite 1");
        helper.assertTrue(s.dialog.resolve(1, Dialog.TARGET_END) == -1, "Ende");
        NpcSettings copy = new NpcSettings();
        copy.load(s.save());
        helper.assertTrue(copy.dialog.pages.size() == 3 && copy.dialog.pages.get(1).options.get(0).command.contains("diamond"), "Dialog geht verloren");
        helper.assertTrue(copy.hasCommands(), "Befehl fehlt");
        copy.stripCommands();
        helper.assertTrue(!copy.hasCommands(), "Befehle müssen entfernt werden können");
        helper.succeed();
    }

    // ------------------------------------------------------------------ Tueren und Pfade

    @GameTest(template = "flat", timeoutTicks = 800, batch = "door")
    public static void opensDoors(GameTestHelper helper) {
        for (int z = 0; z < 20; z++) {
            for (int y = 3; y <= 5; y++) {
                if (z == 10 && y <= 4) continue;
                helper.setBlock(new BlockPos(9, y, z), Blocks.STONE_BRICKS);
            }
        }
        helper.setBlock(new BlockPos(9, 3, 10), Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST).setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        helper.setBlock(new BlockPos(9, 4, 10), Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST).setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        NpcEntity npc = npc(helper, new BlockPos(4, 3, 10), NpcJob.PATROL, 0.0F);
        npc.settings.path.points.add(helper.absolutePos(new BlockPos(15, 3, 10)));
        npc.settings.path.mode = NpcPath.Mode.ONCE;
        npc.applySettings(false);
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        helper.succeedWhen(() -> {
            noErrors(helper, npc);
            int relX = npc.blockPosition().getX() - origin.getX();
            helper.assertTrue(relX >= 13, "NPC ist noch nicht durch die Tür" + info(helper, npc));
            NpcMod.LOGGER.info("[NpcTest] Tür geöffnet und durchgegangen{}", info(helper, npc));
            cleanup(npc);
        });
    }

    @GameTest(template = "flat", timeoutTicks = 1200, batch = "patrol")
    public static void patrolLoops(GameTestHelper helper) {
        NpcEntity npc = npc(helper, new BlockPos(3, 3, 3), NpcJob.PATROL, 0.0F);
        npc.settings.path.points.add(helper.absolutePos(new BlockPos(3, 3, 3)));
        npc.settings.path.points.add(helper.absolutePos(new BlockPos(16, 3, 3)));
        npc.settings.path.points.add(helper.absolutePos(new BlockPos(9, 3, 16)));
        npc.settings.path.mode = NpcPath.Mode.LOOP;
        npc.applySettings(false);
        helper.succeedWhen(() -> {
            noErrors(helper, npc);
            int reached = npc.npcBrain().job() instanceof PatrolJob pj ? pj.reached : -1;
            helper.assertTrue(reached >= 4, "Pfad noch nicht einmal komplett abgelaufen (erreicht: " + reached + ")" + info(helper, npc));
            NpcMod.LOGGER.info("[NpcTest] Pfad in Schleife abgelaufen{}", info(helper, npc));
            cleanup(npc);
        });
    }

    // ------------------------------------------------------------------ Arbeit

    private static void tree(GameTestHelper helper, int x, int z) {
        for (int y = 3; y <= 7; y++) helper.setBlock(new BlockPos(x, y, z), Blocks.OAK_LOG);
        for (int y = 6; y <= 8; y++) {
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    if (dx == 0 && dz == 0 && y <= 7) continue;
                    if (Math.abs(dx) == 2 && Math.abs(dz) == 2) continue;
                    helper.setBlock(new BlockPos(x + dx, y, z + dz), Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 1));
                }
            }
        }
        helper.setBlock(new BlockPos(x, 9, z), Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 1));
    }

    @GameTest(template = "flat", timeoutTicks = 2000, batch = "lumberjack")
    public static void lumberjackFellsTree(GameTestHelper helper) {
        tree(helper, 12, 12);
        NpcEntity npc = npc(helper, new BlockPos(4, 3, 4), NpcJob.LUMBERJACK, 0.0F);
        npc.settings.radius = 16;
        npc.applySettings(false);
        npc.getInventory().addItem(new ItemStack(Items.STONE_AXE));
        helper.succeedWhen(() -> {
            noErrors(helper, npc);
            for (int y = 3; y <= 7; y++) {
                helper.assertTrue(!helper.getBlockState(new BlockPos(12, y, 12)).is(Blocks.OAK_LOG), "Baum steht noch" + info(helper, npc));
            }
            int logs = Inv.countAll(npc, s -> s.is(ItemTags.LOGS));
            helper.assertTrue(logs >= 5, "Holz nicht eingesammelt (" + logs + ")" + info(helper, npc));
            NpcMod.LOGGER.info("[NpcTest] Holzfäller hat den Baum gefällt{}", info(helper, npc));
            cleanup(npc);
        });
    }

    @GameTest(template = "flat", timeoutTicks = 1000, batch = "farmer")
    public static void farmerHarvests(GameTestHelper helper) {
        helper.setBlock(new BlockPos(8, 2, 11), Blocks.WATER);
        // Pflanzen brauchen Licht (in der Testwelt gibt es nicht immer Himmelslicht)
        for (int x = 5; x <= 11; x += 2) helper.setBlock(new BlockPos(x, 6, 9), Blocks.LIGHT);
        for (int x = 6; x <= 10; x++) {
            helper.setBlock(new BlockPos(x, 2, 9), Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, 7));
            helper.setBlock(new BlockPos(x, 3, 9), ((CropBlock) Blocks.WHEAT).getStateForAge(7));
        }
        NpcEntity npc = npc(helper, new BlockPos(8, 3, 4), NpcJob.FARMER, 0.0F);
        npc.settings.radius = 10;
        npc.applySettings(false);
        helper.succeedWhen(() -> {
            noErrors(helper, npc);
            for (int x = 6; x <= 10; x++) {
                var st = helper.getBlockState(new BlockPos(x, 3, 9));
                helper.assertTrue(st.is(Blocks.WHEAT) && ((CropBlock) Blocks.WHEAT).getAge(st) < 7,
                        "Weizen bei x=" + x + " nicht geerntet und neu gepflanzt: " + st + info(helper, npc));
            }
            int wheat = Inv.countAll(npc, s -> s.is(Items.WHEAT));
            helper.assertTrue(wheat >= 5, "Weizen nicht eingesammelt (" + wheat + ")" + info(helper, npc));
            NpcMod.LOGGER.info("[NpcTest] Bauer hat geerntet und neu gepflanzt{}", info(helper, npc));
            cleanup(npc);
        });
    }

    @GameTest(template = "mine", timeoutTicks = 3600, batch = "miner")
    public static void minerDigsStairsAndOres(GameTestHelper helper) {
        // Treppe geht nach Sueden (+Z): Schritt k steht auf (8, 20-k, 3+k)
        helper.setBlock(new BlockPos(9, 16, 7), Blocks.IRON_ORE);
        helper.setBlock(new BlockPos(7, 15, 8), Blocks.COAL_ORE);
        helper.setBlock(new BlockPos(9, 12, 13), Blocks.IRON_ORE);
        NpcEntity npc = npc(helper, new BlockPos(8, 20, 3), NpcJob.MINER, 0.0F);
        npc.settings.mineY = helper.absolutePos(new BlockPos(0, 12, 0)).getY();
        npc.applySettings(false);
        npc.getInventory().addItem(new ItemStack(Items.IRON_PICKAXE));
        npc.getInventory().addItem(new ItemStack(Items.TORCH, 16));
        int targetY = npc.settings.mineY;
        helper.succeedWhen(() -> {
            noErrors(helper, npc);
            MinerJob job = npc.npcBrain().job() instanceof MinerJob m ? m : null;
            helper.assertTrue(job != null && job.tunneler().started(), "Bergbau nicht gestartet" + info(helper, npc));
            helper.assertTrue(job.tunneler().cursor.getY() <= targetY, "Noch nicht auf Ziel-Höhe" + info(helper, npc));
            helper.assertTrue(job.tunneler().dug >= 10, "Zu wenig gegraben" + info(helper, npc));
            int iron = Inv.countAll(npc, s -> s.is(Items.RAW_IRON));
            int coal = Inv.countAll(npc, s -> s.is(Items.COAL));
            helper.assertTrue(iron >= 2 && coal >= 1, "Erze nicht abgebaut (Eisen " + iron + ", Kohle " + coal + ")" + info(helper, npc));
            helper.assertTrue(npc.getHealth() >= npc.getMaxHealth() - 1.0F, "NPC hat sich verletzt" + info(helper, npc));
            NpcMod.LOGGER.info("[NpcTest] Bergmann hat Treppe gegraben und Erze abgebaut{}", info(helper, npc));
            cleanup(npc);
        });
    }

    @GameTest(template = "mine", timeoutTicks = 3000, batch = "ravine")
    public static void minerAvoidsRavine(GameTestHelper helper) {
        // Tiefe Schlucht quer zur Treppe (z = 7..8): nicht hineinfallen und keine Bruecke hineinbauen
        for (int x = 0; x < 16; x++) {
            for (int z = 7; z <= 8; z++) {
                for (int y = 5; y <= 19; y++) helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
            }
        }
        NpcEntity npc = npc(helper, new BlockPos(8, 20, 3), NpcJob.MINER, 0.0F);
        npc.settings.mineY = helper.absolutePos(new BlockPos(0, 12, 0)).getY();
        npc.applySettings(false);
        npc.getInventory().addItem(new ItemStack(Items.IRON_PICKAXE));
        npc.getInventory().addItem(new ItemStack(Items.COBBLESTONE, 32));
        int targetY = npc.settings.mineY;
        int fallen = helper.absolutePos(new BlockPos(0, 10, 0)).getY();
        helper.onEachTick(() -> {
            if (npc.isAlive() && npc.getY() < fallen) helper.fail("In die Schlucht gefallen" + info(helper, npc));
            for (int x = 0; x < 16; x++) {
                for (int z = 7; z <= 8; z++) {
                    for (int y = 5; y <= 19; y++) {
                        // Nur Bloecke zaehlen, die der NPC selbst setzen koennte (Brueckenmaterial, Fackeln)
                        BlockState st = helper.getBlockState(new BlockPos(x, y, z));
                        if (!st.isAir() && (Tunneler.isFiller(new ItemStack(st.getBlock().asItem())) || st.is(Blocks.TORCH))) {
                            helper.fail("In der Schlucht steht " + st.getBlock().getDescriptionId() + " bei " + x + ", " + y + ", " + z + info(helper, npc));
                        }
                    }
                }
            }
        });
        helper.succeedWhen(() -> {
            noErrors(helper, npc);
            MinerJob job = npc.npcBrain().job() instanceof MinerJob m ? m : null;
            helper.assertTrue(job != null && job.tunneler().started(), "Bergbau nicht gestartet" + info(helper, npc));
            helper.assertTrue(job.tunneler().cursor.getY() <= targetY && job.tunneler().dug >= 10, "Noch nicht tief genug" + info(helper, npc));
            helper.assertTrue(npc.getHealth() >= npc.getMaxHealth() - 1.0F, "NPC hat sich verletzt" + info(helper, npc));
            NpcMod.LOGGER.info("[NpcTest] Bergmann ist der Schlucht ausgewichen{}", info(helper, npc));
            cleanup(npc);
        });
    }

    @GameTest(template = "flat", timeoutTicks = 700, batch = "guard")
    public static void guardKillsMonster(GameTestHelper helper) {
        NpcEntity npc = npc(helper, new BlockPos(5, 3, 5), NpcJob.GUARD, 0.0F);
        npc.settings.radius = 14;
        npc.applySettings(false);
        npc.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        npc.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        Husk husk = helper.spawn(EntityType.HUSK, new BlockPos(13, 3, 13));
        helper.succeedWhen(() -> {
            noErrors(helper, npc);
            helper.assertTrue(!husk.isAlive(), "Monster lebt noch (" + husk.getHealth() + ")" + info(helper, npc));
            helper.assertTrue(npc.isAlive(), "Wache ist gestorben");
            NpcMod.LOGGER.info("[NpcTest] Wache hat das Monster besiegt{}", info(helper, npc));
            cleanup(npc, husk);
        });
    }

    // ------------------------------------------------------------------ Spieler-Modus

    @GameTest(template = "flat", timeoutTicks = 20, batch = "basics")
    public static void workAreaCanBeLimitedOrUnlimited(GameTestHelper helper) {
        NpcSettings s = new NpcSettings();
        s.job = NpcJob.PLAYER;
        helper.assertTrue(s.unlimited(), "Spieler-NPCs sollten von sich aus unbegrenzt sein");
        s.job = NpcJob.WANDER;
        helper.assertTrue(!s.unlimited(), "Andere Aufgaben sollten von sich aus begrenzt sein");
        s.setUnlimited(true);
        s.radius = 500;
        NpcSettings t = s.copy();
        helper.assertTrue(t.unlimited() && t.radius == 500, "Einstellung geht beim Speichern verloren (unbegrenzt=" + t.unlimited() + ", Radius=" + t.radius + ")");
        s.job = NpcJob.PLAYER;
        s.setUnlimited(false);
        s.radius = 20000;
        t = s.copy();
        helper.assertTrue(!t.unlimited() && t.radius == NpcSettings.MAX_RADIUS, "Begrenzt/Radius falsch übernommen (" + t.unlimited() + ", " + t.radius + ")");
        helper.succeed();
    }

    @GameTest(template = "flat", timeoutTicks = 900, batch = "area")
    public static void playerStaysInLimitedArea(GameTestHelper helper) {
        helper.getLevel().setDayTime(1000);
        NpcEntity npc = npc(helper, new BlockPos(4, 3, 4), NpcJob.PLAYER, 0.0F);
        npc.settings.chat = false;
        npc.settings.setUnlimited(false);
        npc.settings.radius = 5;
        npc.applySettings(false);
        de.nacedev.npcmod.util.Mover probe = new de.nacedev.npcmod.util.Mover(npc);
        BlockPos far = helper.absolutePos(new BlockPos(14, 3, 14));
        BlockPos near = helper.absolutePos(new BlockPos(6, 3, 5));
        helper.assertTrue(probe.fenced(far), "Ziel außerhalb des Gebiets wird nicht abgelehnt");
        helper.assertTrue(!probe.fenced(near), "Ziel im Gebiet wird abgelehnt");
        npc.teleportTo(far.getX() + 0.5D, far.getY(), far.getZ() + 0.5D);
        helper.succeedWhen(() -> {
            helper.assertTrue(npc.npcBrain().job() instanceof PlayerJob pj && pj.areaReturns > 0, "Kehrt nicht in sein Gebiet zurück" + info(helper, npc));
            double d = npc.homeDistXZ(npc.blockPosition());
            helper.assertTrue(d <= 6.0D, "Noch außerhalb seines Gebiets (" + (int) d + " Blöcke von zu Hause)" + info(helper, npc));
            boolean[] ok = ((PlayerJob) npc.npcBrain().job()).allowedSkillsPublic();
            helper.assertTrue(!ok[de.nacedev.npcmod.ai.Skill.NETHER.ordinal()] && !ok[de.nacedev.npcmod.ai.Skill.PORTAL.ordinal()], "Begrenzt, will aber trotzdem in den Nether");
            npc.settings.setUnlimited(true);
            helper.assertTrue(!probe.fenced(far), "Unbegrenzt, aber das Ziel wird trotzdem abgelehnt");
            NpcMod.LOGGER.info("[NpcTest] Begrenztes Gebiet: zurück in seinem Gebiet ({} Blöcke von zu Hause), Ziele draußen abgelehnt, unbegrenzt wieder frei", (int) d);
            cleanup(npc);
        });
    }

    @GameTest(template = "flat", timeoutTicks = 1200, batch = "area")
    public static void lumberjackMovesOnWhenUnlimited(GameTestHelper helper) {
        NpcEntity npc = npc(helper, new BlockPos(4, 3, 4), NpcJob.LUMBERJACK, 0.0F);
        npc.settings.chat = false;
        npc.settings.setUnlimited(true);
        npc.applySettings(false);
        // Die Umgebung geladen halten (in einer echten Welt laedt der Spieler sie)
        int ncx = npc.blockPosition().getX() >> 4, ncz = npc.blockPosition().getZ() >> 4;
        for (int cx = ncx - 3; cx <= ncx + 3; cx++) for (int cz = ncz - 3; cz <= ncz + 3; cz++) helper.getLevel().setChunkForced(cx, cz, true);
        helper.succeedWhen(() -> {
            helper.assertTrue(npc.npcBrain().job() instanceof de.nacedev.npcmod.entity.job.LumberjackJob lj && lj.search().roams > 0,
                    "Zieht nicht weiter, obwohl in der Nähe keine Bäume sind" + info(helper, npc));
            NpcMod.LOGGER.info("[NpcTest] Holzfäller unbegrenzt: keine Bäume in der Nähe, zieht weiter und sucht neue");
            cleanup(npc);
        });
    }

    @GameTest(template = "flat", timeoutTicks = 600, batch = "respawn")
    public static void playerModeRespawnsAndRecovers(GameTestHelper helper) {
        helper.getLevel().setDayTime(1000);
        NpcEntity npc = npc(helper, new BlockPos(4, 3, 4), NpcJob.PLAYER, 0.0F);
        npc.settings.chat = false;
        npc.applySettings(false);
        npc.getInventory().addItem(new ItemStack(Items.COBBLESTONE, 10));
        BlockPos home = npc.getHome();
        BlockPos away = helper.absolutePos(new BlockPos(14, 3, 14));
        npc.teleportTo(away.getX() + 0.5D, away.getY(), away.getZ() + 0.5D);
        boolean[] respawned = {false};
        helper.runAfterDelay(5, () -> npc.hurt(npc.damageSources().generic(), 1000.0F));
        helper.runAfterDelay(8, () -> {
            helper.assertTrue(npc.isAlive() && !npc.isRemoved(), "NPC ist nicht wieder aufgetaucht");
            helper.assertTrue(npc.blockPosition().distSqr(home) <= 4.0D, "NPC ist nicht an seiner Heimat" + info(helper, npc));
            helper.assertTrue(npc.getHealth() == npc.getMaxHealth(), "Leben nicht aufgefüllt");
            helper.assertTrue(Inv.count(npc.getInventory(), s -> s.is(Items.COBBLESTONE)) == 0, "Inventar wurde nicht fallen gelassen");
            boolean dropped = !helper.getLevel().getEntitiesOfClass(ItemEntity.class, new net.minecraft.world.phys.AABB(away).inflate(3.0D),
                    e -> e.getItem().is(Items.COBBLESTONE)).isEmpty();
            helper.assertTrue(dropped, "Gegenstände liegen nicht am Todesort");
            respawned[0] = true;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(respawned[0], "Noch nicht gestorben/wieder aufgetaucht");
            noErrors(helper, npc);
            int cobble = Inv.count(npc.getInventory(), s -> s.is(Items.COBBLESTONE));
            helper.assertTrue(cobble >= 10, "Sachen nach dem Tod nicht wieder eingesammelt (" + cobble + ")" + info(helper, npc));
            NpcMod.LOGGER.info("[NpcTest] Spieler-Modus: gestorben, an der Heimat aufgetaucht und Sachen zurückgeholt{}", info(helper, npc));
            cleanup(npc);
        });
    }

    @GameTest(template = "flat", timeoutTicks = 3600, batch = "playerwood")
    public static void playerModeMakesPickaxe(GameTestHelper helper) {
        tree(helper, 13, 13);
        NpcEntity npc = npc(helper, new BlockPos(4, 3, 4), NpcJob.PLAYER, 0.0F);
        npc.settings.chat = false;
        npc.applySettings(false);
        helper.succeedWhen(() -> {
            noErrors(helper, npc);
            int picks = Inv.countAll(npc, s -> s.is(Items.WOODEN_PICKAXE));
            helper.assertTrue(picks >= 1, "Noch keine Holzspitzhacke gebaut" + info(helper, npc));
            NpcMod.LOGGER.info("[NpcTest] Spieler-Modus: Holz gehackt, Werkbank und Holzspitzhacke gebaut{}", info(helper, npc));
            cleanup(npc);
        });
    }

    @GameTest(template = "mine", timeoutTicks = 8000, batch = "stoneage")
    public static void playerModeStoneAge(GameTestHelper helper) {
        stoneAge(helper, new BlockPos(8, 20, 3), 0.0F);
    }

    /** Wie oben, aber Blickrichtung zum nahen Rand: der Stollen stoesst schnell an und muss umdrehen. */
    @GameTest(template = "mine", timeoutTicks = 8000, batch = "stoneage2", required = false)
    public static void playerModeStoneAgeEdge(GameTestHelper helper) {
        stoneAge(helper, new BlockPos(8, 20, 3), 180.0F);
    }

    @GameTest(template = "mine", timeoutTicks = 8000, batch = "stoneage3", required = false)
    public static void playerModeStoneAgeWest(GameTestHelper helper) {
        stoneAge(helper, new BlockPos(5, 20, 8), 90.0F);
    }

    private static void stoneAge(GameTestHelper helper, BlockPos start, float yaw) {
        NpcEntity npc = npc(helper, start, NpcJob.PLAYER, yaw);
        npc.settings.chat = false;
        npc.applySettings(false);
        npc.getInventory().addItem(new ItemStack(Items.WOODEN_PICKAXE));
        npc.getInventory().addItem(new ItemStack(Items.OAK_PLANKS, 16));
        npc.getInventory().addItem(new ItemStack(Items.STICK, 8));
        npc.getInventory().addItem(new ItemStack(Items.CRAFTING_TABLE));
        npc.getInventory().addItem(new ItemStack(Items.BREAD, 8));
        helper.succeedWhen(() -> {
            noErrors(helper, npc);
            boolean pick = Inv.countAll(npc, s -> s.is(Items.STONE_PICKAXE)) > 0;
            boolean furnace = Inv.countAll(npc, s -> s.is(Items.FURNACE)) > 0;
            helper.assertTrue(pick && furnace, "Noch keine Steinspitzhacke und kein Ofen" + info(helper, npc));
            NpcMod.LOGGER.info("[NpcTest] Spieler-Modus: Stein abgebaut, Steinspitzhacke und Ofen gebaut{}", info(helper, npc));
            cleanup(npc);
        });
    }

    @GameTest(template = "flat", timeoutTicks = 4000, batch = "ironage")
    public static void playerModeSmeltsIron(GameTestHelper helper) {
        NpcEntity npc = npc(helper, new BlockPos(6, 3, 6), NpcJob.PLAYER, 0.0F);
        npc.settings.chat = false;
        npc.applySettings(false);
        npc.getInventory().addItem(new ItemStack(Items.STONE_PICKAXE));
        npc.getInventory().addItem(new ItemStack(Items.FURNACE));
        npc.getInventory().addItem(new ItemStack(Items.CRAFTING_TABLE));
        npc.getInventory().addItem(new ItemStack(Items.RAW_IRON, 6));
        npc.getInventory().addItem(new ItemStack(Items.COAL, 4));
        npc.getInventory().addItem(new ItemStack(Items.STICK, 8));
        npc.getInventory().addItem(new ItemStack(Items.OAK_PLANKS, 8));
        helper.succeedWhen(() -> {
            noErrors(helper, npc);
            boolean pick = Inv.countAll(npc, s -> s.is(Items.IRON_PICKAXE)) > 0;
            helper.assertTrue(pick, "Noch keine Eisenspitzhacke (Eisenbarren: " + Inv.countAll(npc, s -> s.is(Items.IRON_INGOT)) + ")" + info(helper, npc));
            NpcMod.LOGGER.info("[NpcTest] Spieler-Modus: Eisen im Ofen geschmolzen und Eisenspitzhacke gebaut{}", info(helper, npc));
            cleanup(npc);
        });
    }

    // Zusaetzliche Durchlaeufe (optional), um seltene Stoerungen sichtbar zu machen
    @GameTest(template = "flat", timeoutTicks = 2400, batch = "aroundwall2", required = false)
    public static void playerModeWalksAroundWallToTree2(GameTestHelper helper) {
        playerModeWalksAroundWallToTree(helper);
    }

    @GameTest(template = "flat", timeoutTicks = 2400, batch = "aroundwall3", required = false)
    public static void playerModeWalksAroundWallToTree3(GameTestHelper helper) {
        playerModeWalksAroundWallToTree(helper);
    }

    @GameTest(template = "field", timeoutTicks = 3000, batch = "housesite2", required = false)
    public static void playerModeFindsSiteAndBuildsHouse2(GameTestHelper helper) {
        playerModeFindsSiteAndBuildsHouse(helper);
    }

    @GameTest(template = "flat", timeoutTicks = 2400, batch = "aroundwall")
    public static void playerModeWalksAroundWallToTree(GameTestHelper helper) {
        helper.getLevel().setDayTime(1000);
        for (int x = 0; x <= 13; x++) helper.setBlock(new BlockPos(x, 3, 8), Blocks.OAK_PLANKS);
        tree(helper, 12, 13);
        NpcEntity npc = npc(helper, new BlockPos(8, 3, 4), NpcJob.PLAYER, 0.0F);
        npc.settings.chat = false;
        npc.applySettings(false);
        helper.succeedWhen(() -> {
            noErrors(helper, npc);
            int logs = Inv.countAll(npc, s -> s.is(ItemTags.LOGS)) + Inv.countAll(npc, s -> s.is(ItemTags.PLANKS)) / 4
                    + Inv.countAll(npc, s -> s.is(Items.WOODEN_PICKAXE)) * 2;
            helper.assertTrue(logs >= 3, "Kein Holz vom Baum hinter der Mauer" + info(helper, npc));
            NpcMod.LOGGER.info("[NpcTest] Spieler-Modus: um die Mauer herum zum Baum gelaufen{}", info(helper, npc));
            cleanup(npc);
        });
    }

    @GameTest(template = "field", timeoutTicks = 3000, batch = "housesite")
    public static void playerModeFindsSiteAndBuildsHouse(GameTestHelper helper) {
        helper.getLevel().setDayTime(1000);
        NpcEntity npc = npc(helper, new BlockPos(18, 6, 18), NpcJob.PLAYER, 0.0F);
        npc.settings.chat = false;
        npc.applySettings(false);
        ironGear(npc);
        npc.getInventory().addItem(new ItemStack(Items.COBBLESTONE, 64));
        npc.getInventory().addItem(new ItemStack(Items.COBBLESTONE, 64));
        npc.getInventory().addItem(new ItemStack(Items.COBBLESTONE, 64));
        npc.getInventory().addItem(new ItemStack(Items.OAK_PLANKS, 64));
        npc.getInventory().addItem(new ItemStack(Items.OAK_PLANKS, 32));
        npc.getInventory().addItem(new ItemStack(Items.OAK_DOOR));
        npc.getInventory().addItem(new ItemStack(Items.CHEST));
        npc.getInventory().addItem(new ItemStack(Items.CRAFTING_TABLE));
        npc.getInventory().addItem(new ItemStack(Items.FURNACE));
        npc.getInventory().addItem(new ItemStack(Items.WHITE_BED));
        npc.getInventory().addItem(new ItemStack(Items.STICK, 8));
        helper.succeedWhen(() -> {
            noErrors(helper, npc);
            PlayerJob pj = npc.npcBrain().job() instanceof PlayerJob p ? p : null;
            helper.assertTrue(pj != null && pj.isHouseBuilt(), "Haus noch nicht fertig" + info(helper, npc));
            NpcMod.LOGGER.info("[NpcTest] Spieler-Modus: Bauplatz selbst gefunden und Haus gebaut{}", info(helper, npc));
            cleanup(npc);
        });
    }

    @GameTest(template = "flat", timeoutTicks = 2400, batch = "house")
    public static void playerModeBuildsHouse(GameTestHelper helper) {
        NpcEntity npc = npc(helper, new BlockPos(3, 3, 3), NpcJob.PLAYER, 0.0F);
        npc.settings.chat = false;
        npc.applySettings(false);
        npc.getInventory().addItem(new ItemStack(Items.COBBLESTONE, 64));
        npc.getInventory().addItem(new ItemStack(Items.COBBLESTONE, 64));
        npc.getInventory().addItem(new ItemStack(Items.OAK_PLANKS, 64));
        npc.getInventory().addItem(new ItemStack(Items.OAK_PLANKS, 32));
        npc.getInventory().addItem(new ItemStack(Items.OAK_DOOR));
        npc.getInventory().addItem(new ItemStack(Items.CHEST));
        npc.getInventory().addItem(new ItemStack(Items.CRAFTING_TABLE));
        npc.getInventory().addItem(new ItemStack(Items.FURNACE));
        npc.getInventory().addItem(new ItemStack(Items.TORCH, 4));
        npc.getInventory().addItem(new ItemStack(Items.WHITE_BED));
        npc.getInventory().addItem(new ItemStack(Items.STONE_PICKAXE));
        BlockPos origin = helper.absolutePos(new BlockPos(8, 3, 8));
        helper.runAfterDelay(2, () -> {
            if (npc.npcBrain().job() instanceof PlayerJob pj) pj.debugBuildHouse(origin);
        });
        helper.succeedWhen(() -> {
            noErrors(helper, npc);
            PlayerJob pj = npc.npcBrain().job() instanceof PlayerJob p ? p : null;
            helper.assertTrue(pj != null && pj.isHouseBuilt(), "Haus noch nicht fertig" + info(helper, npc));
            ServerLevel level = helper.getLevel();
            int walls = 0;
            for (int dx = 0; dx < 7; dx++) {
                for (int dz = 0; dz < 7; dz++) {
                    for (int dy = 0; dy < 3; dy++) {
                        if (level.getBlockState(origin.offset(dx, dy, dz)).is(Blocks.COBBLESTONE)) walls++;
                    }
                }
            }
            int roof = 0;
            for (int dx = 0; dx < 7; dx++) {
                for (int dz = 0; dz < 7; dz++) {
                    if (level.getBlockState(origin.offset(dx, 3, dz)).is(net.minecraft.tags.BlockTags.PLANKS)) roof++;
                }
            }
            helper.assertTrue(walls >= 66, "Zu wenig Wände (" + walls + ")" + info(helper, npc));
            helper.assertTrue(roof >= 45, "Dach unvollständig (" + roof + ")" + info(helper, npc));
            helper.assertTrue(level.getBlockState(origin.offset(3, 0, 0)).getBlock() instanceof DoorBlock, "Keine Tür");
            helper.assertTrue(pj.debugChest() != null && level.getBlockState(pj.debugChest()).getBlock() instanceof ChestBlock, "Keine Kiste");
            helper.assertTrue(pj.debugBed() != null && level.getBlockState(pj.debugBed()).getBlock() instanceof BedBlock, "Kein Bett");
            NpcMod.LOGGER.info("[NpcTest] Spieler-Modus: Haus gebaut (Wände {}, Dach {}){}", walls, roof, info(helper, npc));
            cleanup(npc);
        });
    }

    private static void ironGear(NpcEntity npc) {
        npc.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        npc.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        npc.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
        npc.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
        npc.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        npc.getInventory().addItem(new ItemStack(Items.IRON_SWORD));
        npc.getInventory().addItem(new ItemStack(Items.DIAMOND_PICKAXE));
        npc.getInventory().addItem(new ItemStack(Items.BREAD, 16));
    }

    @GameTest(template = "mine", timeoutTicks = 9000, batch = "obsidian")
    public static void playerModeMakesObsidian(GameTestHelper helper) {
        // Lavaquellen direkt neben der Treppe (Schritt k steht auf (8, 20-k, 3+k), gegraben wird (8, 19-k, 4+k) und darueber)
        for (int k = 1; k <= 10; k++) {
            BlockPos lava = new BlockPos(k % 2 == 0 ? 9 : 7, 19 - k, 4 + k);
            helper.setBlock(lava, Blocks.LAVA);
        }
        NpcEntity npc = npc(helper, new BlockPos(8, 20, 3), NpcJob.PLAYER, 0.0F);
        npc.settings.chat = false;
        npc.applySettings(false);
        ironGear(npc);
        npc.getInventory().addItem(new ItemStack(Items.WATER_BUCKET));
        npc.getInventory().addItem(new ItemStack(Items.CRAFTING_TABLE));
        if (npc.npcBrain().job() instanceof PlayerJob pj) pj.debugSkipHouse();
        helper.succeedWhen(() -> {
            noErrors(helper, npc);
            int obs = Inv.countAll(npc, s -> s.is(Items.OBSIDIAN));
            helper.assertTrue(obs >= 10, "Noch nicht genug Obsidian (" + obs + ")" + info(helper, npc));
            NpcMod.LOGGER.info("[NpcTest] Spieler-Modus: Lava mit Wasser zu Obsidian gemacht und abgebaut ({}){}", obs, info(helper, npc));
            cleanup(npc);
        });
    }

    @GameTest(template = "flat", timeoutTicks = 2000, batch = "buildportal")
    public static void playerModeBuildsPortalAndTravels(GameTestHelper helper) {
        helper.getLevel().setDayTime(1000);
        NpcEntity npc = npc(helper, new BlockPos(6, 3, 10), NpcJob.PLAYER, 0.0F);
        npc.settings.chat = false;
        npc.applySettings(false);
        ironGear(npc);
        npc.getInventory().addItem(new ItemStack(Items.OBSIDIAN, 10));
        npc.getInventory().addItem(new ItemStack(Items.FLINT_AND_STEEL));
        npc.getInventory().addItem(new ItemStack(Items.WATER_BUCKET));
        UUID id = npc.getUUID();
        if (npc.npcBrain().job() instanceof PlayerJob pj) pj.debugSkipHouse();
        helper.succeedWhen(() -> {
            ServerLevel nether = helper.getLevel().getServer().getLevel(Level.NETHER);
            Entity there = nether != null ? nether.getEntity(id) : null;
            helper.assertTrue(npc.isRemoved() && there instanceof NpcEntity, "Portal noch nicht gebaut/benutzt" + info(helper, npc));
            NpcMod.LOGGER.info("[NpcTest] Spieler-Modus: Netherportal selbst gebaut, angezündet und durchgegangen");
            there.discard();
        });
    }

    @GameTest(template = "flat", timeoutTicks = 60, batch = "chat")
    public static void chatCommands(GameTestHelper helper) {
        NpcEntity npc = npc(helper, new BlockPos(5, 3, 5), NpcJob.STAND, 0.0F);
        npc.settings.name = "Bruno";
        npc.settings.chat = false;
        npc.applySettings(false);
        // Ein Spieler-Objekt nur fuer den Test (nicht in der Welt)
        net.minecraft.server.level.ServerPlayer player = new net.minecraft.server.level.ServerPlayer(helper.getLevel().getServer(), helper.getLevel(),
                new com.mojang.authlib.GameProfile(UUID.randomUUID(), "Tester"));
        BlockPos p = helper.absolutePos(new BlockPos(7, 3, 5));
        player.setPos(p.getX() + 0.5D, p.getY(), p.getZ() + 0.5D);
        npc.setOwnerId(player.getUUID());
        helper.runAfterDelay(2, () -> {
            npc.npcBrain().onChat(player, "Bruno, folge mir!");
            helper.assertTrue(npc.settings.job == NpcJob.FOLLOW && player.getUUID().equals(npc.getOwnerId()), "Folgt nicht nach \"folge mir\"");
            npc.npcBrain().onChat(player, "Bruno warte hier");
            helper.assertTrue(npc.settings.job == NpcJob.STAND, "Bleibt nicht stehen nach \"warte\"");
            npc.say("");
            npc.npcBrain().onChat(player, "Bruno, wie geht's?");
            helper.assertTrue(!npc.getSpeech().isEmpty(), "Keine Antwort");
            String before = npc.getSpeech();
            npc.npcBrain().onChat(player, "Ich rede mit jemand ganz anderem");
            helper.assertTrue(before.equals(npc.getSpeech()), "Antwortet, obwohl er nicht gemeint ist");
            cleanup(npc);
            helper.succeed();
        });
    }

    @GameTest(template = "flat", timeoutTicks = 700, batch = "portal", required = false)
    public static void playerModeUsesPortal(GameTestHelper helper) {
        keepLoaded(helper);
        Block obs = Blocks.OBSIDIAN;
        helper.setBlock(new BlockPos(9, 3, 8), obs);
        helper.setBlock(new BlockPos(10, 3, 8), obs);
        for (int y = 4; y <= 6; y++) {
            helper.setBlock(new BlockPos(8, y, 8), obs);
            helper.setBlock(new BlockPos(11, y, 8), obs);
        }
        helper.setBlock(new BlockPos(9, 7, 8), obs);
        helper.setBlock(new BlockPos(10, 7, 8), obs);
        ServerLevel level = helper.getLevel();
        var shape = PortalShape.findEmptyPortalShape(level, helper.absolutePos(new BlockPos(9, 4, 8)), Direction.Axis.X);
        helper.assertTrue(shape.isPresent(), "Portal konnte nicht entzündet werden");
        shape.get().createPortalBlocks();
        NpcEntity npc = npc(helper, new BlockPos(9, 3, 4), NpcJob.PLAYER, 0.0F);
        npc.settings.chat = false;
        npc.applySettings(false);
        UUID id = npc.getUUID();
        helper.runAfterDelay(5, () -> {
            BlockPos inside = helper.absolutePos(new BlockPos(9, 4, 8));
            // Kein NoAi: ohne KI bewegt sich ein Mob nicht und bemerkt das Portal deshalb nie.
            npc.getNavigation().stop();
            npc.teleportTo(inside.getX() + 0.5D, inside.getY(), inside.getZ() + 0.5D);
        });
        helper.succeedWhen(() -> {
            ServerLevel nether = level.getServer().getLevel(Level.NETHER);
            helper.assertTrue(nether != null, "Kein Nether");
            Entity there = nether.getEntity(id);
            helper.assertTrue(npc.isRemoved() && there instanceof NpcEntity, "NPC ist nicht in den Nether gereist" + info(helper, npc));
            NpcMod.LOGGER.info("[NpcTest] Spieler-Modus: durchs Netherportal gereist nach {}", there.blockPosition().toShortString());
            there.discard();
        });
    }

    // ------------------------------------------------------------------ Sozialleben und Lernen

    private static NpcEntity social(GameTestHelper helper, BlockPos pos, String name, boolean fast, float... traits) {
        NpcEntity n = npc(helper, pos, NpcJob.PLAYER, 0.0F);
        n.settings.name = name;
        n.settings.chat = false;
        n.applySettings(false);
        n.mind().debugTraits(traits);
        n.mind().debugFast = fast;
        if (n.npcBrain().job() instanceof PlayerJob pj) pj.debugSocialOnly = true;
        return n;
    }

    private static String rel(NpcEntity a, NpcEntity b) {
        de.nacedev.npcmod.social.Relation r = a.mind().get(b.getUUID());
        if (r == null) return " " + a.settings.name + "->" + b.settings.name + ": unbekannt";
        return String.format(java.util.Locale.ROOT, " %s->%s: Sympathie %.0f Vertrauen %.0f Gespräche %d", a.settings.name, b.settings.name, r.affinity, r.trust, r.talks);
    }

    @GameTest(template = "flat", timeoutTicks = 4000, batch = "socialfriends")
    public static void socialFriendsFoundAlliance(GameTestHelper helper) {
        helper.getLevel().setDayTime(1000);
        NpcEntity a = social(helper, new BlockPos(8, 3, 8), "Anna", true, 0.9F, 0.85F, 0.85F, 0.2F, 0.15F, 0.9F, 0.6F);
        NpcEntity b = social(helper, new BlockPos(12, 3, 8), "Ben", true, 0.85F, 0.9F, 0.8F, 0.25F, 0.2F, 0.85F, 0.55F);
        helper.succeedWhen(() -> {
            noErrors(helper, a);
            noErrors(helper, b);
            de.nacedev.npcmod.social.AllianceData d = de.nacedev.npcmod.social.AllianceData.get(helper.getLevel().getServer());
            de.nacedev.npcmod.social.AllianceData.Alliance x = d.of(a.getUUID());
            helper.assertTrue(x != null && x == d.of(b.getUUID()), "Noch kein gemeinsames Bündnis |" + rel(a, b) + rel(b, a));
            helper.assertTrue(a.mind().get(b.getUUID()).friend() && b.mind().get(a.getUUID()).friend(), "Noch keine Freunde |" + rel(a, b) + rel(b, a));
            NpcMod.LOGGER.info("[NpcTest] Freunde gefunden und den {} gegründet |{}{}", x.name, rel(a, b), rel(b, a));
            cleanup(a, b);
        });
    }

    @GameTest(template = "flat", timeoutTicks = 400, batch = "socialhurt")
    public static void socialAttackMakesEnemies(GameTestHelper helper) {
        NpcEntity victim = social(helper, new BlockPos(5, 3, 5), "Vera", false, 0.5F, 0.5F, 0.5F, 0.5F, 0.2F, 0.5F, 0.2F);
        NpcEntity attacker = social(helper, new BlockPos(7, 3, 5), "Kurt", false, 0.2F, 0.3F, 0.3F, 0.6F, 0.8F, 0.4F, 0.8F);
        NpcEntity witness = social(helper, new BlockPos(5, 3, 9), "Wilma", false, 0.8F, 0.7F, 0.6F, 0.3F, 0.2F, 0.6F, 0.5F);
        for (NpcEntity n : java.util.List.of(victim, attacker, witness)) n.mind().debugNoSocial = true;
        for (int t : new int[]{5, 60, 120, 180}) helper.runAfterDelay(t, () -> victim.hurt(victim.damageSources().mobAttack(attacker), 2.0F));
        helper.runAfterDelay(200, () -> {
            de.nacedev.npcmod.social.Relation r = victim.mind().get(attacker.getUUID());
            helper.assertTrue(r != null && r.enemy(), "Opfer hält den Angreifer nicht für einen Feind |" + rel(victim, attacker));
            de.nacedev.npcmod.social.Relation w = witness.mind().get(attacker.getUUID());
            helper.assertTrue(w != null && w.affinity <= -5.0F, "Zeuge hat nichts gegen den Angreifer |" + rel(witness, attacker));
            NpcMod.LOGGER.info("[NpcTest] Angriff macht Feinde, Zeugen urteilen mit |{}{}", rel(victim, attacker), rel(witness, attacker));
            cleanup(victim, attacker, witness);
            helper.succeed();
        });
    }

    @GameTest(template = "flat", timeoutTicks = 3000, batch = "socialgossip")
    public static void socialGossipSpreads(GameTestHelper helper) {
        helper.getLevel().setDayTime(1000);
        NpcEntity greta = social(helper, new BlockPos(8, 3, 8), "Greta", true, 0.6F, 0.8F, 0.2F, 0.3F, 0.4F, 0.5F, 0.5F);
        NpcEntity carl = social(helper, new BlockPos(11, 3, 8), "Carl", true, 0.6F, 0.7F, 0.6F, 0.3F, 0.3F, 0.5F, 0.5F);
        carl.mind().debugNoSocial = true;
        UUID x = UUID.randomUUID();
        de.nacedev.npcmod.social.Relation rx = greta.mind().relation(x, "Xaver", true);
        rx.affinity = -80.0F;
        rx.trust = -80.0F;
        de.nacedev.npcmod.social.Relation gc = greta.mind().relation(carl);
        gc.affinity = 20.0F;
        gc.trust = 30.0F;
        de.nacedev.npcmod.social.Relation cg = carl.mind().relation(greta);
        cg.affinity = 20.0F;
        cg.trust = 40.0F;
        helper.succeedWhen(() -> {
            noErrors(helper, greta);
            de.nacedev.npcmod.social.Relation cx = carl.mind().get(x);
            helper.assertTrue(cx != null && cx.affinity <= -8.0F, "Gerücht über Xaver ist nicht angekommen |" + rel(greta, carl)
                    + (cx == null ? " Carl kennt Xaver nicht" : " Carl->Xaver " + cx.affinity));
            NpcMod.LOGGER.info("[NpcTest] Gerücht weitergegeben: Carl hält jetzt {} von Xaver", Math.round(cx.affinity));
            cleanup(greta, carl);
        });
    }

    @GameTest(template = "flat", timeoutTicks = 3000, batch = "socialtheft")
    public static void socialThiefIsCaughtAndExpelled(GameTestHelper helper) {
        helper.getLevel().setDayTime(1000);
        BlockPos chestRel = new BlockPos(17, 3, 17);
        helper.setBlock(chestRel, Blocks.CHEST);
        BlockPos chest = helper.absolutePos(chestRel);
        if (helper.getLevel().getBlockEntity(chest) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity c) c.setItem(0, new ItemStack(Items.DIAMOND, 5));
        NpcEntity leader = social(helper, new BlockPos(2, 3, 2), "Lars", true, 0.6F, 0.8F, 0.8F, 0.3F, 0.4F, 0.5F, 0.6F);
        leader.setNoAi(true);
        leader.mind().debugNoSocial = true;
        if (leader.npcBrain().job() instanceof PlayerJob pj) pj.debugSetChest(chest);
        NpcEntity thief = social(helper, new BlockPos(14, 3, 14), "Mats", true, 0.1F, 0.0F, 0.0F, 1.0F, 0.1F, 0.5F, 0.5F);
        de.nacedev.npcmod.social.AllianceData d = de.nacedev.npcmod.social.AllianceData.get(helper.getLevel().getServer());
        de.nacedev.npcmod.social.AllianceData.Alliance al = d.create(leader.getUUID(), "Lars", false, leader.getRandom(), helper.getLevel().getGameTime());
        d.add(al, thief.getUUID(), "Mats", false);
        leader.mind().relation(thief);
        thief.mind().relation(leader);
        helper.succeedWhen(() -> {
            noErrors(helper, thief);
            int diamonds = Inv.count(thief.getInventory(), s -> s.is(Items.DIAMOND));
            helper.assertTrue(diamonds > 0, "Hat (noch) nicht gestohlen | Verratsdrang " + thief.mind().debugUrge() + " Status " + thief.getStatus());
            helper.assertTrue(d.of(thief.getUUID()) == null, "Dieb ist noch im Bündnis |" + rel(leader, thief));
            helper.assertTrue(leader.mind().get(thief.getUUID()).affinity <= -30.0F, "Anführer ist nicht sauer |" + rel(leader, thief));
            helper.assertTrue(thief.mind().xp.value(de.nacedev.npcmod.social.Experience.Action.STEAL) < 0.0F, "Dieb hat nichts daraus gelernt");
            NpcMod.LOGGER.info("[NpcTest] Dieb erwischt und verbannt |{} Lektion: {}", rel(leader, thief), thief.mind().xp.lessons());
            cleanup(leader, thief);
        });
    }

    @GameTest(template = "flat", timeoutTicks = 200, batch = "socialchat")
    public static void socialChatWithPlayer(GameTestHelper helper) {
        NpcEntity ben = social(helper, new BlockPos(5, 3, 5), "Benno", false, 0.7F, 0.7F, 0.7F, 0.3F, 0.3F, 0.7F, 0.5F);
        net.minecraft.server.level.ServerPlayer player = new net.minecraft.server.level.ServerPlayer(helper.getLevel().getServer(), helper.getLevel(),
                new com.mojang.authlib.GameProfile(UUID.randomUUID(), "Spieler1"));
        BlockPos p = helper.absolutePos(new BlockPos(7, 3, 5));
        player.setPos(p.getX() + 0.5D, p.getY(), p.getZ() + 0.5D);
        helper.runAfterDelay(2, () -> {
            de.nacedev.npcmod.social.Relation r = ben.mind().relation(player);
            float a0 = r.affinity;
            String s1 = de.nacedev.npcmod.social.SocialChat.answer(ben, player, "Benno, du bist echt toll!", true);
            helper.assertTrue(s1 != null && r.affinity > a0, "Lob wirkt nicht: " + s1);
            float a1 = r.affinity;
            String s2 = de.nacedev.npcmod.social.SocialChat.answer(ben, player, "Benno, du Idiot", true);
            helper.assertTrue(s2 != null && r.affinity < a1, "Beleidigung wirkt nicht: " + s2);
            de.nacedev.npcmod.social.AllianceData d = de.nacedev.npcmod.social.AllianceData.get(helper.getLevel().getServer());
            String s3 = de.nacedev.npcmod.social.SocialChat.answer(ben, player, "Benno, lass uns ein Bündnis gründen", true);
            helper.assertTrue(s3 != null && d.of(player.getUUID()) == null, "Bündnis ohne Vertrauen: " + s3);
            r.affinity = 60.0F;
            r.trust = 30.0F;
            String s4 = de.nacedev.npcmod.social.SocialChat.answer(ben, player, "Benno, willst du mit mir ein Bündnis?", true);
            helper.assertTrue(d.of(player.getUUID()) != null && d.of(player.getUUID()) == d.of(ben.getUUID()), "Kein Bündnis trotz Vertrauen: " + s4);
            String s5 = de.nacedev.npcmod.social.SocialChat.answer(ben, player, "Benno, was hast du gelernt?", true);
            helper.assertTrue(s5 != null && s5.contains("Erfahrungsstufe"), "Keine Auskunft über das Gelernte: " + s5);
            UUID x = UUID.randomUUID();
            ben.mind().relation(x, "Xaver", true);
            de.nacedev.npcmod.social.SocialChat.overhear(ben, player, "Xaver ist ein Dieb!");
            helper.assertTrue(ben.mind().get(x).affinity < 0.0F, "Gerücht vom Spieler kommt nicht an");
            NpcMod.LOGGER.info("[NpcTest] Chat mit Spieler: \"{}\" / \"{}\" / \"{}\" / \"{}\"", s1, s2, s4, s5);
            de.nacedev.npcmod.social.AllianceData.Alliance al = d.of(ben.getUUID());
            if (al != null) d.remove(al, player.getUUID());
            cleanup(ben);
            helper.succeed();
        });
    }

    @GameTest(template = "flat", timeoutTicks = 200, batch = "sociallearn")
    public static void understandsHowItDied(GameTestHelper helper) {
        NpcEntity n = social(helper, new BlockPos(5, 3, 5), "Lena", false, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F);
        n.mind().debugNoSocial = true;
        float lifetime = n.aiBrain().lifetimeReward;
        helper.runAfterDelay(2, () -> n.hurt(n.damageSources().fall(), 1000.0F));
        helper.runAfterDelay(20, () -> n.hurt(n.damageSources().lava(), 1000.0F));
        helper.runAfterDelay(40, () -> {
            de.nacedev.npcmod.social.Experience xp = n.mind().xp;
            helper.assertTrue(n.isAlive(), "Nicht wieder aufgetaucht");
            helper.assertTrue(xp.deaths(de.nacedev.npcmod.social.Experience.Cause.FALL) == 1 && xp.deaths(de.nacedev.npcmod.social.Experience.Cause.LAVA) == 1,
                    "Todesursachen nicht erkannt: " + xp.lastDeath);
            // Keine fest programmierten Lektionen mehr: nur die Strafe, aus der die Gehirne selbst lernen
            helper.assertTrue(n.aiBrain().lifetimeReward < lifetime - 5.0F, "Tod wurde nicht bestraft");
            helper.assertTrue(xp.cautionLava == 0.0F && xp.lessons().isEmpty(), "Feste Lektion gesetzt: " + xp.lessons());
            NpcMod.LOGGER.info("[NpcTest] Versteht, wie er gestorben ist: {} (Strafe {})", xp.lastDeath, n.aiBrain().lifetimeReward - lifetime);
            cleanup(n);
            helper.succeed();
        });
    }

    @GameTest(template = "flat", timeoutTicks = 20, batch = "combatlearn")
    public static void combatBrainLearnsWhenToRetreat(GameTestHelper helper) {
        net.minecraft.util.RandomSource rnd = net.minecraft.util.RandomSource.create(3L);
        de.nacedev.npcmod.ai.CombatBrain cb = new de.nacedev.npcmod.ai.CombatBrain(rnd);
        int atk = de.nacedev.npcmod.ai.CombatBrain.Move.ATTACK.ordinal(), ret = de.nacedev.npcmod.ai.CombatBrain.Move.RETREAT.ordinal();
        // Lage A: fast tot, Gegner ein Boss. Lage B: gesund, Gegner schwach.
        float[] boss = new float[de.nacedev.npcmod.ai.CombatBrain.IN], weak = new float[de.nacedev.npcmod.ai.CombatBrain.IN];
        boss[0] = weak[0] = 1.0F;
        boss[1] = 0.15F;
        boss[11] = 1.0F;
        boss[12] = 1.0F;
        boss[21 + de.nacedev.npcmod.ai.CombatBrain.Foe.BOSS.ordinal()] = 1.0F;
        weak[1] = 1.0F;
        weak[11] = 0.2F;
        weak[12] = 0.4F;
        weak[21 + de.nacedev.npcmod.ai.CombatBrain.Foe.MELEE.ordinal()] = 1.0F;
        boolean[] ok = new boolean[de.nacedev.npcmod.ai.CombatBrain.OUT];
        ok[atk] = ok[ret] = true;
        float[] prior = new float[de.nacedev.npcmod.ai.CombatBrain.OUT];
        prior[atk] = 0.5F;
        // Erfahrung: gegen den Boss weiterkaempfen = sterben, zurueckziehen = ueberleben; gegen den Schwachen gewinnt man
        for (int i = 0; i < 1500; i++) {
            boolean b = i % 2 == 0;
            float[] s = b ? boss : weak;
            int a = cb.choose(s, ok, prior, rnd, null);
            float r = a == ret ? -0.2F : b ? -10.0F : 6.0F;
            cb.remember(s, a, r, null, null, true, rnd);
        }
        float[] qb = cb.net.forward(boss), qw = cb.net.forward(weak);
        helper.assertTrue(qb[ret] > qb[atk], "Hat nicht gelernt, sich vor dem Boss zurückzuziehen: Q " + qb[atk] + "/" + qb[ret]);
        helper.assertTrue(qw[atk] > qw[ret], "Hat nicht gelernt, den Schwachen zu besiegen: Q " + qw[atk] + "/" + qw[ret]);
        de.nacedev.npcmod.ai.CombatBrain copy = new de.nacedev.npcmod.ai.CombatBrain(net.minecraft.util.RandomSource.create(1L));
        copy.load(cb.save());
        helper.assertTrue(Math.abs(copy.net.forward(boss)[ret] - qb[ret]) < 1.0E-4F, "Kampf-Gehirn nicht gespeichert");
        NpcMod.LOGGER.info("[NpcTest] Kampf-Gehirn hat selbst gelernt: Boss -> Rückzug (Q {}/{}), Schwacher -> Angriff (Q {}/{}), {} Werte",
                qb[ret], qb[atk], qw[atk], qw[ret], cb.parameters());
        helper.succeed();
    }

    @GameTest(template = "flat", timeoutTicks = 2000, batch = "combatsim")
    public static void combatTrainingInTheHead(GameTestHelper helper) {
        net.minecraft.util.RandomSource rnd = net.minecraft.util.RandomSource.create(11L);
        de.nacedev.npcmod.ai.CombatBrain cb = new de.nacedev.npcmod.ai.CombatBrain(rnd);
        de.nacedev.npcmod.ai.CombatSim sim = new de.nacedev.npcmod.ai.CombatSim(77L);
        long t0 = System.currentTimeMillis();
        int[][] result = new int[2][];
        helper.onEachTick(() -> {
            if (cb.simFights < 5000) {
                cb.simTrain(sim, 400, rnd);
            } else if (result[0] == null) {
                // Einmal pruefen: 1000 Probe-Kaempfe mit dem Gelernten gegen 1000 mit "immer nur zuschlagen"
                result[0] = de.nacedev.npcmod.ai.CombatSim.evaluate(cb, 99L, 1000, false);
                result[1] = de.nacedev.npcmod.ai.CombatSim.evaluate(cb, 99L, 1000, true);
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(result[0] != null, "Trainiert noch (" + cb.simFights + " Kämpfe)");
            int[] smart = result[0];
            int[] dumb = result[1];
            helper.assertTrue(smart[1] * 2 <= dumb[1], "Stirbt nicht seltener: " + smart[1] + " Tode gegenüber " + dumb[1] + " bei immer angreifen");
            helper.assertTrue(smart[0] + 30 >= dumb[0], "Gewinnt seltener: " + smart[0] + " gegenüber " + dumb[0]);
            de.nacedev.npcmod.ai.CombatSim boss = de.nacedev.npcmod.ai.CombatSim.bossLowHealth();
            float[] q = cb.net.forward(boss.features());
            int atk = de.nacedev.npcmod.ai.CombatBrain.Move.ATTACK.ordinal();
            float escape = Math.max(q[de.nacedev.npcmod.ai.CombatBrain.Move.RETREAT.ordinal()], q[de.nacedev.npcmod.ai.CombatBrain.Move.BACK_OFF.ordinal()]);
            helper.assertTrue(escape > q[atk], "Greift fast tot einen Boss an: Angriff " + q[atk] + ", Weg " + escape);
            NpcMod.LOGGER.info("[NpcTest] Training im Kopf: {} Kämpfe in {} s. Gewinnt {}/1000 und stirbt {}/1000 (immer nur angreifen: {} Siege, {} Tode). Fast tot vor dem Boss: weg ({}) statt Angriff ({})",
                    cb.simFights, (System.currentTimeMillis() - t0) / 1000, smart[0], smart[1], dumb[0], dumb[1], escape, q[atk]);
        });
    }

    @GameTest(template = "flat", timeoutTicks = 20, batch = "efficiency")
    public static void learnsWhatIsMoreEfficient(GameTestHelper helper) {
        net.minecraft.util.RandomSource rnd = net.minecraft.util.RandomSource.create(5L);
        de.nacedev.npcmod.ai.Efficiency e = new de.nacedev.npcmod.ai.Efficiency();
        String[] ways = {"stelle", "stollen"};
        float[] guess = {12.0F, 6.0F};
        // Am Anfang: die Schaetzung (bekannte Stelle) - dann zeigt die Erfahrung, dass der Stollen hier viel mehr bringt
        helper.assertTrue(e.choose("IRON", ways, guess, rnd) == 0, "Probiert die vielversprechende Schätzung nicht zuerst");
        int stollen = 0;
        for (int i = 0; i < 30; i++) {
            int m = e.choose("IRON", ways, guess, rnd);
            if (m == 1) stollen++;
            e.record("IRON:" + ways[m], m == 0 ? 2.0F : 20.0F, 1200L, false);
            e.record("IRON", m == 0 ? 2.0F : 20.0F, 1200L, true);
        }
        helper.assertTrue(stollen >= 20, "Hat nicht gelernt, dass der Stollen hier besser ist (" + stollen + "/30)");
        de.nacedev.npcmod.ai.Efficiency friend = new de.nacedev.npcmod.ai.Efficiency();
        helper.assertTrue(friend.learnFrom(e, 1.0F) > 0 && friend.rate("IRON:stollen", 0.0F) > friend.rate("IRON:stelle", 0.0F), "Tipp nicht weitergegeben");
        de.nacedev.npcmod.ai.Efficiency copy = new de.nacedev.npcmod.ai.Efficiency();
        copy.load(e.save());
        NpcMod.LOGGER.info("[NpcTest] Effizienz gelernt: Stollen {}/30 gewählt, {} | Freund weiß es jetzt auch: {}", stollen, e.top(2), copy.top(1));
        helper.succeed();
    }

    @GameTest(template = "flat", timeoutTicks = 1200, batch = "oretrip")
    public static void goesToKnownOreAndMinesTheVein(GameTestHelper helper) {
        helper.getLevel().setDayTime(1000);
        NpcEntity npc = npc(helper, new BlockPos(3, 3, 5), NpcJob.PLAYER, 0.0F);
        npc.settings.chat = false;
        npc.applySettings(false);
        npc.mind().debugNoSocial = true;
        npc.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        BlockPos[] vein = {new BlockPos(13, 3, 5), new BlockPos(13, 4, 5), new BlockPos(14, 3, 5), new BlockPos(14, 3, 6)};
        for (BlockPos v : vein) helper.setBlock(v, Blocks.IRON_ORE);
        npc.places().remember(de.nacedev.npcmod.ai.PlaceMemory.Kind.IRON, helper.absolutePos(vein[0]), helper.getLevel().dimension(), helper.getLevel().getGameTime());
        PlayerJob pj = (PlayerJob) npc.npcBrain().job();
        pj.debugForce = de.nacedev.npcmod.ai.Skill.IRON;
        helper.succeedWhen(() -> {
            noErrors(helper, npc);
            int left = 0;
            for (BlockPos v : vein) if (helper.getLevel().getBlockState(helper.absolutePos(v)).is(Blocks.IRON_ORE)) left++;
            int raw = Inv.count(npc.getInventory(), s -> s.is(Items.RAW_IRON));
            helper.assertTrue(left == 0 && raw >= 4, "Ader nicht abgebaut: " + left + " übrig, " + raw + " Roheisen" + info(helper, npc));
            NpcMod.LOGGER.info("[NpcTest] Zur bekannten Eisenader gegangen und alle {} Erze abgebaut (ohne Stollen)", raw);
            pj.debugForce = null;
            cleanup(npc);
        });
    }

    @GameTest(template = "field", timeoutTicks = 2400, batch = "farm")
    public static void farmsWheatHarvestsAndReplants(GameTestHelper helper) {
        helper.getLevel().setDayTime(1000);
        NpcEntity npc = npc(helper, new BlockPos(18, 6, 8), NpcJob.PLAYER, 0.0F);
        npc.settings.chat = false;
        npc.applySettings(false);
        npc.mind().debugNoSocial = true;
        npc.getInventory().addItem(new ItemStack(Items.STONE_HOE));
        npc.getInventory().addItem(new ItemStack(Items.WHEAT_SEEDS, 12));
        npc.getInventory().addItem(new ItemStack(Items.WATER_BUCKET));
        npc.getInventory().addItem(new ItemStack(Items.TORCH, 8));
        npc.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        PlayerJob pj = (PlayerJob) npc.npcBrain().job();
        pj.debugSetHouse(helper.absolutePos(new BlockPos(14, 6, 14)));
        pj.debugForce = de.nacedev.npcmod.ai.Skill.FARM;
        boolean[] ripened = {false};
        helper.onEachTick(() -> {
            if (ripened[0] || pj.field == null) return;
            int crops = 0;
            for (BlockPos p : BlockPos.betweenClosed(pj.field.offset(-2, 0, -2), pj.field.offset(2, 0, 2))) {
                if (helper.getLevel().getBlockState(p).is(Blocks.WHEAT)) crops++;
            }
            if (crops >= 8) {
                // Zeit vorspulen: drei Pflanzen sind reif
                int n = 0;
                for (BlockPos p : BlockPos.betweenClosed(pj.field.offset(-2, 0, -2), pj.field.offset(2, 0, 2))) {
                    if (n < 3 && helper.getLevel().getBlockState(p).is(Blocks.WHEAT)) {
                        helper.getLevel().setBlockAndUpdate(p, ((net.minecraft.world.level.block.CropBlock) Blocks.WHEAT).getStateForAge(7));
                        n++;
                    }
                }
                ripened[0] = true;
            }
        });
        helper.succeedWhen(() -> {
            noErrors(helper, npc);
            helper.assertTrue(pj.field != null, "Kein Feld angelegt" + info(helper, npc));
            int crops = 0, farmland = 0;
            for (BlockPos p : BlockPos.betweenClosed(pj.field.offset(-2, -1, -2), pj.field.offset(2, 0, 2))) {
                BlockState st = helper.getLevel().getBlockState(p);
                if (st.is(Blocks.WHEAT)) crops++;
                if (st.is(Blocks.FARMLAND)) farmland++;
            }
            int wheat = Inv.count(npc.getInventory(), s -> s.is(Items.WHEAT));
            helper.assertTrue(ripened[0] && wheat >= 3 && crops >= 8, "Feld: " + farmland + " Acker, " + crops + " Pflanzen, " + wheat + " Weizen geerntet, Licht "
                    + helper.getLevel().getRawBrightness(pj.field.offset(2, 0, 2), 0) + ", Himmel " + helper.getLevel().canSeeSky(pj.field) + info(helper, npc));
            boolean water = helper.getLevel().getFluidState(pj.field.below()).is(net.minecraft.tags.FluidTags.WATER);
            int light = helper.getLevel().getRawBrightness(pj.field.offset(2, 0, 2), 0);
            NpcMod.LOGGER.info("[NpcTest] Feld angelegt ({} Acker, Wasser in der Mitte: {}, Licht {}), {} Pflanzen, {} Weizen geerntet und neu gesät", farmland, water, light, crops, wheat);
            pj.debugForce = null;
            cleanup(npc);
        });
    }

    @GameTest(template = "flat", timeoutTicks = 1200, batch = "diamondarmor")
    public static void upgradesToDiamondArmor(GameTestHelper helper) {
        helper.getLevel().setDayTime(1000);
        NpcEntity npc = npc(helper, new BlockPos(5, 3, 5), NpcJob.PLAYER, 0.0F);
        npc.settings.chat = false;
        npc.applySettings(false);
        npc.mind().debugNoSocial = true;
        npc.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
        npc.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        npc.getInventory().addItem(new ItemStack(Items.DIAMOND_PICKAXE));
        npc.getInventory().addItem(new ItemStack(Items.DIAMOND, 30));
        npc.getInventory().addItem(new ItemStack(Items.CRAFTING_TABLE));
        npc.getInventory().addItem(new ItemStack(Items.STICK, 8));
        PlayerJob pj = (PlayerJob) npc.npcBrain().job();
        pj.debugForce = de.nacedev.npcmod.ai.Skill.CRAFT;
        helper.succeedWhen(() -> {
            noErrors(helper, npc);
            ItemStack chest = npc.getItemBySlot(EquipmentSlot.CHEST);
            helper.assertTrue(chest.is(Items.DIAMOND_CHESTPLATE), "Kein Diamantbrustpanzer an: " + chest + info(helper, npc));
            NpcMod.LOGGER.info("[NpcTest] Auf Diamantrüstung aufgerüstet (Rüstung {})", npc.getArmorValue());
            pj.debugForce = null;
            cleanup(npc);
        });
    }

    @GameTest(template = "flat", timeoutTicks = 600, batch = "combatlive")
    public static void playerModeFightsWithCombatBrain(GameTestHelper helper) {
        helper.getLevel().setDayTime(1000);
        NpcEntity n = social(helper, new BlockPos(5, 3, 5), "Kämpfer", false, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F, 0.9F);
        n.mind().debugNoSocial = true;
        n.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        n.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        Husk husk = helper.spawn(EntityType.HUSK, new BlockPos(9, 3, 5));
        de.nacedev.npcmod.ai.CombatBrain cb = de.nacedev.npcmod.ai.SharedBrains.combat();
        long before = cb == null ? 0L : cb.decisions;
        helper.succeedWhen(() -> {
            helper.assertTrue(cb != null, "Kein Kampf-Gehirn");
            helper.assertTrue(!husk.isAlive(), "Wüstenzombie lebt noch" + info(helper, n));
            helper.assertTrue(cb.decisions > before, "Kampf-Gehirn hat nicht entschieden");
            NpcMod.LOGGER.info("[NpcTest] Kampf mit dem Kampf-Gehirn gewonnen ({} Züge, zuletzt: {}, Leben {})", cb.decisions - before,
                    n.combatGoal != null ? n.combatGoal.lastMove : "?", n.getHealth());
            cleanup(n);
        });
    }

    @GameTest(template = "flat", timeoutTicks = 200, batch = "mobtarget")
    public static void monstersTreatPlayerNpcsLikePlayers(GameTestHelper helper) {
        helper.getLevel().setDayTime(18000);
        NpcEntity n = social(helper, new BlockPos(3, 3, 3), "Opfer", false, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F);
        n.mind().debugNoSocial = true;
        // Nicht unverwundbar: Unverwundbare (wie Spieler im Kreativmodus) greifen Monster nicht an
        n.settings.maxHealth = 60.0F;
        n.applySettings(false);
        n.setHealth(60.0F);
        net.minecraft.world.entity.monster.Zombie zombie = helper.spawn(EntityType.ZOMBIE, new BlockPos(10, 3, 3));
        net.minecraft.world.entity.monster.Creeper creeper = helper.spawn(EntityType.CREEPER, new BlockPos(3, 3, 11));
        helper.succeedWhen(() -> {
            helper.assertTrue(zombie.getTarget() == n, "Zombie greift den Spieler-NPC nicht an");
            helper.assertTrue(creeper.getTarget() == n, "Creeper geht nicht auf den Spieler-NPC los");
            NpcMod.LOGGER.info("[NpcTest] Monster behandeln Spieler-NPCs wie Spieler (Zombie und Creeper)");
            cleanup(n, zombie, creeper);
        });
    }

    @GameTest(template = "flat", timeoutTicks = 100, batch = "chatorder")
    public static void answersOnlyAfterThePlayer(GameTestHelper helper) {
        NpcEntity n = social(helper, new BlockPos(5, 3, 5), "Max", false, 0.7F, 0.7F, 0.7F, 0.3F, 0.3F, 0.7F, 0.5F);
        n.mind().debugNoSocial = true;
        net.minecraft.server.level.ServerPlayer player = new net.minecraft.server.level.ServerPlayer(helper.getLevel().getServer(), helper.getLevel(),
                new com.mojang.authlib.GameProfile(UUID.randomUUID(), "Nace"));
        BlockPos p = helper.absolutePos(new BlockPos(7, 3, 5));
        player.setPos(p.getX() + 0.5D, p.getY(), p.getZ() + 0.5D);
        int[] before = {0};
        helper.runAfterDelay(2, () -> {
            before[0] = n.repliesSent;
            de.nacedev.npcmod.event.ServerEvents.scheduleChat(player, "Max wie gehts dir?");
            // Im selben Moment (waehrend der Spieler-Nachricht) darf noch keine Antwort da sein
            helper.assertTrue(n.repliesSent == before[0], "Antwortet schon, bevor die Nachricht des Spielers im Chat steht");
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(n.repliesSent > before[0], "Keine Antwort");
            NpcMod.LOGGER.info("[NpcTest] Antwortet erst nach dem Spieler: \"{}\"", n.getSpeech());
            cleanup(n);
        });
    }

    @GameTest(template = "flat", timeoutTicks = 400, batch = "hunger")
    public static void hungerWorksLikeAPlayer(GameTestHelper helper) {
        helper.getLevel().setDayTime(1000);
        NpcEntity n = social(helper, new BlockPos(5, 3, 5), "Hungrig", false, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F);
        n.mind().debugNoSocial = true;
        helper.runAfterDelay(2, () -> {
            n.setHealth(10.0F);
            n.hunger.food = 20;
            n.hunger.saturation = 5.0F;
        });
        float[] healed = {-1.0F};
        helper.runAfterDelay(100, () -> {
            healed[0] = n.getHealth();
            helper.assertTrue(healed[0] > 10.0F, "Heilt nicht mit vollem Magen: " + healed[0]);
            n.hunger.food = 0;
            n.hunger.saturation = 0.0F;
            n.setHealth(20.0F);
        });
        helper.runAfterDelay(380, () -> {
            helper.assertTrue(n.getHealth() < 20.0F, "Verhungert nicht mit leerem Magen");
            n.hunger.eat(6, 0.6F);
            helper.assertTrue(n.hunger.food == 6, "Essen füllt den Hunger nicht");
            NpcMod.LOGGER.info("[NpcTest] Hunger wie ein Spieler: heilt satt ({} Leben), hungert leer ({} Leben)", healed[0], n.getHealth());
            cleanup(n);
            helper.succeed();
        });
    }

    @GameTest(template = "flat", timeoutTicks = 40, batch = "skilltoggle")
    public static void wandCanSwitchOffActivities(GameTestHelper helper) {
        NpcEntity n = social(helper, new BlockPos(5, 3, 5), "Sperre", false, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F);
        n.mind().debugNoSocial = true;
        n.getInventory().addItem(new ItemStack(Items.WOODEN_AXE));
        helper.runAfterDelay(2, () -> {
            PlayerJob pj = (PlayerJob) n.npcBrain().job();
            boolean[] before = pj.allowedSkillsPublic();
            helper.assertTrue(before[de.nacedev.npcmod.ai.Skill.WOOD.ordinal()], "Holz sammeln war gar nicht möglich");
            n.settings.setSkillDisabled("WOOD", true);
            n.settings.setSkillDisabled("EXPLORE", true);
            de.nacedev.npcmod.entity.NpcSettings copy = new de.nacedev.npcmod.entity.NpcSettings();
            copy.load(n.settings.save());
            helper.assertTrue(copy.skillDisabled("WOOD") && copy.skillDisabled("EXPLORE") && !copy.skillDisabled("STONE"), "Sperre nicht gespeichert");
            boolean[] after = pj.allowedSkillsPublic();
            helper.assertTrue(!after[de.nacedev.npcmod.ai.Skill.WOOD.ordinal()] && !after[de.nacedev.npcmod.ai.Skill.EXPLORE.ordinal()],
                    "Gesperrte Tätigkeit ist noch erlaubt");
            NpcMod.LOGGER.info("[NpcTest] Tätigkeiten mit dem Zauberstab gesperrt: {}", n.settings.disabledSkills);
            cleanup(n);
            helper.succeed();
        });
    }

    @GameTest(template = "flat", timeoutTicks = 200, batch = "bigbrain")
    public static void bigBrainIsHundredTimesBiggerAndLearns(GameTestHelper helper) {
        long params = de.nacedev.npcmod.ai.BigBrain.parameters();
        long old = 33578L;
        helper.assertTrue(params >= old * 100L, "Großhirn nicht 100x so groß: " + params);
        de.nacedev.npcmod.ai.BigBrain bb = new de.nacedev.npcmod.ai.BigBrain();
        bb.ready = true;
        java.util.Random r = new java.util.Random(5L);
        // Zwei Lagen, die sich nur darin unterscheiden, was er SIEHT (Lava vor ihm oder Baeume)
        long[] lava = new long[de.nacedev.npcmod.ai.Perception.WORDS], trees = new long[de.nacedev.npcmod.ai.Perception.WORDS];
        for (int i = 0; i < 120; i++) {
            int v = r.nextInt(de.nacedev.npcmod.ai.Perception.VOXELS);
            lava[(2 * de.nacedev.npcmod.ai.Perception.VOXELS + v) >>> 6] |= 1L << ((2 * de.nacedev.npcmod.ai.Perception.VOXELS + v) & 63);
            int w = r.nextInt(de.nacedev.npcmod.ai.Perception.VOXELS);
            trees[(3 * de.nacedev.npcmod.ai.Perception.VOXELS + w) >>> 6] |= 1L << ((3 * de.nacedev.npcmod.ai.Perception.VOXELS + w) & 63);
        }
        float[] senses = new float[de.nacedev.npcmod.ai.BigBrain.SENSES];
        senses[0] = 1.0F;
        de.nacedev.npcmod.ai.BigBrain.State a = new de.nacedev.npcmod.ai.BigBrain.State(lava, senses), b = new de.nacedev.npcmod.ai.BigBrain.State(trees, senses);
        int wood = de.nacedev.npcmod.ai.Skill.WOOD.ordinal(), explore = de.nacedev.npcmod.ai.Skill.EXPLORE.ordinal();
        float[] hurt = new float[de.nacedev.npcmod.ai.BigBrain.PRED];
        hurt[0] = -0.8F;
        float[] nothing = new float[de.nacedev.npcmod.ai.BigBrain.PRED];
        float before = bb.surprise(a, wood, hurt);
        long t0 = System.currentTimeMillis();
        for (int i = 0; i < 240; i++) {
            bb.learnNow(a, wood, -3.0F, hurt);
            bb.learnNow(a, explore, 1.0F, nothing);
            bb.learnNow(b, wood, 2.0F, nothing);
            bb.learnNow(b, explore, 0.0F, nothing);
        }
        long ms = System.currentTimeMillis() - t0;
        float[] qa = bb.q(a), qb = bb.q(b);
        float after = bb.surprise(a, wood, hurt);
        helper.assertTrue(qa[explore] > qa[wood] && qb[wood] > qb[explore], "Großhirn unterscheidet die Lagen nicht: " + qa[wood] + "/" + qa[explore] + " | " + qb[wood] + "/" + qb[explore]);
        helper.assertTrue(after < before * 0.5F, "Vorhersage lernt nicht: " + before + " -> " + after);
        de.nacedev.npcmod.ai.BigBrain shared = de.nacedev.npcmod.ai.SharedBrains.bigAny();
        NpcMod.LOGGER.info("[NpcTest] Großhirn: {} Werte ({}x), sieht Lava/Bäume: Q {}/{} | {}/{}, Überraschung {} -> {}, 960 Lernschritte in {} ms, gemeinsames Großhirn: {}",
                params, params / old, qa[wood], qa[explore], qb[wood], qb[explore], before, after, ms, shared == null ? "lädt" : shared.status);
        helper.succeed();
    }

    @GameTest(template = "field", timeoutTicks = 1600, batch = "freebuild")
    public static void buildsWhatItFeelsLike(GameTestHelper helper) {
        helper.getLevel().setDayTime(1000);
        NpcEntity npc = npc(helper, new BlockPos(18, 6, 8), NpcJob.PLAYER, 0.0F);
        npc.settings.chat = false;
        npc.applySettings(false);
        npc.mind().debugNoSocial = true;
        npc.getInventory().addItem(new ItemStack(Items.OAK_PLANKS, 64));
        npc.getInventory().addItem(new ItemStack(Items.OAK_PLANKS, 64));
        npc.getInventory().addItem(new ItemStack(Items.TORCH, 8));
        npc.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        PlayerJob pj = (PlayerJob) npc.npcBrain().job();
        pj.debugSetHouse(helper.absolutePos(new BlockPos(14, 6, 14)));
        pj.debugForce = de.nacedev.npcmod.ai.Skill.BUILD;
        helper.succeedWhen(() -> {
            noErrors(helper, npc);
            helper.assertTrue(pj.freeBuildCount() >= 1 || pj.freeBuildBlocks >= 6, "Noch nichts Eigenes gebaut (" + pj.freeBuildWhy + ", "
                    + pj.freeBuildBlocks + " Blöcke)" + info(helper, npc));
            NpcMod.LOGGER.info("[NpcTest] Frei gebaut, worauf er Lust hatte: {} ({} Bauwerk(e), {} Blöcke)", pj.lastFreeBuildName(), pj.freeBuildCount(),
                    pj.freeBuildBlocks);
            pj.debugForce = null;
            cleanup(npc);
        });
    }

    /**
     * Sprachmodell-Anbindung von Anfang bis Ende: ein kleiner Test-Server im Spiel spielt das Sprachmodell (wie Ollama).
     * Geprueft wird der echte Weg: Anfrage mit Charakter + Lage + Nachricht, Antwort kommt spaeter, wird aufgeraeumt
     * (Denk-Block, Name davor) und NACH der Nachricht des Spielers gesagt; eigenes Nachdenken liefert Gedanke + Vorschlag.
     */
    @GameTest(template = "flat", timeoutTicks = 600, batch = "llm")
    public static void ownWordsAndThoughtsViaLanguageModel(GameTestHelper helper) {
        java.util.List<String> requests = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
        com.sun.net.httpserver.HttpServer http;
        try {
            http = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        } catch (java.io.IOException e) {
            throw new net.minecraft.gametest.framework.GameTestAssertException("Test-Server startet nicht: " + e);
        }
        http.createContext("/v1/chat/completions", ex -> {
            String body = new String(ex.getRequestBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            requests.add(body);
            String content = body.contains("als_naechstes")
                    ? "{\\\"gedanke\\\": \\\"Mir ist kalt und ich habe kaum Holz. Ich sollte Holz sammeln.\\\", \\\"als_naechstes\\\": \\\"WOOD\\\", \\\"sagen\\\": \\\"\\\"}"
                    : "<think>Er fragt, wie es mir geht.</think>Max: Mir geht's gut, danke! Ich hacke gerade Holz für mein Haus.";
            String json = "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"" + content + "\"}}]}";
            try {
                Thread.sleep(300L);
            } catch (InterruptedException ignored) {
            }
            byte[] out = json.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(200, out.length);
            ex.getResponseBody().write(out);
            ex.close();
        });
        http.start();
        de.nacedev.npcmod.ai.llm.Llm.testUrl = "http://127.0.0.1:" + http.getAddress().getPort() + "/v1/chat/completions";
        de.nacedev.npcmod.ai.llm.Llm.testModel = "test-modell";
        de.nacedev.npcmod.ai.llm.Llm.resetForTest();
        helper.getLevel().setDayTime(1000);
        NpcEntity n = social(helper, new BlockPos(5, 3, 5), "Max", false, 0.8F, 0.7F, 0.7F, 0.3F, 0.3F, 0.8F, 0.6F);
        n.mind().debugNoSocial = true;
        n.addTag(de.nacedev.npcmod.ai.llm.Llm.TEST_TAG);
        net.minecraft.server.level.ServerPlayer player = new net.minecraft.server.level.ServerPlayer(helper.getLevel().getServer(), helper.getLevel(),
                new com.mojang.authlib.GameProfile(UUID.randomUUID(), "Nace"));
        BlockPos p = helper.absolutePos(new BlockPos(7, 3, 5));
        player.setPos(p.getX() + 0.5D, p.getY(), p.getZ() + 0.5D);
        int[] before = {0};
        boolean[] thinking = {false};
        String[] reply = {null};
        helper.runAfterDelay(2, () -> {
            before[0] = n.repliesSent;
            helper.assertTrue(de.nacedev.npcmod.ai.llm.Voice.canSpeak(n), "Sprachmodell nicht benutzbar: " + de.nacedev.npcmod.ai.llm.Llm.state());
            de.nacedev.npcmod.event.ServerEvents.handleChat(player, "Max, wie geht es dir?");
            helper.assertTrue(n.repliesSent == before[0], "Antwort kam sofort statt vom Sprachmodell");
        });
        helper.onEachTick(() -> {
            if (reply[0] == null && before[0] >= 0 && n.repliesSent > before[0]) reply[0] = n.getSpeech();
            if (!thinking[0] && reply[0] != null && n.npcBrain().job() instanceof PlayerJob pj) {
                thinking[0] = true;
                pj.thoughts.debugThink(pj, "");
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(reply[0] != null, "Noch keine Antwort (" + de.nacedev.npcmod.ai.llm.Llm.state() + ")");
            String said = reply[0];
            helper.assertTrue(said.equals("Mir geht's gut, danke! Ich hacke gerade Holz für mein Haus."), "Antwort nicht richtig übernommen: " + said);
            String req = requests.isEmpty() ? "" : requests.get(0);
            helper.assertTrue(req.contains("Nace") && req.contains("wie geht es dir") && req.contains("Max") && req.contains("test-modell"),
                    "Anfrage ohne Nachricht/Charakter: " + req);
            PlayerJob pj = (PlayerJob) n.npcBrain().job();
            helper.assertTrue(pj.thoughts.suggestion == de.nacedev.npcmod.ai.Skill.WOOD && pj.thoughts.thought.contains("Holz"),
                    "Kein eigener Gedanke: '" + pj.thoughts.thought + "' Vorschlag " + pj.thoughts.suggestion);
            boolean[] ok = pj.allowedSkillsPublic();
            float[] adv = pj.thoughts.advice(ok, helper.getLevel().getGameTime());
            helper.assertTrue(!ok[de.nacedev.npcmod.ai.Skill.WOOD.ordinal()] || adv != null && adv[de.nacedev.npcmod.ai.Skill.WOOD.ordinal()] > 0.0F,
                    "Gedanke beeinflusst die Entscheidung nicht");
            NpcMod.LOGGER.info("[NpcTest] Sprachmodell-Anbindung: Antwort \"{}\", Gedanke \"{}\" -> {} ({} Anfragen, {} Zeichen Kontext)",
                    said, pj.thoughts.thought, pj.thoughts.suggestion, requests.size(), req.length());
            de.nacedev.npcmod.ai.llm.Llm.testUrl = null;
            de.nacedev.npcmod.ai.llm.Llm.testModel = null;
            http.stop(0);
            cleanup(n);
        });
    }

    // ------------------------------------------------------------------ 1.2: Bewegung, Befreien, Gehirn, Familie, Haus, Markt, Endportal

    @GameTest(template = "flat", timeoutTicks = 300, batch = "walkspeed")
    public static void walksAtPlayerSpeed(GameTestHelper helper) {
        NpcEntity npc = npc(helper, new BlockPos(1, 3, 2), NpcJob.STAND, 0.0F);
        npc.settings.chat = false;
        npc.applySettings(false);
        npc.setHome(helper.absolutePos(new BlockPos(18, 3, 2)), 0.0F);
        long start = helper.getTick();
        double[] maxSpeed = {0.0D};
        helper.onEachTick(() -> maxSpeed[0] = Math.max(maxSpeed[0], npc.getDeltaMovement().horizontalDistance()));
        helper.succeedWhen(() -> {
            BlockPos rel = npc.blockPosition().subtract(helper.absolutePos(BlockPos.ZERO));
            helper.assertTrue(rel.getX() >= 17, "Noch nicht angekommen" + info(helper, npc));
            long ticks = helper.getTick() - start;
            double perSec = 17.0D / ticks * 20.0D;
            helper.assertTrue(perSec < 5.2D, String.format(java.util.Locale.ROOT, "Zu schnell: %.1f Blöcke/s (Spieler gehen 4,3)", perSec));
            helper.assertTrue(perSec > 3.0D, String.format(java.util.Locale.ROOT, "Zu langsam: %.1f Blöcke/s", perSec));
            helper.assertTrue(maxSpeed[0] < 0.26D, "Spitzentempo zu hoch: " + maxSpeed[0]);
            NpcMod.LOGGER.info("[NpcTest] Geht wie ein Spieler: {} Blöcke/s (Spitze {} Blöcke/Tick)", String.format(java.util.Locale.ROOT, "%.2f", perSec),
                    String.format(java.util.Locale.ROOT, "%.3f", maxSpeed[0]));
            cleanup(npc);
        });
    }

    @GameTest(template = "field", timeoutTicks = 400, batch = "sprintjump")
    public static void sprintsAndJumpsOnLongWays(GameTestHelper helper) {
        helper.getLevel().setDayTime(1000);
        NpcEntity npc = social(helper, new BlockPos(2, 6, 18), "Renner", false, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F);
        npc.mind().debugNoSocial = true;
        npc.setHome(helper.absolutePos(new BlockPos(33, 6, 18)), 0.0F);
        boolean[] seen = {false, false};
        helper.onEachTick(() -> {
            if (npc.isSprinting()) seen[0] = true;
            if (npc.isSprinting() && !npc.onGround() && !npc.isInWater() && npc.getDeltaMovement().y > 0.1D) seen[1] = true;
        });
        long start = helper.getTick();
        helper.succeedWhen(() -> {
            BlockPos rel = npc.blockPosition().subtract(helper.absolutePos(BlockPos.ZERO));
            helper.assertTrue(rel.getX() >= 31, "Noch nicht angekommen" + info(helper, npc));
            helper.assertTrue(seen[0], "Ist nie gerannt");
            helper.assertTrue(seen[1], "Ist beim Rennen nie gesprungen");
            NpcMod.LOGGER.info("[NpcTest] Rennt und springt auf langen Wegen: 31 Blöcke in {} Ticks", helper.getTick() - start);
            cleanup(npc);
        });
    }

    @GameTest(template = "flat", timeoutTicks = 900, batch = "unstuck")
    public static void digsItselfOutOfAPit(GameTestHelper helper) {
        helper.getLevel().setDayTime(1000);
        NpcEntity npc = social(helper, new BlockPos(5, 3, 5), "Grube", false, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F);
        npc.mind().debugNoSocial = true;
        npc.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        // Eingemauert: ringsum Stein, drei Bloecke hoch
        for (int y = 3; y <= 5; y++) {
            for (Direction d : Direction.Plane.HORIZONTAL) helper.setBlock(new BlockPos(5, y, 5).relative(d), Blocks.STONE);
        }
        helper.setBlock(new BlockPos(5, 6, 5), Blocks.STONE);
        npc.setHome(helper.absolutePos(new BlockPos(14, 3, 5)), 0.0F);
        helper.succeedWhen(() -> {
            BlockPos rel = npc.blockPosition().subtract(helper.absolutePos(BlockPos.ZERO));
            helper.assertTrue(rel.getX() >= 12, "Steckt noch fest" + info(helper, npc));
            NpcMod.LOGGER.info("[NpcTest] Hat sich selbst befreit ({}x){}", ((PlayerJob) npc.npcBrain().job()).aiSummary().getInt("Freed"), info(helper, npc));
            cleanup(npc);
        });
    }

    @GameTest(template = "flat", timeoutTicks = 20, batch = "brainlearn")
    public static void brainLearnsWhatPays(GameTestHelper helper) {
        net.minecraft.util.RandomSource rnd = net.minecraft.util.RandomSource.create(7L);
        de.nacedev.npcmod.ai.Brain brain = new de.nacedev.npcmod.ai.Brain(rnd);
        brain.decisions = 3000;
        int n = de.nacedev.npcmod.ai.Skill.COUNT;
        float[] state = new float[de.nacedev.npcmod.ai.Brain.INPUTS];
        state[0] = 1.0F;
        state[5] = 0.5F;
        boolean[] ok = new boolean[n];
        ok[0] = ok[1] = ok[2] = true;
        float[] instinct = new float[n];
        instinct[0] = 1.0F;
        int picksOfBest = 0;
        for (int i = 0; i < 600; i++) {
            int a = brain.choose(state, ok, instinct, rnd);
            brain.begin(a, state, i * 100L);
            brain.reward(a == 1 ? 2.0F : -1.0F, a == 1 ? "gut" : "schlecht");
            brain.finish(state, ok, true, i * 100L + 50L, rnd);
            if (i >= 550 && a == 1) picksOfBest++;
        }
        float[] q = brain.net.forward(state);
        helper.assertTrue(picksOfBest >= 40, "Hat nicht gelernt, was sich lohnt: " + picksOfBest + "/50, Q=" + q[0] + "/" + q[1] + "/" + q[2]);
        helper.assertTrue(q[1] > q[0] + 1.0F, "Werte nicht gelernt: Q=" + q[0] + "/" + q[1]);
        // Speichern und Laden
        de.nacedev.npcmod.ai.Brain copy = new de.nacedev.npcmod.ai.Brain(net.minecraft.util.RandomSource.create(99L));
        copy.load(brain.save());
        float[] q2 = copy.net.forward(state);
        helper.assertTrue(Math.abs(q2[1] - q[1]) < 1.0E-4F && copy.decisions == brain.decisions, "Gehirn wurde nicht richtig gespeichert");
        helper.assertTrue(brain.parameters() >= 32420, "Gehirn ist nicht 10x so groß: " + brain.parameters() + " Werte");
        NpcMod.LOGGER.info("[NpcTest] Gehirn lernt gegen den Instinkt: {}/50 richtige Wahl, Q={}/{}/{}", picksOfBest, q[0], q[1], q[2]);
        helper.succeed();
    }

    @GameTest(template = "flat", timeoutTicks = 600, batch = "family")
    public static void loversGetAChild(GameTestHelper helper) {
        helper.getLevel().setDayTime(1000);
        NpcEntity a = social(helper, new BlockPos(6, 3, 8), "Mara", true, 0.9F, 0.8F, 0.8F, 0.2F, 0.1F, 0.9F, 0.6F);
        NpcEntity b = social(helper, new BlockPos(9, 3, 8), "Tom", true, 0.85F, 0.85F, 0.8F, 0.2F, 0.1F, 0.85F, 0.6F);
        a.mind().relation(b).change(85.0F, 60.0F);
        b.mind().relation(a).change(85.0F, 60.0F);
        a.aiBrain().decisions = 40;
        b.aiBrain().decisions = 40;
        NpcEntity[] child = {null};
        helper.onEachTick(() -> {
            if (child[0] == null && a.mind().family.partner != null && de.nacedev.npcmod.social.Family.canHaveChild(a, b)) {
                child[0] = de.nacedev.npcmod.social.Family.haveChild(a, b, helper.absolutePos(new BlockPos(8, 3, 11)));
                if (child[0] != null) child[0].setChildTicks(60);
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(b.getUUID().equals(a.mind().family.partner) && a.getUUID().equals(b.mind().family.partner),
                    "Nicht verliebt |" + rel(a, b) + rel(b, a));
            NpcEntity c = child[0];
            helper.assertTrue(c != null && c.isAlive(), "Kein Kind bekommen");
            helper.assertTrue(a.mind().family.children.contains(c.settings.name) && c.mind().family.parentIds.contains(b.getUUID()), "Familie stimmt nicht");
            helper.assertTrue(c.aiBrain().decisions > 0, "Kind hat kein Gehirn geerbt");
            helper.assertTrue(!c.isChild() && Math.abs(c.getScale() - 1.0F) < 0.01F, "Kind ist nicht erwachsen geworden (Größe " + c.getScale() + ")");
            NpcMod.LOGGER.info("[NpcTest] Paar {} & {} hat ein Kind: {} ({})", a.settings.name, b.settings.name, c.settings.name, c.mind().traits.describe());
            cleanup(a, b, c);
        });
    }

    /** Ein haessliches Haus: Waende aus Erde, Bruchstein und Andesit, Flachdach, keine Fenster. */
    private static BlockPos uglyHouse(GameTestHelper helper, BlockPos o) {
        Block[] mix = {Blocks.COBBLESTONE, Blocks.DIRT, Blocks.COBBLESTONE, Blocks.ANDESITE, Blocks.COBBLESTONE};
        int i = 0;
        for (int dy = 0; dy < 3; dy++) {
            for (int dx = 0; dx < 7; dx++) {
                for (int dz = 0; dz < 7; dz++) {
                    boolean edge = dx == 0 || dz == 0 || dx == 6 || dz == 6;
                    if (!edge || dx == 3 && dz == 0 && dy < 2) continue;
                    helper.setBlock(o.offset(dx, dy, dz), mix[i++ % mix.length]);
                }
            }
        }
        for (int dx = 0; dx < 7; dx++) {
            for (int dz = 0; dz < 7; dz++) helper.setBlock(o.offset(dx, 3, dz), Blocks.OAK_PLANKS);
        }
        return helper.absolutePos(o);
    }

    @GameTest(template = "flat", timeoutTicks = 4000, batch = "beauty")
    public static void makesUglyHousePrettier(GameTestHelper helper) {
        helper.getLevel().setDayTime(1000);
        BlockPos o = uglyHouse(helper, new BlockPos(6, 3, 6));
        NpcEntity npc = npc(helper, new BlockPos(9, 3, 3), NpcJob.PLAYER, 0.0F);
        npc.settings.chat = false;
        npc.applySettings(false);
        npc.mind().debugNoSocial = true;
        npc.getInventory().addItem(new ItemStack(Items.COBBLESTONE, 64));
        npc.getInventory().addItem(new ItemStack(Items.GLASS_PANE, 16));
        npc.getInventory().addItem(new ItemStack(Items.OAK_STAIRS, 40));
        npc.getInventory().addItem(new ItemStack(Items.TORCH, 16));
        npc.getInventory().addItem(new ItemStack(Items.OAK_PLANKS, 40));
        npc.getInventory().addItem(new ItemStack(Items.OAK_LOG, 16));
        npc.getInventory().addItem(new ItemStack(Items.CRAFTING_TABLE));
        npc.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        PlayerJob pj = (PlayerJob) npc.npcBrain().job();
        pj.debugSetHouse(o);
        pj.debugForce = de.nacedev.npcmod.ai.Skill.BEAUTIFY;
        int[] first = {-1};
        helper.onEachTick(() -> {
            if (first[0] < 0 && pj.beauty() >= 0) first[0] = pj.beauty();
        });
        helper.succeedWhen(() -> {
            noErrors(helper, npc);
            helper.assertTrue(first[0] >= 0 && pj.beauty() >= first[0] + 30, "Haus nicht schöner: vorher " + first[0] + " jetzt " + pj.beauty()
                    + " Mängel: " + pj.beautyFlaws() + info(helper, npc));
            NpcMod.LOGGER.info("[NpcTest] Haus verschönert: {} -> {} Punkte (übrig: {})", first[0], pj.beauty(), pj.beautyFlaws());
            cleanup(npc);
        });
    }

    @GameTest(template = "flat", timeoutTicks = 1200, batch = "market")
    public static void tradesOnTheMarket(GameTestHelper helper) {
        helper.getLevel().setDayTime(1000);
        NpcEntity a = social(helper, new BlockPos(4, 3, 4), "Händler", false, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F);
        NpcEntity b = social(helper, new BlockPos(6, 3, 4), "Käufer", false, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F);
        a.mind().debugNoSocial = true;
        b.mind().debugNoSocial = true;
        de.nacedev.npcmod.social.AllianceData data = de.nacedev.npcmod.social.AllianceData.get(helper.getLevel().getServer());
        de.nacedev.npcmod.social.AllianceData.Alliance al = data.create(a.getUUID(), a.settings.name, false, helper.getLevel().random, helper.getLevel().getGameTime());
        data.add(al, b.getUUID(), b.settings.name, false);
        al.base = helper.absolutePos(new BlockPos(10, 3, 10));
        for (int i = 0; i < 3; i++) a.getInventory().addItem(new ItemStack(Items.COBBLESTONE, 64));
        b.mind().taler = 60;
        de.nacedev.npcmod.ai.WorldMind world = de.nacedev.npcmod.ai.WorldMind.get(helper.getLevel().getServer());
        world.stock.remove("minecraft:cobblestone");
        PlayerJob pa = (PlayerJob) a.npcBrain().job();
        PlayerJob pb = (PlayerJob) b.npcBrain().job();
        pa.debugSocialOnly = false;
        pa.debugForce = de.nacedev.npcmod.ai.Skill.TRADE;
        helper.runAfterDelay(300, () -> {
            pa.debugForce = null;
            pa.debugSocialOnly = true;
            pb.debugSocialOnly = false;
            pb.debugForce = de.nacedev.npcmod.ai.Skill.TRADE;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(a.mind().taler > 0, "Händler hat nichts verkauft" + info(helper, a));
            int cobble = Inv.count(b.getInventory(), s -> s.is(Items.COBBLESTONE));
            helper.assertTrue(cobble >= 32 && b.mind().taler < 60, "Käufer hat nichts gekauft (Bruchstein " + cobble + ", Taler " + b.mind().taler + ")" + info(helper, b));
            NpcMod.LOGGER.info("[NpcTest] Markt: Händler hat {} Taler, Käufer hat {} Bruchstein gekauft (noch {} Taler)", a.mind().taler, cobble, b.mind().taler);
            pb.debugForce = null;
            data.remove(al, a.getUUID());
            data.remove(al, b.getUUID());
            cleanup(a, b);
        });
    }

    @GameTest(template = "flat", timeoutTicks = 400, batch = "eyes")
    public static void craftsEyesOfEnder(GameTestHelper helper) {
        NpcEntity npc = social(helper, new BlockPos(5, 3, 5), "Augenmacher", false, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F);
        npc.mind().debugNoSocial = true;
        npc.getInventory().addItem(new ItemStack(Items.BLAZE_ROD, 2));
        npc.getInventory().addItem(new ItemStack(Items.ENDER_PEARL, 4));
        PlayerJob pj = (PlayerJob) npc.npcBrain().job();
        pj.debugSocialOnly = false;
        pj.debugForce = de.nacedev.npcmod.ai.Skill.EYES;
        helper.succeedWhen(() -> {
            int eyes = Inv.count(npc.getInventory(), s -> s.is(Items.ENDER_EYE));
            helper.assertTrue(eyes >= 4, "Nur " + eyes + " Enderaugen" + info(helper, npc));
            NpcMod.LOGGER.info("[NpcTest] {} Enderaugen hergestellt", eyes);
            pj.debugForce = null;
            cleanup(npc);
        });
    }

    @GameTest(template = "flat", timeoutTicks = 1500, batch = "endportal")
    public static void opensTheEndPortal(GameTestHelper helper) {
        helper.getLevel().setDayTime(1000);
        BlockPos c = new BlockPos(10, 3, 10);
        for (int i = -1; i <= 1; i++) {
            helper.setBlock(c.offset(i, 0, -2), Blocks.END_PORTAL_FRAME.defaultBlockState().setValue(net.minecraft.world.level.block.EndPortalFrameBlock.FACING, Direction.SOUTH));
            helper.setBlock(c.offset(i, 0, 2), Blocks.END_PORTAL_FRAME.defaultBlockState().setValue(net.minecraft.world.level.block.EndPortalFrameBlock.FACING, Direction.NORTH));
            helper.setBlock(c.offset(-2, 0, i), Blocks.END_PORTAL_FRAME.defaultBlockState().setValue(net.minecraft.world.level.block.EndPortalFrameBlock.FACING, Direction.EAST));
            helper.setBlock(c.offset(2, 0, i), Blocks.END_PORTAL_FRAME.defaultBlockState().setValue(net.minecraft.world.level.block.EndPortalFrameBlock.FACING, Direction.WEST));
        }
        NpcEntity npc = social(helper, new BlockPos(4, 3, 4), "Portalöffner", false, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F);
        npc.mind().debugNoSocial = true;
        npc.getInventory().addItem(new ItemStack(Items.ENDER_EYE, 12));
        PlayerJob pj = (PlayerJob) npc.npcBrain().job();
        de.nacedev.npcmod.ai.WorldMind.Team team = pj.debugTeam();
        team.portalOpen = false;
        team.endPortal = null;
        team.stronghold = helper.absolutePos(c);
        pj.debugSocialOnly = false;
        pj.debugForce = de.nacedev.npcmod.ai.Skill.END;
        UUID id = npc.getUUID();
        helper.succeedWhen(() -> {
            BlockPos mid = helper.absolutePos(c);
            helper.assertTrue(helper.getLevel().getBlockState(mid).is(Blocks.END_PORTAL), "Endportal nicht geöffnet (fehlen " + team.framesMissing + ")" + info(helper, npc));
            helper.assertTrue(team.portalOpen, "Team weiß nichts vom offenen Portal");
            NpcMod.LOGGER.info("[NpcTest] Endportal mit 12 Enderaugen geöffnet");
            pj.debugForce = null;
            team.stronghold = null;
            team.endPortal = null;
            team.portalOpen = false;
            for (int i = -1; i <= 1; i++) {
                for (int j = -1; j <= 1; j++) helper.setBlock(c.offset(i, 0, j), Blocks.AIR);
            }
            Entity e = helper.getLevel().getServer().getLevel(Level.END) != null ? helper.getLevel().getServer().getLevel(Level.END).getEntity(id) : null;
            cleanup(npc, e);
        });
    }

    // ------------------------------------------------------------------ 1.3: eigene Wegplanung und Nachdenken

    /** Ein Spieler-NPC, der nichts anderes tut, als zu seiner Heimat zu gehen. */
    private static NpcEntity walker(GameTestHelper helper, BlockPos at, String name, BlockPos home) {
        helper.getLevel().setDayTime(1000);
        NpcEntity npc = social(helper, at, name, false, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F);
        npc.mind().debugNoSocial = true;
        npc.setHome(helper.absolutePos(home), 0.0F);
        return npc;
    }

    @GameTest(template = "flat", timeoutTicks = 900, batch = "planwall")
    public static void plansThroughAWall(GameTestHelper helper) {
        // Ziel in einem geschlossenen Steinraum ohne Tuer
        for (int x = 12; x <= 16; x++) {
            for (int z = 12; z <= 16; z++) {
                for (int y = 3; y <= 6; y++) {
                    boolean wall = x == 12 || x == 16 || z == 12 || z == 16 || y == 6;
                    helper.setBlock(new BlockPos(x, y, z), wall ? Blocks.STONE : Blocks.AIR);
                }
            }
        }
        NpcEntity npc = walker(helper, new BlockPos(4, 3, 14), "Wanddurchbrecher", new BlockPos(14, 3, 14));
        npc.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        helper.succeedWhen(() -> {
            BlockPos rel = npc.blockPosition().subtract(helper.absolutePos(BlockPos.ZERO));
            helper.assertTrue(rel.getX() >= 13 && rel.getX() <= 15 && rel.getZ() >= 13 && rel.getZ() <= 15, "Nicht im Raum angekommen" + info(helper, npc));
            NpcMod.LOGGER.info("[NpcTest] Weg durch die Wand selbst geplant ({}){}", ((PlayerJob) npc.npcBrain().job()).aiSummary().getString("Plans"), info(helper, npc));
            cleanup(npc);
        });
    }

    @GameTest(template = "flat", timeoutTicks = 900, batch = "planpillar")
    public static void pillarsUpOntoATower(GameTestHelper helper) {
        for (int y = 3; y <= 6; y++) helper.setBlock(new BlockPos(14, y, 14), Blocks.STONE);
        NpcEntity npc = walker(helper, new BlockPos(6, 3, 14), "Turmbauer", new BlockPos(14, 7, 14));
        npc.getInventory().addItem(new ItemStack(Items.COBBLESTONE, 32));
        helper.succeedWhen(() -> {
            BlockPos rel = npc.blockPosition().subtract(helper.absolutePos(BlockPos.ZERO));
            helper.assertTrue(rel.getX() == 14 && rel.getZ() == 14 && rel.getY() == 7, "Nicht oben auf dem Turm" + info(helper, npc));
            NpcMod.LOGGER.info("[NpcTest] Hochgebaut und auf den Turm gestiegen ({})", ((PlayerJob) npc.npcBrain().job()).aiSummary().getString("Plans"));
            cleanup(npc);
        });
    }

    @GameTest(template = "flat", timeoutTicks = 1200, batch = "planbridge")
    public static void bridgesOverAGap(GameTestHelper helper) {
        // Eine Insel aus Stein ueber der Wiese, getrennt durch eine Luecke - Ziel auf der anderen Seite
        for (int x = 2; x <= 17; x++) {
            for (int z = 12; z <= 14; z++) {
                boolean gap = x >= 8 && x <= 11;
                helper.setBlock(new BlockPos(x, 6, z), gap ? Blocks.AIR : Blocks.STONE);
            }
        }
        for (int y = 3; y <= 5; y++) {
            for (int x = 8; x <= 11; x++) {
                for (int z = 12; z <= 14; z++) helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
            }
        }
        // Die Wiese unter der Luecke wird zur tiefen Grube (so kann man nicht einfach runterspringen und drumherum gehen)
        for (int x = 8; x <= 11; x++) {
            for (int z = 12; z <= 14; z++) helper.setBlock(new BlockPos(x, 2, z), Blocks.LAVA);
        }
        for (int x = 2; x <= 17; x++) {
            for (int z : new int[]{11, 15}) {
                for (int y = 3; y <= 9; y++) helper.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
            }
        }
        NpcEntity npc = walker(helper, new BlockPos(3, 7, 13), "Brückenbauer", new BlockPos(15, 7, 13));
        npc.getInventory().addItem(new ItemStack(Items.COBBLESTONE, 32));
        helper.succeedWhen(() -> {
            BlockPos rel = npc.blockPosition().subtract(helper.absolutePos(BlockPos.ZERO));
            helper.assertTrue(rel.getX() >= 14 && rel.getY() == 7, "Nicht über die Lücke gekommen" + info(helper, npc));
            helper.assertTrue(npc.getHealth() >= npc.getMaxHealth() - 0.5F && !npc.isOnFire(), "Hat sich verletzt");
            NpcMod.LOGGER.info("[NpcTest] Brücke über die Lücke gebaut ({})", ((PlayerJob) npc.npcBrain().job()).aiSummary().getString("Plans"));
            for (int x = 8; x <= 11; x++) {
                for (int z = 12; z <= 14; z++) helper.setBlock(new BlockPos(x, 2, z), Blocks.GRASS_BLOCK);
            }
            cleanup(npc);
        });
    }

    @GameTest(template = "flat", timeoutTicks = 1200, batch = "thinking")
    public static void noticesUnreachableGoalAndThinks(GameTestHelper helper) {
        // Heimat in einem Kasten aus Grundgestein: dort kommt niemand hin
        for (int x = 14; x <= 16; x++) {
            for (int z = 14; z <= 16; z++) {
                for (int y = 2; y <= 5; y++) {
                    boolean inside = x == 15 && z == 15 && (y == 3 || y == 4);
                    helper.setBlock(new BlockPos(x, y, z), inside ? Blocks.AIR : Blocks.BEDROCK);
                }
            }
        }
        NpcEntity npc = walker(helper, new BlockPos(4, 3, 4), "Grübler", new BlockPos(15, 3, 15));
        npc.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        PlayerJob pj = (PlayerJob) npc.npcBrain().job();
        pj.debugFastThinking();
        helper.succeedWhen(() -> {
            helper.assertTrue(pj.debugProblems() >= 1, "Hat das Problem nicht bemerkt" + info(helper, npc));
            NpcMod.LOGGER.info("[NpcTest] Unerreichbares Ziel erkannt und nachgedacht: {}", pj.thinkingText());
            for (int x = 14; x <= 16; x++) {
                for (int z = 14; z <= 16; z++) {
                    for (int y = 3; y <= 5; y++) helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
                    helper.setBlock(new BlockPos(x, 2, z), Blocks.GRASS_BLOCK);
                }
            }
            cleanup(npc);
        });
    }
}
