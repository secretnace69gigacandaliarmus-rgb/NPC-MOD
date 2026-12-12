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
- **Aufgabe:** siehe unten, dazu Arbeitsbereich (**Begrenzt** mit 2–9.999 Blöcken um die Heimat oder **Unbegrenzt**), Tempo (gehen/rennen), Heimat setzen, Fortschritt zurücksetzen.
- **Dialog:** Begrüßung, wenn Spieler näher kommen, und Dialogseiten mit bis zu 3 Antworten. Jede Antwort springt zu einer Seite, beendet das Gespräch oder führt einen Befehl aus (`/give {player} diamond 1`, nur für Operatoren). `{player}` wird durch den Spielernamen ersetzt.
- Unten: **Speichern**, **Inventar** (Rüstung, Werkzeuge, 27 Plätze), **Kopieren**, **Entfernen**.

### Aufgaben

| Aufgabe | Was der NPC macht |
| --- | --- |
| Stillstehen | Steht an seiner Heimat und schaut Spieler an. |
| Frei herumlaufen | Läuft in seinem Arbeitsbereich herum (unbegrenzt: überall) und öffnet dabei Türen. |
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

Nebenbei: schreibt im Chat (mit Sprachmodell in eigenen Worten), hat Hunger wie ein Spieler und isst, wenn ihm danach ist, jagt Tiere für Essen und Wolle, schläft im eigenen Bett, wenn er müde ist, und kämpft gegen Monster, die ihn genau wie einen Spieler angreifen – wie, lernt sein Kampf-Gehirn selbst. Kommt sein Stollen nicht weiter, fängt er woanders einen neuen an. Stirbt er, lässt er seine Sachen fallen und taucht wie ein Spieler am Bett bzw. an der Heimat wieder auf (`/kill` entfernt ihn endgültig).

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

- **Nach jedem Tod** erkennt der NPC, woran er gestorben ist (Sturz, Lava, Feuer, Ertrinken, Creeper, Monster, Kampf gegen jemanden, Hunger …) und sagt es im Chat. Seit 1.4 gibt es dafür **keine fest programmierten Lektionen** mehr („bei wenig Leben fliehen“, „früher essen“ …): Der Tod ist eine große Strafe, und was er daraus macht, lernen seine Gehirne selbst.
- **Belohnungssystem:** Erfolge (Werkzeuge, Haus, Nether, gewonnene Kämpfe, Geschenke, Bündnisse) geben Punkte, Misserfolge (Tod, beim Stehlen erwischt, verbannt, für eine Beleidigung verprügelt) ziehen ab. Belohnungen und Strafen werden den Entscheidungen der letzten Zeit zugeschrieben – was sich gelohnt hat, macht der NPC öfter, was sich nicht gelohnt hat, seltener (eine einfache Form von „Reinforcement Learning“).
- **Charakter entwickelt sich:** Wer oft erwischt wird, wird ehrlicher; wer Kämpfe gewinnt, mutiger; wer verraten wird, vertraut langsamer.
- Frag ihn im Chat: „Anna, warum bist du gestorben?“ oder „Anna, was hast du gelernt?“

### Neu in 1.5: Krasser im Kampf, beim Überleben und beim Sammeln

