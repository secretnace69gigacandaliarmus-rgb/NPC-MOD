package de.nacedev.npcmod;

import com.mojang.logging.LogUtils;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

@Mod(NpcMod.MODID)
public final class NpcMod {
    public static final String MODID = "npcmod";
    public static final Logger LOGGER = LogUtils.getLogger();

    public NpcMod() {
        LOGGER.info("NPC-Mod geladen");
    }
}
