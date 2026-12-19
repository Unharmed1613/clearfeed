# clearfeed Stufe 1 (Kern) – Umsetzungsplan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Ziel:** Eine Android-App, in der man Quellen antippt oder über die Adresse hinzufügt, alle Beiträge in einer ruhigen Liste nach Uhrzeit sieht, sie wegwischt oder öffnet und so die Liste leert.

**Aufbau:** Feeds lesen, Adressen bereinigen und Beitragsinhalt zerlegen sind reines Kotlin und werden auf dem PC getestet. Room hält Quellen, Beiträge und bekannte Kennungen; alle Regeln zu „gelesen“ und „schon bekannt“ liegen in einer Klasse (`FeedStore`). Die Oberfläche zeigt nur, was in der Datenbank steht; geladen wird daneben, nie im Hintergrund.

**Technik:** wie clearscan (Kotlin 2.4.21, AGP 9.5.3, Gradle 9.9.3, Compose-BOM 2026.12.00, Material3 1.5.0), Room 2.8.5 mit KSP 2.3.15 (wie clearclock), OkHttp 5.5.1, jsoup 1.24.1, Coil 3.7.0 (`coil-compose`, `coil-network-okhttp`). Für Tests `mockwebserver3` 5.5.1.

**Spec:** [2026-12-19-clearfeed-design.md](2026-12-19-clearfeed-design.md)

## Global Constraints

- Paket und Namespace `eu.clearfeed.app`, Debug `eu.clearfeed.app.debug`; minSdk 26, targetSdk 37, compileSdk 37.1. Dazu der Build-Typ `trial` wie in clearscan.
- Bibliotheken nur mit Apache-, MIT- oder vergleichbarer Lizenz, nichts unter GPL. Kein Code aus anderen Feed-Readern.
- Einziges selbst angefordertes Recht: `INTERNET`. Kein WorkManager, keine Dienste, Wecker, Benachrichtigungen: Bei geschlossener App gibt es keine Netzwerkabrufe.
- Nur `https`, auch nach Weiterleitungen. User-Agent `clearfeed/<versionName>`. Keine Cookies, kein JavaScript fremder Seiten.
- Grenzen je Abruf: 10 s Verbindungsaufbau, 30 s gesamt, 10 MB entpackt.
- Alle Texte in `values/strings.xml` (Englisch) und `values-de/strings.xml`. Code, Kommentare und Commits auf Englisch. Nie „Open Source“, sondern „Source Available“.
- Hell und dunkel nach dem System. Keine Trennlinien, Text mindestens 4,5:1 Kontrast, Tippflächen mindestens 48 dp.
- Keine Adressen, Überschriften oder Quellen in Protokollen, keine Statistik.
- Testdaten sind selbst geschriebene Beispiel-Feeds mit den Eigenheiten der echten. Keine kopierten Artikel ins öffentliche Repo, keine Tests gegen echte Seiten.
- Geräte: Emulator `emulator-5580`, immer mit `-s` bzw. `ANDROID_SERIAL=emulator-5580`. Timos Handy erst in Task 10 und nur nach Bescheid. Nie die Play-Store-Apps anfassen.
- Commit-Autor `Timo Genzen <328656559+Unharmed1613@users.noreply.github.com>` (nur lokal im Repo setzen).
- Nicht Teil von Stufe 1: ganzen Text nachladen (Stufe 2); Ansicht „Gelesen“, OPML, Einstellungen, Schriftgröße „Aa“, Anzeigenfilter, Android-Backup (Stufe 3; bis dahin `allowBackup="false"`). Das Menü ⋮ der Liste enthält deshalb nur „Quellen“.

## Review Focus

1. Feed antwortet mit einer HTML-Seite und Status 200 (Anmeldeseite im Hotel-WLAN, Zustimmungsseite): Die Quelle zeigt einen Fehler, bekannte Beiträge und Kennungen bleiben. → Task 5
2. Handy dreht sich, während geladen oder gelesen wird: kein zweiter Abruf, dieselbe Stelle, derselbe Beitrag. → Task 7 und 9
3. Feed ohne `guid`, dessen Adressen wechselnde Anhängsel wie `utm_source` tragen: kein Beitrag doppelt. → Task 2 und 4
4. Überschrift mit HTML-Zeichen (`&amp;amp;`, `<b>`) oder leer: lesbarer Text, bei leerer Überschrift der Anfang des Anrisses. → Task 2
5. Quelle wird entfernt, während sie gerade lädt: keine verwaisten Beiträge, kein Absturz. → Task 5