**Kampftraining im Kopf:** Bevor ein Spieler-NPC das erste Mal kämpft, hat sein Kampf-Gehirn schon **12.000 Kämpfe im Kopf** ausgefochten – gegen Zombies, Skelette, Creeper, Spinnen, Endermen, Bosse und andere Spieler. Ein kleiner Simulator kennt die Regeln von Minecraft (Reichweite, Abklingzeit der Waffe, Sprungangriff, Creeper-Zündschnur, Pfeile, Schild, Rüstung, Heilen nur mit vollem Magen), aber **keine Taktik** – die findet das Gehirn selbst heraus. Danach „träumt“ es weiter (alle paar Sekunden ein Trainingskampf) und lernt aus jedem echten Kampf dazu. Das Training läuft beim ersten Start einer Welt ein paar Minuten im Hintergrund (höchstens 30 % eines Prozessorkerns).
Im automatischen Test (1.000 Probekämpfe nach 5.000 Trainingskämpfen) **stirbt es gut 3-mal seltener** als ein NPC, der nur draufhaut (82 statt 274 Tode), und **gewinnt öfter** (709 statt 640 Siege). Fast tot vor einem Boss weicht es aus, statt anzugreifen.
Außerdem fairere Belohnungen: Schaden zählt im Verhältnis zur Lebensenergie des Gegners (beim Boss lohnt sich kein „Punktesammeln“ bis zum Tod), Aufgeben kostet etwas, und als Sieg zählt nur ein wirklich besiegter Gegner (ein Creeper, der sich selbst sprengt, zählt nicht).

**Alle Gehirne lernen schneller:** Lehrreiche, überraschende Erlebnisse werden öfter wiederholt (priorisierte Wiederholung), und die Gehirne überschätzen sich nicht mehr selbst (Double-DQN).

**Lernen, was sich lohnt (Effizienz):** Bei jeder Sammel-Tätigkeit misst der NPC, wie viel sie **pro Minute** einbringt – und bei Tätigkeiten mit mehreren Wegen, welcher Weg besser ist. Er wählt den Weg, der sich bisher am meisten gelohnt hat, probiert aber auch Unerprobtes aus. Arbeitet er effizienter als sonst, gibt es Belohnung. Freunde erzählen sich gegenseitig, was sich bei ihnen gelohnt hat. Im Editor unter Gehirn → „Denken ▸“ steht, was sich lohnt.

**Bekannte Erze gezielt holen:** Weiß ein NPC, wo Eisen, Gold oder Diamanten liegen (selbst gesehen oder von Freunden gehört), geht er hin und baut **die ganze Ader** ab, statt blind einen Stollen zu graben. Ob das oder der Stollen mehr bringt, lernt er selbst.

**Eigenes Feld:** Neue Tätigkeit „Feld bestellen“: ein 5×5-Weizenfeld neben dem Haus, mit Wasser in der Mitte (wenn er einen Wassereimer hat), Samen aus Gras, ernten, sofort neu säen und Brot backen. Die Hacke stellt er selbst her. So hat er auf Dauer Essen, ohne immer weiter jagen zu müssen. NPCs zertrampeln keine Felder.

**Diamantrüstung:** Wer genug Diamanten hat, rüstet von Eisen auf Diamant auf.

**Arbeitsbereich: begrenzt oder unbegrenzt.** Im Reiter *Aufgabe* stellst du ein, ob ein NPC **begrenzt** (2 bis 9.999 Blöcke um seine Heimat) oder **unbegrenzt** arbeitet:

| Aufgabe | Begrenzt | Unbegrenzt |
| --- | --- | --- |
| Spieler-Modus | Bleibt in seinem Gebiet: sucht Holz, Erz, Tiere, Bauplätze und Freunde nur dort, gräbt Stollen nur bis zur Grenze, kehrt zurück, wenn er (z. B. nach einem Kampf) draußen ist. Keine Reisen in Nether oder End. Empfohlen: 48 Blöcke oder mehr. | Geht überall hin, wo es sich lohnt (wie bisher). Standard für Spieler-NPCs. |
| Farmen, Bäume abbauen | Arbeitet im Umkreis der Heimat; bei mehr als 64 Blöcken zieht er innerhalb seines Gebiets umher. | Ist in der Nähe nichts mehr zu tun, zieht er weiter und sucht sich neue Arbeit. |
| Frei herumlaufen | Bleibt im Umkreis. | Läuft frei herum. |
| Wache / Spieler angreifen | Nur Gegner im Umkreis. | Jeder Gegner, den er sieht. |

