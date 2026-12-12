package de.nacedev.npcmod.ai.llm;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Minecraft-Wissen (wie aus dem Wiki), das dem Sprachmodell passend zur Lage mitgegeben wird. Ausgewaehlt wird nach
 * Stichwoertern - so bleibt die Anfrage klein und auch kleine Modelle wissen, wie das Spiel funktioniert.
 */
public final class Knowledge {
    private record Fact(String[] keys, String text) {
    }

    private static final List<Fact> FACTS = new ArrayList<>();

    private static void fact(String keys, String text) {
        FACTS.add(new Fact(keys.split(","), text));
    }

    static {
        fact("holz,baum,axt,start,anfang", "Am Anfang: Holz hacken, Werkbank und Holzspitzhacke bauen, dann Stein abbauen und Steinwerkzeuge machen.");
        fact("stein,spitzhacke,werkzeug", "Steinwerkzeuge brauchen Bruchstein und Stöcke. Eisen braucht mindestens eine Steinspitzhacke, Diamant eine Eisenspitzhacke.");
        fact("eisen,erz,ofen,schmelzen", "Eisenerz liegt meist zwischen Höhe 0 und 64 und auch oft in Bergen. Rohes Eisen im Ofen mit Kohle oder Holz schmelzen.");
        fact("diamant,tief,höhle", "Diamanten findet man am häufigsten ganz tief, etwa bei Höhe -58. Vorsicht vor Lava in der Tiefe.");
        fact("lava,gefahr,brennen,feuer", "Lava ist tödlich. Nie direkt nach unten graben und nie ein Loch über sich graben. Ein Wassereimer löscht Feuer und macht Lava zu Obsidian.");
        fact("fallen,sturz,klippe,schaden", "Ab etwa 4 Blöcken Fallhöhe nimmt man Schaden. Wasser unten fängt den Sturz ab.");
        fact("hunger,essen,nahrung,heilen", "Nur mit vollem Hungerbalken heilt man von selbst. Gutes Essen: gebratenes Fleisch, Brot, gebackene Kartoffeln. Verrottetes Fleisch macht Übelkeit.");
        fact("schlafen,nacht,bett,monster", "Nachts spawnen Monster im Dunkeln. Ein Bett überspringt die Nacht und setzt den Spawnpunkt. Betten braucht man aus 3 Wolle und 3 Brettern.");
        fact("zombie,skelett,monster,kampf", "Zombies greifen im Nahkampf an, Skelette schießen mit dem Bogen. Hinter Deckung gehen oder mit Schild blocken hilft gegen Pfeile.");
        fact("creeper,explosion", "Creeper zischen kurz bevor sie explodieren. Treffen und sofort zurückweichen, dann wieder zuschlagen. Nie stehen bleiben, wenn er zischt.");
        fact("enderman,ansehen,perle", "Endermen werden wütend, wenn man ihnen in die Augen schaut. Unter einem 2 Blöcke hohen Dach können sie einem nicht folgen. Sie lassen Enderperlen fallen. Wasser schadet ihnen.");
        fact("spinne,höhle", "Spinnen sind nur im Dunkeln feindlich und können Wände hochklettern.");
        fact("kampf,kritisch,sprung,schwert", "Ein Sprungangriff (im Fallen zuschlagen) macht 50 Prozent mehr Schaden. Nach jedem Schlag kurz warten, bis die Waffe wieder voll aufgeladen ist.");
        fact("schild,blocken", "Ein Schild blockt Angriffe von vorne komplett, auch Pfeile und Explosionen zum Teil.");
        fact("rüstung,eisen,schutz", "Eine volle Eisenrüstung braucht 24 Eisenbarren und schützt sehr gut. Diamantrüstung ist noch besser.");
        fact("bogen,pfeil,schießen", "Bogen: 3 Stöcke und 3 Fäden (von Spinnen). Pfeile: Feuerstein, Stock und Feder (von Hühnern).");
        fact("nether,portal,obsidian", "Ein Netherportal braucht mindestens 10 Obsidian und ein Feuerzeug. Obsidian entsteht, wenn Wasser auf stehende Lava fließt, und braucht eine Diamantspitzhacke.");
        fact("nether,festung,lohe,blaze", "Lohen leben in Netherfestungen und lassen Lohenruten fallen. Sie schießen Feuerbälle - Feuerresistenz oder Schild helfen.");
        fact("nether,ghast,lava", "Im Nether gibt es viel Lava und Ghasts, die Feuerbälle schießen. Betten explodieren im Nether.");
        fact("enderauge,perle,lohe,festung", "Enderauge = Enderperle + Lohenstaub. Geworfene Enderaugen fliegen in Richtung der Festung (Stronghold).");
        fact("festung,stronghold,endportal", "Das Endportal ist in der Festung tief unter der Erde. Es braucht 12 Enderaugen im Rahmen.");
        fact("end,drache,kristall", "Im End heilt sich der Enderdrache an Endkristallen auf den Obsidiansäulen. Zuerst die Kristalle zerstören (mit Pfeilen oder hinaufbauen), dann den Drachen angreifen, wenn er sich auf das Portal setzt.");
        fact("drache,end,team", "Der Enderdrache hat 200 Lebenspunkte. Zusammen mit anderen und mit guter Rüstung, Bogen, Essen und Blöcken zum Bauen geht es viel leichter.");
        fact("drache,atem,säure", "Der Drachenatem macht Schaden über Zeit - aus der lila Wolke herausgehen.");
        fact("wither,boss,beschwören", "Der Wither ist ein gefährlicher Boss aus Seelensand und 3 Witherskelett-Schädeln. Nur gut vorbereitet bekämpfen.");
        fact("haus,bauen,unterschlupf", "Ein Haus schützt nachts. Schöner wird es mit einheitlichen Wänden, Fenstern, Dachkante, Licht und Deko.");
        fact("licht,fackel,dunkel", "Fackeln verhindern, dass in der Nähe Monster spawnen. Fackel = Kohle + Stock.");
        fact("farm,weizen,brot,feld", "Weizen auf Ackerboden neben Wasser anbauen. 3 Weizen ergeben ein Brot.");
        fact("tiere,jagen,fleisch,kuh,schwein", "Kühe, Schweine, Schafe und Hühner geben Fleisch. Gebraten macht es viel satter.");
        fact("handel,markt,geld,taler", "Auf dem Markt tauschen die NPCs Sachen gegen Taler. Wer mehr hat, als er braucht, kann verkaufen.");
        fact("verirrt,zurück,heim,weg", "Wer sich verlaufen hat, merkt sich Wegpunkte oder geht zurück zum Bett. Ein Kompass zeigt zum Weltspawn.");
        fact("feststecken,festgesteckt,stuck,loch", "Wer feststeckt, kann sich frei graben, Blöcke unter sich setzen (hochbauen) oder einen anderen Weg suchen.");
        fact("wasser,ertrinken,luft", "Unter Wasser geht die Luft nach etwa 15 Sekunden aus. Rechtzeitig auftauchen.");
        fact("freund,bündnis,allianz,vertrauen", "Gemeinsam ist man stärker: Verbündete helfen im Kampf und teilen Ressourcen. Wer Vertrauen bricht, wird zum Feind.");
        fact("gefährlich,boss,verlieren,besiegen,stärker", "Wer gegen einen Gegner immer verliert, braucht bessere Ausrüstung, Verbündete, Essen oder eine andere Taktik (Abstand, Bogen, Blocken, Sprungangriffe).");
        fact("langeweile,abwechslung,erkunden", "Neue Gegenden erkunden bringt neue Rohstoffe, Dörfer und Abenteuer.");
        fact("kohle,erz,fackel", "Kohle findet man fast überall im Stein, oft schon nahe der Oberfläche.");
        fact("gold,piglin,nether", "Piglins im Nether greifen an, wenn man keine Goldrüstung trägt. Gold findet man auch tief im Stein.");
        fact("dorf,dorfbewohner,handel", "In Dörfern kann man mit Dorfbewohnern gegen Smaragde handeln.");
        fact("tod,sterben,wiederbeleben", "Nach dem Tod wacht man am Bett oder Spawnpunkt wieder auf. Die Sachen liegen 5 Minuten lang am Todesort.");
    }

    private Knowledge() {}

    /** Die passendsten Fakten zu einem Text (hoechstens n). */
    public static List<String> about(String text, int n) {
        String t = text.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        int[] score = new int[FACTS.size()];
        for (int i = 0; i < FACTS.size(); i++) {
            for (String k : FACTS.get(i).keys) if (!k.isBlank() && t.contains(k.trim())) score[i]++;
        }
        for (int round = 0; round < n; round++) {
            int best = -1;
            for (int i = 0; i < score.length; i++) if (score[i] > 0 && (best < 0 || score[i] > score[best])) best = i;
            if (best < 0) break;
            out.add(FACTS.get(best).text);
            score[best] = 0;
        }
        return out;
    }

    public static int size() {
        return FACTS.size();
    }
}
