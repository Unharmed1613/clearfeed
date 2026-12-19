# clearfeed – Entwurf

Stand: 19.12.2026 · Status: freigegeben von Timo am 19.12.2026

**[Timo]** = vom Inhaber gesagt oder gewählt. Alles ohne Kennzeichnung ist Vorschlag von Claude, mit der Freigabe dieses Dokuments angenommen.

## Worum es geht

Gute Feed-Reader wie Feedly kosten Geld und sind voller Werbung, und die kostenlosen sind meistens nicht schön. [Timo] clearfeed ist deshalb ein RSS-Reader für Android, der nichts kostet, keine Werbung zeigt und vor allem gut aussieht.

Kostenlose Reader ohne Werbung gibt es schon (Feeder, Read You, FeedFlow). clearfeed unterscheidet sich durch Gestaltung und Einfachheit, nicht durch mehr Funktionen.

## Ziele

1. Eine einzige Liste mit den Beiträgen aller Quellen, nach Uhrzeit, das Neueste oben. [Timo]
2. Beiträge als gelesen markieren, dann verschwinden sie aus der Liste. [Timo] Das geht auch bei weit über 100 Beiträgen am Tag schnell.
3. Ein geöffneter Beitrag gilt automatisch als gelesen. [Timo]
4. Beiträge in der App in ruhigem Schriftbild lesen, möglichst mit ganzem Text.
5. Quellen einfach über die Adresse der Website hinzufügen.

## Nicht-Ziele

- Laden im Hintergrund und Benachrichtigungen. Feeds werden nur geladen, wenn man die App öffnet. [Timo]
- Konto, eigener Server, Abgleich zwischen Geräten.
- Empfehlungen nach Leseverhalten, KI-Zusammenfassungen, Sortierung nach Wichtigkeit.
- Umgehen von Bezahlschranken, Cookie-Abfragen oder Abrufsperren.
- Website, Store-Eintrag und Marketing: eigene Vorhaben nach der App.

## Anti-Ziele (Fehlschlag, auch wenn es technisch läuft)

- Die App sieht aus wie ein beliebiger Feed-Reader.
- Werbung, Tracking oder ein Konto.
- Gelesene Beiträge tauchen wieder auf.
- Ungelesene Beiträge verschwinden, ohne dass man weiß, warum.
- Die Liste springt, während man liest oder wischt.

## Ansätze

### Bau

| Weg | Abwägung |
| --- | --- |
| **1: Android-App, die alles selbst lädt (gewählt von Timo)** | Kein Server, keine laufenden Kosten, Leseverhalten bleibt auf dem Handy. Was zwischen zwei Öffnungen aus einem kurzen Feed fällt, fehlt. |
| 2: App mit eigenem Server | Es fehlt fast nichts. Kostet Geld und Pflege, der Server kennt die Quellen der Nutzer und speichert fremde Artikel. |
| 3: Web-App | Auch auf PC und iPhone. Browser dürfen fremde Feeds meist nicht direkt laden, sie braucht also ebenfalls einen Server. |

Der Umbau einer GPL-App scheidet wegen der Lizenz aus.

### Gestaltung

Gewählt ist **B: Ruhe** [Timo]: nur Schrift, viel Weiß, clear-Navy. Verworfen: A Magazin (große Bilder) und C Karten (ein Beitrag je Bildschirm). Alle drei stehen in `2026-12-19-entwurf-richtungen.html` in diesem Ordner.

### Startseite

Gewählt ist eine einheitliche Liste nach Uhrzeit [Timo, „erstmal“]. Nach Quellen gruppiert wäre die Alternative gewesen, damit kleine Quellen neben großen nicht untergehen. Die Speicherung soll diese Ansicht später zulassen.

## Liste

```
┌──────────────────────────┐   ┌──────────────────────────┐
│ Heute                 ⋮  │   │ ←            Aa  Teilen ⋮│
│ 136 neu                  │   │                          │
│                          │   │ tagesschau, 21:29        │
│ ▪ tagesschau      21:29  │   │ Gedenken und Mahnung     │
│ Gedenken und Mahnung …   │   │ zehn Jahre nach …        │
│                          │ → │                          │
│ ▪ Golem           21:03  │   │ Beim Gedenken an die …   │
│ iOS 27.4: Siri AI …      │   │                          │
│                          │   │ [Bild]                   │
│ Gestern                  │   │                          │
│ …                        │   │ …                        │
│ [Alle als gelesen]       │   │ [Im Browser öffnen]      │
└──────────────────────────┘   └──────────────────────────┘
```

