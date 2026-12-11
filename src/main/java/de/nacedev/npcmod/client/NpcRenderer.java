package de.nacedev.npcmod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import de.nacedev.npcmod.entity.NpcEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.ArrowLayer;
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
import net.minecraft.client.renderer.entity.layers.ElytraLayer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import org.joml.Matrix4f;

import java.util.List;

/**
 * Zeichnet NPCs wie Spieler: Skin (breite oder schmale Arme), Ruestung, Gegenstaende in der Hand,
 * Pfeile, Koepfe, Elytra. Ueber dem Kopf: Name, Sprechblase und (optional) die aktuelle Taetigkeit.
 */
public class NpcRenderer extends MobRenderer<NpcEntity, PlayerModel<NpcEntity>> {
    /** Waehrend der Vorschau im Editor keine Namen/Sprechblasen zeichnen. */
    public static boolean guiPreview;

    private final PlayerModel<NpcEntity> wide;
    private final PlayerModel<NpcEntity> slim;

    public NpcRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new PlayerModel<>(ctx.bakeLayer(ModelLayers.PLAYER), false), 0.5F);
        this.wide = this.model;
        this.slim = new PlayerModel<>(ctx.bakeLayer(ModelLayers.PLAYER_SLIM), true);
        this.addLayer(new HumanoidArmorLayer<>(this, new HumanoidModel<>(ctx.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
                new HumanoidModel<>(ctx.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)), ctx.getModelManager()));
        this.addLayer(new ItemInHandLayer<>(this, ctx.getItemInHandRenderer()));
        this.addLayer(new ArrowLayer<>(ctx, this));
        this.addLayer(new CustomHeadLayer<>(this, ctx.getModelSet(), ctx.getItemInHandRenderer()));
        this.addLayer(new ElytraLayer<>(this, ctx.getModelSet()));
    }

    @Override
    public void render(NpcEntity npc, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        this.model = NpcSkins.slim(npc) ? slim : wide;
        this.shadowRadius = 0.5F * npc.getScale();
        setModelProperties(npc);
        super.render(npc, yaw, partialTick, pose, buffers, light);
        if (!guiPreview) renderExtraLines(npc, pose, buffers, light);
    }

    private void setModelProperties(NpcEntity npc) {
        PlayerModel<NpcEntity> m = this.model;
        m.setAllVisible(true);
        m.crouching = npc.isCrouching();
        HumanoidModel.ArmPose main = armPose(npc, InteractionHand.MAIN_HAND);
        HumanoidModel.ArmPose off = armPose(npc, InteractionHand.OFF_HAND);
        if (main.isTwoHanded()) off = npc.getOffhandItem().isEmpty() ? HumanoidModel.ArmPose.EMPTY : HumanoidModel.ArmPose.ITEM;
        if (npc.getMainArm() == HumanoidArm.RIGHT) {
            m.rightArmPose = main;
            m.leftArmPose = off;
        } else {
            m.rightArmPose = off;
            m.leftArmPose = main;
        }
    }

    private static HumanoidModel.ArmPose armPose(NpcEntity npc, InteractionHand hand) {
        ItemStack s = npc.getItemInHand(hand);
        if (s.isEmpty()) return HumanoidModel.ArmPose.EMPTY;
        if (npc.getUsedItemHand() == hand && npc.getUseItemRemainingTicks() > 0) {
            UseAnim anim = s.getUseAnimation();
            switch (anim) {
                case BLOCK:
                    return HumanoidModel.ArmPose.BLOCK;
                case BOW:
                    return HumanoidModel.ArmPose.BOW_AND_ARROW;
                case SPEAR:
                    return HumanoidModel.ArmPose.THROW_SPEAR;
                case CROSSBOW:
                    return HumanoidModel.ArmPose.CROSSBOW_CHARGE;
                case SPYGLASS:
                    return HumanoidModel.ArmPose.SPYGLASS;
                case TOOT_HORN:
                    return HumanoidModel.ArmPose.TOOT_HORN;
                case BRUSH:
                    return HumanoidModel.ArmPose.BRUSH;
                default:
                    break;
            }
        } else if (!npc.swinging && s.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(s)) {
            return HumanoidModel.ArmPose.CROSSBOW_HOLD;
        }
        return HumanoidModel.ArmPose.ITEM;
    }

    @Override
    protected boolean shouldShowName(NpcEntity npc) {
        return !guiPreview && super.shouldShowName(npc);
    }

    @Override
    public ResourceLocation getTextureLocation(NpcEntity npc) {
        return NpcSkins.texture(npc);
    }

    @Override
    protected void scale(NpcEntity npc, PoseStack pose, float partialTick) {
        float s = 0.9375F * npc.getScale();
        pose.scale(s, s, s);
    }

    /** Sprechblase ueber und Taetigkeit unter dem Namen. */
    private void renderExtraLines(NpcEntity npc, PoseStack pose, MultiBufferSource buffers, int light) {
        double d2 = this.entityRenderDispatcher.distanceToSqr(npc);
        if (d2 > 32.0D * 32.0D) return;
        Font font = this.getFont();
        String speech = npc.getSpeech();
        float base = npc.isCustomNameVisible() ? 0.3F : 0.0F;
        if (!speech.isEmpty()) {
            List<FormattedCharSequence> lines = font.split(Component.literal(speech), 180);
            int n = Math.min(4, lines.size());
            for (int i = 0; i < n; i++) {
                float y = base + (n - 1 - i) * 0.25F;
                drawLine(npc, lines.get(i), y, pose, buffers, light, 0xFFFFFF, 0x99000000);
            }
        }
        if (npc.showsStatus() && d2 < 16.0D * 16.0D) {
            String status = npc.getStatus();
            if (!status.isEmpty()) {
                FormattedCharSequence seq = Component.literal(status).withStyle(Style.EMPTY.withItalic(true)).getVisualOrderText();
                drawLine(npc, seq, npc.isCustomNameVisible() ? -0.27F : 0.0F, pose, buffers, light, 0xC8C8C8, 0x40000000);
            }
        }
    }

    private void drawLine(NpcEntity npc, FormattedCharSequence text, float yOffset, PoseStack pose, MultiBufferSource buffers,
                          int light, int color, int background) {
        pose.pushPose();
        pose.translate(0.0F, npc.getNameTagOffsetY() + yOffset, 0.0F);
        pose.mulPose(this.entityRenderDispatcher.cameraOrientation());
        float sc = 0.025F;
        pose.scale(-sc, -sc, sc);
        Matrix4f matrix = pose.last().pose();
        Font font = this.getFont();
        float x = (float) (-font.width(text) / 2);
        int bg = background != 0 ? background : (int) (Minecraft.getInstance().options.getBackgroundOpacity(0.25F) * 255.0F) << 24;
        font.drawInBatch(text, x, 0.0F, 0x20FFFFFF, false, matrix, buffers, Font.DisplayMode.SEE_THROUGH, bg, light);
        font.drawInBatch(text, x, 0.0F, 0xFF000000 | color, false, matrix, buffers, Font.DisplayMode.NORMAL, 0, light);
        pose.popPose();
    }
}
