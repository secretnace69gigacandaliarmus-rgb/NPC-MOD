package de.nacedev.npcmod.client.screen;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.menu.NpcInventoryMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/**
 * Inventar-Fenster eines NPCs (ohne eigene Textur gezeichnet).
 */
public class NpcInventoryScreen extends AbstractContainerScreen<NpcInventoryMenu> {
    public NpcInventoryScreen(NpcInventoryMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = NpcInventoryMenu.WIDTH;
        this.imageHeight = NpcInventoryMenu.HEIGHT;
        this.inventoryLabelX = NpcInventoryMenu.GRID_X;
        this.inventoryLabelY = NpcInventoryMenu.PLAYER_Y - 11;
        this.titleLabelX = NpcInventoryMenu.GRID_X;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(g);
        super.render(g, mouseX, mouseY, partialTick);
        this.renderTooltip(g, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;
        int w = this.imageWidth;
        int h = this.imageHeight;
        g.fill(x, y, x + w, y + h, 0xFFC6C6C6);
        g.fill(x, y, x + w, y + 1, 0xFFFFFFFF);
        g.fill(x, y, x + 1, y + h, 0xFFFFFFFF);
        g.fill(x, y + h - 1, x + w, y + h, 0xFF555555);
        g.fill(x + w - 1, y, x + w, y + h, 0xFF555555);
        g.renderOutline(x - 1, y - 1, w + 2, h + 2, 0xFF000000);
        for (Slot s : this.menu.slots) {
            int sx = x + s.x - 1;
            int sy = y + s.y - 1;
            g.fill(sx, sy, sx + 18, sy + 18, 0xFF8B8B8B);
            g.fill(sx, sy, sx + 17, sy + 1, 0xFF373737);
            g.fill(sx, sy, sx + 1, sy + 17, 0xFF373737);
            g.fill(sx + 1, sy + 17, sx + 18, sy + 18, 0xFFFFFFFF);
            g.fill(sx + 17, sy + 1, sx + 18, sy + 18, 0xFFFFFFFF);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        super.renderLabels(g, mouseX, mouseY);
        NpcEntity npc = this.menu.npc;
        if (npc == null) return;
        int x = NpcInventoryMenu.GRID_X;
        int y = NpcInventoryMenu.TOP_Y + 3 * 18 + 6;
        g.drawString(this.font, "Leben: " + Math.round(npc.getHealth()) + " / " + Math.round(npc.getMaxHealth()), x, y, 0x404040, false);
        g.drawString(this.font, "Aufgabe: " + npc.getSyncedJob().title(), x, y + 11, 0x404040, false);
        String status = npc.getStatus();
        if (!status.isEmpty()) g.drawString(this.font, this.font.plainSubstrByWidth(status, 160), x, y + 22, 0x404040, false);
        g.drawString(this.font, "Ausrüstung links, Taschen rechts", x, y + 38, 0x707070, false);
    }
}
