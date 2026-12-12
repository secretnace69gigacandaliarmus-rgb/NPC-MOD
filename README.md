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

### Neu in 1.3: Selbst einen Weg planen und nachdenken, wenn etwas nicht klappt

**Gelände verstehen und selbst planen:** Kommt die normale Minecraft-Wegfindung nicht ans Ziel, plant der NPC selbst – wie ein Spieler, der überlegt, was er abbauen oder bauen muss. Eine eigene Suche (A*) über die Blöcke kennt gehen, eine Stufe hoch, herunterspringen (nur so tief, wie er sich traut), **Blöcke abbauen** (teurer, je härter und ohne passendes Werkzeug), **Brücken bauen**, **hochbauen**, **nach unten graben** und schwimmen. Lava, Feuer, Abgründe, das eigene Haus und Stellen, an denen er schon festsaß, meidet er. Was er selbst gesetzt hat, baut er nicht gleich wieder ab (das war die Endlosschleife mit dem Erdblock). Steht schon jemand auf dem Zielblock, reicht es ihm, daneben zu stehen. Ist alles abgesucht und es gibt keinen Weg, **weiß er sofort, dass er dort nicht hinkommt**, statt minutenlang zu probieren.

**Nachdenken bei Problemen:** Alle paar Sekunden merkt sich der NPC, wo er ist. Bleibt er 2 Minuten (beim Graben 3 Minuten) auf engem Raum, scheitert dieselbe Aufgabe dreimal oder sind Ziele unerreichbar, hält er an und denkt nach:
1. **Was ist los?** Eingeschlossen, tief unter der Erde, im Wasser, an der Lava, Ziel unerreichbar, Aufgabe klappt immer wieder nicht, Werkzeug fehlt, Inventar voll oder im Kreis gelaufen.
2. **Was hilft?** Neu planen (mit Abbauen und Bauen), nach oben rausgraben, nach Hause gehen, etwas ganz anderes machen, die Stelle meiden, ein Stück woanders hingehen, Inventar aufräumen, Werkzeug bauen.
3. **Hat es geholfen?** Danach prüft er es und **lernt, welche Lösung bei welchem Problem funktioniert**. Dieses Wissen geben NPCs beim Reden weiter und vererben es an ihre Kinder. Im Chat sagt er (nur in der Nähe), was los ist und was er versucht; frag ihn „Anna, was ist los?“.

**Gehirn 10× größer:** Zwei versteckte Schichten mit 144 und 128 Neuronen, gut **33.000 lernbare Werte** (vorher gut 3.000), **80 Sinne** statt 40: dazu kommen u. a. wohin er gehen kann (Wände um ihn herum), freier Himmel, Tiefe unter der Oberfläche, Wasser, Lava in der Nähe, Licht, wie lange er schon still steht, wie weit er sich bewegt hat, unerreichbare Ziele, Fehlschläge hintereinander, Entfernung nach Hause, Tageszeit, nächstes Monster, Lebens-Trend, Werkzeugzustand, Verbündete und Partner in der Nähe, seine letzte Aufgabe und ob sie geklappt hat.

**Mehr Belohnungen:** Neben den großen Zielen gibt es jetzt viele kleine Signale, aus denen er lernt: neue Gegenstände und neue Gegenden entdecken, sich selbst befreien, Probleme durch Nachdenken lösen, nachts schlafen – und Abzüge für Stillstand, Nähe zu Lava, unerreichbare Ziele, aufgegebene Aufgaben und Nachdenken, das nicht geholfen hat. Der Reiter **Gehirn** zeigt die Belohnungen nach Art (Fortschritt, Reichtum, Freunde & Familie, Team, Neugier, Nachdenken, Gefahr, Fehlschläge), was er zuletzt nachgedacht hat, welche Lösungen er gelernt hat und wie oft er selbst geplant, abgebaut und gebaut hat.

### Neu in 1.2: Ein Ziel, ein lernendes Gehirn, Familie und Zivilisation (Spieler-Modus)

