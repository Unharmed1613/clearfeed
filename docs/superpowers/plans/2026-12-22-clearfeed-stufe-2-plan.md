# clearfeed Stufe 2 (Ganzer Text) – Umsetzungsplan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Ziel:** Wer einen Beitrag antippt, liest den ganzen Text in der App, auch wenn der Feed nur einen Anriss liefert. Dazu verschwinden die bekannten Mängel aus Stufe 1.

**Aufbau:** Der Feed-Inhalt steht sofort da. Reicht er nicht, lädt ein `PageLoader` die Seite, ein reiner Kotlin-Baustein (`PageExtractor`) schneidet den Artikel heraus, und `articleBlocks` zeigt ihn wie bisher. Der geladene Text liegt in einer eigenen Tabelle, damit das Laden des Feeds ihn nicht überschreibt.

**Technik:** unverändert (jsoup, OkHttp, Room 2.8.5). Neu nur für Tests: `androidx.room:room-testing` 2.8.5. Den Textauszug bauen wir selbst mit jsoup, ohne weitere Bibliothek.

**Spec:** [2026-12-19-clearfeed-design.md](2026-12-19-clearfeed-design.md), Abschnitte „Beitrag lesen“ und „Laden“. Abweichung: Öffnen markiert nicht als gelesen ([Entscheidung vom 21.12.2026](../clearfeed-entscheidungen.md)).

## Global Constraints

- Alle Vorgaben aus dem [Plan zu Stufe 1](2026-12-19-clearfeed-stufe-1-plan.md) gelten weiter: nur `INTERNET`, nur `https`, keine Cookies, kein JavaScript, User-Agent `clearfeed/<versionName>`, 10 s / 30 s / 10 MB je Abruf, kein GPL, keine Adressen in Protokollen, Texte in `values` und `values-de`, Code und Commits auf Englisch.
- Eine Seite wird erst beim Antippen geladen, nie auf Vorrat. Bei geschlossener App beginnt kein Abruf.
- Je Server nur eine Anfrage zugleich, Feeds und Seiten zusammen.
- Kein Umgehen von Bezahlschranken, Zustimmungsseiten oder Sperren.
- Testseiten sind selbst geschrieben und ahmen nur den Aufbau echter Seiten nach. Automatische Tests rufen nie echte Seiten ab.
- Vorhandene Daten der Test-App überstehen das Update (Room-Migration, nie `fallbackToDestructiveMigration`).
- Emulator `emulator-5582`, immer mit `-s` bzw. `ANDROID_SERIAL=emulator-5582`.
- Nicht Teil von Stufe 2: Ansicht „Gelesen“, Einstellungen, Schriftgröße, OPML, Anzeigenfilter, Backup (Stufe 3).

## Review Focus

1. Beitrag wird geschlossen, während die Seite lädt: Abruf endet, kein Absturz, beim nächsten Öffnen neuer Versuch. → Task 5
2. Adresse führt zu PDF, Bild oder Video statt zu einer Seite: Anriss bleibt, Grund steht da. → Task 4
3. Feed nennt die Adresse noch mit `http://`: Die App versucht `https://`. → Task 4
4. Handy dreht sich beim Laden: kein zweiter Abruf. → Task 5
5. Seite in alter Zeichenkodierung (ISO-8859-1 nur im `<meta>`): Umlaute stimmen. → Task 3

## Dateien

Kotlin unter `app/src/main/java/eu/clearfeed/app/`.

| Datei | Aufgabe |
| --- | --- |
| `core/article/PageExtractor.kt` (neu) | Aus einer Webseite den Artikel schneiden |
| `net/HostGate.kt` (neu) | Eine Anfrage je Server, Pausenwünsche je Server |
| `net/PageLoader.kt` (neu) | Seite zu einem Beitrag laden, Ergebnis oder Grund |
| `data/Entities.kt`, `FeedDb.kt`, `FeedStore.kt` | Tabelle `page`, Migration 1 → 2 |
| `net/FeedLoader.kt`, `core/feed/FeedDates.kt`, `ui/list/*` | Mängel aus Stufe 1 |
| `ui/article/*`, `ui/AppScreens.kt` | Anzeige, Lebensdauer des geöffneten Beitrags |

---

### Task 1: Bekannte Mängel aus Stufe 1