## Dateien

Alles unter `C:\Users\localuser\code\clearfeed`, Kotlin unter `app/src/main/java/eu/clearfeed/app/`.

| Datei | Aufgabe |
| --- | --- |
| `core/feed/FeedParser.kt`, `core/feed/FeedDates.kt` | RSS und Atom lesen, auch fehlerhaft |
| `core/url/Urls.kt` | Adressen prüfen, vervollständigen, Anhängsel entfernen |
| `core/article/ArticleBlocks.kt` | HTML in anzeigbare Blöcke zerlegen |
| `data/Entities.kt`, `data/FeedDb.kt`, `data/FeedStore.kt` | Speicherung und alle Regeln |
| `net/Http.kt`, `net/FeedLoader.kt`, `net/RefreshPolicy.kt` | Abrufen, Laden aller Quellen, wann geladen wird |
| `sources/Catalog.kt`, `sources/FeedFinder.kt` | Vorschläge, Feed zu einer Adresse finden |
| `ui/list/`, `ui/sources/`, `ui/article/`, `ui/theme/` | je Bildschirm ein `…Screen.kt` und `…ViewModel.kt` |
| `ClearfeedApp.kt`, `Graph.kt`, `MainActivity.kt` | Zusammenbau wie in clearscan |

---

### Task 1: Projekt und Gestaltung

**Files:** Build-Dateien, `.gitignore`, Wrapper und `keystore/debug.keystore` nach dem Muster von `C:\Users\localuser\code\clearscan` (ohne OpenCV, CameraX, ABI-Filter); `LICENSE`, `README.md`, `AndroidManifest.xml`, `ui/theme/Theme.kt`, `res/font/inter.ttf` samt Lizenztext, Icon; Test `test/.../StringsTest.kt`

**Interfaces – Produces:** `ClearfeedTheme(content)`; `sourceColor(index: Int, dark: Boolean): Color` mit 10 Farben.

- [ ] **Step 1:** Repo anlegen (`git init -b main`), Autor lokal setzen, Entwurf nach `docs/superpowers/specs/` und diesen Plan nach `docs/superpowers/plans/` kopieren. Noch kein GitHub-Repo (Task 10).
- [ ] **Step 2:** `LICENSE` aus clearlauncher übernehmen: Name clearfeed, offizielle Adresse und Kontakt `clearapps.eu`, Abschnitt 6 entfällt, der folgende rückt nach.
- [ ] **Step 3:** Test schreiben: `StringsTest` wie in clearscan (beide Sprachen haben dieselben Schlüssel und Platzhalter), dazu `noOpenSourceWording()` über beide Dateien und `README.md`, und `ThemeTest.sourceColorsReadable()`: jede der 10 Farben hat mindestens 3:1 zum Grund, hell und dunkel.
- [ ] **Step 4:** Theme bauen. Hell: Grund `#FFFFFF`, Überschrift `#0F304A`, Nebentext `#4B677D`, Gelesenes `#5A7386`. Dunkel: Grund `#00070D`, Text `#FFFFFF`, Nebentext `#8FB9DC`. Knopf hell `#0F304A` auf Weiß, dunkel `#B6CFE3` mit Schrift `#00070D`. Schrift Inter (variable Schrift, OFL). Icon vorläufig: weißes Feed-Zeichen auf `#0F304A`.
- [ ] **Step 5:** `./gradlew testDebugUnitTest assembleDebug` → BUILD SUCCESSFUL. Commit `chore: set up clearfeed`.

### Task 2: Feeds lesen

**Files:** `core/feed/FeedParser.kt`, `core/feed/FeedDates.kt`, `core/url/Urls.kt`; Tests dazu; Beispiele in `test/resources/feeds/`

**Interfaces – Produces:**

