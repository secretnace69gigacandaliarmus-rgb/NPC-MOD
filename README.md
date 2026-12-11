# NPC-Mod (Forge 1.20.1)

Eigene NPCs für Minecraft 1.20.1 mit Forge: beliebige Skins, Aufgaben, selbst gesetzte Pfade, Dialoge – und ein **Spieler-Modus**, in dem der NPC Minecraft spielt wie ein echter Spieler.

## Installation

1. Minecraft **1.20.1** mit **Forge 47.x** installieren.
2. Die `.jar` aus dem neuesten [Release](../../releases/latest) herunterladen.
3. In den `mods`-Ordner legen (`.minecraft/mods`). Fertig.

## So geht's

| Was | Wie |
| --- | --- |
| NPC spawnen | **NPC-Spawn-Ei** (Kreativ-Tab „NPC-Mod“ oder „Spawn-Eier“). Im Überleben craftbar: Ei + Smaragd + Leder + Brot. |
| NPC bearbeiten | **NPC-Werkzeug** in die Hand, Rechtsklick auf den NPC. Craftbar: Smaragd oben rechts, zwei Stöcke diagonal. |
| Rechte | Bearbeiten darf, wer den NPC gespawnt hat, wer im Kreativmodus ist oder Operator. |

### Der Editor

- **Allgemein:** Name, Namensfarbe als HTML-Farbcode (`#FF5555`, `#F55` oder `gold`), Name anzeigen, unverwundbar, wehrt sich, schaut Spieler an, Tätigkeit über dem Kopf, Items beim Tod, Chat-Nachrichten, Größe (0,25–3), Leben.
- **Skin:** einfach eintragen, die Vorschau aktualisiert sich live:
  - Spielername, z. B. `Notch`
  - Bild-Link, z. B. `https://i.imgur.com/abc.png` (auch NameMC-, minecraftskins.com- und imgur-Seiten werden erkannt)
  - **HTML-Code** mit `<img src="...">` – der Link wird automatisch herausgezogen
  - `data:image/png;base64,...`
  - `file:ritter.png` für eigene Dateien im Ordner `.minecraft/npcskins` (Knopf „Skin-Ordner öffnen“)
  - Modell: automatisch (erkennt schmale Arme), klassisch (Steve) oder schmal (Alex). Alte 64×32-Skins und HD-Skins gehen auch.
- **Aufgabe:** siehe unten, dazu Arbeitsradius, Tempo (gehen/rennen), Heimat setzen, Fortschritt zurücksetzen.
- **Dialog:** Begrüßung, wenn Spieler näher kommen, und Dialogseiten mit bis zu 3 Antworten. Jede Antwort springt zu einer Seite, beendet das Gespräch oder führt einen Befehl aus (`/give {player} diamond 1`, nur für Operatoren). `{player}` wird durch den Spielernamen ersetzt.
- Unten: **Speichern**, **Inventar** (Rüstung, Werkzeuge, 27 Plätze), **Kopieren**, **Entfernen**.

### Aufgaben

| Aufgabe | Was der NPC macht |
| --- | --- |
| Stillstehen | Steht an seiner Heimat und schaut Spieler an. |
| Frei herumlaufen | Läuft im Arbeitsradius herum und öffnet dabei Türen. |
| Folgen | Folgt seinem Besitzer, kämpft mit ihm und teleportiert sich hinterher, wenn er zu weit weg ist. |
| Wache | Bewacht seine Heimat und greift Monster an. |
| Spieler angreifen | Greift Spieler im Überlebensmodus an, mit Bogen auch aus der Ferne. |
| Pfad ablaufen | Läuft deine Wegpunkte ab: Schleife, hin und zurück oder einmal, mit Wartezeit. |
| Bergbau | Gräbt ab der Heimat eine begehbare Treppe bis zur Ziel-Höhe, dann einen Stollen im Schlangenmuster und baut alle Erze ab. Weicht Lava und Wasser aus, baut Brücken, setzt Fackeln, wirft Kies & Co. weg, bringt alles in eine Kiste bei der Heimat und holt sich neue Spitzhacken. |
| Farmen | Erntet Weizen, Karotten, Kartoffeln, Rote Bete, Netherwarzen, Kürbisse, Melonen, Zuckerrohr und Beeren und pflanzt sofort nach. |
| Bäume abbauen | Fällt Bäume (mit Axt schneller), sammelt Setzlinge und pflanzt nach. |
| **Wie ein echter Spieler** | Siehe nächster Abschnitt. |