**Files:** Modify `core/feed/FeedDates.kt`, `data/Entities.kt`, `net/FeedLoader.kt`, `ui/list/ListState.kt`, `ListViewModel.kt`, `ListScreen.kt`, `ui/sources/*ViewModel.kt`, `ui/sources/SourcesScreen.kt`, `ui/article/ArticleViewModel.kt`; Create `ui/Writes.kt`; Tests `FeedDatesTest`, `FeedLoaderTest`, `ListScreenTest`

**Interfaces – Produces:**

```kotlin
enum class LoadError { /* as before */ TOO_LARGE, OTHER }      // stored by name, needs no migration
data class ListUi(/* as before */ val pulled: Boolean, val storageFull: Boolean)
suspend fun tryWrite(write: suspend () -> Unit): Boolean      // ui/Writes.kt; false on android.database.sqlite.SQLiteException
```

- [ ] **Step 1: Tests schreiben**

```kotlin
// FeedDatesTest: years outside 1970..9999 are no date
@Test fun absurdYears()        // "Sat, 19 Dec 999999999 11:56:33 +0000", "+999999999-01-01T00:00:00Z" -> null
// FeedLoaderTest
@Test fun unexpectedErrorIsNoted()        // applyFeed throws IllegalStateException -> applyError(id, OTHER, null)
@Test fun failingDatabaseDoesNotThrow()   // sourcesToLoad and cleanUp throw -> refreshAll returns RefreshResult(0, 0)
// ListScreenTest
@Test fun fullStorageShowsMessage()       // trigger on article: RAISE(FAIL) on UPDATE; swipe -> no crash, row back, storage_full shown
@Test fun pullSignGoesAwayWhenNothingRan()// refreshAll returns at once without running==true; later automatic load shows no sign
```

- [ ] **Step 2:** `./gradlew testDebugUnitTest` und `ANDROID_SERIAL=emulator-5582 ./gradlew connectedDebugAndroidTest` → die neuen Tests FAIL.
- [ ] **Step 3:** Umsetzen. Alle Schreibzugriffe aus ViewModels laufen über `tryWrite`; eine weggewischte Zeile muss bei Fehlschlag zurückkommen (`leaving` und Versatz zurücksetzen). `pulled` wandert aus dem Bildschirm ins ViewModel und endet mit dem Aufruf von `refreshAll()`. Texte: `storage_full` = „Das ließ sich nicht speichern. Ist der Speicher voll?“ / “This could not be saved. Is the storage full?”; `error_other` = „Beim Laden ist etwas schiefgegangen“ / “Something went wrong while loading”.
- [ ] **Step 4:** Beide Testläufe → PASS. **Step 5:** Commit `fix: known faults of stage 1`.

### Task 2: Ein Tor je Server

**Files:** Create `net/HostGate.kt`; Modify `net/FeedLoader.kt`, `Graph.kt`; Test `HostGateTest.kt`, `FeedLoaderTest`

**Interfaces – Produces:**

```kotlin
class HostGate(private val now: () -> Long) {
    suspend fun <T> one(url: String, request: suspend () -> T): T   // one at a time per Urls.host(url)
    fun pause(url: String, untilMs: Long)                          // keeps the later of two
    fun pausedUntil(url: String): Long? }                          // null when over
class FeedLoader(http: Http, target: LoadTarget, visible: StateFlow<Boolean>, gate: HostGate, now: () -> Long)
```

`Graph` hält genau ein `HostGate`. Die Reihenfolge „erst Server, dann einer der sechs Plätze“ bleibt.

- [ ] **Step 1: Tests schreiben**

```kotlin
@Test fun sameHostWaitsOthersDoNot()       // "www.a.test" and "a.test" are one host
@Test fun pauseEnds()                      // pausedUntil null once now() >= until
// FeedLoaderTest
@Test fun pauseCountsForAllSourcesOfTheHost()  // 429 with Retry-After: 60 for the first of two feeds -> one request; second gets applyError(REFUSED, notBefore)
```

- [ ] **Step 2:** FAIL. **Step 3:** Umsetzen; die Pause wird im Tor geprüft, nachdem man an der Reihe ist. **Step 4:** `./gradlew testDebugUnitTest` → PASS. **Step 5:** Commit `feat: one gate per server`.

### Task 3: Artikel aus einer Seite schneiden

**Files:** Create `core/article/PageExtractor.kt`; Test `PageExtractorTest.kt`, Beispielseiten in `test/resources/pages/`

**Interfaces – Produces:**