```kotlin
data class ParsedFeed(val title: String, val siteUrl: String?, val items: List<ParsedItem>)
data class ParsedItem(val key: String, val url: String?, val title: String, val publishedAt: Instant?, val html: String)
object FeedParser { fun parse(bytes: ByteArray, charset: String?, feedUrl: String): ParsedFeed? }  // null = not a feed
object FeedDates { fun parse(text: String): Instant? }
object Urls {
    fun normalizeInput(text: String): InputUrl           // Ok(url) | HttpOnly | Invalid
    fun stripTracking(url: String): String               // removes utm_*, wt_mc, fbclid, gclid
    fun host(url: String): String }                      // lower case, without leading "www."
```

Umsetzung mit jsoups XML-Parser: Er verzeiht ungültiges XML und löst keine externen Entitäten auf. `key` ist `guid`/`id`, sonst `stripTracking(url)`, sonst der Hash der Überschrift. `html` ist das längere von Inhalt und Beschreibung.

- [ ] **Step 1: Tests schreiben**, je Fall eine kleine Datei:

```kotlin
@Test fun readsRss()                     // title, siteUrl, 2 items, dates, guid as key
@Test fun readsAtom()                    // link rel=alternate chosen over rel=self; updated used when published is missing
@Test fun duplicateNamespaceAttribute()  // xmlns:media twice (Good News Magazin) -> items are read
@Test fun latin1Feed()                   // ISO-8859-1 in the XML header, charset=null -> "Größe"
@Test fun prefersLongerContent()         // content:encoded longer than description
@Test fun emptyDescription()             // item kept, html == ""
@Test fun titleEntitiesAndTags()         // "Q&amp;amp;A <b>neu</b>" -> "Q&A neu"
@Test fun emptyTitleUsesTeaser()         // first 80 characters of the teaser text, cut at a word
@Test fun keyWithoutGuidIgnoresTracking()// ?utm_source=a and ?utm_source=b -> same key
@Test fun relativeLinksResolved()
@Test fun externalEntityNotResolved()    // <!ENTITY x SYSTEM "file:///..."> -> text does not contain file content
@Test fun htmlPageIsNotAFeed()           // returns null
@Test fun dates()  // "Sat, 19 Dec 2026 11:56:33 +0000", "... -0000", "... GMT", "2026-12-19T21:29:40+01:00", "2026-12-19T20:00:00Z"; "kaputt" -> null
@Test fun normalizeInput() // "tagesschau.de" -> https://tagesschau.de/ ; " https://x.de/a " trimmed; "http://x.de" -> HttpOnly; "hallo welt", "" -> Invalid
@Test fun stripTracking()  // "?wt_mc=rss&id=5" -> "?id=5"; no "?" left when empty; fragment "#ref=rss" removed
```

- [ ] **Step 2:** Laufen lassen → FAIL. **Step 3:** Umsetzen. **Step 4:** `./gradlew testDebugUnitTest` → PASS.
- [ ] **Step 5:** Commit `feat: read RSS and Atom feeds`.

### Task 3: Beitragsinhalt zerlegen

**Files:** `core/article/ArticleBlocks.kt`; Test `ArticleBlocksTest.kt`

**Interfaces – Produces:**

```kotlin
sealed interface Block {
    data class Heading(val text: RichText) : Block
    data class Paragraph(val text: RichText) : Block
    data class ListItem(val text: RichText, val number: Int?, val depth: Int) : Block
    data class Quote(val text: RichText) : Block
    data class Code(val text: String) : Block
    data class Image(val url: String, val alt: String, val caption: String?) : Block
    data class LinkOut(val url: String, val label: String) : Block }   // videos and embeds
data class RichText(val text: String, val spans: List<Span>)
data class Span(val start: Int, val end: Int, val kind: Kind, val href: String? = null) { enum class Kind { BOLD, ITALIC, CODE, LINK } }
fun articleBlocks(html: String, baseUrl: String?): List<Block>
```

Nur diese Blöcke kommen je auf den Bildschirm; was nicht bekannt ist, wird zu Text oder fällt weg. Kein WebView.

- [ ] **Step 1: Tests schreiben**

