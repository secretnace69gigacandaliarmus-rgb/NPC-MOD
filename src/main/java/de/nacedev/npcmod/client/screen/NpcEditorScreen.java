package de.nacedev.npcmod.client.screen;

import de.nacedev.npcmod.client.NpcRenderer;
import de.nacedev.npcmod.client.NpcSkins;
import de.nacedev.npcmod.entity.Dialog;
import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.entity.NpcJob;
import de.nacedev.npcmod.entity.NpcPath;
import de.nacedev.npcmod.entity.NpcSettings;
import de.nacedev.npcmod.network.NpcActionPacket;
import de.nacedev.npcmod.network.NpcNetwork;
import de.nacedev.npcmod.network.SaveNpcPacket;
import de.nacedev.npcmod.util.SkinSource;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Der NPC-Editor mit vier Reitern: Allgemein, Skin, Aufgabe, Dialog.
 */
public class NpcEditorScreen extends Screen {
    private static final int W = 330;
    private static final int H = 250;
    private static final String[] TABS = {"Allgemein", "Skin", "Aufgabe", "Dialog", "Charakter", "Gehirn"};
    private static int lastTab = 0;
    private static int brainPage = 0;

    private final NpcEntity npc;
    private final NpcSettings edit = new NpcSettings();
    private final CompoundTag info;
    private final String originalSkin;
    private final int originalModel;
    private int tab = lastTab;
    private int page;
    private boolean saved;
    private boolean confirmRemove;
    private int left;
    private int top;
    private String lastPreviewSkin;

    public NpcEditorScreen(NpcEntity npc, CompoundTag settings, CompoundTag info) {
        super(Component.literal("NPC bearbeiten"));
        this.npc = npc;
        this.edit.load(settings);
        this.info = info;
        this.originalSkin = npc.getSkinSource();
        this.originalModel = npc.getSkinModel();
        this.lastPreviewSkin = edit.skin;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        left = (this.width - W) / 2;
        top = Math.max(2, (this.height - H) / 2);
        for (int i = 0; i < TABS.length; i++) {
            final int t = i;
            Button b = this.addRenderableWidget(Button.builder(Component.literal(TABS[i]), btn -> switchTab(t))
                    .bounds(left + 8 + i * 53, top + 18, 51, 18).build());
            b.active = i != tab;
        }
        switch (tab) {
            case 0 -> initGeneral();
            case 1 -> initSkin();
            case 2 -> initJob();
            case 3 -> initDialog();
            case 5 -> {
                if (!info.getCompound("Ai").isEmpty()) {
                    this.addRenderableWidget(Button.builder(Component.literal(brainPage == 0 ? "Denken ▸" : "◂ Gehirn"), b -> {
                        brainPage = 1 - brainPage;
                        rebuildWidgets();
                    }).bounds(left + W - 70, top + 40, 62, 14).build());
                }
            }
            default -> {
            }
        }
        int y = top + H - 24;
        this.addRenderableWidget(Button.builder(Component.literal("Speichern").withStyle(ChatFormatting.GREEN), b -> save(true))
                .bounds(left + 8, y, 70, 20).build());
        this.addRenderableWidget(Button.builder(Component.literal("Abbrechen"), b -> onClose())
                .bounds(left + 82, y, 62, 20).build());
        this.addRenderableWidget(Button.builder(Component.literal("Inventar"), b -> {
            save(false);
            action(NpcActionPacket.INVENTORY);
        }).bounds(left + 148, y, 58, 20).tooltip(Tooltip.create(Component.literal("Rüstung, Werkzeuge und Taschen des NPCs"))).build());
        Button copy = this.addRenderableWidget(Button.builder(Component.literal("Kopieren"), b -> {
            save(false);
            action(NpcActionPacket.COPY);
            this.onClose();
        }).bounds(left + 210, y, 54, 20).tooltip(Tooltip.create(Component.literal("Erstellt eine Kopie neben dem NPC (Kreativmodus)"))).build());
        copy.active = info.getBoolean("CanCopy");
        this.addRenderableWidget(Button.builder(Component.literal(confirmRemove ? "Sicher?" : "Entfernen").withStyle(ChatFormatting.RED), b -> {
            if (!confirmRemove) {
                confirmRemove = true;
                rebuildWidgets();
                return;
            }
            saved = true;
            action(NpcActionPacket.REMOVE);
            this.onClose();
        }).bounds(left + 268, y, 54, 20).build());
    }

    /** Fuer den automatischen Client-Test. */
    public void debugSelectTab(int t) {
        switchTab(t);
    }

    /** Fuer den automatischen Client-Test: Taetigkeiten-Auswahl oeffnen. */
    public void debugOpenSkills() {
        edit.setSkillDisabled("DRAGON", true);
        if (this.minecraft != null) this.minecraft.setScreen(new NpcSkillsScreen(this, edit));
    }

    /** Fuer den automatischen Client-Test: zweite Gehirn-Seite (Denken). */
    public void debugBrainPage(int p) {
        brainPage = p;
        rebuildWidgets();
    }

    private void switchTab(int t) {
        tab = t;
        lastTab = t;
        confirmRemove = false;
        rebuildWidgets();
    }

    // ------------------------------------------------------------------ Allgemein