```kotlin
/** [limited]: the publisher marks the article as paid and delivers only a part. */
data class PageText(val html: String, val baseUrl: String, val limited: Boolean)
object PageExtractor {
    fun extract(page: ByteArray, charset: String?, url: String): PageText? }  // null = no article found
fun textLength(html: String): Int                                             // visible characters
```

Vorgehen, in dieser Reihenfolge:

1. JSON-LD lesen (`script[type=application/ld+json]`, auch in `@graph` und Listen): `isAccessibleForFree` gleich `false` oder `"False"` am Artikel → `limited`. Kaputtes JSON wird übergangen. Gelesen wird mit `org.json`; für PC-Tests `testImplementation("org.json:json:20261213")`, weil Android es dort nur als leere Hülle mitbringt.
2. Entfernen: was `articleBlocks` ohnehin wegwirft, dazu `aside`, `footer`, `h1` und Elemente, deren `class` oder `id` als ganzes Wort (Trenner `-`, `_`, Leerzeichen) eines davon enthält: `share, social, related, recommendation, newsletter, comments, breadcrumb, advert, advertisement, ad, promo, paywall, cookie, consent, player`. `body`, `article` und `main` werden nie entfernt.
3. Kandidaten: `[itemprop=articleBody]`, `article`, `main`, `[role=main]`, dazu jedes Element mit mindestens drei direkten `p`-Kindern. Punkte: Zeichen in `p` außerhalb von Links; Zeichen in Links zählen negativ. Es gewinnt der höchste Wert, bei weniger als 10 % Unterschied das innere Element.
4. Im Gewinner fallen Listen und Absätze weg, deren Text zu mehr als der Hälfte aus Links besteht und kürzer als 200 Zeichen ist.
5. `html` höchstens 500.000 Zeichen, an einer Elementgrenze gekürzt.

- [ ] **Step 1: Tests schreiben**, je eine kleine Seite:

```kotlin
@Test fun articleElement()            // menu, footer and teasers outside are gone
@Test fun articleBodyBeatsArticle()
@Test fun textInDivsWithoutArticle()  // most paragraphs win over a long link list
@Test fun severalArticlesTakeTheLongest()   // teasers are <article> too
@Test fun shareAndRelatedAreGone()
@Test fun wordsInsideWordsStay()      // class="header-shadow" and "download" are kept despite "ad"
@Test fun picturesWithCaptionsStay()
@Test fun headlineIsNotRepeated()     // h1 dropped, h2 kept
@Test fun paidArticle()               // false, "False", inside @graph -> limited
@Test fun brokenJsonLd()              // article still found, limited == false
@Test fun charsetFromMetaTag()        // ISO-8859-1, charset = null -> "Größe"
@Test fun pageWithoutArticle()        // only navigation -> null
@Test fun relativeLinksUseFinalUrl()  // baseUrl is the given url, <base href> respected
@Test fun deepAndHugePage()           // 20,000 nested div, 9 MB -> no exception, under 5 s
```

- [ ] **Step 2:** FAIL. **Step 3:** Umsetzen. **Step 4:** `./gradlew testDebugUnitTest` → PASS. **Step 5:** Commit `feat: find the article in a page`.

### Task 4: Seite laden und speichern

**Files:** Create `net/PageLoader.kt`; Modify `data/Entities.kt`, `data/FeedDb.kt`, `data/FeedStore.kt`, `Graph.kt`, `gradle/libs.versions.toml`, `app/build.gradle.kts`; Tests `PageLoaderTest.kt` (PC), `FeedStoreTest.kt`, `MigrationTest.kt` (Emulator)

**Interfaces – Consumes:** `HostGate`, `PageExtractor`. **Produces:**

```kotlin
enum class PageProblem { OFFLINE, REFUSED, CONSENT, NO_TEXT, OTHER }
sealed interface PageResult {
    data class Text(val page: PageText) : PageResult
    data class Failed(val problem: PageProblem) : PageResult }
fun interface PageSource { suspend fun load(url: String, feedHtml: String): PageResult }
class PageLoader(http: Http, gate: HostGate, now: () -> Long) : PageSource
fun feedHasWholeText(html: String): Boolean

@Entity(tableName = "page") data class PageRow(@PrimaryKey val articleId: Long, val html: String, val baseUrl: String, val limited: Boolean)  // FK article, CASCADE
// FeedStore
suspend fun page(articleId: Long): PageText?
suspend fun savePage(articleId: Long, page: PageText)     // nothing happens if the article is gone
```