```kotlin
@Test fun paragraphsAndHeadings()
@Test fun nestedListKeepsDepthAndNumbers()
@Test fun inlineSpansHaveCorrectOffsets()      // "a <b>b <i>c</i></b>" -> BOLD 2..5, ITALIC 4..5
@Test fun scriptStyleFormRemoved()
@Test fun trackingPixelRemoved()               // width or height <= 2
@Test fun lazyImageUsesDataSrcOrSrcset()       // largest srcset candidate up to 1600 px
@Test fun figureCaption()
@Test fun iframeBecomesLinkOut()
@Test fun onlyHttpsLinksAndImages()            // javascript:, data:, http: images dropped; http links kept as links
@Test fun linksLoseTracking()
@Test fun plainTextWithoutTags()               // one Paragraph; blank lines split paragraphs
@Test fun emptyInput()                         // empty list
```

- [ ] **Step 2:** FAIL. **Step 3:** Umsetzen mit jsoups HTML-Parser. **Step 4:** PASS. **Step 5:** Commit `feat: turn article HTML into blocks`.

### Task 4: Speicherung und Regeln

**Files:** `data/Entities.kt`, `data/FeedDb.kt`, `data/FeedStore.kt`; Test `androidTest/.../data/FeedStoreTest.kt` (Room im Speicher)

**Interfaces – Consumes:** `ParsedFeed`, `ParsedItem`. **Produces:**

```kotlin
data class Source(val id: Long, val feedUrl: String, val siteUrl: String?, val name: String, val colorIndex: Int,
    val etag: String?, val lastModified: String?, val notBefore: Long?, val lastSuccessAt: Long?, val lastError: LoadError?)
enum class LoadError { OFFLINE, TIMEOUT, REFUSED, NOT_FOUND, SERVER, NOT_A_FEED, TOO_LARGE }
data class ListItem(val id: Long, val sourceId: Long, val sourceName: String, val colorIndex: Int, val title: String, val sortAt: Long)
data class Article(val id: Long, val sourceName: String, val title: String, val url: String?, val sortAt: Long, val html: String, val readAt: Long?)

class FeedStore(db: FeedDb, now: () -> Long) {           // implements LoadTarget from Task 5
    val sources: Flow<List<Source>>
    val unread: Flow<List<ListItem>>                       // sortAt desc, then id desc
    suspend fun addSource(feedUrl: String, siteUrl: String?, name: String, first: ParsedFeed?): Long  // existing feedUrl -> existing id
    suspend fun renameSource(id: Long, name: String)
    suspend fun removeSource(id: Long)
    suspend fun sourcesToLoad(): List<Source>              // without those whose notBefore is in the future
    suspend fun applyFeed(sourceId: Long, feed: ParsedFeed, etag: String?, lastModified: String?)
    suspend fun applyUnchanged(sourceId: Long)
    suspend fun applyError(sourceId: Long, error: LoadError, notBefore: Long?)
    suspend fun article(id: Long): Article?
    suspend fun markRead(id: Long): Long                   // returns the batch for undo
    suspend fun markAllRead(upToId: Long): Long
    suspend fun undo(batch: Long)
    suspend fun markUnread(id: Long)
    suspend fun cleanUp() }
```

Tabellen: `source`, `article` (eindeutig: `sourceId`+`key`, gelöscht mit der Quelle), `known` (`sourceId`, `key`). `batch` ist der Wert in `readAt`: die aktuelle Zeit in Millisekunden, aber immer größer als der letzte vergebene. So trifft `undo` genau eine Aktion. `notBefore` hält `Retry-After` fest. Wird eine Quelle ohne Feed-Inhalt angelegt (`first == null`, Vorschlag angetippt), gilt ihr erstes `applyFeed` als Erstbefüllung.

- [ ] **Step 1: Tests schreiben**

