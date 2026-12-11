package de.nacedev.npcmod.client.screen;

import de.nacedev.npcmod.client.NpcRenderer;
import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.network.DialogChoicePacket;
import de.nacedev.npcmod.network.NpcNetwork;
import de.nacedev.npcmod.network.OpenDialogPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

/**
 * Gespraech mit einem NPC: Text erscheint Buchstabe fuer Buchstabe, darunter die Antworten.
 */
public class DialogScreen extends Screen {
    private final NpcEntity npc;
    private OpenDialogPacket page;
    private int shown;
    private int panelW;
    private int panelH;
    private int left;
    private int top;
    private boolean answered;

    public DialogScreen(NpcEntity npc, OpenDialogPacket page) {
        super(Component.literal("Gespräch"));
        this.npc = npc;
        this.page = page;
    }

    public int entityId() {
        return npc.getId();
    }

    public void showPage(OpenDialogPacket p) {
        this.page = p;
        this.shown = 0;
        this.answered = false;
        rebuildWidgets();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        panelW = Math.min(420, this.width - 20);
        int textW = panelW - 90;
        List<FormattedCharSequence> lines = this.font.split(Component.literal(page.text()), textW);
        int textH = Math.max(36, lines.size() * 10 + 4);
        int buttons = Math.max(1, page.options().length);
        panelH = 22 + textH + buttons * 22 + 6;
        left = (this.width - panelW) / 2;
        top = this.height - panelH - 12;
        int by = top + 22 + textH;
        if (page.options().length == 0) {
            Component label = Component.literal(page.hasNext() ? "Weiter »" : "Tschüss");
            this.addRenderableWidget(Button.builder(label, b -> choose(-1)).bounds(left + 80, by, panelW - 90, 20).build());
        } else {
            for (int i = 0; i < page.options().length; i++) {
                final int idx = i;
                this.addRenderableWidget(Button.builder(Component.literal((i + 1) + ". " + page.options()[i]), b -> choose(idx))
                        .bounds(left + 80, by + i * 22, panelW - 90, 20).build());
            }
        }
    }

    private void choose(int option) {
        if (answered) return;
        if (shown < page.text().length()) {
            shown = page.text().length();
            return;
        }
        answered = true;
        NpcNetwork.sendToServer(new DialogChoicePacket(npc.getId(), page.page(), option));
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        // Zahlen 1-3 waehlen eine Antwort
        if (key >= 49 && key <= 57) {
            int idx = key - 49;
            if (idx < page.options().length) {
                choose(idx);
                return true;
            }
            if (idx == 0 && page.options().length == 0) {
                choose(-1);
                return true;
            }
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void onClose() {
        if (!answered) NpcNetwork.sendToServer(new DialogChoicePacket(npc.getId(), page.page(), -3));
        super.onClose();
    }

    @Override
    public void tick() {
        super.tick();
        int before = shown;
        shown = Math.min(page.text().length(), shown + 2);
        if (shown != before && shown % 6 == 0 && this.minecraft != null && this.minecraft.player != null) {
            this.minecraft.player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.05F, 1.6F + npc.getRandom().nextFloat() * 0.3F);
        }
        if (!npc.isAlive()) super.onClose();
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (shown < page.text().length() && mx >= left && mx <= left + panelW && my >= top && my <= top + panelH - 26) {
            shown = page.text().length();
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(left, top, left + panelW, top + panelH, 0xE0101020);
        g.renderOutline(left, top, panelW, panelH, 0xFF7070A0);
        int px = left + 38;
        int py = top + panelH - 14;
        NpcRenderer.guiPreview = true;
        try {
            InventoryScreen.renderEntityInInventoryFollowsMouse(g, px, py, Math.min(34, (panelH - 24) / 2), px - mouseX, py - 50 - mouseY, npc);
        } finally {
            NpcRenderer.guiPreview = false;
        }
        g.drawString(this.font, npc.getDisplayName(), left + 80, top + 7, 0xFFFFFF);
        String visible = page.text().substring(0, Math.min(shown, page.text().length()));
        List<FormattedCharSequence> lines = this.font.split(Component.literal(visible), panelW - 90);
        int y = top + 20;
        for (FormattedCharSequence line : lines) {
            g.drawString(this.font, line, left + 80, y, 0xE8E8E8);
            y += 10;
        }
        super.render(g, mouseX, mouseY, partialTick);
    }
}