**Ehrlich gesagt:** Der Simulator ist eine Vereinfachung von Minecraft. Was dort klappt, muss sich in der echten Welt erst bewähren – deshalb lernt das Kampf-Gehirn mit echten Kämpfen weiter. Weizen wächst wie im echten Spiel langsam.

### Neu in 1.4: Ein über 100× größeres Gehirn, eigene Gedanken und Worte – wie ein Spieler

**Wie ein echter Spieler:**
- **Monster behandeln Spieler-NPCs wie Spieler:** Zombies, Skelette, Creeper, Hexen, Phantome, Spinnen (im Dunkeln) usw. greifen sie an, **Endermen werden wütend**, wenn ein NPC ihnen in die Augen schaut (Kürbis auf dem Kopf schützt). Piglins, Zombie-Piglins und der Warden verhalten sich wie bei Spielern nicht pauschal feindlich.
- **Hunger wie beim Spieler:** Hungerbalken, Sättigung und Erschöpfung (Rennen, Springen, Schwimmen, Kämpfen, Verletzungen). Nur satt heilt er, mit leerem Magen verhungert er (je nach Schwierigkeit). Essen füllt den Hunger statt direkt zu heilen.
- **Antworten kommen erst nach deiner Nachricht** (vorher stand die Antwort manchmal über der Frage).

**Das Großhirn (über 100× so groß):** Ein gemeinsames neuronales Netz aller Spieler-NPCs einer Welt mit **4,6 Millionen lernbaren Werten** (das alte Gehirn hatte gut 33.000 – also rund 138×). Es **sieht die Umgebung**: einen Würfel von 11 × 7 × 11 Blöcken mit je 6 Merkmalen (fest, Wasser, Gefahr, Wertvolles, Monster, Lebewesen) = 5.082 Eingänge, dazu 96 Sinne. Zwei Ausgänge: wie viel Belohnung jede Tätigkeit genau hier bringt, und eine **Vorhersage**, wie sich Leben, Hunger, Reichtum und Gefühle dadurch verändern werden (ein selbst gelerntes Weltmodell). Liegt die Vorhersage daneben, war etwas Neues dabei – diese **Überraschung ist die Neugier-Belohnung**. Es lernt in einem eigenen Hintergrund-Thread (höchstens 30 % eines Prozessorkerns, einstellbar) aus den Erlebnissen aller NPCs und wird in `data/npcmod_grosshirn.bin` gespeichert (ca. 18 MB, braucht ca. 60 MB Arbeitsspeicher). Je mehr es gelernt hat, desto mehr redet es bei Entscheidungen mit (bis 65 %); das eigene kleine Gehirn jedes NPCs bleibt für seine Persönlichkeit.

**Bedürfnisse statt Regeln – „worauf er gerade Bock hat“:** Zehn Gefühle wachsen mit der Zeit und der Lage: Hunger, Müdigkeit, Angst, Einsamkeit, **Langeweile**, Neugier, Ehrgeiz, **Lust zu bauen**, Heimweh und Gier – wie stark, hängt vom Charakter ab. Wird eines gestillt, gibt es Belohnung. Wer immer dieselbe Tätigkeit macht oder dieselbe Strecke läuft, langweilt sich und sucht sich **von selbst** Abwechslung. Neue Tätigkeiten, die er selbst wählt: **Essen**, **Schlafen** und **Bauen, worauf er Lust hat** – einen Turm, einen Garten, einen Weg oder eine Skulptur nach eigenem Entwurf. Welche Art ihm gefällt, lernt er (eigener Geschmack nach Charakter plus Freude an Neuem). Die festen Reflexe (essen bei wenig Leben, nachts ins Haus, Wassereimer holen, vor Creepern weglaufen, Rückzug bei wenig Leben) sind weg.

