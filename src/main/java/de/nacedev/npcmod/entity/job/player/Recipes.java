package de.nacedev.npcmod.entity.job.player;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.util.Inv;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraftforge.common.Tags;

import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Was der NPC im Spieler-Modus craften kann (wie die echten Rezepte, nur ohne Crafting-Raster).
 */
public final class Recipes {
    private Recipes() {}

    public record In(Predicate<ItemStack> test, int count) {
    }

    public record Recipe(String id, String title, Item result, int resultCount, boolean table, List<In> inputs) {
        public boolean canCraft(NpcEntity npc) {
            for (In in : inputs) {
                if (Inv.count(npc.getInventory(), in.test()) < in.count()) return false;
            }
            return true;
        }

        public void craft(NpcEntity npc) {
            for (In in : inputs) Inv.remove(npc.getInventory(), in.test(), in.count());
            ItemStack left = npc.getInventory().addItem(new ItemStack(result, resultCount));
            if (!left.isEmpty()) npc.spawnAtLocation(left);
        }
    }

    static In planks(int n) {
        return new In(s -> s.is(ItemTags.PLANKS), n);
    }

    static In sticks(int n) {
        return new In(s -> s.is(Items.STICK), n);
    }

    static In stone(int n) {
        return new In(s -> s.is(ItemTags.STONE_TOOL_MATERIALS), n);
    }

    static In stoneCrafting(int n) {
        return new In(s -> s.is(ItemTags.STONE_CRAFTING_MATERIALS), n);
    }

    static In iron(int n) {
        return new In(s -> s.is(Tags.Items.INGOTS_IRON), n);
    }

    static In diamond(int n) {
        return new In(s -> s.is(Tags.Items.GEMS_DIAMOND), n);
    }

    static In item(Item item, int n) {
        return new In(s -> s.is(item), n);
    }

    private static Recipe r(String id, String title, Item result, int count, boolean table, In... ins) {
        return new Recipe(id, title, result, count, table, List.of(ins));
    }

