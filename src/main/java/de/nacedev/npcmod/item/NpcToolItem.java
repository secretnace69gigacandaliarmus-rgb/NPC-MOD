package de.nacedev.npcmod.item;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.entity.NpcPath;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/**
 * NPC-Werkzeug: Rechtsklick auf einen NPC oeffnet den Editor.
 * Im Pfad-Modus setzt Rechtsklick auf Bloecke Wegpunkte (Schleichen = letzten Punkt loeschen,
 * Schleichen + Rechtsklick in die Luft = fertig).
 */
public class NpcToolItem extends Item {
    private static final String TAG_NPC = "PathNpc";
    private static final String TAG_NAME = "PathNpcName";

    public NpcToolItem(Properties props) {
        super(props);
    }

    public static boolean isLinked(ItemStack stack) {
        CompoundTag t = stack.getTag();
        return t != null && t.hasUUID(TAG_NPC);
    }

    @Nullable
    public static UUID linkedId(ItemStack stack) {
        CompoundTag t = stack.getTag();
        return t != null && t.hasUUID(TAG_NPC) ? t.getUUID(TAG_NPC) : null;
    }

    @Nullable
    private static NpcEntity linkedNpc(ServerLevel level, ItemStack stack) {
        UUID id = linkedId(stack);
        if (id == null) return null;
        Entity e = level.getEntity(id);
        return e instanceof NpcEntity npc && npc.isAlive() ? npc : null;
    }

    public static void startPathEdit(ItemStack stack, ServerPlayer player, NpcEntity npc) {
        CompoundTag t = stack.getOrCreateTag();
        t.putUUID(TAG_NPC, npc.getUUID());
        t.putString(TAG_NAME, npc.settings.name);
        player.displayClientMessage(Component.literal("Pfad für " + npc.settings.name + " bearbeiten: Rechtsklick auf Blöcke = Wegpunkt setzen, "
                + "Schleichen + Rechtsklick = letzten löschen, Schleichen + Rechtsklick in die Luft = fertig.").withStyle(ChatFormatting.AQUA), false);
    }

    public static void stopPathEdit(ItemStack stack, ServerPlayer player, boolean message) {
        CompoundTag t = stack.getTag();
        if (t == null || !t.hasUUID(TAG_NPC)) return;
        String name = t.getString(TAG_NAME);
        t.remove(TAG_NPC);
        t.remove(TAG_NAME);
        if (t.isEmpty()) stack.setTag(null);
        if (message) {
            player.displayClientMessage(Component.literal("Pfad-Bearbeitung für " + name + " beendet.").withStyle(ChatFormatting.GREEN), true);
        }
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        ItemStack stack = ctx.getItemInHand();
        Player player = ctx.getPlayer();
        if (player == null) return InteractionResult.PASS;
        if (!isLinked(stack)) {
            if (!ctx.getLevel().isClientSide) {
                player.displayClientMessage(Component.literal("Rechtsklick auf einen NPC, um ihn zu bearbeiten.").withStyle(ChatFormatting.GRAY), true);
            }
            return InteractionResult.PASS;
        }
        if (ctx.getLevel().isClientSide) return InteractionResult.SUCCESS;
        ServerLevel level = (ServerLevel) ctx.getLevel();
        NpcEntity npc = linkedNpc(level, stack);
        if (npc == null) {
            if (player instanceof ServerPlayer sp) stopPathEdit(stack, sp, false);
            player.displayClientMessage(Component.literal("Der NPC für diesen Pfad wurde nicht gefunden.").withStyle(ChatFormatting.RED), true);
            return InteractionResult.FAIL;
        }
        BlockPos clicked = ctx.getClickedPos();
        BlockState state = level.getBlockState(clicked);
        BlockPos point = state.canBeReplaced() ? clicked : clicked.above();
        NpcPath path = npc.settings.path;
        if (player.isShiftKeyDown()) {
            if (!path.points.isEmpty()) {
                // Punkt in der Naehe des Klicks loeschen, sonst den letzten
                int idx = path.points.size() - 1;
                for (int i = 0; i < path.points.size(); i++) {
                    if (path.points.get(i).distSqr(point) <= 2.0D) {
                        idx = i;
                        break;
                    }
                }
                BlockPos removed = path.points.remove(idx);
                npc.applySettings(false);
                player.displayClientMessage(Component.literal("Wegpunkt " + (idx + 1) + " gelöscht (" + removed.toShortString() + "). Noch " + path.points.size() + " Punkte.").withStyle(ChatFormatting.YELLOW), true);
                level.playSound(null, point, SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.PLAYERS, 0.6F, 1.0F);
            }
            return InteractionResult.SUCCESS;
        }
        if (path.points.size() >= NpcPath.MAX_POINTS) {
            player.displayClientMessage(Component.literal("Maximal " + NpcPath.MAX_POINTS + " Wegpunkte.").withStyle(ChatFormatting.RED), true);
            return InteractionResult.FAIL;
        }
        path.points.add(point.immutable());
        npc.applySettings(false);
        level.playSound(null, point, SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.PLAYERS, 0.5F, 0.6F + 0.05F * Math.min(20, path.points.size()));
        player.displayClientMessage(Component.literal("Wegpunkt " + path.points.size() + " für " + npc.settings.name + " gesetzt (" + point.toShortString() + ").").withStyle(ChatFormatting.AQUA), true);
        return InteractionResult.SUCCESS;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (isLinked(stack) && player.isShiftKeyDown()) {
            if (!level.isClientSide && player instanceof ServerPlayer sp) {
                NpcEntity npc = linkedNpc((ServerLevel) level, stack);
                int n = npc != null ? npc.settings.path.points.size() : 0;
                stopPathEdit(stack, sp, false);
                sp.displayClientMessage(Component.literal("Pfad gespeichert: " + n + " Wegpunkte. Stell im Editor die Aufgabe \"Pfad ablaufen\" ein.").withStyle(ChatFormatting.GREEN), false);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        return InteractionResultHolder.pass(stack);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return isLinked(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.literal("Rechtsklick auf einen NPC: Editor öffnen").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("(Name, Skin, Aufgabe, Pfad, Dialog, Inventar)").withStyle(ChatFormatting.DARK_GRAY));
        if (isLinked(stack)) {
            CompoundTag t = stack.getTag();
            tooltip.add(Component.literal("Pfad-Modus für " + (t != null ? t.getString(TAG_NAME) : "?")).withStyle(ChatFormatting.AQUA));
            tooltip.add(Component.literal("Rechtsklick auf Block: Wegpunkt setzen").withStyle(ChatFormatting.GRAY));
            tooltip.add(Component.literal("Schleichen + Rechtsklick: Punkt löschen").withStyle(ChatFormatting.GRAY));
            tooltip.add(Component.literal("Schleichen + Rechtsklick in die Luft: fertig").withStyle(ChatFormatting.GRAY));
        }
    }
}
