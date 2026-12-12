package de.nacedev.npcmod;

import com.mojang.logging.LogUtils;
import de.nacedev.npcmod.network.NpcNetwork;
import de.nacedev.npcmod.registry.ModEntities;
import de.nacedev.npcmod.registry.ModItems;
import de.nacedev.npcmod.registry.ModMenus;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;

/**
 * NPC-Mod: eigene NPCs mit beliebigen Skins, Aufgaben, Pfaden, Dialogen und einem Spieler-Modus.
 */
@Mod(NpcMod.MODID)
public final class NpcMod {
    public static final String MODID = "npcmod";
    public static final Logger LOGGER = LogUtils.getLogger();

    public NpcMod() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        ModEntities.ENTITIES.register(modBus);
        ModItems.ITEMS.register(modBus);
        ModItems.TABS.register(modBus);
        ModMenus.MENUS.register(modBus);
        modBus.addListener(ModEntities::onAttributes);
        modBus.addListener(ModItems::onBuildTabs);
        modBus.addListener(this::commonSetup);
        net.minecraftforge.fml.ModLoadingContext.get().registerConfig(net.minecraftforge.fml.config.ModConfig.Type.COMMON, NpcConfig.SPEC);
        LOGGER.info("NPC-Mod geladen");
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(NpcNetwork::register);
        // Gehaltene Chunks der Spieler-NPCs nach einem Neustart behalten (die NPCs spielen weiter)
        net.minecraftforge.common.world.ForgeChunkManager.setForcedChunkLoadingCallback(MODID, (level, helper) -> {
        });
    }
}