**Pfad setzen:** Aufgabe „Pfad ablaufen“ wählen → „Pfad bearbeiten“. Dann mit dem Werkzeug Rechtsklick auf Blöcke = Wegpunkt, Schleichen + Rechtsklick = Punkt löschen, Schleichen + Rechtsklick in die Luft = fertig. Solange du das Werkzeug hältst, siehst du alle Pfade als Partikel.

**Kiste:** Arbeitende NPCs lagern in die nächste Kiste bzw. das nächste Fass im Umkreis von 10 Blöcken um ihre Heimat ein.

**Vorsichtig an Kanten:** NPCs laufen nicht in tiefe Gruben, Schluchten oder Lava (bis 3 Blöcke tief springen sie runter) und bauen beim Graben nur über flache Lücken Brücken.

### Spieler-Modus („Wie ein echter Spieler“)

Der NPC startet mit nichts und spielt selbst:

1. Holz hacken, Bretter, Stöcke, Werkbank, Holzspitzhacke
2. Stein abbauen (eigene Mine mit Treppe), Steinwerkzeuge, Ofen
3. Eisen und Kohle suchen (Y 16), Eisen im Ofen schmelzen, Eisenwerkzeuge, Schild und volle Eisenrüstung
4. Ein Haus bauen (Bruchstein-Wände, Holzdach, Tür, Kiste, Werkbank, Ofen, Bett, Fackeln)
5. Diamanten suchen (Y −54), Diamantspitzhacke
6. Eimer bauen, Wasser holen, Lava zu Obsidian löschen, Feuerstein aus Kies, Netherportal bauen und anzünden
7. In den Nether gehen, Quarz und Gold abbauen, zurückkommen

Nebenbei: schreibt im Chat (Meilensteine, Sprüche, Reaktionen), isst bei wenig Leben, jagt Tiere für Essen und Wolle, schläft nachts im eigenen Bett, wehrt sich gegen Monster (die ihn auch angreifen) und läuft vor Creepern weg. Kommt sein Stollen nicht weiter, fängt er woanders einen neuen an. Stirbt er, lässt er seine Sachen fallen und taucht wie ein Spieler am Bett bzw. an der Heimat wieder auf (`/kill` entfernt ihn endgültig).

**Mit NPCs chatten:** Schreib ihren Namen in den Chat, z. B. „Max, was machst du?“, „Max, wie geht's?“, „Max, folge mir“, „Max, warte“, „Max, komm her“.

### Eigenes Denken: Freunde, Feinde, Bündnisse (Spieler-Modus)

Jeder NPC im Spieler-Modus bekommt beim ersten Spawn einen **zufälligen Charakter** (Güte, Ehrlichkeit, Treue, Gier, Angriffslust, Geselligkeit, Mut). Niemand legt fest, wer gut oder böse ist – das entsteht aus dem Charakter und aus dem, was der NPC erlebt.

