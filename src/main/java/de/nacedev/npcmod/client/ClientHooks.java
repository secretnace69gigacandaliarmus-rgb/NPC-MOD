package de.nacedev.npcmod.client;

import de.nacedev.npcmod.client.screen.DialogScreen;
import de.nacedev.npcmod.client.screen.NpcEditorScreen;
import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.network.OpenDialogPacket;
import de.nacedev.npcmod.network.OpenEditorPacket;
import net.minecraft.client.Minecraft;

/** Client-Seite der Pakete (nur auf dem Client geladen). */
public final class ClientHooks {
    private ClientHooks() {}

    public static void openEditor(OpenEditorPacket p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (mc.level.getEntity(p.entityId()) instanceof NpcEntity npc) {
            mc.setScreen(new NpcEditorScreen(npc, p.settings(), p.info()));
        }
    }

    public static void openDialog(OpenDialogPacket p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (p.page() < 0) {
            if (mc.screen instanceof DialogScreen ds && ds.entityId() == p.entityId()) mc.setScreen(null);
            return;
        }
        if (mc.level.getEntity(p.entityId()) instanceof NpcEntity npc) {
            if (mc.screen instanceof DialogScreen ds && ds.entityId() == p.entityId()) {
                ds.showPage(p);
            } else {
                mc.setScreen(new DialogScreen(npc, p));
            }
        }
    }
}