    private void initGeneral() {
        int x = left + 10;
        EditBox name = new EditBox(this.font, x, top + 56, 140, 18, Component.literal("Name"));
        name.setMaxLength(NpcSettings.MAX_NAME);
        name.setValue(edit.name);
        name.setResponder(v -> edit.name = v);
        this.addRenderableWidget(name);

        EditBox color = new EditBox(this.font, x + 148, top + 56, 62, 18, Component.literal("Farbe"));
        color.setMaxLength(24);
        color.setValue(edit.nameColor);
        color.setHint(Component.literal("#FFAA00"));
        color.setResponder(v -> {
            edit.nameColor = v;
            color.setTextColor(NpcSettings.isValidColor(v) ? 0xE0E0E0 : 0xFF5555);
        });
        color.setTooltip(Tooltip.create(Component.literal("HTML-Farbcode wie #FF5555 oder #F55, oder ein Name wie gold, red, aqua")));
        this.addRenderableWidget(color);

        this.addRenderableWidget(toggle(x, top + 82, "Name zeigen", edit.showName, v -> edit.showName = v,
                "Name über dem Kopf anzeigen"));
        this.addRenderableWidget(toggle(x + 108, top + 82, "Unverwundbar", edit.invulnerable, v -> edit.invulnerable = v,
                "Kann nicht verletzt werden (nur /kill oder \"Entfernen\")"));
        this.addRenderableWidget(toggle(x, top + 106, "Wehrt sich", edit.defend, v -> edit.defend = v,
                "Schlägt zurück, wenn er angegriffen wird"));
        this.addRenderableWidget(toggle(x + 108, top + 106, "Schaut an", edit.lookAtPlayers, v -> edit.lookAtPlayers = v,
                "Schaut Spieler in der Nähe an"));
        this.addRenderableWidget(toggle(x, top + 130, "Tätigkeit", edit.showStatus, v -> edit.showStatus = v,
                "Zeigt unter dem Namen, was er gerade macht"));
        this.addRenderableWidget(toggle(x + 108, top + 130, "Lässt fallen", edit.dropItems, v -> edit.dropItems = v,
                "Lässt beim Tod Inventar und Ausrüstung fallen"));

        this.addRenderableWidget(toggle(x, top + 154, "Chat", edit.chat, v -> edit.chat = v,
                "Schreibt Nachrichten in den Chat (Spieler-Modus, Antworten, Begrüßung)"));
        this.addRenderableWidget(Button.builder(Component.literal("Zu mir holen"), b -> action(NpcActionPacket.TELEPORT_TO_PLAYER))
                .bounds(x + 108, top + 154, 104, 20).tooltip(Tooltip.create(Component.literal("Teleportiert den NPC zu dir"))).build());

        this.addRenderableWidget(new AbstractSliderButton(x, top + 178, 104, 20, Component.empty(), (edit.scale - 0.25D) / 2.75D) {
            {
                updateMessage();
            }

            @Override
            protected void updateMessage() {
                setMessage(Component.literal(String.format(Locale.GERMANY, "Größe: %.2f", 0.25D + value * 2.75D)));
            }

            @Override
            protected void applyValue() {
                edit.scale = (float) (Math.round((0.25D + value * 2.75D) * 20.0D) / 20.0D);
            }
        });
        EditBox hp = new EditBox(this.font, x + 160, top + 179, 48, 18, Component.literal("Leben"));
        hp.setMaxLength(6);
        hp.setValue(trimFloat(edit.maxHealth));
        hp.setFilter(s -> s.matches("\\d{0,4}([.,]\\d?)?"));
        hp.setResponder(v -> {
            try {
                edit.maxHealth = Float.parseFloat(v.replace(',', '.'));
            } catch (NumberFormatException ignored) {
            }
        });
        this.addRenderableWidget(hp);
    }

    // ------------------------------------------------------------------ Skin

    private void initSkin() {
        int x = left + 10;
        EditBox skin = new EditBox(this.font, x, top + 58, 220, 18, Component.literal("Skin"));
        skin.setMaxLength(NpcSettings.MAX_SKIN);
        skin.setValue(edit.skin);
        skin.setHint(Component.literal("Spielername, Bild-Link oder HTML-Code"));
        skin.setResponder(v -> edit.skin = v.trim());
        this.addRenderableWidget(skin);

        this.addRenderableWidget(CycleButton.<Integer>builder(v -> Component.literal(switch (v) {
                    case NpcSettings.MODEL_CLASSIC -> "Klassisch (Steve)";
                    case NpcSettings.MODEL_SLIM -> "Schmal (Alex)";
                    default -> "Automatisch";
                }))
                .withValues(List.of(NpcSettings.MODEL_AUTO, NpcSettings.MODEL_CLASSIC, NpcSettings.MODEL_SLIM))
                .withInitialValue(edit.model)
                .create(x, top + 82, 220, 20, Component.literal("Modell"), (b, v) -> {
                    edit.model = v;
                    preview();
                }));
        this.addRenderableWidget(Button.builder(Component.literal("Neu laden"), b -> {
            NpcSkins.reload(edit.skin);
            preview();
        }).bounds(x, top + 106, 108, 20).tooltip(Tooltip.create(Component.literal("Lädt den Skin neu (z.B. wenn sich das Bild geändert hat)"))).build());
        this.addRenderableWidget(Button.builder(Component.literal("Skin-Ordner öffnen"), b -> Util.getPlatform().openFile(NpcSkins.skinFolder()))
                .bounds(x + 112, top + 106, 108, 20)
                .tooltip(Tooltip.create(Component.literal("Lege dort PNG-Skins ab und trage file:name.png ein"))).build());
    }

    private void preview() {
        npc.previewSkin(edit.skin, edit.model);
        lastPreviewSkin = edit.skin;
    }

    // ------------------------------------------------------------------ Aufgabe