```kotlin
@Test fun firstLoadTakesLast48Hours()            // items 1 h, 47 h, 49 h old plus two newer -> the 49 h one is not listed
@Test fun firstLoadTakesAtLeastThree()           // all items months old -> newest 3 listed
@Test fun olderItemsStayKnown()                  // same feed again -> still 3
@Test fun laterLoadTakesEverythingNew()          // a new item dated 5 days ago is listed
@Test fun sortsByTimeAcrossSources()
@Test fun missingOrFutureDateUsesLoadTime()
@Test fun changedTitleUpdatesWithoutUnread()     // read item, new title -> title changed, still read
@Test fun sameKeyInTwoSourcesIsTwoArticles()
@Test fun markReadHidesAndUndoRestores()
@Test fun markAllReadOnlyUpToId()                // later id stays unread; undo restores only this batch
@Test fun undoDoesNotTouchEarlierReads()
@Test fun markAllReadWith1500()                  // no SQL variable limit
@Test fun cleanUpAfter30Days()                   // read 31 d ago gone; unread loaded 31 d ago gone; 29 d kept
@Test fun cleanedItemsDoNotReturn()              // still in the feed after cleanUp -> not listed again
@Test fun knownKeysForgottenWhenGoneFromFeed()
@Test fun emptyFeedKeepsKnownKeys()              // 200 with zero items -> known unchanged
@Test fun removeSourceRemovesArticles()
@Test fun applyToRemovedSourceDoesNothing()
@Test fun addingSameFeedTwice()
@Test fun sourcesToLoadRespectsNotBefore()
@Test fun colorsAreSpread()                      // first 10 sources get 10 different indexes
```

- [ ] **Step 2:** FAIL. **Step 3:** Umsetzen, jede schreibende Methode in einer Transaktion. **Step 4:** `ANDROID_SERIAL=emulator-5580 ./gradlew connectedDebugAndroidTest` → PASS. **Step 5:** Commit `feat: store feeds and reading state`.

### Task 5: Laden

**Files:** `net/Http.kt`, `net/FeedLoader.kt`, `net/RefreshPolicy.kt`; Tests auf dem PC mit `mockwebserver3` (TLS mit Testzertifikat), `FeedStore` hinter der Schnittstelle `LoadTarget`

**Interfaces – Produces:**

```kotlin
sealed interface Fetched {
    data class Body(val bytes: ByteArray, val charset: String?, val contentType: String?, val finalUrl: String, val etag: String?, val lastModified: String?) : Fetched
    object Unchanged : Fetched
    data class Failed(val error: LoadError, val retryAfterMs: Long?) : Fetched }
class Http(client: OkHttpClient, userAgent: String) { suspend fun get(url: String, etag: String? = null, lastModified: String? = null): Fetched }
interface LoadTarget { suspend fun sourcesToLoad(): List<Source>; /* applyFeed, applyUnchanged, applyError, cleanUp as in FeedStore */ }
data class RefreshResult(val loaded: Int, val failed: Int)
class FeedLoader(http: Http, target: LoadTarget, now: () -> Long) {
    val running: StateFlow<Boolean>
    suspend fun refreshAll(): RefreshResult      // joins a refresh already running
    suspend fun refresh(sourceId: Long) }
class RefreshPolicy(now: () -> Long) { fun onForeground(): Boolean; fun onRefreshed() }  // true at first call, then after >= 10 min
```

- [ ] **Step 1: Tests schreiben**

```kotlin
@Test fun sendsUserAgentAndNoCookies()           // Set-Cookie answer, second request has no Cookie header
@Test fun sendsEtagAndHandles304()
@Test fun rejectsRedirectToHttp()
@Test fun stopsAt10MegabytesUnpacked()           // gzip body growing to 11 MB -> TOO_LARGE
@Test fun mapsErrors()                           // 401, 403 -> REFUSED, 404, 410 -> NOT_FOUND, 500 -> SERVER
@Test fun retryAfterSecondsAndDate()             // 429 and 503; source skipped until notBefore
@Test fun brokenSourceDoesNotStopOthers()
@Test fun slowSourceDoesNotDelayOthers()         // others applied before the slow one answers
@Test fun oneRequestPerHostAtATime()
@Test fun atMostSixRequestsAtOnce()
@Test fun htmlWithStatus200IsNotAFeed()          // applyError(NOT_A_FEED), applyFeed never called
@Test fun secondRefreshJoinsTheFirst()           // one request per source
@Test fun sourceRemovedWhileLoading()            // no exception, nothing stored
@Test fun cleanUpRunsOncePerRefresh()
@Test fun policy()                               // first true; 9:59 min false; 10:00 min true
```