- Je Beitrag: farbiges Quadrat der Quelle, Name, Uhrzeit, Überschrift. Keine Bilder, kein Anriss. Zwischenüberschriften „Heute“, „Gestern“, danach das Datum.
- Das Menü ⋮ enthält Quellen, Gelesen, Einstellungen.
- **Gelesen markieren:** nach rechts oder links wischen. Danach steht einige Sekunden „Rückgängig“ da. Für Nutzer, die nicht wischen können, gibt es dieselbe Aktion über langes Drücken und als TalkBack-Aktion.
- **Alle als gelesen:** Knopf, der am unteren Rand immer erreichbar ist. Er gilt für alle Beiträge, die beim Tippen in der Liste stehen. Beiträge, die noch hinter „12 neue“ warten (siehe „Laden“) oder gerade geladen werden, bleiben ungelesen. Ohne Rückfrage, aber mit „Rückgängig“.
- **Geöffnete Beiträge** sind beim Zurückkehren verschwunden. [Timo] Im Beitrag gibt es im Menü „Ungelesen lassen“, dann bleibt er stehen.
- **Leere Liste:** ein ruhiger Satz wie „Alles gelesen.“ und die Uhrzeit des letzten Ladens.
- Die Uhrzeit ist die Veröffentlichungszeit aus dem Feed in der Zeitzone des Handys. Fehlt sie oder liegt sie in der Zukunft, zählt der Zeitpunkt des Ladens.

## Laden

- Geladen wird beim Start der App und wenn sie nach mindestens 10 Minuten wieder in den Vordergrund kommt, außerdem wenn man die Liste nach unten zieht. Bei geschlossener App passiert nichts. [Timo; die 10 Minuten und das Herunterziehen sind Vorschlag]
- Die gespeicherte Liste ist sofort da und bedienbar, geladen wird daneben. Steht man ganz oben, werden neue Beiträge direkt einsortiert. Ist man weiter unten, warten sie hinter „12 neue“ und kommen erst in die Liste, wenn man darauf tippt oder nach oben zurückkehrt. So springt nichts. Die Zahl oben („136 neu“) zählt nur, was in der Liste steht. Beim nächsten Start sind alle wartenden Beiträge einsortiert.
- Jede Quelle zählt für sich: Eine langsame oder defekte Quelle hält die anderen nicht auf.
- Unveränderte Feeds werden nicht noch einmal übertragen (`ETag`, `If-Modified-Since`). Vorgaben der Server wie `Retry-After` werden beachtet. An denselben Server geht immer nur eine Anfrage zugleich.
- Fehler stehen bei der jeweiligen Quelle unter „Quellen“, mit Grund und letztem Erfolg. In der Liste erscheint nur dann ein Hinweis, wenn gar nichts geladen werden konnte, etwa ohne Netz.

## Was gespeichert bleibt

- Gelesene Beiträge stehen 30 Tage unter „Gelesen“, das zuletzt Gelesene oben, und lassen sich dort wieder auf ungelesen setzen.
- Ungelesene Beiträge verschwinden 30 Tage nach dem Laden. Das steht in den Einstellungen.
- Die App merkt sich die Kennungen schon bekannter Beiträge, solange sie noch im Feed stehen. Manche Feeds enthalten monatealte Beiträge; sie dürfen nach dem Aufräumen nicht als neu zurückkommen.
- Ein Beitrag wird je Quelle an seiner Kennung (`guid`/`id`) erkannt, ersatzweise an der Adresse. Ändert die Redaktion Überschrift oder Text, wird er aktualisiert, aber nicht wieder ungelesen.
- Dieselbe Meldung bei zwei Quellen sind zwei Beiträge.
- Wird eine Quelle entfernt, verschwinden nach einer Rückfrage auch ihre Beiträge.

## Beitrag lesen

