package de.nacedev.npcmod.util;

import de.nacedev.npcmod.NpcMod;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Iterator;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Etwas ein paar Ticks spaeter auf dem Server-Thread ausfuehren (darf von jedem Thread aus aufgerufen werden,
 * z.B. wenn eine Antwort des Sprachmodells ankommt). So erscheinen Antworten im Chat erst nach der Nachricht,
 * auf die sie antworten - wie bei einem Spieler, der erst liest und dann tippt.
 */
@Mod.EventBusSubscriber(modid = NpcMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class Later {
    private Later() {}

    private record Task(long due, Runnable run) {
    }

    private static final ConcurrentLinkedQueue<Task> QUEUE = new ConcurrentLinkedQueue<>();
    private static volatile long tick;

    public static void run(int delayTicks, Runnable r) {
        QUEUE.add(new Task(tick + Math.max(1, delayTicks), r));
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        long now = ++tick;
        for (Iterator<Task> it = QUEUE.iterator(); it.hasNext(); ) {
            Task t = it.next();
            if (t.due() > now) continue;
            it.remove();
            try {
                t.run().run();
            } catch (RuntimeException e) {
                NpcMod.LOGGER.warn("NPC-Mod: Fehler bei verzoegerter Aufgabe", e);
            }
        }
    }
}