- [ ] **Step 2:** FAIL. **Step 3:** Umsetzen; `followSslRedirects(false)`, `CookieJar.NO_COOKIES`, je Host ein `Mutex`, dazu ein `Semaphore(6)`. **Step 4:** `./gradlew testDebugUnitTest` → PASS. **Step 5:** Commit `feat: load feeds while the app is open`.

### Task 6: Vorschläge und Feed-Suche

**Files:** `sources/Catalog.kt`, `sources/FeedFinder.kt`; Tests auf dem PC

**Interfaces – Produces:**

```kotlin
enum class CatalogGroup { NEWS, TECH, GOOD_NEWS, INTERNATIONAL }
data class CatalogFeed(val name: String, val host: String, val feedUrl: String, val siteUrl: String, val group: CatalogGroup)
object Catalog { val feeds: List<CatalogFeed>; fun sections(german: Boolean): List<Pair<CatalogGroup, List<CatalogFeed>>>; fun byHost(host: String): CatalogFeed? }
data class FeedPreview(val feedUrl: String, val siteUrl: String?, val title: String, val newest: List<String>, val outdatedSince: Instant?, val feed: ParsedFeed)
sealed interface FindResult {
    data class Found(val preview: FeedPreview) : FindResult
    data class Choice(val feeds: List<FeedLink>) : FindResult
    data class Problem(val kind: Kind) : FindResult { enum class Kind { INVALID_ADDRESS, HTTP_ONLY, NO_FEED, REFUSED, OFFLINE, OTHER } } }
data class FeedLink(val url: String, val title: String)
class FeedFinder(http: Http, now: () -> Long) { suspend fun find(input: String): FindResult; suspend fun preview(feedUrl: String): FindResult }
```

Die 13 Einträge, ihre Feed-Adressen und Gruppen stehen im Entwurf unter „Quellen“. Die Sammlung wird nur benutzt, wenn die Eingabe keinen Pfad hat; sonst wird die eingegebene Adresse abgerufen.

- [ ] **Step 1: Tests schreiben**

```kotlin
@Test fun catalogHas13UniqueHttpsFeeds()
@Test fun germanOrder()      // NEWS, TECH, GOOD_NEWS, INTERNATIONAL
@Test fun otherLanguages()   // INTERNATIONAL first, then TECH starting with 9to5Google
@Test fun siteAddressUsesCatalog()      // "golem.de", "https://www.golem.de/" -> catalog feed, home page not requested
@Test fun feedAddressIsTakenDirectly()
@Test fun findsFeedInPage()             // <link rel="alternate" type="application/rss+xml">, relative href
@Test fun commentFeedsAreLeftOut()      // /comments/feed/, title "... Kommentar-Feed"
@Test fun severalFeedsAreAChoice()      // RSS and Atom with the same title count as one, RSS wins
@Test fun noFeed(); @Test fun refused(); @Test fun offline()
@Test fun previewShowsThreeNewest()
@Test fun outdatedAfterSixMonths()      // newest April 2024 -> outdatedSince set; 5 months -> null
```

- [ ] **Step 2:** FAIL. **Step 3:** Umsetzen. **Step 4:** PASS. **Step 5:** Commit `feat: suggest feeds and find them by address`.

### Task 7: Liste

**Files:** `Graph.kt`, `ClearfeedApp.kt`, `MainActivity.kt`, `ui/list/ListState.kt`, `ui/list/ListViewModel.kt`, `ui/list/ListScreen.kt`; Tests `ListStateTest.kt` (PC), `ListScreenTest.kt` (Emulator)

**Interfaces – Produces:**

```kotlin
data class ListUi(val rows: List<Row>, val count: Int, val waiting: Int, val loading: Boolean, val offline: Boolean, val lastLoadedAt: Long?, val undo: Undo?)
sealed interface Row { data class Day(val label: DayLabel) : Row; data class Item(val item: ListItem) : Row }
sealed interface DayLabel { object Today : DayLabel; object Yesterday : DayLabel; data class Date(val date: LocalDate) : DayLabel }
data class Undo(val batch: Long, val count: Int)
fun listRows(unread: List<ListItem>, horizonId: Long, today: LocalDate, zone: ZoneId): Pair<List<Row>, Int>   // rows, waiting
class ListViewModel(store: FeedStore, loader: FeedLoader, policy: RefreshPolicy) {
    val ui: StateFlow<ListUi>
    fun onForeground(); fun onPull(); fun onAtTop(atTop: Boolean); fun onShowWaiting()
    fun onRead(id: Long); fun onAllRead(); fun onUndo() }
```

