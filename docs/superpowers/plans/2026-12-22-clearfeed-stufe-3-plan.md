# clearfeed Stufe 3 (Rundherum) – Umsetzungsplan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Ziel:** Gelesenes wiederfinden, Aussehen und Schriftgröße einstellen, Anzeigen ausblenden, die Quellenliste mitnehmen und sichern.

**Aufbau:** Einstellungen liegen in DataStore, alles andere bleibt in Room; die Datenbank ändert sich nicht. OPML lesen und schreiben ist reines Kotlin. Für das Android-Backup schreibt die App ihre Quellenliste zusätzlich als kleine OPML-Datei, weil Quellen und Beiträge in derselben Datenbank stehen und Beiträge nicht ins Backup sollen.

**Technik:** neu `androidx.datastore:datastore-preferences` 1.3.0 (wie clearclock). Dateien über die Systemauswahl, ohne zusätzliches Recht.

**Spec:** [2026-12-19-clearfeed-design.md](2026-12-19-clearfeed-design.md), Abschnitte „Was gespeichert bleibt“, „Quellen“, „Gestaltung“, „Technik“. Voraussetzung: [Stufe 2](2026-12-22-clearfeed-stufe-2-plan.md) ist fertig.

## Global Constraints

- Alle Vorgaben aus dem [Plan zu Stufe 1](2026-12-19-clearfeed-stufe-1-plan.md) gelten weiter: nur `INTERNET`, nur `https`, kein GPL, keine Statistik, Texte in `values` und `values-de`, Code und Commits auf Englisch, Tippflächen mindestens 48 dp, Kontrast mindestens 4,5:1, nie „Open Source“.
- Ins Backup kommen nur Quellenliste und Einstellungen, nie Beiträge oder was gelesen wurde.
- Alle Schreibzugriffe aus ViewModels laufen über `tryWrite` (Stufe 2, Task 1).
- Emulator `emulator-5582`, immer mit `-s` bzw. `ANDROID_SERIAL=emulator-5582`.
- Nicht Teil von Stufe 3: weitere Sprachen, ältere Geräte, Website, Store (Stufe 4 und eigene Vorhaben); Suche, Merken, Ordner, Ansicht nach Quellen (nicht entschieden).

## Review Focus

1. Beitrag vor 35 Tagen geladen, vor 5 Tagen gelesen, jetzt wieder ungelesen: Er bleibt 30 weitere Tage und verschwindet nicht beim nächsten Laden. → Task 1
2. OPML mit `http://`-Adressen, verschachtelten Ordnern, doppelten Feeds oder kaputtem XML: Brauchbares kommt an, der Rest wird gezählt. → Task 4
3. Falsche Datei gewählt (Foto, 500 MB): klare Meldung, kein Absturz. → Task 4
4. Alle Quellen absichtlich entfernt: Beim nächsten Start kehren sie nicht aus der Sicherungsdatei zurück. → Task 5
5. App dunkel, Handy hell: Uhr und Akku oben bleiben lesbar, die Quadrate haben die dunklen Farben. → Task 2

## Dateien

Kotlin unter `app/src/main/java/eu/clearfeed/app/`.

| Datei | Aufgabe |
| --- | --- |
| `ui/read/ReadScreen.kt`, `ReadViewModel.kt` (neu) | Ansicht „Gelesen“ |
| `ui/list/ArticleRow.kt` (neu) | Zeile, Tagesüberschrift und Wischen, aus `ListScreen.kt` herausgelöst, für beide Listen |
| `data/Settings.kt` (neu) | Einstellungen lesen und schreiben |
| `ui/settings/SettingsScreen.kt`, `SettingsViewModel.kt` (neu) | Einstellungen |
| `ui/theme/Theme.kt`, `ui/Components.kt`, `ui/article/*` | Hell/dunkel, Schriftgröße |
| `core/opml/Opml.kt`, `sources/SourceTransfer.kt` (neu) | OPML, Import und Export |
| `data/SourceBackup.kt` (neu), `res/xml/*`, Manifest | Android-Backup |

---

### Task 1: Ansicht „Gelesen“