Regeln:

- **Feed reicht:** mindestens 1.500 sichtbare Zeichen und der Text endet nicht auf `…`, `...`, `[…]`, `weiterlesen` oder `read more`.
- **Zu wenig Text:** unter 400 Zeichen oder nicht länger als der Feed-Text → `NO_TEXT`. Bei `limited` gilt das nicht: Ist der freie Teil kürzer als der Feed-Text, wird der Feed-Text als `PageText` mit `limited = true` zurückgegeben.
- **Zustimmungsseite:** Der Pfad oder Server der Endadresse enthält `zustimmung`, `consent` oder `cookiewall` und die Ausgangsadresse nicht → `CONSENT`.
- **Kein HTML** (`contentType` weder `text/html` noch `application/xhtml+xml`) → `NO_TEXT`.
- `OFFLINE`, `TIMEOUT` → `OFFLINE`; `REFUSED` → `REFUSED`; übrige → `OTHER`. `Retry-After` geht an `gate.pause`; ist der Server in Pause, kommt ohne Abruf `REFUSED`.
- `http://` wird vor dem Abruf durch `https://` ersetzt.
- Geladen wird mit dem `Http`, das auf die sichtbare App wartet (wie bei `finder`).
- Ändert `updateArticle` einen Beitrag, wird seine `page` gelöscht, damit beim nächsten Öffnen der neue Text kommt.

- [ ] **Step 1: Tests schreiben**

```kotlin
// PageLoaderTest
@Test fun wholeTextInFeed()              // 1,500 chars -> true; 1,499 -> false; 2,000 ending in "[…]" -> false
@Test fun loadsArticle()
@Test fun consentPage()                  // redirect to /sonstiges/zustimmung/auswahl.html -> CONSENT
@Test fun refused()                      // 403 -> REFUSED; Retry-After: 60 -> second call sends no request
@Test fun tooLittleText()                // 399 chars -> NO_TEXT; shorter than the feed text -> NO_TEXT
@Test fun paidArticleKeepsLongerPart()
@Test fun pdfIsNotAPage()
@Test fun oldAddressIsUpgraded()
@Test fun redirectToHttpIsRefused()
@Test fun waitsForFeedOfSameHost()
// FeedStoreTest
@Test fun pageIsKeptAcrossRefresh(); @Test fun changedArticleForgetsPage()
@Test fun pageGoesWithArticle()          // cleanUp and removeSource
@Test fun savePageForRemovedArticle()    // no exception
// MigrationTest
@Test fun from1To2KeepsArticles()        // source, unread and read article survive
```

- [ ] **Step 2:** FAIL. **Step 3:** Umsetzen. `FeedDb` Version 2 mit `AutoMigration(1, 2)`; `schemas/…/2.json` kommt ins Repo, der Schema-Ordner als Assets in `androidTest`. **Step 4:** Beide Testläufe → PASS. **Step 5:** Commit `feat: load and keep whole articles`.

### Task 5: Ganzen Text anzeigen

**Files:** Modify `ui/article/ArticleViewModel.kt`, `ArticleScreen.kt`, `ui/AppScreens.kt`, `MainActivity.kt`, `strings.xml` (beide); Test `ArticleScreenTest.kt`

**Interfaces – Consumes:** `PageSource`, `feedHasWholeText`, `FeedStore.page/savePage`. **Produces:**

```kotlin
sealed interface FullText {
    data object Complete : FullText                       // feed or page, nothing more to say
    data object Loading : FullText
    data object Limited : FullText                        // paid article
    data class Missing(val problem: PageProblem) : FullText }
data class ArticleUi(/* as before */ val fullText: FullText)
class ArticleViewModel(store: FeedStore, pages: PageSource, id: Long)
```

Ablauf: gespeicherte Seite zeigen, sonst Feed-Inhalt; reicht der nicht und gibt es eine Adresse, laden und speichern. Scheitert nur das Speichern, wird der Text trotzdem gezeigt.

Der geöffnete Beitrag bekommt einen eigenen `ViewModelStore`, der beim Schließen geleert wird und Drehen übersteht. Damit endet der Abruf beim Zurückgehen, und ein neu geöffneter Beitrag zeigt den aktuellen Text.