**Wartende Beiträge:** `horizonId` ist die höchste Beitrags-Id, die in der Liste stehen darf. Steht man oben, folgt sie der Datenbank; sonst bleibt sie stehen, und was darüber liegt, zählt als `waiting`. Sie lebt nur im ViewModel, also ist nach einem Neustart alles einsortiert. `onAllRead` übergibt genau den Wert, mit dem die Liste gerade gezeichnet ist.

**Aussehen** nach Richtung B in `2026-12-19-entwurf-richtungen.html`: große Überschrift „Heute“ als Titel, darunter „136 neu“, je Beitrag Quadrat 9 dp, Quelle und Uhrzeit (Uhrformat des Handys) 12 sp, Überschrift 16 sp halbfett, höchstens drei Zeilen. Die erste Tagesüberschrift entfällt, wenn sie „Heute“ wäre. Unten immer erreichbar „Alle als gelesen“, darüber „Rückgängig“ für 5 Sekunden.

- [ ] **Step 1: Tests schreiben**

```kotlin
// ListStateTest
@Test fun groupsByDayInPhoneTimeZone()
@Test fun itemsAboveHorizonWait()
// ListScreenTest, with a FeedStore in memory and a fake loader
@Test fun swipeEitherWayMarksRead_andUndoBringsBack()
@Test fun longPressOffersMarkRead(); @Test fun talkBackActionMarksRead()
@Test fun allReadLeavesWaitingUnread()
@Test fun newItemsDoNotMoveTheListWhenScrolled()   // first visible item id unchanged, "12 neue" shown; tap -> top
@Test fun newItemsAppearDirectlyAtTop()
@Test fun emptyListSaysAllRead()                   // "Alles gelesen." and time of last load
@Test fun offlineHintOnlyWhenNothingLoaded()       // one source fails -> no hint; all fail -> hint
@Test fun rotationKeepsPositionAndDoesNotReload()
@Test fun listIsUsableWhileLoading()
```

- [ ] **Step 2:** FAIL. **Step 3:** Umsetzen: `LazyColumn` mit Beitrags-Id als Schlüssel, `ON_START` ruft `onForeground()`. Bei abgeschalteten Systemanimationen ohne Animation. **Step 4:** Beide Testläufe → PASS.
- [ ] **Step 5:** Screenshot mit Beispieldaten, hell und dunkel, mit Richtung B vergleichen. Commit `feat: one list by time`.

### Task 8: Quellen und erster Start

**Files:** `ui/sources/AddSourceScreen.kt`, `AddSourceViewModel.kt`, `SourcesScreen.kt`, `SourcesViewModel.kt`; Test `SourcesUiTest.kt` (Emulator)

**Interfaces – Consumes:** `Catalog`, `FeedFinder`, `FeedStore`, `FeedLoader.refresh(sourceId)`.

Ohne Quellen startet die App mit „Was möchtest du lesen?“: Eingabefeld, darunter die Vorschläge nach Gruppen, unten „Fertig“ (aktiv ab einer Quelle). Derselbe Bildschirm erscheint später über „Quellen“ → „Quelle hinzufügen“. Ein Tipp auf einen Vorschlag legt die Quelle an und lädt sie sofort; der zweite entfernt sie ohne Rückfrage, solange dieser Bildschirm offen ist und sie hier angelegt wurde, sonst mit Rückfrage.

- [ ] **Step 1: Tests schreiben**

```kotlin
@Test fun firstStartShowsSuggestionsNothingSelected()
@Test fun threeTapsToFirstSource()                 // start, suggestion, "Fertig" -> list
@Test fun secondTapRemoves()
@Test fun existingSourceIsTickedAndAsksBeforeRemoving()
@Test fun typedAddressShowsPreviewThenAdds()       // name and 3 titles
@Test fun choiceOfSeveralFeeds()
@Test fun problemsAreExplained()                   // one text per Problem.Kind, input stays
@Test fun outdatedFeedWarns()                      // "Neuester Beitrag: April 2024"
@Test fun sourcesShowErrorAndLastSuccess()
@Test fun renameTrimsAndRejectsEmpty()
@Test fun removeAsksAndRemovesArticles()
```