**Files:** Create `ui/list/ArticleRow.kt`, `ui/read/ReadScreen.kt`, `ui/read/ReadViewModel.kt`; Modify `data/FeedDb.kt`, `data/FeedStore.kt`, `ui/list/ListState.kt`, `ListScreen.kt`, `ui/article/*`, `ui/AppScreens.kt`, `MainActivity.kt`; Tests `FeedStoreTest`, `ListStateTest`, neu `ReadScreenTest`

**Interfaces – Produces:**

```kotlin
data class ReadItem(@Embedded val item: ListItem, val readAt: Long)
// FeedStore
val read: Flow<List<ReadItem>>                    // readAt desc, then sortAt desc, id desc
suspend fun markUnread(id: Long)                  // now also sets loadedAt = now(), so the 30 days start again
fun readRows(read: List<ReadItem>, today: LocalDate, zone: ZoneId): List<Row>   // days by readAt
class ReadViewModel(store: FeedStore) { val rows: StateFlow<List<Row>?>; fun onUnread(id: Long) }
data class ArticleUi(/* as before */ val read: Boolean)   // initial state of the menu switch
```

Das Menü der Liste enthält jetzt „Quellen“, „Gelesen“, „Einstellungen“ (letzteres ab Task 2). Die Zeilen sehen aus wie in der Liste, die Überschrift in Nebentextfarbe. Tippen öffnet; Wischen, langes Drücken und die TalkBack-Aktion setzen auf ungelesen. Unter dem Titel: „Gelesenes bleibt 30 Tage hier.“ / “Read articles stay here for 30 days.” Leer: „Noch nichts gelesen.“ / “Nothing read yet.” Aktion: „Als ungelesen markieren“ / “Mark as unread”.

- [ ] **Step 1: Tests schreiben**

```kotlin
// FeedStoreTest
@Test fun readIsSortedByReadingTime()          // one batch keeps newest article first
@Test fun unreadAgainStaysThirtyDays()         // loaded 35 d ago, read 5 d ago, markUnread, cleanUp -> still there; 31 d later gone
@Test fun unreadAgainIsNotDuplicatedByFeed()
// ListStateTest
@Test fun readRowsGroupByReadingDay()          // first heading "today" is shown here, unlike in the list
// ReadScreenTest
@Test fun swipeAndLongPressAndTalkBackMakeUnread()   // gone here, back in the list at its old time
@Test fun openedReadArticleShowsSwitchOn()     // toggling makes it unread
@Test fun backFromArticleReturnsToRead()       // same position
@Test fun emptyRead()
```

- [ ] **Step 2:** FAIL. **Step 3:** Umsetzen; `AppScreens.openArticle` erlaubt das Öffnen auch aus „Gelesen“, ein Doppeltipp öffnet weiterhin nur einmal. **Step 4:** Beide Testläufe → PASS. **Step 5:** Screenshots hell und dunkel, Commit `feat: find read articles again`.

### Task 2: Einstellungen, hell und dunkel, Schriftgröße

**Files:** Create `data/Settings.kt`, `ui/settings/SettingsScreen.kt`, `SettingsViewModel.kt`; Modify `gradle/libs.versions.toml`, `app/build.gradle.kts`, `Graph.kt`, `MainActivity.kt`, `ui/theme/Theme.kt`, `ui/Components.kt`, `ui/article/ArticleScreen.kt`, `ui/article/BlockView.kt`, `ui/AppScreens.kt`; Tests `SettingsTest.kt`, `SettingsScreenTest.kt`, `ArticleScreenTest` (Emulator)

**Interfaces – Produces:**

```kotlin
enum class ThemeChoice { SYSTEM, LIGHT, DARK }
enum class TextSize(val factor: Float) { SMALL(0.9f), NORMAL(1f), LARGE(1.15f), LARGER(1.3f), LARGEST(1.5f) }
data class SettingsValues(val theme: ThemeChoice = SYSTEM, val textSize: TextSize = NORMAL, val hideAds: Boolean = true)
class Settings(store: DataStore<Preferences>) {        // file "settings"; unknown values fall back to the default
    val values: Flow<SettingsValues>
    suspend fun setTheme(value: ThemeChoice); suspend fun setTextSize(value: TextSize); suspend fun setHideAds(value: Boolean) }
val LocalDarkTheme: ProvidableCompositionLocal<Boolean>
@Composable fun ClearfeedTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit)
```