| Zustand | Unter dem Text |
| --- | --- |
| Loading | „Der ganze Text wird geladen“ / “Loading the full text” |
| Limited | „Der Rest ist kostenpflichtig.“ / “The rest is paid content.” Knopf unten: „Weiter beim Anbieter“ / “Continue at the publisher” |
| Missing OFFLINE | „Keine Verbindung. Der ganze Text fehlt deshalb.“ / “No connection, so the full text is missing.” |
| Missing REFUSED | „Die Website lehnt den Abruf ab. Den ganzen Text gibt es im Browser.“ / “The website refuses the request. The full text is available in the browser.” |
| Missing CONSENT | „Die Website verlangt erst eine Zustimmung. Den ganzen Text gibt es im Browser.“ / “The website asks for consent first. The full text is available in the browser.” |
| Missing NO_TEXT, OTHER | „Der ganze Text ließ sich nicht laden. Es gibt ihn im Browser.“ / “The full text could not be loaded. It is available in the browser.” |

Zeile in Nebentextfarbe, 14 sp, für TalkBack als `liveRegion = Polite`. Ist der Feed-Inhalt leer, ersetzt sie `no_text`.

- [ ] **Step 1: Tests schreiben**

```kotlin
@Test fun feedTextIsThereWhileLoading()
@Test fun fullTextReplacesTeaserWithoutJump()    // headline keeps its position on screen
@Test fun wholeFeedTextLoadsNothing()            // PageSource never called
@Test fun storedPageLoadsNothing()               // open, close, open -> one call
@Test fun eachProblemIsExplained()               // teaser stays, browser button there
@Test fun failedLoadIsTriedAgainOnNextOpening()
@Test fun paidArticleContinuesAtPublisher()
@Test fun rotationDoesNotLoadTwice()
@Test fun leavingCancelsTheRequest()
@Test fun openingAgainShowsChangedText()         // applyFeed with new html in between
@Test fun openingStillDoesNotMarkRead()
@Test fun noUrlLoadsNothing()
```

- [ ] **Step 2:** FAIL. **Step 3:** Umsetzen. **Step 4:** `ANDROID_SERIAL=emulator-5582 ./gradlew connectedDebugAndroidTest` → PASS. **Step 5:** Screenshots hell und dunkel in jedem Zustand der Tabelle. Commit `feat: read whole articles`.

### Task 6: Gesamtprüfung

**Files:** im Projektordner `clearfeed.md`, `clearfeed-changelog.md`, `clearfeed-entscheidungen.md`, `clearfeed-funktionen.md`; Entwurf und Plan nach `docs/superpowers/` im Repo

- [ ] **Step 1:** Alle Tests, dazu `./gradlew lintDebug assembleTrial` → ohne Fehler. Rechte im zusammengeführten Manifest unverändert.
- [ ] **Step 2:** Über die vorhandene Test-App auf `emulator-5582` installieren (nicht deinstallieren): Quellen und Beiträge sind noch da.
- [ ] **Step 3:** Von Hand mit echten Seiten, je Beitrag ein Abruf und mindestens 5 Sekunden Abstand: je 10 frei lesbare Beiträge von tagesschau, buten un binnen, 9to5Google und heise. Ziel: bei jeder Quelle mindestens 9 von 10 ganz, ohne Menüs und Werbetexte. Je 2 Beiträge der übrigen neun Quellen: ganzer Text oder richtiger Grund. Ergebnis je Quelle notieren. Wird das Ziel verfehlt: Regeln in Task 3 anpassen, mit selbst gebauter Testseite absichern, nur die gescheiterten Beiträge wiederholen.
- [ ] **Step 4:** Flugmodus im Emulator: geöffnete Beiträge sind ganz lesbar, andere zeigen Anriss und Grund. Danach zurückstellen.
- [ ] **Step 5:** Speicherbedarf messen: sechs Feeds nahe 10 MB über einen lokalen Testserver im Gerätetest zugleich laden → kein `OutOfMemoryError`. Höchstwert notieren; bei Absturz die Zahl gleichzeitiger Feeds über 2 MB auf einen begrenzen.
- [ ] **Step 6:** Schriftgröße 200 %, TalkBack-Beschriftungen, Englisch prüfen, Emulator zurückstellen. Mängelliste in `clearfeed-funktionen.md` bereinigen, Commit.
- [ ] **Step 7:** Timo Bescheid geben und nach Freigabe des Wireless Debugging `trial` auf dem Handy installieren.