**Das große Ziel:** Als Team den **Ender-Drachen besiegen** und gleichzeitig eine **Zivilisation mit Wirtschaft** aufbauen. Der Weg dahin, wie ihn ein Spieler geht: Ausrüstung → Netherportal → in einer **Netherfestung Lohen jagen** → **Enderperlen** (nachts Endermen jagen oder mit Piglins Gold tauschen) → **Enderaugen** herstellen → den geworfenen Augen zur **Festung** folgen → Augen in die Rahmen setzen und das **Endportal öffnen** → auf das Team warten und **gemeinsam ins End** → **Endkristalle** mit Pfeil und Bogen zerstören (eingesperrte: hochbauen und das Gitter abbauen) → den **Drachen** bekämpfen. Danach gründen alle eine Stadt. Der Stand steht im Editor (Reiter **Gehirn**), bei `/npcwelt` und im Chat („Anna, was ist dein Ziel?“).

**Lernendes Gehirn (Reinforcement Learning, wie beim KI-Training):** Jeder NPC hat ein kleines **neuronales Netz** (Deep Q-Learning). Im Code steht nur, *was* er kann (Holz hacken, graben, bauen, handeln, kämpfen … 26 Fähigkeiten), nicht *wann* er was tun soll. Das Netz schätzt, was in der aktuellen Lage (40 Eingaben: Leben, Ausrüstung, Inventar, Tag/Nacht, Dimension, Haus, Team, Gefahren …) am meisten **Belohnung** bringt:
- **Belohnung** für Fortschritt (Werkzeuge, Rüstung, Haus, Portal, Nether, Festung, Enderaugen, Endportal, Kristalle, Drache), Reichtum, ein schöneres Haus, Freunde, Partner und Kinder, Handel; **Strafe** für Tod, Schaden, Feststecken, Fehlschläge und vertrödelte Zeit.
- Jedes Erlebnis landet in einem **Erinnerungsspeicher** und wird immer wieder durchtrainiert. Am Anfang hilft ein **Instinkt** (Startwissen), der mit jeder Entscheidung schwächer wird – das Gelernte übernimmt. Aus **Neugier** probiert er ab und zu etwas anderes aus.
- **Gemeinsam lernen:** Wer sich gut versteht, erzählt sich beim Reden seine Erfahrungen und gute Orte. Alle NPCs einer Welt speisen ein **Weltwissen**, mit dem neue NPCs starten. **Kinder erben** das Gehirn ihrer Eltern.
- **Ortsgedächtnis:** Wälder, Erze, Sand, Dörfer, Festungen, Endportal, Gefahren, Todesstellen und wo er festgesteckt hat.
- **Teamgeist:** Erfolge auf dem Weg zum Drachen belohnen das ganze Bündnis.

**Liebe und Nachfolger:** Spieler-NPCs, die sich sehr mögen und vertrauen, verlieben sich, werden ein Paar und verbringen Zeit miteinander. Sie können ein **Kind** bekommen: Es erbt eine Mischung aus beiden Charakteren und ihrem Gehirn, wächst in einem Minecraft-Tag heran (läuft solange bei den Eltern mit und schaut sich ab, was sie können) und spielt danach selbst weiter.

**Wirtschaft und Stadt:** Auf dem **Markt** (Stadtplatz bzw. Bündnisbasis) verkaufen NPCs, was sie zu viel haben, und kaufen, was ihnen fehlt – mit **Talern**. Die Preise richten sich nach **Angebot und Nachfrage** (Knappes ist teuer), das Gehirn lernt, was sich lohnt – so entsteht Arbeitsteilung von selbst. Bündnisse (ab 3 Mitgliedern, nach dem Drachen alle) bauen eine **Stadt**: Dorfplatz, Laternen, Marktstand und gepflasterte Wege zu den Häusern.

**Schöne Häuser:** NPCs bewerten ihr Haus (0–100) und erkennen Mängel: Löcher, Steine-Mischmasch, keine Fenster, kein Dachrand, zu dunkel, Erdboden, keine Holzbalken, nichts vor der Tür. Wer höhere Ansprüche hat, verbessert es Stück für Stück: einheitliche Wände, Glasfenster (Sand sammeln, Glas schmelzen), Treppen-Dachrand, Fackeln, Holzboden, Eckbalken, Blumen und Laternen.

**Bewegung wie ein Spieler:** Gehen (4,3 Blöcke/s), Rennen (5,6) und auf langen geraden Wegen **Sprint-Springen**, genau wie Spieler (vorher waren NPCs fast doppelt so schnell). Weite Strecken in Etappen, notfalls graben sie sich in gerader Linie durch (Treppen, Brücken, Abstand zu Lava).