    public static final Recipe STICKS = r("sticks", "Stöcke", Items.STICK, 4, false, planks(2));
    public static final Recipe CRAFTING_TABLE = r("table", "Werkbank", Items.CRAFTING_TABLE, 1, false, planks(4));
    public static final Recipe WOODEN_PICKAXE = r("wpick", "Holzspitzhacke", Items.WOODEN_PICKAXE, 1, true, planks(3), sticks(2));
    public static final Recipe WOODEN_AXE = r("waxe", "Holzaxt", Items.WOODEN_AXE, 1, true, planks(3), sticks(2));
    public static final Recipe WOODEN_SWORD = r("wsword", "Holzschwert", Items.WOODEN_SWORD, 1, true, planks(2), sticks(1));
    public static final Recipe STONE_PICKAXE = r("spick", "Steinspitzhacke", Items.STONE_PICKAXE, 1, true, stone(3), sticks(2));
    public static final Recipe STONE_AXE = r("saxe", "Steinaxt", Items.STONE_AXE, 1, true, stone(3), sticks(2));
    public static final Recipe STONE_SWORD = r("ssword", "Steinschwert", Items.STONE_SWORD, 1, true, stone(2), sticks(1));
    public static final Recipe STONE_SHOVEL = r("sshovel", "Steinschaufel", Items.STONE_SHOVEL, 1, true, stone(1), sticks(2));
    public static final Recipe FURNACE = r("furnace", "Ofen", Items.FURNACE, 1, true, stoneCrafting(8));
    public static final Recipe CHEST = r("chest", "Kiste", Items.CHEST, 1, true, planks(8));
    public static final Recipe TORCH = r("torch", "Fackeln", Items.TORCH, 4, false, new In(s -> s.is(ItemTags.COALS), 1), sticks(1));
    public static final Recipe DOOR = r("door", "Tür", Items.OAK_DOOR, 3, true, planks(6));
    public static final Recipe BED = r("bed", "Bett", Items.WHITE_BED, 1, true, new In(s -> s.is(ItemTags.WOOL), 3), planks(3));
    public static final Recipe IRON_PICKAXE = r("ipick", "Eisenspitzhacke", Items.IRON_PICKAXE, 1, true, iron(3), sticks(2));
    public static final Recipe IRON_SWORD = r("isword", "Eisenschwert", Items.IRON_SWORD, 1, true, iron(2), sticks(1));
    public static final Recipe IRON_AXE = r("iaxe", "Eisenaxt", Items.IRON_AXE, 1, true, iron(3), sticks(2));
    public static final Recipe IRON_HELMET = r("ihelm", "Eisenhelm", Items.IRON_HELMET, 1, true, iron(5));
    public static final Recipe IRON_CHESTPLATE = r("ichest", "Eisenbrustpanzer", Items.IRON_CHESTPLATE, 1, true, iron(8));
    public static final Recipe IRON_LEGGINGS = r("ilegs", "Eisenhose", Items.IRON_LEGGINGS, 1, true, iron(7));
    public static final Recipe IRON_BOOTS = r("iboots", "Eisenstiefel", Items.IRON_BOOTS, 1, true, iron(4));
    public static final Recipe SHIELD = r("shield", "Schild", Items.SHIELD, 1, true, planks(6), iron(1));
    public static final Recipe BUCKET = r("bucket", "Eimer", Items.BUCKET, 1, true, iron(3));
    public static final Recipe FLINT_AND_STEEL = r("flint", "Feuerzeug", Items.FLINT_AND_STEEL, 1, false, iron(1), item(Items.FLINT, 1));
    public static final Recipe DIAMOND_PICKAXE = r("dpick", "Diamantspitzhacke", Items.DIAMOND_PICKAXE, 1, true, diamond(3), sticks(2));
    public static final Recipe BOW = r("bow", "Bogen", Items.BOW, 1, true, sticks(3), item(Items.STRING, 3));
    public static final Recipe ARROWS = r("arrows", "Pfeile", Items.ARROW, 4, true, item(Items.FLINT, 1), sticks(1), item(Items.FEATHER, 1));
    public static final Recipe BLAZE_POWDER = r("powder", "Lohenstaub", Items.BLAZE_POWDER, 2, false, item(Items.BLAZE_ROD, 1));
    public static final Recipe EYE_OF_ENDER = r("eye", "Enderauge", Items.ENDER_EYE, 1, false, item(Items.BLAZE_POWDER, 1), item(Items.ENDER_PEARL, 1));
    public static final Recipe GLASS_PANES = r("panes", "Glasscheiben", Items.GLASS_PANE, 16, true, item(Items.GLASS, 6));
    public static final Recipe OAK_STAIRS = r("stairs", "Treppen", Items.OAK_STAIRS, 4, true, planks(6));
    public static final Recipe OAK_SLABS = r("slabs", "Holzstufen", Items.OAK_SLAB, 6, true, planks(3));
    public static final Recipe FENCE = r("fence", "Zaun", Items.OAK_FENCE, 3, true, planks(4), sticks(2));
    public static final Recipe LANTERN_TORCHES = r("torch2", "Fackeln", Items.TORCH, 4, false, new In(s -> s.is(ItemTags.COALS), 1), sticks(1));
    public static final Recipe STONE_BRICKS = r("bricks", "Steinziegel", Items.STONE_BRICKS, 4, true, item(Items.STONE, 4));
    public static final Recipe DIAMOND_SWORD = r("dsword", "Diamantschwert", Items.DIAMOND_SWORD, 1, true, diamond(2), sticks(1));
    public static final Recipe WOODEN_HOE = r("whoe", "Holzhacke", Items.WOODEN_HOE, 1, true, planks(2), sticks(2));
    public static final Recipe STONE_HOE = r("shoe", "Steinhacke", Items.STONE_HOE, 1, true, stone(2), sticks(2));
    public static final Recipe BREAD = r("bread", "Brot", Items.BREAD, 1, true, item(Items.WHEAT, 3));
    public static final Recipe DIAMOND_HELMET = r("dhelm", "Diamanthelm", Items.DIAMOND_HELMET, 1, true, diamond(5));
    public static final Recipe DIAMOND_CHESTPLATE = r("dchest", "Diamantbrustpanzer", Items.DIAMOND_CHESTPLATE, 1, true, diamond(8));
    public static final Recipe DIAMOND_LEGGINGS = r("dlegs", "Diamanthose", Items.DIAMOND_LEGGINGS, 1, true, diamond(7));
    public static final Recipe DIAMOND_BOOTS = r("dboots", "Diamantstiefel", Items.DIAMOND_BOOTS, 1, true, diamond(4));

    // ------------------------------------------------------------------ Bretter

    private static final class DummyMenu extends AbstractContainerMenu {
        DummyMenu() {
            super(null, -1);
        }

        @Override
        public ItemStack quickMoveStack(Player player, int index) {
            return ItemStack.EMPTY;
        }

        @Override
        public boolean stillValid(Player player) {
            return false;
        }
    }

    /** Die richtigen Bretter fuer einen Stamm (ueber das echte Rezept). */
    public static ItemStack planksFor(ServerLevel level, ItemStack log) {
        CraftingContainer grid = new TransientCraftingContainer(new DummyMenu(), 2, 2);
        grid.setItem(0, log.copyWithCount(1));
        Optional<CraftingRecipe> recipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level);
        ItemStack out = recipe.map(rc -> rc.assemble(grid, level.registryAccess())).orElse(ItemStack.EMPTY);
        return out.isEmpty() || !out.is(ItemTags.PLANKS) ? new ItemStack(Items.OAK_PLANKS, 4) : out;
    }

    /** Wandelt bis zu 'logs' Staemme in Bretter um. Gibt die Anzahl verbrauchter Staemme zurueck. */
    public static int makePlanks(NpcEntity npc, int logs) {
        ServerLevel level = (ServerLevel) npc.level();
        int done = 0;
        while (done < logs) {
            int slot = Inv.findSlot(npc.getInventory(), s -> s.is(ItemTags.LOGS));
            if (slot < 0) break;
            ItemStack log = npc.getInventory().getItem(slot);
            ItemStack planks = planksFor(level, log);
            log.shrink(1);
            if (log.isEmpty()) npc.getInventory().setItem(slot, ItemStack.EMPTY);
            ItemStack left = npc.getInventory().addItem(planks);
            if (!left.isEmpty()) npc.spawnAtLocation(left);
            done++;
        }
        npc.getInventory().setChanged();
        return done;
    }
}