    private void initJob() {
        int x = left + 10;
        this.addRenderableWidget(CycleButton.<NpcJob>builder(NpcJob::label)
                .withValues(Arrays.asList(NpcJob.values()))
                .withInitialValue(edit.job)
                .create(x, top + 44, 220, 20, Component.literal("Aufgabe"), (b, v) -> {
                    edit.job = v;
                    rebuildWidgets();
                }));
        this.addRenderableWidget(CycleButton.<Boolean>builder(v -> Component.literal(v ? "Rennen" : "Gehen"))
                .withValues(List.of(false, true)).withInitialValue(edit.sprint)
                .create(x + 226, top + 44, 86, 20, Component.literal("Tempo"), (b, v) -> edit.sprint = v));

        int row = top + 100;
        if (edit.job.usesRadius()) {
            this.addRenderableWidget(CycleButton.<Boolean>builder(v -> Component.literal(v ? "Unbegrenzt" : "Begrenzt"))
                    .withValues(List.of(false, true)).withInitialValue(edit.unlimited()).displayOnlyValue()
                    .withTooltip(v -> Tooltip.create(Component.literal(v ? areaTipUnlimited() : areaTipLimited())))
                    .create(x + 92, row - 1, 90, 20, Component.literal("Arbeitsbereich"), (b, v) -> {
                        edit.setUnlimited(v);
                        rebuildWidgets();
                    }));
            if (!edit.unlimited()) {
                EditBox box = numberBox(x + 188, row, edit.radius, 2, NpcSettings.MAX_RADIUS, v -> edit.radius = v);
                box.setTooltip(Tooltip.create(Component.literal("Wie weit (in Blöcken) er sich von seiner Heimat entfernen darf: 2 bis " + NpcSettings.MAX_RADIUS)));
                this.addRenderableWidget(box);
            }
        }
        if (edit.job == NpcJob.MINER) {
            this.addRenderableWidget(numberBox(x + 252, row, edit.mineY, -60, 250, v -> edit.mineY = v));
        }
        row += 24;
        if (edit.job == NpcJob.PATROL) {
            this.addRenderableWidget(Button.builder(Component.literal("Pfad bearbeiten"), b -> {
                save(false);
                action(NpcActionPacket.PATH_EDIT);
                saved = true;
                this.onClose();
            }).bounds(x, row, 100, 20).tooltip(Tooltip.create(Component.literal("Schließt den Editor. Dann mit dem Werkzeug Rechtsklick auf Blöcke = Wegpunkte setzen."))).build());
            this.addRenderableWidget(Button.builder(Component.literal("Pfad löschen"), b -> {
                edit.path.points.clear();
                action(NpcActionPacket.PATH_CLEAR);
            }).bounds(x + 104, row, 80, 20).build());
            this.addRenderableWidget(CycleButton.<NpcPath.Mode>builder(m -> Component.literal(m.title))
                    .withValues(Arrays.asList(NpcPath.Mode.values())).withInitialValue(edit.path.mode)
                    .create(x + 188, row, 124, 20, Component.literal("Modus"), (b, v) -> edit.path.mode = v));
            row += 24;
            this.addRenderableWidget(numberBox(x + 120, row, edit.path.waitSeconds, 0, 600, v -> edit.path.waitSeconds = v));
            row += 24;
        } else {
            if (edit.job.isWorker() || edit.job == NpcJob.GUARD) {
                this.addRenderableWidget(Button.builder(Component.literal("Fortschritt zurücksetzen"), b -> action(NpcActionPacket.RESET_JOB))
                        .bounds(x, row, 150, 20).build());
            }
            if (edit.job == NpcJob.PLAYER) {
                int off = edit.disabledSkills.size();
                this.addRenderableWidget(Button.builder(Component.literal("Tätigkeiten..." + (off > 0 ? " (" + off + " aus)" : "")),
                                b -> this.minecraft.setScreen(new NpcSkillsScreen(this, edit)))
                        .bounds(x, row, 150, 20).tooltip(Tooltip.create(Component.literal("Einstellen, welche Tätigkeiten er überspringen soll"))).build());
            }
            row += 24;
        }
        this.addRenderableWidget(Button.builder(Component.literal("Heimat = NPC-Position"), b -> action(NpcActionPacket.HOME_HERE))
                .bounds(x, row, 150, 20).tooltip(Tooltip.create(Component.literal("Der NPC arbeitet/steht an seiner Heimat. Bergleute graben dort ihren Eingang."))).build());
        this.addRenderableWidget(Button.builder(Component.literal("Heimat = meine Position"), b -> action(NpcActionPacket.HOME_AT_PLAYER))
                .bounds(x + 154, row, 158, 20).build());
    }

    // ------------------------------------------------------------------ Dialog

