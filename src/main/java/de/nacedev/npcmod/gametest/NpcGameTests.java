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
            // Stillhalten, damit der NPC nicht gleich wieder aus dem Portal laeuft (hier zaehlt nur die Reise)
            npc.setNoAi(true);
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
    public static void learnsFromDeath(GameTestHelper helper) {
        NpcEntity n = social(helper, new BlockPos(5, 3, 5), "Lena", false, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F);
        n.mind().debugNoSocial = true;
        double before = n.mind().xp.allowedDrop();
        helper.runAfterDelay(2, () -> n.hurt(n.damageSources().fall(), 1000.0F));
        helper.runAfterDelay(20, () -> n.hurt(n.damageSources().lava(), 1000.0F));
        helper.runAfterDelay(40, () -> {
            de.nacedev.npcmod.social.Experience xp = n.mind().xp;
            helper.assertTrue(n.isAlive(), "Nicht wieder aufgetaucht");
            helper.assertTrue(xp.deaths(de.nacedev.npcmod.social.Experience.Cause.FALL) == 1 && xp.deaths(de.nacedev.npcmod.social.Experience.Cause.LAVA) == 1,
                    "Todesursachen nicht erkannt: " + xp.lastDeath);
            helper.assertTrue(xp.allowedDrop() < before, "Springt immer noch genauso tief");
            helper.assertTrue(xp.cautionLava >= 0.4F, "Keine Vorsicht bei Lava gelernt");
            helper.assertTrue(xp.lessons().size() >= 2 && xp.balance < 0.0F, "Keine Lektionen: " + xp.lessons());
            NpcMod.LOGGER.info("[NpcTest] Aus dem Tod gelernt: {}", xp.lessons());
            cleanup(n);
            helper.succeed();
        });
    }

    @GameTest(template = "flat", timeoutTicks = 200, batch = "socialflee")
    public static void retreatsWhenBadlyHurt(GameTestHelper helper) {
        NpcEntity n = social(helper, new BlockPos(10, 3, 10), "Fritz", false, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F);
        n.mind().debugNoSocial = true;
        Husk husk = helper.spawn(EntityType.HUSK, new BlockPos(13, 3, 10));
        husk.setNoAi(true);
        helper.runAfterDelay(2, () -> {
            n.setHealth(4.0F);
            n.setTarget(husk);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(n.isFleeing(), "Zieht sich nicht zurück");
            NpcMod.LOGGER.info("[NpcTest] Rückzug bei wenig Leben");
            cleanup(n, husk);
        });
    }
}