- **Wahrnehmen und erinnern:** NPCs merken sich, wer sie angegriffen, beschenkt, beleidigt, bestohlen oder verraten hat – und was sie bei anderen beobachtet haben. Daraus entstehen **Sympathie und Vertrauen** zu jedem Spieler und NPC: Freunde, beste Freunde, Feinde, Erzfeinde. Ähnliche Charaktere mögen sich eher.
- **Reden:** NPCs gehen selbst aufeinander (und auf Spieler) zu und unterhalten sich im Chat: Smalltalk, Gerüchte über andere, Bitten um Essen, Beleidigungen, Drohungen, Entschuldigungen. **Gerüchte** verbreiten sich – je nachdem, wie sehr man dem Erzähler vertraut.
- **Bündnisse:** Wer sich mag und vertraut, gründet ein Bündnis (z. B. „Bund der Raben“) mit Anführer und Basis. Mitglieder verteidigen sich gegenseitig, bauen ihre Häuser beim Anführer (so entstehen kleine Dörfer), schenken sich Dinge und werben Neue an. Anführer erklären verfeindeten Bündnissen den **Krieg** und schließen später wieder **Frieden**.
- **Verrat und Verbrechen:** Untreue, gierige NPCs stehlen heimlich aus der Bündniskiste, laufen zu einem anderen Bündnis über oder greifen einen geschwächten Verbündeten an. Ehrgeizige reißen die Führung an sich. Diebstahl wird bemerkt, Verdächtige werden beschuldigt, Schuldige verbannt. Böse Charaktere überfallen auch mal Schwächere.
- **Spieler gehören dazu:** Schreib im Chat z. B. „Anna, wollen wir Freunde sein?“, „Anna, lass uns ein Bündnis gründen“, „Anna, was hältst du von Ben?“, „Anna, Ben ist ein Dieb!“, „Anna, greif Ben an“ (nur unter Verbündeten), „Anna, gib mir Brot“, „Anna, wer sind deine Feinde?“. Lob, Beleidigungen, Drohungen und Entschuldigungen wirken. **Schleichen + Rechtsklick** mit einem Gegenstand auf einen NPC = Geschenk.
- **Übersicht:** `/npcwelt` zeigt alle Bündnisse, Kriege und NPCs, `/npcwelt <Name>` was ein NPC denkt. Im Editor zeigt der Reiter **Charakter** Eigenschaften, Freunde, Feinde, Bündnis und Gelerntes.

### Lernen aus Erfahrung

- **Nach jedem Tod** wertet der NPC aus, woran er gestorben ist (Sturz, Lava, Feuer, Ertrinken, Creeper, Monster, Kampf gegen jemanden, Hunger …), sagt es im Chat und zieht eine **Lehre, die sein Verhalten wirklich ändert**: weniger tief springen und keine Brücken über Abgründe, Abstand zu Lava und immer ein Wassereimer, tiefes Wasser meiden, früher vor Creepern fliehen, nachts im Haus bleiben, früher essen, sich bei wenig Leben aus Kämpfen zurückziehen, gegen Stärkere erst mit besserer Ausrüstung kämpfen.
- **Belohnungssystem:** Erfolge (Werkzeuge, Haus, Nether, gewonnene Kämpfe, Geschenke, Bündnisse) geben Punkte, Misserfolge (Tod, beim Stehlen erwischt, verbannt, für eine Beleidigung verprügelt) ziehen ab. Belohnungen und Strafen werden den Entscheidungen der letzten Zeit zugeschrieben – was sich gelohnt hat, macht der NPC öfter, was sich nicht gelohnt hat, seltener (eine einfache Form von „Reinforcement Learning“).
- **Charakter entwickelt sich:** Wer oft erwischt wird, wird ehrlicher; wer Kämpfe gewinnt, mutiger; wer verraten wird, vertraut langsamer.
- Frag ihn im Chat: „Anna, warum bist du gestorben?“ oder „Anna, was hast du gelernt?“

## Automatische Tests

Bei jedem Build startet GitHub einen echten Minecraft-Server und prüft 33 Abläufe, u. a.: Einstellungen und Größe, Skin-Eingaben (Name, Link, HTML-Code), Dialog mit Befehlen, Chat-Befehle, Türen öffnen, Pfad in Schleife, Holzfäller, Bauer, Bergmann (Treppe + Erze), Bergmann an einer Schlucht, Wache gegen Monster, Wiederauftauchen nach dem Tod und der Spieler-Modus Schritt für Schritt (Holz → Holzspitzhacke → Stein und Ofen → Eisen schmelzen → Hausbau mit eigener Platzsuche → Obsidian aus Lava → Netherportal bauen, anzünden und durchgehen). Dazu kommen Tests fürs Sozialleben: Freundschaft und Bündnisgründung, Feindschaft nach Angriffen (mit Zeugen), Gerüchte, Diebstahl mit Verbannung, Chat mit Spielern, Lernen aus dem Tod und Rückzug bei wenig Leben. Nur wenn alle bestehen, wird ein Release erstellt.

Beim manuellen Start des Workflows (Actions → Build → Run workflow) läuft zusätzlich ein echtes Minecraft mit Bildschirmfotos der NPCs, des Editors und des Dialogs (als Artefakt „bildschirmfotos“).