**Feststecken:** Bleibt ein NPC hängen, befreit er sich selbst: springen, Blätter/Gras/Spinnweben wegschlagen, Hindernisse abbauen, eine Treppe aus Löchern graben, aus dem Wasser ans Ufer schwimmen, ausweichen, notfalls hochbauen. Klappt gar nichts, merkt er sich die Stelle und macht etwas anderes. Ein Wächter bricht Aufgaben ab, die zwei Minuten lang nicht vorankommen.

**Ruhiger Chat:** Was NPCs von sich aus sagen, hört man nur in der Nähe (16 Blöcke) und höchstens alle 25 Sekunden. Gespräche zwischen NPCs nur ganz nah (10 Blöcke). Antworten bekommt immer der Spieler, der gefragt hat. Weltweit gemeldet werden nur große Ereignisse (Drache besiegt, Bündnis gegründet, Krieg/Frieden, Paar, Geburt, Stadt). Alles einstellbar in `config/npcmod-common.toml`.

**Ohne dich unterwegs:** Spieler-NPCs halten die Chunks um sich geladen wie ein Spieler (auch nach einem Neustart), damit sie allein im Nether oder End weiterspielen. Weil Minecraft Monster nur bei echten Spielern spawnen lässt, spawnen für jagende NPCs ab und zu Lohen, Endermen, Spinnen oder Skelette nach den normalen Spawnregeln. War noch nie ein Spieler im End, erwacht der Drache, wenn die NPCs ankommen. Alles abschaltbar (`npcsLoadChunks`, `huntSpawns`).

**Fragen im Chat:** „Anna, was ist dein Ziel?“, „Anna, wie lernst du?“, „Anna, wie schön ist dein Haus?“, „Anna, hast du einen Partner?“, „Anna, wie viele Taler hast du?“

**Ehrlich gesagt:** Das ist echtes Reinforcement Learning, aber im Kleinen – ein Netz mit gut 33.000 Gewichten, das im Spiel mitlernt. Große Minecraft-KIs werden mit Millionen Stunden Spielzeit auf Rechenzentren trainiert. Die NPCs werden mit der Zeit besser in ihren Entscheidungen, die Fähigkeiten selbst (wie man ein Haus baut) sind aber programmiert. Und der Weg zum Drachen ist lang und gefährlich: Er kann viele Minecraft-Tage dauern, und sie werden unterwegs oft sterben – und daraus lernen.

## Automatische Tests

Bei jedem Build startet GitHub einen echten Minecraft-Server und prüft 46 Abläufe, u. a.: Einstellungen und Größe, Skin-Eingaben (Name, Link, HTML-Code), Dialog mit Befehlen, Chat-Befehle, Türen öffnen, Pfad in Schleife, Holzfäller, Bauer, Bergmann (Treppe + Erze), Bergmann an einer Schlucht, Wache gegen Monster, Wiederauftauchen nach dem Tod und der Spieler-Modus Schritt für Schritt (Holz → Holzspitzhacke → Stein und Ofen → Eisen schmelzen → Hausbau mit eigener Platzsuche → Obsidian aus Lava → Netherportal bauen, anzünden und durchgehen). Dazu kommen Tests fürs Sozialleben: Freundschaft und Bündnisgründung, Feindschaft nach Angriffen (mit Zeugen), Gerüchte, Diebstahl mit Verbannung, Chat mit Spielern, Lernen aus dem Tod und Rückzug bei wenig Leben. Neu in 1.2: Gehen im Spielertempo, Sprint-Springen, Befreien aus einer Grube, das Gehirn lernt gegen seinen Instinkt (und wird richtig gespeichert), Verlieben und Kind (wächst heran), Haus verschönern, Handel auf dem Markt, Enderaugen herstellen und Endportal öffnen. Neu in 1.3: durch eine Wand graben, auf einen Turm hochbauen, eine Brücke über eine Lavagrube bauen und ein unerreichbares Ziel erkennen und darüber nachdenken. Nur wenn alle bestehen, wird ein Release erstellt.

Beim manuellen Start des Workflows (Actions → Build → Run workflow) läuft zusätzlich ein echtes Minecraft mit Bildschirmfotos der NPCs, des Editors und des Dialogs (als Artefakt „bildschirmfotos“).