    private void initDialog() {
        int x = left + 10;
        Dialog d = edit.dialog;
        if (d.pages.isEmpty()) d.pages.add(new Dialog.Page());
        page = Math.max(0, Math.min(page, d.pages.size() - 1));
        Dialog.Page p = d.pages.get(page);

        EditBox greet = new EditBox(this.font, x, top + 54, 310, 16, Component.literal("Begrüßung"));
        greet.setMaxLength(NpcSettings.MAX_GREETING);
        greet.setValue(edit.greeting);
        greet.setHint(Component.literal("z.B. Hallo {player}! Rechtsklick mich an."));
        greet.setResponder(v -> edit.greeting = v);
        this.addRenderableWidget(greet);

        int ny = top + 74;
        this.addRenderableWidget(Button.builder(Component.literal("<"), b -> {
            page = Math.max(0, page - 1);
            rebuildWidgets();
        }).bounds(x + 100, ny, 20, 18).build()).active = page > 0;
        this.addRenderableWidget(Button.builder(Component.literal(">"), b -> {
            page = Math.min(d.pages.size() - 1, page + 1);
            rebuildWidgets();
        }).bounds(x + 124, ny, 20, 18).build()).active = page < d.pages.size() - 1;
        this.addRenderableWidget(Button.builder(Component.literal("+ Seite"), b -> {
            if (d.pages.size() < Dialog.MAX_PAGES) {
                d.pages.add(page + 1, new Dialog.Page());
                page++;
                rebuildWidgets();
            }
        }).bounds(x + 156, ny, 70, 18).build());
        this.addRenderableWidget(Button.builder(Component.literal("- Seite"), b -> {
            d.pages.remove(page);
            fixTargetsAfterRemove(d, page);
            if (d.pages.isEmpty()) d.pages.add(new Dialog.Page());
            page = Math.max(0, page - 1);
            rebuildWidgets();
        }).bounds(x + 230, ny, 70, 18).build());

        MultiLineEditBox text = new MultiLineEditBox(this.font, x, top + 96, 310, 36, Component.literal("Was der NPC sagt ..."), Component.literal("Text"));
        text.setCharacterLimit(Dialog.MAX_TEXT);
        text.setValue(p.text);
        text.setValueListener(v -> p.text = v);
        this.addRenderableWidget(text);

        while (p.options.size() < Dialog.MAX_OPTIONS) p.options.add(new Dialog.Option());
        List<Integer> targets = new ArrayList<>();
        targets.add(Dialog.TARGET_NEXT);
        targets.add(Dialog.TARGET_END);
        for (int i = 0; i < d.pages.size(); i++) targets.add(i);
        boolean cmds = info.getBoolean("Commands");
        for (int i = 0; i < Dialog.MAX_OPTIONS; i++) {
            Dialog.Option o = p.options.get(i);
            int y = top + 146 + i * 21;
            EditBox label = new EditBox(this.font, x, y, 112, 18, Component.literal("Antwort"));
            label.setMaxLength(Dialog.MAX_LABEL);
            label.setValue(o.label);
            label.setHint(Component.literal("Antwort " + (i + 1)));
            label.setResponder(v -> o.label = v);
            label.moveCursorToStart();
            this.addRenderableWidget(label);
            if (!targets.contains(o.target)) o.target = Dialog.TARGET_NEXT;
            this.addRenderableWidget(CycleButton.<Integer>builder(NpcEditorScreen::targetLabel)
                    .withValues(targets).withInitialValue(o.target).displayOnlyValue()
                    .create(x + 116, y - 1, 84, 20, Component.literal("Ziel"), (b, v) -> o.target = v));
            EditBox cmd = new EditBox(this.font, x + 204, y, 106, 18, Component.literal("Befehl"));
            cmd.setMaxLength(Dialog.MAX_COMMAND);
            cmd.setValue(o.command);
            cmd.setHint(Component.literal(cmds ? "/Befehl (optional)" : "Befehle: nur OP"));
            cmd.setResponder(v -> o.command = v);
            cmd.moveCursorToStart();
            cmd.setEditable(cmds);
            cmd.setTooltip(Tooltip.create(Component.literal("Wird ausgeführt, wenn der Spieler diese Antwort wählt. {player} = Spielername. Beispiel: /give {player} diamond 1")));
            this.addRenderableWidget(cmd);
        }
    }

    private static Component targetLabel(Integer t) {
        if (t == Dialog.TARGET_NEXT) return Component.literal("→ Weiter");
        if (t == Dialog.TARGET_END) return Component.literal("→ Ende");
        return Component.literal("→ Seite " + (t + 1));
    }

    private static void fixTargetsAfterRemove(Dialog d, int removed) {
        for (Dialog.Page p : d.pages) {
            for (Dialog.Option o : p.options) {
                if (o.target == removed) o.target = Dialog.TARGET_NEXT;
                else if (o.target > removed) o.target--;
            }
        }
    }

    // ------------------------------------------------------------------ Helfer

    private CycleButton<Boolean> toggle(int x, int y, String label, boolean value, java.util.function.Consumer<Boolean> set) {
        return CycleButton.onOffBuilder(value).create(x, y, 104, 20, Component.literal(label), (b, v) -> set.accept(v));
    }

    private CycleButton<Boolean> toggle(int x, int y, String label, boolean value, java.util.function.Consumer<Boolean> set, String tip) {
        CycleButton<Boolean> b = toggle(x, y, label, value, set);
        b.setTooltip(Tooltip.create(Component.literal(tip)));
        return b;
    }

    private String areaTipLimited() {
        return edit.job == NpcJob.PLAYER
                ? "Begrenzt: bleibt im eingestellten Umkreis um seine Heimat und sucht sich alles dort (keine Reisen in Nether oder End). Für Haus, Holz und Erz sind 48 Blöcke oder mehr gut."
                : "Begrenzt: arbeitet nur im eingestellten Umkreis um seine Heimat.";
    }

    private String areaTipUnlimited() {
        return switch (edit.job) {
            case PLAYER -> "Unbegrenzt: geht überall hin, wo es sich lohnt - auch in den Nether und ins End.";
            case FARMER, LUMBERJACK -> "Unbegrenzt: ist in der Nähe nichts mehr zu tun, zieht er weiter und sucht sich neue Arbeit.";
            case WANDER -> "Unbegrenzt: läuft frei herum, ohne zur Heimat zurückzukehren.";
            case GUARD -> "Unbegrenzt: greift jedes Monster an, das er sieht, und kommt danach wieder zurück.";
            case ATTACK -> "Unbegrenzt: greift jeden Spieler an, den er sieht.";
            default -> "Unbegrenzt: keine Grenze.";
        };
    }