1. Beim Öffnen steht sofort da, was der Feed enthält.
2. Enthält der Feed den ganzen Text, wird nichts nachgeladen.
3. Sonst lädt die App die Seite des Beitrags und zeigt nur Text, Zwischenüberschriften, Listen, Zitate und Bilder. Der Text ersetzt den Anriss ohne Sprung.
4. Gelingt das nicht, bleibt der Anriss stehen, dazu ein kurzer Grund und deutlich „Im Browser öffnen“.

Einzelheiten:

- Der ganze Text wird erst beim Antippen geladen, nicht auf Vorrat. Das schont Datenvolumen und die Server der Anbieter. Ohne Netz lesbar sind deshalb alle Anrisse und die schon geöffneten Beiträge.
- Als nicht gelungen gilt auch: Umleitung auf eine Zustimmungsseite (Golem), abgelehnter Abruf (ZEIT, New York Times) und auffallend wenig Text.
- Ist eine Seite als Bezahlartikel gekennzeichnet (`isAccessibleForFree: false`), zeigt die App den frei gelieferten Teil und darunter „Weiter beim Anbieter“.
- Die App meldet sich bei Servern ehrlich als clearfeed und gibt sich nicht als Browser aus. Sie führt kein JavaScript fremder Seiten aus und speichert keine Cookies.
- Zählpixel werden entfernt, ebenso Anhängsel wie `utm_source` und `wt_mc` in Adressen. Bilder kommen direkt vom Anbieter, der dabei die IP-Adresse sieht; das gehört in die Datenschutzerklärung.
- Links und „Im Browser öffnen“ gehen in den Standardbrowser. Videos und eingebettete Beiträge erscheinen als Link.
- „Aa“ ändert die Schriftgröße, zusätzlich gilt die Einstellung des Handys.

## Quellen

- **Hinzufügen:** Man gibt die Adresse einer Website oder eines Feeds ein. Die App sucht den Feed, zeigt Name und neueste Überschriften und fragt, ob er hinzugefügt werden soll. Mehrere Feeds stehen zur Auswahl; Kommentar-Feeds werden weggelassen.
- **Vorschläge zum Antippen:** Die App bringt eine kleine Sammlung bekannter Feeds mit. Ein Tipp fügt die Quelle hinzu, niemand muss die Adresse heraussuchen. [Timo] Im Einzelnen:
  - Sie stehen beim ersten Start und später unter „Quelle hinzufügen“. Nichts ist vorausgewählt.
  - Ein Tipp fügt sofort hinzu, ohne Vorschau, und setzt einen Haken. Ein zweiter Tipp entfernt die Quelle wieder.
  - Zum Start sind es Timos 13 brauchbare Quellen (Tabelle unten) in vier Gruppen: **Nachrichten** (tagesschau, DER SPIEGEL, DIE ZEIT, buten un binnen), **Technik** (heise, Golem, 9to5Google), **Gute Nachrichten** (Good News, Good News Magazin, Gute Nachrichten, good news for you), **International** (New York Times, Washington Post). Ist das Handy nicht auf Deutsch eingestellt, stehen International und 9to5Google oben.
  - Nur Namen, keine Logos der Anbieter.
  - Die Sammlung steckt fest in der App und ändert sich nur mit App-Updates. Abgerufen wird ein Feed erst, wenn er hinzugefügt ist.
- **Bekannte Adressen:** Manche Seiten nennen ihren Feed nicht oder sperren den Abruf. Gibt jemand eine solche Adresse von Hand ein, nimmt die App den Feed aus derselben Sammlung.
- **Beim Hinzufügen** kommen die Beiträge der letzten 48 Stunden in die Liste, mindestens aber die drei neuesten. Ältere werden als bekannt vermerkt und nicht angezeigt.
- **Veraltete Feeds:** Ist der neueste Beitrag älter als sechs Monate, sagt die App das vor dem Hinzufügen.
- **Verwalten:** Liste mit Namen, umbenennen, entfernen.
- **Import und Export** als OPML-Datei, damit man mit einer Feedly-Liste umziehen kann. Ordner aus der Datei werden ignoriert. Schon vorhandene Quellen werden übersprungen.
- **Erster Start:** oben das Eingabefeld, darunter die Vorschläge, am Ende „Quellenliste importieren“ (ab Stufe 3). „Fertig“ führt zur Liste.
- **Anzeigen im Feed:** Beiträge, deren Überschrift mit „Anzeige:“ beginnt (Golem), werden ausgeblendet. In den Einstellungen abschaltbar.
- Nur Adressen mit `https`.

