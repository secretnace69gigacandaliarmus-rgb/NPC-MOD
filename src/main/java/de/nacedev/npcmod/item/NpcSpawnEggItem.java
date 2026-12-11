package de.nacedev.npcmod.item;

import de.nacedev.npcmod.entity.NpcEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraftforge.common.ForgeSpawnEggItem;

import java.util.Objects;
import java.util.function.Supplier;

/** Spawn-Ei fuer NPCs: setzt den Spieler als Besitzer und die Stelle als Heimat. */
public class NpcSpawnEggItem extends ForgeSpawnEggItem {
    public NpcSpawnEggItem(Supplier<? extends EntityType<? extends Mob>> type, int bg, int hl, Properties props) {
        super(type, bg, hl, props);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        if (!(level instanceof ServerLevel sl)) return InteractionResult.SUCCESS;
        BlockPos pos = ctx.getClickedPos();
        BlockState state = level.getBlockState(pos);
        if (state.is(Blocks.SPAWNER)) return super.useOn(ctx);
        Direction face = ctx.getClickedFace();
        ItemStack stack = ctx.getItemInHand();
        Player player = ctx.getPlayer();
        BlockPos spawnPos = state.getCollisionShape(level, pos).isEmpty() ? pos : pos.relative(face);
        EntityType<?> type = this.getType(stack.getTag());
        Entity e = type.spawn(sl, stack, player, spawnPos, MobSpawnType.SPAWN_EGG, true, !Objects.equals(pos, spawnPos) && face == Direction.UP);
        if (e == null) return InteractionResult.FAIL;
        if (e instanceof NpcEntity npc && player != null) {
            npc.setOwnerId(player.getUUID());
            float yaw = player.getYRot() + 180.0F;
            npc.setYRot(yaw);
            npc.setYHeadRot(yaw);
            npc.yBodyRot = yaw;
            npc.setHome(npc.blockPosition(), yaw);
            player.displayClientMessage(Component.literal(npc.settings.name + " ist da! Rechtsklick mit dem NPC-Werkzeug zum Bearbeiten.").withStyle(ChatFormatting.GREEN), true);
        }
        if (player == null || !player.getAbilities().instabuild) stack.shrink(1);
        level.gameEvent(player, GameEvent.ENTITY_PLACE, pos);
        return InteractionResult.CONSUME;
    }
}