**Kampf-Gehirn:** Ein gemeinsames Netz (78.601 Werte) entscheidet im Kampf alle Viertelsekunde zwischen **Angreifen, Sprungangriff (+50 % Schaden wie beim Spieler), links/rechts ausweichen, Abstand halten, Bogen, Schild, Rückzug und Essen**. Programmiert ist nur, was diese Züge tun – nicht wann. Belohnung: Schaden austeilen +, einstecken −, Sieg ++ (je stärker der Gegner, desto mehr), Tod −−. Es unterscheidet Gegner-Arten (Nahkämpfer, Fernkämpfer, Creeper, Spinnen, Endermen, Bosse, Spieler/NPCs). Wer gegen einen Gegner immer wieder verliert, probiert andere Züge, bis etwas funktioniert – und das Großhirn lernt mit der Zeit, ob es sich lohnt, sich vorher besser auszurüsten.

**Eigene Worte und Gedanken (Sprachmodell):** Feste Sätze können nicht denken. Deshalb kann die Mod ein **Sprachmodell auf deinem PC** benutzen (kostenlos, offline):
1. **Ollama** installieren: https://ollama.com
2. Ein Modell holen, z. B. `ollama pull llama3.2` (ca. 2 GB, kann gut Deutsch). Kleiner/schneller: `qwen2.5:1.5b`, besser (braucht mehr Leistung): `qwen2.5:7b` oder `gemma3`.
3. Minecraft starten – fertig. Adresse, Modell und Schalter stehen in `config/npcmod-common.toml` im Abschnitt `[ki]` (auch LM Studio oder andere OpenAI-kompatible Dienste gehen).

Dann gilt:
- **Antworten im Chat** formuliert der NPC selbst – aus seinem Charakter, seiner Lage (was er gerade macht, Hunger, Gefühle, Besitz), seinen Erinnerungen, seinen Freunden und Feinden und dem, was er von dir hält; er merkt sich auch das bisherige Gespräch. *Ob* er z. B. einem Bündnis zustimmt, entscheidet weiter sein Kopf (Charakter, Vertrauen, Gehirn) – das Sprachmodell findet nur die Worte.
- **Selbstgespräche und Gespräche zwischen NPCs** in eigenen Worten (der Ablauf – Freundschaft, Streit, Bündnis – bleibt der, den die NPCs entschieden haben).
- **Nachdenken:** Alle 1–2 Minuten (wenn ein Spieler in der Nähe ist, sonst seltener) und sofort, wenn er feststeckt oder stirbt, denkt er über seine Lage nach. Heraus kommen ein **Gedanke** (sichtbar im Editor unter Gehirn → „Denken ▸“), manchmal ein Satz im Chat und ein **Vorschlag**, was er als Nächstes tun könnte. Der Vorschlag ist kein Befehl, sondern nur ein Bonus: Ob er seinen eigenen Ideen folgt, **lernt er selbst** – brachten sie mehr Belohnung als sonst, vertraut er ihnen mehr, sonst weniger.
- **Minecraft-Wissen:** 40 Fakten wie aus dem Wiki (Erze, Lava, Creeper, Endermen, Nether, Enderaugen, Drache …) werden passend zur Lage mitgegeben.
- **Ohne Sprachmodell** funktioniert alles andere genauso, die NPCs reden dann mit den festen Sätzen wie bisher; Operatoren bekommen einmal einen Hinweis im Chat.
- **Datenschutz:** Standardmäßig bleibt alles auf deinem PC. Nur wenn du selbst einen Online-Dienst mit Schlüssel einträgst, gehen Chat-Texte und die Beschreibung der NPC-Lage dorthin.

**Mit dem Zauberstab Tätigkeiten sperren:** Editor → Aufgabe → **„Tätigkeiten…“**: Jede der 29 Tätigkeiten lässt sich an- und ausschalten (rot = überspringt er immer, eine laufende bricht er sofort ab). Schnellwahl „Nur Überleben“ (kein Nether, End und Drache).

