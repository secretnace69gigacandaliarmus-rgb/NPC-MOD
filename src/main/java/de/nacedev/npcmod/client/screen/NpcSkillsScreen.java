package de.nacedev.npcmod.client.screen;

import de.nacedev.npcmod.ai.Skill;
import de.nacedev.npcmod.entity.NpcSettings;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Zauberstab -> Aufgabe -> "Tätigkeiten": einstellen, welche Taetigkeiten ein Spieler-NPC ueberspringen soll.
 * Gesperrte Taetigkeiten waehlt sein Gehirn nie (eine laufende bricht er sofort ab). Gespeichert wird mit
 * "Speichern" im Editor.
 */
public class NpcSkillsScreen extends Screen {
    private static final int W = 330;
    private static final int H = 250;
    private final Screen parent;
    private final NpcSettings edit;
    private int left;
    private int top;

    public NpcSkillsScreen(Screen parent, NpcSettings edit) {
        super(Component.literal("Tätigkeiten"));
        this.parent = parent;
        this.edit = edit;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        left = (this.width - W) / 2;
        top = Math.max(2, (this.height - H) / 2);
        int cols = 3, colW = 104;
        for (int i = 0; i < Skill.COUNT; i++) {
            Skill s = Skill.ALL[i];
            int c = i % cols, r = i / cols;
            int x = left + 8 + c * (colW + 2), y = top + 34 + r * 18;
            this.addRenderableWidget(Button.builder(label(s), b -> {
                edit.setSkillDisabled(s.name(), !edit.skillDisabled(s.name()));
                b.setMessage(label(s));
            }).bounds(x, y, colW, 16).tooltip(Tooltip.create(Component.literal(s.title + "\nKlicken: an/aus. Aus = überspringt er immer."))).build());
        }
        int y = top + H - 24;
        this.addRenderableWidget(Button.builder(Component.literal("Alle an"), b -> {
            edit.disabledSkills.clear();
            rebuildWidgets();
        }).bounds(left + 8, y, 70, 20).build());
        this.addRenderableWidget(Button.builder(Component.literal("Nur Überleben"), b -> {
            // Schnellauswahl: alles Fortgeschrittene aus, Grundlagen an
            edit.disabledSkills.clear();
            for (Skill s : new Skill[]{Skill.PORTAL, Skill.NETHER, Skill.BLAZE, Skill.PEARL, Skill.EYES, Skill.STRONGHOLD, Skill.END, Skill.DRAGON}) {
                edit.setSkillDisabled(s.name(), true);
            }
            rebuildWidgets();
        }).bounds(left + 82, y, 90, 20).tooltip(Tooltip.create(Component.literal("Kein Nether, kein End, kein Drache"))).build());
        this.addRenderableWidget(Button.builder(Component.literal("Fertig").withStyle(ChatFormatting.GREEN), b -> onClose())
                .bounds(left + W - 78, y, 70, 20).build());
    }

    private Component label(Skill s) {
        boolean off = edit.skillDisabled(s.name());
        String t = s.title;
        if (this.font != null && this.font.width((off ? "✗ " : "✔ ") + t) > 96) t = this.font.plainSubstrByWidth(t, 84) + ".";
        return Component.literal((off ? "✗ " : "✔ ") + t).withStyle(off ? ChatFormatting.RED : ChatFormatting.GREEN);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(g);
        g.fill(left, top, left + W, top + H, 0xF0101018);
        g.renderOutline(left, top, W, H, 0xFF5A5A70);
        g.drawCenteredString(this.font, "Tätigkeiten im Spieler-Modus", left + W / 2, top + 6, 0xFFFFFF);
        g.drawCenteredString(this.font, "Rot = überspringen. Wird mit \"Speichern\" übernommen.", left + W / 2, top + 18, 0x909090);
        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) this.minecraft.setScreen(parent);
    }
}