- [ ] **Step 2:** FAIL. **Step 3:** Umsetzen. **Step 4:** PASS. **Step 5:** Screenshots hell und dunkel, Commit `feat: choose and manage sources`.

### Task 9: Beitrag lesen

**Files:** `ui/article/ArticleScreen.kt`, `ArticleViewModel.kt`, `BlockView.kt`; Test `ArticleScreenTest.kt` (Emulator)

**Interfaces – Consumes:** `FeedStore.article/markRead/markUnread`, `articleBlocks`. Bilder mit Coil über denselben `OkHttpClient`.

Aufbau wie im Entwurf: Quelle und Zeit 13 sp, Überschrift 26 sp, Text 16 sp mit Zeilenhöhe 1,65, Rand 26 dp. Oben Zurück, Teilen und ⋮ mit „Ungelesen lassen“. Unten „Im Browser öffnen“. Der Text ist höchstens 640 dp breit.

- [ ] **Step 1: Tests schreiben**

```kotlin
@Test fun openingMarksReadAndReturnHidesItem()
@Test fun keepUnreadLeavesItInTheList()
@Test fun rotationAfterKeepUnreadStaysUnread()     // not marked read a second time
@Test fun openInBrowserUsesCleanUrl()              // intent ACTION_VIEW without wt_mc
@Test fun shareSendsTitleAndCleanUrl()
@Test fun noUrlHidesBrowserAndShare()
@Test fun teaserRepeatingTheTitleIsShownOnce()
@Test fun brokenImageLeavesNoGap()
@Test fun backReturnsToSamePlaceInList()
@Test fun noBrowserInstalledShowsMessage()
```

- [ ] **Step 2:** FAIL. **Step 3:** Umsetzen. **Step 4:** PASS. **Step 5:** Screenshots hell und dunkel, Commit `feat: read articles`.

### Task 10: Gesamtprüfung

**Files:** `docs/` nur bei Abweichungen; im Projektordner `clearfeed.md`, `clearfeed-changelog.md`, `clearfeed-entscheidungen.md`, `clearfeed-funktionen.md` nach `01 Vorlagen/app`

- [ ] **Step 1:** Alle Tests auf PC und Emulator, dazu `./gradlew lintDebug assembleTrial` → ohne Fehler. Im zusammengeführten Manifest steht als angefordertes Recht nur `INTERNET` (dazu das app-eigene `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` von AndroidX). Was Bibliotheken sonst mitbringen, wird entfernt.
- [ ] **Step 2:** Einmal mit den echten 13 Quellen im Emulator: alle über die Vorschläge hinzufügen, einmal laden, Zahl je Quelle notieren. CNN über die Adresse: Warnung oder „kein Feed gefunden“. Nicht in Schleife laden.
- [ ] **Step 3:** App schließen und prüfen, dass nichts angemeldet ist, das sie wecken könnte: `adb -s emulator-5580 shell dumpsys jobscheduler`, `dumpsys alarm` und `dumpsys activity services`, jeweils ohne Eintrag für `eu.clearfeed.app.debug`.
- [ ] **Step 4:** Mit 1.000 ungelesenen Beiträgen (Testdaten in einem gemeinsamen Quellordner für `debug` und `trial`, nie in `release`): Start bis zur bedienbaren Liste messen, 20 Beiträge hintereinander wegwischen. Ziel unter 1 Sekunde, endgültig gemessen auf Timos Handy mit `trial`.
- [ ] **Step 5:** Schriftgröße 200 %, TalkBack-Beschriftungen und Englisch prüfen, danach die Emulator-Einstellungen zurückstellen.
- [ ] **Step 6:** Kerndateien anlegen, Commit. Timo fragen, dann öffentliches Repo anlegen: `gh repo create clearfeed --public --source . --remote origin --push`. Vorher prüfen, dass nur der Debug-Schlüssel und keine Zugangsdaten enthalten sind.
- [ ] **Step 7:** Timo Bescheid geben, `trial` auf seinem Handy installieren, er probiert Stufe 1 aus.