    private EditBox numberBox(int x, int y, int value, int min, int max, java.util.function.IntConsumer set) {
        EditBox box = new EditBox(this.font, x, y, 46, 18, Component.empty());
        box.setMaxLength(5);
        box.setValue(Integer.toString(value));
        box.setFilter(s -> s.matches("-?\\d{0,4}"));
        box.setResponder(v -> {
            try {
                set.accept(Math.max(min, Math.min(max, Integer.parseInt(v))));
            } catch (NumberFormatException ignored) {
            }
        });
        return box;
    }

    private static String trimFloat(float f) {
        return f == (int) f ? Integer.toString((int) f) : Float.toString(f);
    }

    private void action(int action) {
        NpcNetwork.sendToServer(new NpcActionPacket(npc.getId(), action));
    }

    private void save(boolean close) {
        // Leere Dialogseiten am Ende weglassen
        List<Dialog.Page> pages = edit.dialog.pages;
        while (!pages.isEmpty() && pages.get(pages.size() - 1).text.isBlank() && pages.size() > 1) pages.remove(pages.size() - 1);
        edit.clamp();
        NpcNetwork.sendToServer(new SaveNpcPacket(npc.getId(), edit.save()));
        saved = true;
        if (close) this.onClose();
    }

    @Override
    public void onClose() {
        if (!saved) npc.previewSkin(originalSkin, originalModel);
        super.onClose();
    }

    @Override
    public void tick() {
        super.tick();
        // Live-Vorschau des Skins (verzoegert, damit nicht jeder Tastendruck einen Download startet)
        if (tab == 1 && !edit.skin.equals(lastPreviewSkin) && npc.tickCount % 20 == 0) preview();
        if (!npc.isAlive()) this.onClose();
    }