- `SourceSquare` und die Textfarbe in `BlockView.kt:69` fragen `LocalDarkTheme` statt `isSystemInDarkTheme()`. `enableEdgeToEdge` wird bei jedem Wechsel mit `SystemBarStyle.auto(…) { dark }` neu gesetzt.
- Bis die Einstellungen gelesen sind, zeichnet die App nichts, damit nichts umspringt. Lesefehler der Datei → Standardwerte.
- **Schriftgröße** wirkt nur auf den Beitrag: `LocalDensity` mit `fontScale * factor` um Kopf, Text und Hinweiszeile, nicht um die Knöpfe.
- **„Aa“** oben im Beitrag (vor „Teilen“, TalkBack „Schriftgröße“) öffnet ein kleines Menü mit „Kleiner“ und „Größer“. Es bleibt beim Tippen offen; am Ende der Reihe ist der Knopf deaktiviert.
- **Bildschirm „Einstellungen“:** Gruppe „Aussehen“ mit „Wie das Handy“, „Hell“, „Dunkel“ (Auswahlknöpfe) und „Schriftgröße im Beitrag“ mit denselben zwei Knöpfen und einem Beispielsatz; Gruppe „Beiträge“ mit dem Schalter aus Task 3 und dem Text „Ungelesene Beiträge verschwinden 30 Tage nach dem Laden, gelesene 30 Tage nach dem Lesen.“; Gruppe „Quellenliste“ (Task 4); unten „clearfeed <Version>“. Eine Gruppe erscheint erst mit ihrer Task.

- [ ] **Step 1: Tests schreiben**

```kotlin
@Test fun defaults(); @Test fun valuesSurviveRestart(); @Test fun unknownValueFallsBack()
@Test fun darkThemeOnLightPhone()        // surface is Night, SourceSquare uses the dark colour, status bar icons light
@Test fun themeChangesAtOnceAndStaysOnScreen()
@Test fun textSizeChangesArticleOnly()   // body 16 sp -> 18.4 sp at LARGE; browser button unchanged
@Test fun aaMenuStaysOpenAndStopsAtBothEnds()
@Test fun largestTextWithPhoneAt200Percent()  // no text cut off, page scrolls to the end
```

- [ ] **Step 2:** FAIL. **Step 3:** Umsetzen. **Step 4:** PASS. **Step 5:** Screenshots hell und dunkel, Commit `feat: settings for theme and text size`.

### Task 3: Anzeigen ausblenden

**Files:** Modify `data/FeedDb.kt`, `data/FeedStore.kt`, `Graph.kt`, `ui/settings/*`; Tests `FeedStoreTest`, `SettingsScreenTest`

**Interfaces – Consumes:** `Settings.values`. **Produces:** `class FeedStore(db: FeedDb, now: () -> Long, hideAds: Flow<Boolean> = flowOf(false))`

Ausgeblendet wird beim Anzeigen, nicht beim Laden: `title NOT LIKE 'Anzeige:%'` in `unread` und `read`. Wer den Schalter ausschaltet, sieht sie also sofort. „Alle als gelesen“ erfasst auch verdeckte Anzeigen, die Zahl nennt nur sichtbare Beiträge. Schalter: „Anzeigen ausblenden“ / “Hide ads”, darunter „Beiträge, deren Überschrift mit „Anzeige:“ beginnt“ / “Articles whose headline starts with “Anzeige:””.

- [ ] **Step 1: Tests schreiben**

```kotlin
@Test fun adsAreHidden()                 // "Anzeige: X", "ANZEIGE: X" hidden; "Anzeigenmarkt wächst", "Neue Anzeige: X" shown
@Test fun switchingOffShowsThem()
@Test fun allReadIncludesHiddenAds()     // switched off afterwards: they do not appear as unread; undo restores all
@Test fun adsAreHiddenInReadToo()
```

- [ ] **Step 2:** FAIL. **Step 3:** Umsetzen. **Step 4:** PASS. **Step 5:** Commit `feat: hide ads in feeds`.

