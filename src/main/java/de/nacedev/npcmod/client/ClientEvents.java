package de.nacedev.npcmod.client;

import de.nacedev.npcmod.NpcMod;
import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.item.NpcToolItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import java.util.UUID;

/**
 * Zeigt Pfade als Partikel an, solange man das NPC-Werkzeug in der Hand haelt.
 */
@Mod.EventBusSubscriber(modid = NpcMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ClientEvents {
    private ClientEvents() {}

    private static final DustParticleOptions LINE = new DustParticleOptions(new Vector3f(0.3F, 0.8F, 1.0F), 0.8F);
    private static final DustParticleOptions LINE_ACTIVE = new DustParticleOptions(new Vector3f(1.0F, 0.85F, 0.2F), 1.0F);

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null || mc.isPaused()) return;
        ItemStack held = player.getMainHandItem().getItem() instanceof NpcToolItem ? player.getMainHandItem()
                : player.getOffhandItem().getItem() instanceof NpcToolItem ? player.getOffhandItem() : ItemStack.EMPTY;
        if (held.isEmpty() || player.tickCount % 4 != 0) return;
        UUID active = NpcToolItem.linkedId(held);
        int budget = 400;
        for (NpcEntity npc : level.getEntitiesOfClass(NpcEntity.class, player.getBoundingBox().inflate(64.0D))) {
            CompoundTag path = npc.getSyncedPath();
            if (!path.contains("Points", Tag.TAG_LONG_ARRAY)) continue;
            long[] pts = path.getLongArray("Points");
            if (pts.length == 0) continue;
            boolean isActive = npc.getUUID().equals(active);
            DustParticleOptions dust = isActive ? LINE_ACTIVE : LINE;
            boolean loop = "LOOP".equals(path.getString("Mode"));
            for (int i = 0; i < pts.length && budget > 0; i++) {
                BlockPos a = BlockPos.of(pts[i]);
                level.addParticle(i == 0 ? ParticleTypes.HAPPY_VILLAGER : ParticleTypes.END_ROD, a.getX() + 0.5D, a.getY() + 0.3D, a.getZ() + 0.5D, 0.0D, 0.01D, 0.0D);
                budget--;
                BlockPos b = i + 1 < pts.length ? BlockPos.of(pts[i + 1]) : (loop && pts.length > 2 ? BlockPos.of(pts[0]) : null);
                if (b == null) continue;
                double dx = b.getX() - a.getX(), dy = b.getY() - a.getY(), dz = b.getZ() - a.getZ();
                double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
                int steps = (int) Math.min(40, Math.ceil(len * 1.5D));
                for (int s = 1; s < steps && budget > 0; s++) {
                    double t = s / (double) steps;
                    level.addParticle(dust, a.getX() + 0.5D + dx * t, a.getY() + 0.3D + dy * t, a.getZ() + 0.5D + dz * t, 0.0D, 0.0D, 0.0D);
                    budget--;
                }
            }
        }
    }
}