    // ------------------------------------------------------------------ Zeichnen

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(g);
        g.fill(left, top, left + W, top + H, 0xF0101018);
        g.renderOutline(left, top, W, H, 0xFF5A5A70);
        g.drawCenteredString(this.font, Component.literal("NPC bearbeiten: ").append(npc.getDisplayName()), left + W / 2, top + 6, 0xFFFFFF);
        int x = left + 10;
        switch (tab) {
            case 0 -> renderGeneral(g, x, mouseX, mouseY);
            case 1 -> renderSkin(g, x, mouseX, mouseY);
            case 2 -> renderJob(g, x);
            case 3 -> renderDialog(g, x);
            case 4 -> renderMind(g, x);
            default -> renderBrain(g, x);
        }
        super.render(g, mouseX, mouseY, partialTick);
    }

    private void renderPreview(GuiGraphics g, int mouseX, int mouseY) {
        int px = left + 278;
        int py = top + 196;
        g.fill(left + 234, top + 44, left + 322, top + 206, 0x60000000);
        NpcRenderer.guiPreview = true;
        try {
            InventoryScreen.renderEntityInInventoryFollowsMouse(g, px, py, 66, px - mouseX, py - 100 - mouseY, npc);
        } finally {
            NpcRenderer.guiPreview = false;
        }
    }

    private void renderGeneral(GuiGraphics g, int x, int mouseX, int mouseY) {
        g.drawString(this.font, "Name", x, top + 46, 0xA0A0A0);
        g.drawString(this.font, "Farbe (HTML)", x + 148, top + 46, 0xA0A0A0);
        int c = NpcSettings.parseColor(edit.nameColor);
        g.fill(x + 213, top + 57, x + 222, top + 73, 0xFF000000 | c);
        g.drawString(this.font, "Leben", x + 128, top + 184, 0xA0A0A0);
        g.drawString(this.font, "Besitzer: " + info.getString("Owner") + " · Leben: " + Math.round(npc.getHealth()) + "/" + Math.round(npc.getMaxHealth()),
                x, top + 206, 0x808080);
        renderPreview(g, mouseX, mouseY);
    }

    private void renderSkin(GuiGraphics g, int x, int mouseX, int mouseY) {
        g.drawString(this.font, "Skin: Spielername, Bild-Link, HTML-Code oder file:name.png", x, top + 46, 0xA0A0A0);
        SkinSource.Parsed parsed = SkinSource.parse(edit.skin);
        int y = top + 132;
        g.drawString(this.font, SkinSource.describe(parsed), x, y, parsed.kind() == SkinSource.Kind.INVALID ? 0xFF5555 : 0xC0C0C0);
        NpcSkins.Entry e = edit.skin.isBlank() ? null : NpcSkins.entry(edit.skin);
        if (e != null) {
            String s = switch (e.state) {
                case LOADING -> "Lädt ...";
                case READY -> "✔ " + e.info;
                case FAILED -> "✘ " + e.error;
            };
            int col = e.state == NpcSkins.State.FAILED ? 0xFF5555 : e.state == NpcSkins.State.READY ? 0x55FF55 : 0xFFFF55;
            g.drawWordWrap(this.font, Component.literal(s), x, y + 12, 220, col);
        }
        g.drawWordWrap(this.font, Component.literal("Beispiele: Notch · https://i.imgur.com/abc.png · <img src=\"https://.../skin.png\"> · data:image/png;base64,... · file:ritter.png")
                .withStyle(ChatFormatting.DARK_GRAY), x, top + 166, 220, 0x707070);
        renderPreview(g, mouseX, mouseY);
    }

    private void renderJob(GuiGraphics g, int x) {
        g.drawWordWrap(this.font, Component.literal(edit.job.description()), x, top + 68, 310, 0xA0A0A0);
        int row = top + 100;
        if (edit.job.usesRadius()) {
            g.drawString(this.font, "Arbeitsbereich:", x, row + 5, 0xC0C0C0);
            if (!edit.unlimited()) g.drawString(this.font, "Blöcke", x + 238, row + 5, 0xC0C0C0);
        }
        if (edit.job == NpcJob.MINER) g.drawString(this.font, "Ziel-Höhe (Y):", x + 170, row + 5, 0xC0C0C0);
        if (edit.job == NpcJob.PATROL) {
            row += 48;
            g.drawString(this.font, "Wartezeit (Sek.):", x, row + 5, 0xC0C0C0);
            g.drawString(this.font, edit.path.points.size() + " Wegpunkte", x + 178, row + 5, edit.path.points.isEmpty() ? 0xFF7777 : 0x77FF77);
        }
        BlockPos home = BlockPos.of(info.getLong("Home"));
        String status = npc.getStatus();
        g.drawString(this.font, this.font.plainSubstrByWidth("Heimat: " + home.toShortString() + (status.isBlank() ? "" : " · Status: " + status), 312), x, top + 198, 0x8080FF);
        String progress = info.getString("Progress");
        if (!progress.isBlank()) g.drawString(this.font, this.font.plainSubstrByWidth(progress, 312), x, top + 209, 0x8080FF);
    }

    private static final int[] TRAIT_COLORS = {0xFF55DD55, 0xFF55AADD, 0xFF5599FF, 0xFFDDAA33, 0xFFDD5555, 0xFFDD88DD, 0xFFFFAA55};

    /** Charakter, Beziehungen, Buendnis und was der NPC gelernt hat (nur Anzeige - er entscheidet selbst). */
    private void renderMind(GuiGraphics g, int x) {
        CompoundTag m = info.getCompound("Mind");
        if (m.isEmpty()) {
            g.drawString(this.font, "Keine Daten.", x, top + 46, 0xA0A0A0);
            return;
        }
        boolean active = edit.job == NpcJob.PLAYER;
        g.drawString(this.font, this.font.plainSubstrByWidth(m.getString("Character") + " · Gesinnung: " + m.getString("Alignment"), 312), x, top + 44, 0xFFFFFF);
        float[] v = de.nacedev.npcmod.social.Personality.load(m.getCompound("Traits"), net.minecraft.util.RandomSource.create()).values();
        for (int i = 0; i < v.length; i++) {
            int y = top + 58 + i * 11;
            g.drawString(this.font, de.nacedev.npcmod.social.Personality.NAMES[i], x, y, 0xA0A0A0);
            g.fill(x + 70, y + 1, x + 140, y + 8, 0xFF303040);
            g.fill(x + 70, y + 1, x + 70 + Math.round(70 * v[i]), y + 8, TRAIT_COLORS[i]);
        }
        int x2 = x + 160;
        int w2 = 152;
        g.drawString(this.font, "Erfahrungsstufe " + m.getInt("Level") + " · " + m.getInt("Known") + " bekannt", x2, top + 58, 0xFFFFFF);
        g.drawString(this.font, this.font.plainSubstrByWidth("Tode: " + m.getInt("Deaths") + " · Kämpfe: " + m.getInt("Won") + " gew., " + m.getInt("Lost") + " verl.", w2), x2, top + 68, 0xC0C0C0);
        if (m.contains("Alliance")) {
            g.drawString(this.font, this.font.plainSubstrByWidth("Bündnis: " + m.getString("Alliance"), w2), x2, top + 80, 0xFFD27F);
            g.drawString(this.font, this.font.plainSubstrByWidth(m.getBoolean("Leader") ? "Rolle: Anführer" : "Anführer: " + m.getString("LeaderName"), w2), x2, top + 90, 0xC0C0C0);
            g.drawString(this.font, this.font.plainSubstrByWidth("Mitglieder: " + m.getString("Members"), w2), x2, top + 100, 0xC0C0C0);
            String wars = m.getString("Wars");
            if (!wars.isBlank()) g.drawString(this.font, this.font.plainSubstrByWidth("Krieg mit: " + wars, w2), x2, top + 110, 0xFF7777);
        } else {
            g.drawString(this.font, "Kein Bündnis", x2, top + 80, 0x909090);
        }
        if (m.contains("LastDeath")) {
            g.drawString(this.font, "Zuletzt gestorben:", x2, top + 122, 0xA0A0A0);
            g.drawString(this.font, this.font.plainSubstrByWidth(m.getString("LastDeath"), w2), x2, top + 132, 0xC0C0C0);
        }
        g.drawString(this.font, "Freunde", x, top + 144, 0xFFFFFF);
        g.drawString(this.font, "Feinde", x2, top + 144, 0xFFFFFF);
        net.minecraft.nbt.ListTag fr = m.getList("Friends", net.minecraft.nbt.Tag.TAG_STRING);
        net.minecraft.nbt.ListTag en = m.getList("Enemies", net.minecraft.nbt.Tag.TAG_STRING);
        for (int i = 0; i < 3; i++) {
            if (i < fr.size()) g.drawString(this.font, this.font.plainSubstrByWidth(fr.getString(i), 150), x, top + 154 + i * 10, 0x77DD77);
            if (i < en.size()) g.drawString(this.font, this.font.plainSubstrByWidth(en.getString(i), w2), x2, top + 154 + i * 10, 0xFF7777);
        }
        if (fr.isEmpty()) g.drawString(this.font, "-", x, top + 154, 0x707070);
        if (en.isEmpty()) g.drawString(this.font, "-", x2, top + 154, 0x707070);
        int y = top + 186;
        String worth = m.getString("Worth");
        if (!worth.isBlank()) {
            g.drawString(this.font, this.font.plainSubstrByWidth(worth, 312), x, y, 0xC0C0FF);
            y += 10;
        }
        net.minecraft.nbt.ListTag th = m.getList("Thoughts", net.minecraft.nbt.Tag.TAG_STRING);
        if (y <= top + 206 && !th.isEmpty()) g.drawString(this.font, this.font.plainSubstrByWidth("Gedanke: " + th.getString(0), 312), x, y, 0x9090B0);
        if (!active) g.drawString(this.font, "Eigenes Denken und Sozialleben gibt es im Spieler-Modus.", x, top + 214, 0x707070);
    }

    /** Das lernende Gehirn: Ziel, was es gerade warum macht, Lernkurve, Belohnungen, Nachdenken, Gedaechtnis, Familie, Haus. */
    private void renderBrain(GuiGraphics g, int x) {
        CompoundTag a = info.getCompound("Ai");
        if (a.isEmpty()) {
            g.drawString(this.font, "Das lernende Gehirn gibt es im Spieler-Modus.", x, top + 46, 0xA0A0A0);
            return;
        }
        if (brainPage == 1) {
            renderThinking(g, x, a);
            return;
        }
        int w = 312;
        int y = top + 43;
        y = line(g, "Ziel Ender-Drache: " + a.getString("Goal"), x, y, w - 72, 0xFFD27F);
        y = line(g, "Macht gerade: " + a.getString("Doing"), x, y, w, 0xFFFFFF);
        y = line(g, "Entschieden: " + a.getString("Choice"), x, y, w, 0xC0C0C0);
        int learned = a.getInt("Learned");
        g.drawString(this.font, "Instinkt", x, y, 0xA0A0A0);
        g.fill(x + 50, y + 1, x + 190, y + 8, 0xFF8A6A30);
        g.fill(x + 50, y + 1, x + 50 + Math.round(140 * Math.max(0, Math.min(100, learned)) / 100.0F), y + 8, 0xFF55AADD);
        g.drawString(this.font, "Gelerntes " + learned + "%", x + 196, y, 0x55AADD);
        y += 10;
        y = line(g, String.format(java.util.Locale.GERMANY, "Gehirn: %,d Werte · %d Entscheidungen · %dx Neues probiert", a.getInt("Params"),
                a.getLong("Decisions"), a.getLong("Explored")), x, y, w, 0xC0C0C0);
        // Lernkurve: Belohnung pro Minecraft-Tag
        int[] curve = a.getIntArray("Curve");
        g.drawString(this.font, "Belohnung/Tag:", x, y + 5, 0xA0A0A0);
        int cx = x + 80, ch = 18;
        g.fill(cx, y, cx + 150, y + ch, 0xFF202030);
        int max = 1;
        for (int c : curve) max = Math.max(max, Math.abs(c));
        max = Math.max(max, Math.abs(a.getInt("Today")));
        int mid = y + ch / 2;
        g.fill(cx, mid, cx + 150, mid + 1, 0xFF404050);
        for (int i = 0; i <= curve.length; i++) {
            int v = i < curve.length ? curve[i] : a.getInt("Today");
            int hgt = Math.round(v / (float) max * (ch / 2.0F - 1));
            int bx = cx + 4 + i * 13;
            int col = i == curve.length ? 0xFFFFFF77 : v >= 0 ? 0xFF55DD55 : 0xFFDD5555;
            if (hgt >= 0) g.fill(bx, mid - hgt, bx + 9, mid, col);
            else g.fill(bx, mid, bx + 9, mid - hgt, col);
        }
        y += ch + 3;
        if (!a.getString("Kinds").isBlank()) y = line(g, "Belohnungen: " + a.getString("Kinds"), x, y, w, 0xFFDD77);
        net.minecraft.nbt.ListTag rec = a.getList("Recent", net.minecraft.nbt.Tag.TAG_STRING);
        if (!rec.isEmpty()) {
            StringBuilder b = new StringBuilder();
            for (int i = rec.size() - 1; i >= 0 && b.length() < 90; i--) b.append(b.length() > 0 ? " · " : "").append(rec.getString(i));
            y = line(g, "Zuletzt: " + b, x, y, w, 0xE0C070);
        }
        String best = a.getString("Best"), worst = a.getString("Worst");
        if (!best.isBlank() || !worst.isBlank()) {
            y = line(g, (best.isBlank() ? "" : "Lohnt sich: " + best) + (worst.isBlank() ? "" : (best.isBlank() ? "" : " | ") + "Lieber nicht: " + worst), x, y, w, 0x77DD77);
        }
        y = line(g, "Nachdenken: " + a.getString("Think"), x, y, w, 0x99CCFF);
        if (!a.getString("Fixes").isBlank()) y = line(g, "Gelernt: " + a.getString("Fixes"), x, y, w, 0x99CCFF);
        y = line(g, "Weg: " + a.getString("Plans"), x, y, w, 0xA0A0A0);
        String places = a.getString("Places");
        y = line(g, "Gedächtnis: " + (places.isBlank() ? "noch nichts" : places), x, y, w, 0xC0C0FF);
        String house = a.getInt("Beauty") < 0 ? "noch nicht angesehen" : a.getInt("Beauty") + "/100 (Anspruch " + a.getInt("Ambition") + ")";
        y = line(g, "Haus: " + house + (a.getString("Flaws").isBlank() ? "" : " – " + a.getString("Flaws")), x, y, w, 0xC0C0C0);
        CompoundTag m = info.getCompound("Mind");
        String fam = (m.contains("Partner") ? "Partner: " + m.getString("Partner") : "Single")
                + (m.contains("Children") ? " · Kinder: " + m.getString("Children") : "")
                + (m.contains("Parents") ? " · Eltern: " + m.getString("Parents") : "")
                + (a.getBoolean("Child") ? " · (noch ein Kind)" : "")
                + " · " + m.getInt("Taler") + " Taler · Stadt Stufe " + a.getInt("Town");
        line(g, fam, x, y, w, 0xFF99CC);
    }

    private static final String[] NEED_NAMES = {"Hunger", "Müde", "Angst", "Einsam", "Langeweile", "Neugier", "Ehrgeiz", "Baulust", "Heimweh", "Gier"};

    /** Zweite Seite: eigene Gedanken, Beduerfnisse, Grosshirn und Kampf-Gehirn. */
    private void renderThinking(GuiGraphics g, int x, CompoundTag a) {
        int w = 312;
        int y = top + 43;
        String th = a.getString("Thought");
        long age = a.getLong("ThoughtAge");
        if (th.isBlank()) {
            y = line(g, "Gedanke: (noch keiner – braucht ein Sprachmodell)", x, y, w - 70, 0x9090B0);
        } else {
            g.drawString(this.font, "Gedanke" + (age >= 0 ? " (vor " + (age < 60 ? age + " s" : age / 60 + " min") + ")" : "") + ":", x, y, 0x99CCFF);
            y += 10;
            java.util.List<net.minecraft.util.FormattedCharSequence> wrapped = this.font.split(Component.literal(th), w);
            for (int i = 0; i < Math.min(2, wrapped.size()); i++) {
                g.drawString(this.font, wrapped.get(i), x, y, 0xFFFFFF);
                y += 10;
            }
        }
        String sug = a.getString("Suggest");
        y = line(g, String.format(java.util.Locale.GERMANY, "Eigene Idee: %s · Vertrauen in eigene Ideen %.0f%% (%d/%d gut)",
                sug.isBlank() ? "-" : sug, a.getFloat("Trust") * 50.0F, a.getInt("FollowedGood"), a.getInt("Followed")), x, y, w, 0xC0C0FF);
        y = line(g, "Sprachmodell: " + a.getString("Llm"), x, y, w, 0x909090);
        y += 2;
        // Beduerfnisse als Balken
        int[] nd = a.getIntArray("Needs");
        g.drawString(this.font, "Gefühle (worauf er Lust hat):", x, y, 0xFFD27F);
        y += 10;
        for (int i = 0; i < nd.length && i < NEED_NAMES.length; i++) {
            int col = i % 2, row = i / 2;
            int bx = x + col * 156, by = y + row * 10;
            g.drawString(this.font, NEED_NAMES[i], bx, by, 0xA0A0A0);
            g.fill(bx + 62, by + 1, bx + 150, by + 8, 0xFF303040);
            int v = Math.max(0, Math.min(100, nd[i]));
            g.fill(bx + 62, by + 1, bx + 62 + Math.round(88 * v / 100.0F), by + 8, v > 70 ? 0xFFDD5555 : v > 40 ? 0xFFDDAA44 : 0xFF55AA55);
        }
        y += ((nd.length + 1) / 2) * 10 + 2;
        y = line(g, String.format(java.util.Locale.GERMANY, "Hunger %d/20 · Sättigung %.1f · Baustil: %s", a.getInt("Food"), a.getFloat("Saturation"),
                a.getString("Style").isBlank() ? "noch offen" : a.getString("Style")), x, y, w, 0xC0C0C0);
        y += 2;
        y = line(g, String.format(java.util.Locale.GERMANY, "Großhirn (gemeinsam): %,d Werte · %s", a.getLong("BigParams"), a.getString("BigStatus")), x, y, w, 0xFFD27F);
        if (a.contains("BigSteps")) {
            y = line(g, String.format(java.util.Locale.GERMANY, "  %,d Lernschritte aus %,d Erlebnissen · redet zu %.0f%% mit · Überraschung %.3f", a.getLong("BigSteps"),
                    a.getLong("BigExp"), a.getFloat("BigWeight") * 100.0F, a.getFloat("Surprise")), x, y, w, 0xC0C0C0);
        }
        if (a.contains("CombatParams")) {
            y = line(g, String.format(java.util.Locale.GERMANY, "Kampf-Gehirn: %,d echte Züge · zuletzt: %s · %d Sprungangriffe · Siege: %s",
                    a.getLong("CombatDecisions"), a.getString("LastMove").isBlank() ? "-" : a.getString("LastMove"), a.getInt("Crits"), a.getString("Combat")), x, y, w, 0xFF99CC);
            y = line(g, String.format(java.util.Locale.GERMANY, "  Training im Kopf: %,d Kämpfe (gewinnt zuletzt %.0f%%)", a.getLong("SimFights"),
                    a.getFloat("SimWin") * 100.0F), x, y, w, 0xC0C0C0);
        }
        String eff = a.getString("Efficiency");
        line(g, "Was sich lohnt: " + (eff.isBlank() ? "misst er noch" : eff), x, y, w, 0x99FF99);
    }

    private int line(GuiGraphics g, String text, int x, int y, int w, int color) {
        g.drawString(this.font, this.font.plainSubstrByWidth(text, w), x, y, color);
        return y + 10;
    }

    private void renderDialog(GuiGraphics g, int x) {
        g.drawString(this.font, "Begrüßung (wenn ein Spieler näher kommt):", x, top + 44, 0xA0A0A0);
        g.drawString(this.font, "Seite " + (page + 1) + " / " + edit.dialog.pages.size(), x, top + 79, 0xFFFFFF);
        g.drawString(this.font, "{player} = Spielername · leere Antworten = Weiter/Tschüss", x, top + H - 36, 0x707070);
    }
}