### Timos Quellen, geprüft am 19.12.2026

| Quelle | Feed | Feed gefunden über | Ganzer Text |
| --- | --- | --- | --- |
| tagesschau | `https://www.tagesschau.de/index~rss2.xml` | Website | von der Seite |
| buten un binnen | `https://www.butenunbinnen.de/feed/rss/neuste-inhalte100.xml` | Website | von der Seite |
| 9to5Google | `https://9to5google.com/feed/` | Website | von der Seite |
| Golem | `https://rss.golem.de/rss.php?feed=RSS2.0` | bekannte Adressen | nein, Zustimmungsseite |
| heise | `https://www.heise.de/rss/heise-atom.xml` | bekannte Adressen | von der Seite, heise+ vermutlich teilweise |
| DER SPIEGEL | `https://www.spiegel.de/schlagzeilen/index.rss` | Website | von der Seite, Bezahlartikel vermutlich teilweise |
| DIE ZEIT | `https://newsfeed.zeit.de/index` | bekannte Adressen | nein, Startseite lehnt Abruf ab (403) |
| Good News Magazin | `https://goodnews-magazin.de/feed/` | Website | im Feed |
| Gute Nachrichten | `https://gute-nachrichten.com.de/feed/` | Website | von der Seite |
| good news for you | `https://goodnews-for-you.de/feed/` | Website | von der Seite |
| Good News (goodnews.eu) | `https://goodnews.eu/feed/` | Website | im Test nur Anriss |
| Washington Post | `https://feeds.washingtonpost.com/rss/world` (nur Weltnachrichten) | bekannte Adressen | nein, Startseite antwortet nicht |
| New York Times | `https://rss.nytimes.com/services/xml/rss/nyt/HomePage.xml` | bekannte Adressen | nein, Startseite lehnt Abruf ab (403) |
| CNN | keiner brauchbar, offizieller Feed endet im April 2024 | – | – |

Je Quelle wurde höchstens ein Beitrag geprüft. Menge in 24 Stunden (ein Samstag): mindestens 136 Beiträge.

Daraus folgt für das Einlesen:

- Der Feed vom Good News Magazin ist ungültiges XML (doppelter Namensraum `xmlns:media`). Solche Fehler müssen verziehen werden.
- Golem liefert ISO-8859-1, die ZEIT leere Beschreibungen. RSS 2.0 und Atom müssen beide gehen.
- Der ZEIT-Feed fasst 15 Beiträge, zuletzt knapp zwei Stunden. Da nur beim Öffnen geladen wird, fehlen Beiträge dazwischen. Das ist hingenommen.

Diese 13 brauchbaren Quellen sind zugleich die Vorschläge in der App. Vor jeder Veröffentlichung wird geprüft, ob ihre Feeds noch aktuell sind.

## Gestaltung

- Vorlage ist Richtung B im Entwurf. Schrift Inter, mitgeliefert.
- Farben nach den Rollen aus `01 Vorlagen/clear-design`: hell weißer Grund, Überschriften `#0f304a`; dunkel `#00070d` mit weißem Text. Hell, dunkel oder wie das Handy.
- Farbe tragen nur die kleinen Quadrate der Quellen. Sie werden aus einer festen, zur Navy-Welt passenden Palette vergeben. Keine Website-Symbole, das spart Abrufe.
- Keine Trennlinien, Abstand gliedert. Text mindestens 4,5:1 Kontrast.
- Bewegung sparsam: Wischen folgt dem Finger, die Lücke schließt sich weich. Bei reduzierter Bewegung ohne Animation.

## Technik

