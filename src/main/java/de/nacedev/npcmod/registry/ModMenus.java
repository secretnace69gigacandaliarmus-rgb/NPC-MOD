package de.nacedev.npcmod.registry;

import de.nacedev.npcmod.NpcMod;
import de.nacedev.npcmod.menu.NpcInventoryMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModMenus {
    private ModMenus() {}

    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(ForgeRegistries.MENU_TYPES, NpcMod.MODID);

    public static final RegistryObject<MenuType<NpcInventoryMenu>> NPC_INVENTORY = MENUS.register("npc_inventory",
            () -> IForgeMenuType.create(NpcInventoryMenu::fromNetwork));
}