### Task 4: Quellenliste importieren und exportieren

**Files:** Create `core/opml/Opml.kt`, `sources/SourceTransfer.kt`; Modify `ui/settings/*`, `ui/sources/AddSourceScreen.kt`, `Graph.kt`; Tests `OpmlTest.kt`, Beispiele in `test/resources/opml/` (PC), `SourceTransferTest.kt`, `SourcesUiTest.kt` (Emulator)

**Interfaces – Produces:**

```kotlin
data class OpmlFeed(val feedUrl: String, val siteUrl: String?, val name: String)
data class OpmlList(val feeds: List<OpmlFeed>, val unusable: Int)
object Opml {
    fun read(bytes: ByteArray): OpmlList?                 // null = not OPML
    fun write(feeds: List<OpmlFeed>): String }            // OPML 2.0, UTF-8, sorted as given
sealed interface ImportResult {
    data class Done(val added: Int, val existing: Int, val unusable: Int) : ImportResult
    data object NotAList : ImportResult
    data object Unreadable : ImportResult }
class SourceTransfer(store: FeedStore, loader: Refresher) {
    suspend fun import(open: () -> InputStream?): ImportResult
    suspend fun export(open: () -> OutputStream?): Boolean }
```

- Gelesen wird mit jsoups XML-Parser, höchstens 1 MB; darüber `NotAList`. Ordner werden ignoriert, ihre Feeds übernommen. Name aus `title`, sonst `text`, sonst Server. `http://` wird zu `https://`; andere Adressen zählen als `unusable`. Doppelte in der Datei zählen einmal.
- Nach dem Import lädt die App nur die neuen Quellen über `loader.refresh(id)`.
- Auswahl mit `OpenDocument(arrayOf("*/*"))`, weil Dateimanager OPML unterschiedlich benennen; Speichern mit `CreateDocument("text/x-opml")`, Vorschlag `clearfeed-quellen.opml` / `clearfeed-sources.opml`.
- Knöpfe in „Einstellungen“: „Quellenliste importieren“, „Quellenliste exportieren“ (inaktiv ohne Quellen). Der erste steht auch am Ende von „Was möchtest du lesen?“; importierte Quellen gelten dort als hier hinzugefügt.
- Meldungen: „12 Quellen hinzugefügt“, bei Bedarf ergänzt um „3 hattest du schon“ und „1 ließ sich nicht übernehmen“; „Das ist keine Quellenliste (OPML).“; „Die Datei ließ sich nicht lesen.“; „Quellenliste gespeichert“; „Die Datei ließ sich nicht speichern.“ Englisch entsprechend, Zahlen als `plurals`.

- [ ] **Step 1: Tests schreiben**

```kotlin
// OpmlTest
@Test fun readsFeedlyStyleFolders(); @Test fun nameFallsBackToTextThenHost()
@Test fun httpBecomesHttps(); @Test fun unusableAreCounted()     // no xmlUrl but no children, "ftp://…"
@Test fun duplicatesCountOnce(); @Test fun brokenXmlKeepsWhatIsReadable()
@Test fun otherFilesAreNoList()                                  // RSS feed, JPEG bytes, empty file -> null
@Test fun writtenListReadsBackTheSame()                          // names with & < > " and emoji
@Test fun externalEntityNotResolved()
// SourceTransferTest
@Test fun importAddsAndLoadsOnlyNewOnes(); @Test fun existingKeepTheirNames()
@Test fun tooLargeStopsReading()                                 // endless stream -> NotAList, at most 1 MB + 1 read
@Test fun failingStream()                                        // IOException, SecurityException, null -> Unreadable / false
// SourcesUiTest
@Test fun firstStartImportEnablesDone()
```

- [ ] **Step 2:** FAIL. **Step 3:** Umsetzen. **Step 4:** Beide Testläufe → PASS. **Step 5:** Commit `feat: import and export the source list`.

### Task 5: Android-Backup

**Files:** Create `data/SourceBackup.kt`, `res/xml/backup_rules.xml`; Modify `res/xml/data_extraction_rules.xml`, `AndroidManifest.xml`, `Graph.kt`, `ClearfeedApp.kt`, `ui/AppScreens.kt`; Test `SourceBackupTest.kt` (Emulator)