**Ehrlich gesagt:**
- **Größer heißt nicht sofort schlauer.** Das Großhirn fängt bei null an und braucht viele Erlebnisse (Stunden bis Tage Spielzeit), bevor es spürbar mitredet. Am Anfang entscheiden Instinkt und das kleine eigene Gehirn wie bisher.
- **„Eigenes logisches Denken“ in Worten gibt es nur mit Sprachmodell** – und das ist ein fertig trainiertes Modell, kein im Spiel gelerntes. Es kann sich irren oder Unsinn vorschlagen; deshalb zählen seine Vorschläge nur so viel, wie sie sich bewährt haben. Kleine Modelle reden manchmal holprig, ab etwa 3 Milliarden Parametern wird es deutlich besser. Ohne Grafikkarte kann eine Antwort ein paar Sekunden dauern.
- Die **Fähigkeiten selbst** (wie man ein Haus oder Portal baut) sind weiter programmiert; gelernt wird, *wann* und *wie* er sie einsetzt und wie er kämpft.
- Alte Gehirne wachsen mit: Was ein NPC gelernt hat, bleibt erhalten, nur die neuen Sinne und Tätigkeiten starten bei null.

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

Bei jedem Build startet GitHub einen echten Minecraft-Server und prüft über 50 Abläufe, u. a.: Einstellungen und Größe, Skin-Eingaben (Name, Link, HTML-Code), Dialog mit Befehlen, Chat-Befehle, Türen öffnen, Pfad in Schleife, Holzfäller, Bauer, Bergmann (Treppe + Erze), Bergmann an einer Schlucht, Wache gegen Monster, Wiederauftauchen nach dem Tod und der Spieler-Modus Schritt für Schritt (Holz → Holzspitzhacke → Stein und Ofen → Eisen schmelzen → Hausbau mit eigener Platzsuche → Obsidian aus Lava → Netherportal bauen, anzünden und durchgehen). Dazu kommen Tests fürs Sozialleben: Freundschaft und Bündnisgründung, Feindschaft nach Angriffen (mit Zeugen), Gerüchte, Diebstahl mit Verbannung, Chat mit Spielern und Todesursachen erkennen. Neu in 1.2: Gehen im Spielertempo, Sprint-Springen, Befreien aus einer Grube, das Gehirn lernt gegen seinen Instinkt (und wird richtig gespeichert), Verlieben und Kind (wächst heran), Haus verschönern, Handel auf dem Markt, Enderaugen herstellen und Endportal öffnen. Neu in 1.3: durch eine Wand graben, auf einen Turm hochbauen, eine Brücke über eine Lavagrube bauen und ein unerreichbares Ziel erkennen und darüber nachdenken. Neu in 1.4: Monster greifen Spieler-NPCs an, Antwort erst nach dem Spieler, Hunger wie beim Spieler, Tätigkeiten sperren, freies Bauen, das Kampf-Gehirn lernt selbst (Rückzug vor dem Boss, Angriff gegen Schwache) und gewinnt einen echten Kampf, das Großhirn (über 100×) lernt aus dem, was es sieht, und sagt Folgen vorher, und die Sprachmodell-Anbindung von Anfang bis Ende (mit einem Test-Server, der das Sprachmodell spielt). Neu in 1.5: Training im Kopf (stirbt seltener als ein Draufhauer und gewinnt öfter), Effizienz-Lernen, Erzader gezielt abbauen, Feld anlegen und ernten, Diamantrüstung, begrenzter/unbegrenzter Arbeitsbereich (Spieler-NPC kehrt in sein Gebiet zurück, Holzfäller zieht unbegrenzt weiter). Nur wenn alle bestehen, wird ein Release erstellt.

Beim manuellen Start des Workflows (Actions → Build → Run workflow) läuft zusätzlich ein echtes Minecraft mit Bildschirmfotos der NPCs, des Editors und des Dialogs (als Artefakt „bildschirmfotos“).
