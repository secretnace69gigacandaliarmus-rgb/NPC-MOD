**Neu in 1.1.0: NPCs mit eigenem Kopf (Spieler-Modus)**
- **Zufälliger Charakter** für jeden NPC – gut, böse oder irgendwas dazwischen ergibt sich von selbst.
- **Freunde und Feinde:** NPCs merken sich, wer sie angegriffen, beschenkt, bestohlen oder verraten hat, und was sie bei anderen gesehen haben.
- **Reden im Chat** untereinander und mit Spielern: Smalltalk, Gerüchte, Bitten, Beleidigungen, Drohungen, Entschuldigungen.
- **Bündnisse** mit Anführer, Basis und kleinen Dörfern, **Krieg und Frieden** zwischen Bündnissen, **Diebstahl, Verrat, Machtübernahme und Verbannung**.
- **Lernen aus dem Tod:** Die NPCs erkennen, woran sie gestorben sind, und ändern ihr Verhalten (Kanten, Lava, Wasser, Creeper, Nacht, Rückzug, früher essen).
- **Belohnungssystem:** Was sich lohnt, machen sie öfter – was nicht, seltener.
- **Spieler machen mit:** Freundschaft, Bündnisse, Gerüchte und Geschenke (Schleichen + Rechtsklick) per Chat. Neuer Befehl `/npcwelt` und neuer Editor-Reiter **Charakter**.

**Fertige Mod für Minecraft 1.20.1 mit Forge (47.x).**

**Installation:** Die `.jar` unten bei *Assets* herunterladen und in den `mods`-Ordner legen. Mehr braucht es nicht.

**Kurzanleitung**
- NPC spawnen: **NPC-Spawn-Ei** (Kreativ-Tab „NPC-Mod“). Bearbeiten: **NPC-Werkzeug** in die Hand und Rechtsklick auf den NPC.
- **Skin:** Spielername (z. B. `Notch`), Bild-Link, **HTML-Code** mit `<img src="...">`, `data:image/png;base64,...` oder `file:name.png` aus `.minecraft/npcskins`. Breite/schmale Arme werden erkannt.
- **Name** mit HTML-Farbcode (`#FF5555`), Größe, Leben, unverwundbar, Inventar mit Rüstung und Werkzeug.
- **Aufgaben:** Stillstehen, Frei herumlaufen, Folgen, Wache, Spieler angreifen, Pfad ablaufen, Bergbau, Farmen, Bäume abbauen und **Wie ein echter Spieler**.
- **Pfad:** Aufgabe „Pfad ablaufen“ → „Pfad bearbeiten“ → mit dem Werkzeug Rechtsklick auf Blöcke setzt Wegpunkte (Schleichen + Rechtsklick löscht, Schleichen + Rechtsklick in die Luft = fertig).
- **Dialog:** Begrüßung und Dialogseiten mit Antworten (auch Befehle für Operatoren).
- **Spieler-Modus:** Holz → Werkzeuge → Stein → Eisen schmelzen → Rüstung → Haus bauen → Diamanten → Obsidian → Netherportal → Nether-Ausflug. Schreibt im Chat, isst, jagt, schläft im Bett und taucht nach dem Tod wieder auf.
- **Chatten:** Namen in den Chat schreiben, z. B. „Max, folge mir“, „Max, warte“, „Max, was machst du?“.

- **Vorsichtig:** NPCs laufen nicht in tiefe Gruben, Schluchten oder Lava.

Automatische Tests in einer echten Minecraft-Welt: alle 33 bestanden (Freundschaft, Bündnis, Feindschaft, Gerüchte, Diebstahl, Chat, Lernen, Rückzug, Skins, Dialog, Chat, Türen, Pfad, Holzfäller, Bauer, Bergmann, Schlucht, Wache, Wiederauftauchen, Spieler-Modus von Holz über Stein, Eisen, Hausbau und Obsidian bis zum selbst gebauten Netherportal).
