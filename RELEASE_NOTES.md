**Neu in 1.5.0: Krasser im Kampf, beim Überleben und beim Sammeln**
- **Kampftraining im Kopf:** Das Kampf-Gehirn spielt vorab 12.000 Kämpfe in einem kleinen Minecraft-Kampfsimulator durch (Taktik findet es selbst heraus) und träumt danach weiter. Im Test stirbt es gut 3-mal seltener als ein NPC, der nur draufhaut (82 statt 274 von 1.000), und gewinnt öfter (709 statt 640).
- **Schneller lernen:** priorisierte Wiederholung lehrreicher Erlebnisse und Double-DQN in allen Gehirnen; fairere Kampf-Belohnungen.
- **Effizienz-Lernen:** Ertrag pro Minute je Tätigkeit und je Weg, Wahl des lohnendsten Wegs, Belohnung für effizientes Arbeiten, Tipps unter Freunden.
- **Bekannte Erzadern gezielt abbauen** (Eisen, Gold, Diamanten) statt blind Stollen zu graben.
- **Eigenes Weizenfeld:** anlegen, bewässern, säen, ernten, Brot backen. NPCs zertrampeln keine Felder.
- **Diamantrüstung** für NPCs mit genug Diamanten.
- **Arbeitsbereich wählbar:** Im Reiter *Aufgabe* auf **Begrenzt** (2 bis 9.999 Blöcke um die Heimat) oder **Unbegrenzt** stellen. Gilt für Herumlaufen, Wache, Angreifen, Farmen, Holzfäller – und jetzt auch für **Spieler-NPCs**: begrenzt bleiben sie in ihrem Gebiet (holen sich alles dort, kehren zurück, keine Reisen in Nether/End), unbegrenzt gehen sie überall hin. Holzfäller und Bauern ziehen unbegrenzt weiter, wenn in der Nähe nichts mehr zu tun ist.

**Neu in 1.4.0: Über 100× größeres Gehirn, eigene Gedanken und Worte – wie ein Spieler**
- **Großhirn:** gemeinsames Netz aller Spieler-NPCs mit **4,6 Mio. Werten (≈138× so groß)**. Sieht die Umgebung (11×7×11 Blöcke, 6 Merkmale), sagt die Folgen seiner Tätigkeiten vorher (Überraschung = Neugier-Belohnung) und lernt im Hintergrund aus den Erlebnissen aller NPCs.
- **Bedürfnisse statt Regeln:** Hunger, Müdigkeit, Angst, Einsamkeit, Langeweile, Neugier, Ehrgeiz, Lust zu bauen, Heimweh, Gier. Gegen Langeweile (immer das Gleiche, immer dieselbe Strecke) sucht er sich selbst Abwechslung. Neue Tätigkeiten: **Essen, Schlafen, freies Bauen** (Turm, Garten, Weg, Skulptur mit eigenem Geschmack). Feste Reflexe und vorprogrammierte Lektionen sind entfernt.
- **Kampf-Gehirn** (78.601 Werte): Angreifen, **Sprungangriffe**, ausweichen, Abstand, Bogen, Schild, Rückzug, Essen – gelernt aus ausgeteiltem/eingestecktem Schaden, Siegen und Toden, getrennt nach Gegner-Arten. Kein fest programmierter Rückzug mehr.
- **Wie ein Spieler:** Monster (auch Creeper, Endermen beim Anschauen) greifen Spieler-NPCs an; **Hunger, Sättigung, Erschöpfung** wie beim Spieler.
- **Eigene Worte und Gedanken mit einem Sprachmodell** (z. B. Ollama lokal: `ollama pull llama3.2`): Antworten, Selbstgespräche und NPC-Gespräche in eigenen Worten, regelmäßiges **Nachdenken** mit Gedanke und Vorschlag (dem er nur so viel vertraut, wie es sich bewährt hat), Minecraft-Wissen dazu. Ohne Sprachmodell läuft alles wie bisher.
- **Chat-Reihenfolge behoben:** Antworten kommen erst nach der Nachricht des Spielers.
- **Zauberstab → Aufgabe → „Tätigkeiten…“:** jede Tätigkeit einzeln sperren. Neue Editor-Seite **Gehirn → „Denken ▸“** (Gedanke, Gefühle, Großhirn, Kampf-Gehirn).
- Einstellungen in `config/npcmod-common.toml` unter `[ki]`. Alte Gehirne wachsen mit, Gelerntes bleibt erhalten.