**Interfaces – Consumes:** `Opml`, `FeedStore`. **Produces:**

```kotlin
class SourceBackup(store: FeedStore, file: File) {      // files/backup/sources.opml
    val ready: StateFlow<Boolean>                       // true once a restore is finished or not needed
    suspend fun run() }                                 // first restore, then write on every change
```

`run()` startet einmal je App-Prozess. Zuerst: Gibt es keine Quellen, aber eine Datei mit Quellen, werden sie angelegt. Erst danach beginnt das Mitschreiben, auch einer leeren Liste. Geschrieben wird über `AtomicFile`, nur wenn sich Adresse, Name oder Website ändern. `AppScreens` wartet auf `ready`, sonst blitzt der erste Start auf.

Manifest: `allowBackup="true"`, `fullBackupContent="@xml/backup_rules"` (bis Android 11), `dataExtractionRules` (ab 12). Beide enthalten nur `<include domain="file" path="backup/sources.opml"/>` und `<include domain="file" path="datastore/settings.preferences_pb"/>`, bei `data_extraction_rules` für `cloud-backup` und `device-transfer`.

- [ ] **Step 1: Tests schreiben**

```kotlin
@Test fun changesAreWritten()              // add, rename, remove
@Test fun loadingDoesNotRewriteTheFile()   // applyFeed, applyError -> unchanged lastModified
@Test fun restoresIntoEmptyDatabase()      // names kept, articles come with the next load
@Test fun removedSourcesDoNotReturn()      // remove all, run again -> still none
@Test fun existingSourcesWin()             // database not empty -> file is overwritten, nothing added
@Test fun brokenFileIsIgnored()            // ready becomes true
```

- [ ] **Step 2:** FAIL. **Step 3:** Umsetzen. **Step 4:** PASS.
- [ ] **Step 5:** Einmal echt im Emulator, nur für `eu.clearfeed.app.debug`: bisherigen Transport notieren (`bmgr list transports`), auf den lokalen Transport stellen, Quellen und dunkles Aussehen setzen, `bmgr backupnow eu.clearfeed.app.debug`, `pm clear eu.clearfeed.app.debug`, `bmgr restore <token> eu.clearfeed.app.debug`. Erwartet: Quellen und Aussehen sind zurück, die Liste füllt sich erst beim Laden. Danach den alten Transport wieder einstellen und das mit `bmgr list transports` prüfen. Commit `feat: back up sources and settings`.

### Task 6: Gesamtprüfung

**Files:** im Projektordner `clearfeed.md`, `clearfeed-changelog.md`, `clearfeed-entscheidungen.md`, `clearfeed-funktionen.md`; Plan nach `docs/superpowers/plans/` im Repo

- [ ] **Step 1:** Alle Tests, dazu `./gradlew lintDebug assembleTrial` → ohne Fehler. Einziges selbst angefordertes Recht bleibt `INTERNET`.
- [ ] **Step 2:** Update über die vorhandene Test-App: Quellen, Ungelesenes und Gelesenes sind noch da.
- [ ] **Step 3:** 1.000 ungelesene und 4.000 gelesene Testbeiträge (`SampleDataReceiver` um `--ei read 4000` erweitern): Liste unter 1 Sekunde bedienbar, „Gelesen“ öffnet unter 1 Sekunde und scrollt ohne Haken.
- [ ] **Step 4:** Export, alle Quellen entfernen, Import: dieselben Quellen mit denselben Namen.
- [ ] **Step 5:** Schriftgröße 200 %, TalkBack-Beschriftungen, Englisch und Drehen auf allen neuen Bildschirmen prüfen, Emulator zurückstellen.
- [ ] **Step 6:** Kerndateien aktualisieren. In `clearfeed-entscheidungen.md` festhalten: Das Backup enthält die Quellenliste und liegt beim Google-Konto des Nutzers; das gehört später in die Datenschutzerklärung. Commit.
- [ ] **Step 7:** Timo Bescheid geben und nach Freigabe des Wireless Debugging `trial` auf dem Handy installieren. Danach laut Entwurf einige Tage Alltag, bevor Stufe 4 geplant wird.