| Thema | Entscheidung |
| --- | --- |
| Paket | `eu.clearfeed.app`, Debug-Version `eu.clearfeed.app.debug` |
| Sprache, UI | Kotlin, Jetpack Compose, Material 3 |
| Android | ab 8.0 (API 26), Zielversion 37, wie clearscan |
| Versionen | wie clearscan (`gradle/libs.versions.toml`) |
| Daten | Room für Quellen und Beiträge, DataStore für Einstellungen |
| Rechte | nur Internet (und Netzstatus, falls nötig) |
| Bibliotheken | nur mit Apache-, MIT- oder vergleichbarer Lizenz; nichts unter GPL |
| Sicherheit | Feeds und Seiten sind fremde Eingaben: keine externen Entitäten, Größen- und Zeitgrenzen, HTML nur über eine Liste erlaubter Elemente |
| Backup | Quellenliste und Einstellungen im Android-Backup, Beiträge nicht |
| Sprachen | Englisch (Standard) und Deutsch von Anfang an, die übrigen 14 der clear-Familie vor dem Store-Start |
| Repo | `C:\Users\localuser\code\clearfeed`, auf GitHub öffentlich [Timo] |

Keine Absturzberichte oder Statistik nach außen. Verbindungen nur zu den Quellen des Nutzers und den Bildern ihrer Beiträge.

### Lizenz

Öffentliches Repo: Jeder darf den Quellcode ansehen und prüfen, aber ohne schriftliche Erlaubnis nicht nutzen, ausführen, bauen, kopieren, ändern oder weitergeben. Rechteinhaber: Timo Genzen. [Timo, 19.12.2026]

Text nach dem Vorbild von clearlauncher (`LICENSE`), ohne dessen Abschnitt 6 zu früheren GPL-Versionen. Weil es noch keine clearfeed-Website gibt, nennt er clearapps.eu als offizielle Adresse und für Anfragen. Die fertige App aus offizieller Quelle darf jeder benutzen. In App und Texten steht „Source Available“, nie „Open Source“.

## Reihenfolge

1. **Kern:** Quellen über Vorschläge oder die Adresse hinzufügen, laden, Liste, wischen, „Alle als gelesen“, Rückgängig, Beitrag mit Feed-Inhalt, „Im Browser öffnen“. Hell und dunkel.
2. **Ganzer Text:** Nachladen von der Seite mit allen Fehlerfällen.
3. **Rundherum:** „Gelesen“, Import und Export, Einstellungen, Schriftgröße, Anzeigenfilter. Danach benutzt Timo die App einige Tage im Alltag.
4. **Reif für den Store:** übrige Sprachen, Barrierefreiheit, ältere Geräte.

Jede Stufe bekommt einen eigenen Umsetzungsplan und ist für sich benutzbar.

## Später, noch nicht entschieden

- Startseite nach Quellen gruppiert oder nach Quelle gefiltert
- Beiträge merken, Suche, Ordner

## Wann es gut ist

- Ein neuer Nutzer hat mit drei Tipps die erste Quelle in der Liste: App öffnen, Vorschlag antippen, „Fertig“.
- Alle 13 Quellen lassen sich auch über die Adresse ihrer Website hinzufügen, für CNN kommt der Hinweis auf den veralteten Feed oder „kein Feed gefunden“.
- Die gespeicherte Liste ist auf Timos Handy in unter einer Sekunde nach dem Start bedienbar, auch mit 1.000 ungelesenen Beiträgen.
- 20 Beiträge lassen sich hintereinander wegwischen, ohne dass die Liste hakt oder springt.
- Nach „Alle als gelesen“, Schließen und Neustart ist kein alter Beitrag zurück.
- Bei geschlossener App gibt es keine Netzwerkabrufe.
- Bei tagesschau, buten un binnen, 9to5Google und heise erscheint bei mindestens 9 von 10 frei lesbaren Beiträgen der ganze Text, ohne Menüs und Werbetexte.
- Fällt eine Quelle aus, laden die übrigen normal.

Automatische Tests laufen gegen gespeicherte oder nachgebaute Beispiel-Feeds, nicht gegen die echten Seiten. Getestet wird im Emulator. Für Geschwindigkeit und Alltagstest auf Timos Handy gibt es eine optimierte Testversion, ebenfalls mit dem Paketnamen `eu.clearfeed.app.debug`.

## Dem Entwickler überlassen

Aufbau der Module, Wahl der Bibliotheken für Feed und Textauszug, Schwellwerte (ab wann ein Feed-Text als ganz gilt, was „auffallend wenig Text“ ist, Größen- und Zeitgrenzen), Farbpalette der Quadrate, genaue Abstände und Animationen innerhalb der Vorlage.