**Neu in 1.3.0: Selbst planen und nachdenken**
- **Eigene Wegplanung:** Kommt die normale Wegfindung nicht weiter, plant der NPC selbst und rechnet dabei mit **Abbauen, Brücken, Hochbauen und Graben** – und meidet Lava, Abgründe und sein Haus. Eigene Blöcke baut er nicht gleich wieder ab (keine Endlosschleifen mehr). **Unerreichbare Ziele erkennt er sofort**, besetzte Zielblöcke auch.
- **Nachdenken:** Hängt er 2–3 Minuten an einer Stelle, scheitert eine Aufgabe immer wieder oder ist ein Ziel unerreichbar, analysiert er das Problem (eingeschlossen, tief unter der Erde, Wasser, Lava, unerreichbar, Werkzeug fehlt, Inventar voll, im Kreis gelaufen), probiert eine Lösung und **lernt, was bei welchem Problem hilft**.
- **Gehirn 10× größer:** gut 33.000 lernbare Werte in zwei Schichten, **80 Sinne** (u. a. Gelände um ihn herum, Lava, Wasser, Himmel, Stillstand, unerreichbare Ziele, Tageszeit).
- **Mehr Belohnungen:** neue Gegenstände und Gegenden, selbst befreit, Problem gelöst – Abzüge für Stillstand, Lava-Nähe und unerreichbare Ziele. Anzeige nach Art im Reiter **Gehirn**.

**Neu in 1.2.0: Ein großes Ziel, ein lernendes Gehirn, Familie und Zivilisation (Spieler-Modus)**
- **Ziel:** Als Team den **Ender-Drachen besiegen** (Lohen in der Netherfestung, Enderperlen, Enderaugen, Festung finden, Endportal öffnen, gemeinsam ins End, Kristalle zerstören, Drache) und eine **Stadt mit Wirtschaft** aufbauen.
- **Lernendes Gehirn:** Neuronales Netz mit Belohnungen (Deep Q-Learning). Der Code sagt nur, *was* ein NPC kann – *wann* er was macht, lernt er selbst. Instinkt am Anfang, danach immer mehr eigene Erfahrung. Erfahrungen werden beim Reden geteilt, ein Weltwissen für neue NPCs, Kinder erben das Gehirn. Dazu ein **Ortsgedächtnis**.
- **Liebe und Nachfolger:** Paare, gemeinsame Zeit und **Kinder**, die heranwachsen und Charakter und Gehirn der Eltern erben.
- **Markt mit Talern** und Preisen nach Angebot und Nachfrage, **Stadtbau** (Dorfplatz, Laternen, Marktstand, Wege).
- **Häuser verschönern:** Bewertung 0–100, Mängel erkennen und beheben (einheitliche Wände, Fenster, Dachrand, Licht, Holzboden, Balken, Blumen).
- **Bewegung wie ein Spieler:** gehen, rennen, sprint-springen (vorher fast doppelt so schnell).
- **Feststecken:** befreien sich selbst (springen, wegschlagen, abbauen, Treppe graben, ans Ufer schwimmen, ausweichen).
- **Ruhiger Chat:** nur in der Nähe hörbar, Pause zwischen Selbstgesprächen, Antworten an den Fragenden, nur große Ereignisse weltweit. Neue Einstellungsdatei `config/npcmod-common.toml`.
- **Spielen ohne dich:** Spieler-NPCs halten ihre Chunks geladen; für jagende NPCs spawnen Monster wie bei einem Spieler (abschaltbar).
- Neuer Editor-Reiter **Gehirn** (Ziel, Entscheidung, Lernkurve, Belohnungen, Gedächtnis, Familie, Haus, Taler), mehr in `/npcwelt` und neue Chat-Fragen.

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

Automatische Tests in einer echten Minecraft-Welt: alle 46 bestanden (durch eine Wand graben, auf einen Turm hochbauen, Brücke über eine Lavagrube, unerreichbares Ziel erkennen und nachdenken, Gehen im Spielertempo, Sprint-Springen, aus einer Grube befreien, Gehirn lernt gegen den Instinkt, Liebe und Kind, Haus verschönern, Markt, Enderaugen, Endportal öffnen, Freundschaft, Bündnis, Feindschaft, Gerüchte, Diebstahl, Chat, Lernen, Rückzug, Skins, Dialog, Chat, Türen, Pfad, Holzfäller, Bauer, Bergmann, Schlucht, Wache, Wiederauftauchen, Spieler-Modus von Holz über Stein, Eisen, Hausbau und Obsidian bis zum selbst gebauten Netherportal).
