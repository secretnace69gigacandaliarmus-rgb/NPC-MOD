package de.nacedev.npcmod.registry;

import de.nacedev.npcmod.NpcMod;
import de.nacedev.npcmod.item.NpcSpawnEggItem;
import de.nacedev.npcmod.item.NpcToolItem;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModItems {
    private ModItems() {}

    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, NpcMod.MODID);
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, NpcMod.MODID);

    public static final RegistryObject<NpcSpawnEggItem> NPC_SPAWN_EGG = ITEMS.register("npc_spawn_egg",
            () -> new NpcSpawnEggItem(ModEntities.NPC, 0x3B7DD8, 0xF2C28B, new Item.Properties()));

    public static final RegistryObject<NpcToolItem> NPC_TOOL = ITEMS.register("npc_tool",
            () -> new NpcToolItem(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON)));

    public static final RegistryObject<CreativeModeTab> TAB = TABS.register("npcmod", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.npcmod"))
            .icon(() -> new ItemStack(NPC_TOOL.get()))
            .displayItems((params, output) -> {
                output.accept(NPC_SPAWN_EGG.get());
                output.accept(NPC_TOOL.get());
            })
            .build());

    public static void onBuildTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.SPAWN_EGGS) {
            event.accept(NPC_SPAWN_EGG);
        } else if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(NPC_TOOL);
        }
    }
}
