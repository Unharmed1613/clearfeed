# clearfeed Themes und Schriften – Umsetzungsplan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Status:** umgesetzt am 25.12.2026, freigegeben von Timo am 24.12.2026.

**Ziel:** In den Einstellungen stehen die sechs Farbschemata und zehn Schriften aus clearnotes zur Wahl. Wer nichts umstellt, sieht clearfeed wie bisher (einzige Ausnahme: echte Kursive, siehe „Mit der Freigabe entschieden“).

**Aufbau:** Ein Schema liefert je hell und dunkel ein Material-Farbschema und drei Farben, die Material nicht kennt (Beitragstext, gefüllte Knöpfe und die Schrift darauf). Eine Schrift liefert fertige Textstile für Inhalte. Beides kommt über `CompositionLocal` zu den Bildschirmen, die Oberfläche selbst bleibt in Inter.

**Technik:** keine neue Bibliothek. 22 neue Schriftdateien in `res/font`.

**Spec:** [2026-12-24-clearfeed-themes-schriften.md](2026-12-24-clearfeed-themes-schriften.md). Zwei Angaben dort sind überholt: Merriweather und JetBrains Mono haben in clearnotes *weniger* Zeilenabstand als die Grundschrift (1,85 und 1,8 gegenüber 1,9), und `--input`/`--selected` taugen nicht als Grund für Text (siehe Task 1).

**Voraussetzung:** Stufe 3 (`f5573b4`) in `main`, erfüllt. Der Alltagstest, auf den Stufe 4 wartet, ist hierfür nicht nötig.

## Global Constraints

- Alle Vorgaben aus dem [Plan zu Stufe 1](2026-12-19-clearfeed-stufe-1-plan.md) gelten weiter: nur `INTERNET`, kein GPL, Code und Commits auf Englisch, Tippflächen mindestens 48 dp, Text mindestens 4,5:1, nie „Open Source“.
- Schriften liegen in der App und werden nie nachgeladen. Die Dateien bleiben Byte für Byte unverändert: „Merriweather“, „Lora“ und „RevReading Lexend“ sind geschützte Namen.
- Blue behält alle heutigen Farben. Die Quadrate der Quellen behalten ihre Palette.
- Schreibzugriffe aus ViewModels laufen über `tryWrite`.
- Nicht dabei: eigene Farben, eigene Schriftdateien, Abgleich zwischen Apps, Schrift für Menüs und Knöpfe.
- Gearbeitet wird auf einem Zweig `themes-schriften`. Commits und Push nach Timos üblicher Freigabe.
- Gradle aus Git Bash nur mit `JAVA_TOOL_OPTIONS` wie in `.superpowers/sdd/build.sh`. Gerätetests mit `am instrument` über `.superpowers/sdd/device.sh`, nie mit `connectedDebugAndroidTest`: das löscht die Test-App samt Daten. Nur `emulator-5582`; vor jedem Tippen prüfen, welche App vorn ist. Dunkelmodus und Schriftgröße danach zurückstellen.

## Review Focus

1. Birne hell: Textknöpfe, Auswahlpunkte, Links und Ladekreis sind dunkles Gold, nicht das helle Gelb der Knöpfe (1,69:1 auf Weiß). → Task 1, 2
2. App dunkel, Handy hell, Schema Sand: Beim Kaltstart erscheint kein Bild in Blue oder in Hell. → Task 2, 5
3. Beitrag auf Russisch oder Arabisch mit Lexend Deca oder Atkinson, denen diese Zeichen fehlen: Text erscheint in der Systemschrift, keine Kästchen. → Task 3
4. Größte Schrift und Handy auf 200 %, Merriweather und JetBrains Mono: nichts abgeschnitten, Auswahl der Schrift lässt sich ganz scrollen. → Task 3, 4
5. Speicher voll beim Umstellen: Meldung wie bei den anderen Einstellungen, das alte Schema bleibt. → Task 4

## Dateien

Kotlin unter `app/src/main/java/eu/clearfeed/app/`.

| Datei | Aufgabe |
| --- | --- |
| `data/Settings.kt` | Zwei neue Werte: Schema und Schrift |
| `ui/theme/Schemes.kt` (neu) | Farben aller Schemata; `LightColors` und `DarkColors` ziehen hierher um |
| `ui/theme/ReadingFonts.kt` (neu) | Schriftfamilien und Textstile für Inhalte |
| `ui/theme/Theme.kt` | Stellt Schema und Schrift bereit; Quadrate und Inter bleiben |
| `ui/Components.kt` | `MainButton`, der gefüllte Knopf in der Markenfarbe |
| `ui/settings/AppearanceChoices.kt` (neu) | Auswahl von Schema und Schrift |
| `ui/settings/ChosenTheme.kt`, `SettingsScreen.kt`, `SettingsViewModel.kt` | Anschluss |
| `ui/article/*`, `ui/list/*`, `ui/sources/*` | Farben und Stile aus dem Theme |
| `res/font/*.ttf`, `assets/licenses/*` | Schriften und ihre Lizenzen |

---

### Task 1: Farben der sechs Schemata

**Files:** Create `ui/theme/Schemes.kt`; Modify `ui/theme/Theme.kt`, `data/Settings.kt` (nur das enum); Test `ThemeTest.kt` (PC)

**Interfaces – Produces:**

```kotlin
// data/Settings.kt
enum class SchemeChoice { BLUE, GRAPHITE, OLED, SAGE, SAND, PEAR }
// ui/theme/Schemes.kt
class SchemeColors(val material: ColorScheme, val ink: Color, val brand: Color, val onBrand: Color)   // ink: text of an article
fun schemeColors(choice: SchemeChoice, dark: Boolean): SchemeColors                                    // built once, not on every call
```

Blue: `material` = heutige `LightColors`/`DarkColors`, `ink` = `#24445C` hell und Weiß dunkel, `brand`/`onBrand` = heutiges `primary`/`onPrimary`.

Die übrigen fünf entstehen aus einer gemeinsamen Funktion. Die Werte stammen aus `appearance.css` in clearnotes; vier sind für 4,5:1 abgedunkelt (mit * markiert).

| | paper | text | muted | line | soft | input | brand | onBrand | accent |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Graphite hell | `fdfcf9` | `1f1e1d` | `66645e` | `e2e0d8` | `efede7` | `e6e4dc` | `3d3b37` | `ffffff` | `5d5a52` |
| Graphite dunkel | `1a1a1a` | `e8e8e6` | `a3a3a0` | `2e2e2e` | `262626` | `333333` | `c2c0b6` | `1a1a1a` | `c2c0b6` |
| OLED hell | `ffffff` | `000000` | `555555` | `e4e4e4` | `f2f2f2` | `e6e6e6` | `000000` | `ffffff` | `111111` |
| OLED dunkel | `000000` | `d4d4d4` | `8c8c8c` | `232323` | `111111` | `1f1f1f` | `c8c8c8` | `000000` | `bdbdbd` |
| Sage hell | `ffffff` | `1c2620` | `4f6657` | `d5dfd7` | `e9f0ea` | `d9e6dc` | `2f4a3b` | `ffffff` | `48705b`* |
| Sage dunkel | `19221d` | `e4ebe6` | `a9bdb0` | `2a3830` | `1e2a24` | `2a3b32` | `86b39a` | `0f1512` | `86b39a` |
| Sand hell | `fffdf9` | `2b241c` | `73624d` | `e2d8c6` | `f1eadf` | `e8dece` | `6e4a24` | `ffffff` | `855b2b`* |
| Sand dunkel | `221d17` | `ece4d6` | `bfae96` | `3a3127` | `28221a` | `3a3126` | `d4a46a` | `15120e` | `d4a46a` |
| Pear hell | `ffffff` | `1c1c1e` | `66666c`* | `dcdce1` | `ededf2` | `e3e3e8` | `f2c12e` | `1c1c1e` | `7a5c00`* |
| Pear dunkel | `1c1c1e` | `e3e3e6` | `98989e` | `323235` | `242426` | `2c2c2e` | `e9bc22` | `1c1c1e` | `e9bc22` |

| Wert | Material-Rollen |
| --- | --- |
| paper | `background`, `surface`, `surfaceContainerLowest`, `inverseOnSurface`, `onPrimary`, `onSecondary` |
| text | `onBackground`, `onSurface`, `onPrimaryContainer`, `onSecondaryContainer`, `inverseSurface`, dazu `ink` |
| muted | `onSurfaceVariant`, `outline` |
| line | `outlineVariant` |
| soft | `surfaceVariant`, `surfaceContainerLow`, `surfaceContainer`, `surfaceContainerHigh`, `primaryContainer`, `secondaryContainer` |
| input | nur `surfaceContainerHighest` (Schalter im Zustand „aus“) |
| accent | `primary`, `secondary`; `inversePrimary` ist der accent der jeweils anderen Fassung |

- **Warum `primary` = accent und nicht brand:** Material färbt mit `primary` auch Textknöpfe, Auswahlpunkte, Schalter und Cursor. Gelb auf Weiß wäre dort unlesbar. Nur gefüllte Knöpfe bekommen `brand` (Task 2).
- **Warum `input` nicht für Flächen mit Text:** Darauf fallen Akzent (Sage 4,35, Sand 4,47) und Nebentext (Sand 4,40, Pear 4,46) unter 4,5:1. Auf `soft` halten alle Schemata mindestens 4,84.
- `error`/`onError` in allen Schemata wie bei Blue. Nachgerechnet: mindestens 5,77 auf `paper` und `soft`. Quadrate mindestens 3,32 auf `paper`.

- [ ] **Step 1: Tests schreiben** (vorhandene auf alle Schemata × hell/dunkel ausdehnen)

```kotlin
@Test fun blueIsUnchanged()          // schemeColors(BLUE, false).material === LightColors, (BLUE, true) === DarkColors; ink 0xFF24445C and White
@Test fun sourceColorsReadable()     // >= 3 on surface, 12 combinations
@Test fun textReadable()             // onSurface, onSurfaceVariant, primary, secondary, error, ink >= 4.5 on surface AND surfaceContainer AND surfaceContainerHigh
                                     // onPrimary on primary, onBrand on brand, inverseOnSurface and inversePrimary on inverseSurface, onSecondaryContainer on secondaryContainer >= 4.5
@Test fun outlineVisible()           // outline >= 3 on surface and surfaceContainerHighest
@Test fun oledDarkIsBlack()          // surface == Color.Black
@Test fun noMaterialPurple()         // no role listed above keeps the value of lightColorScheme() / darkColorScheme(), except pure black and white
```

- [ ] **Step 2:** `build.sh` → FAIL (`schemeColors` fehlt). **Step 3:** Umsetzen. Blue besteht alle neuen Prüfungen unverändert (nachgerechnet). **Step 4:** PASS. **Step 5:** Commit `feat: colours of six schemes`.

### Task 2: Gewähltes Schema in der ganzen App

**Files:** Modify `data/Settings.kt`, `ui/theme/Theme.kt`, `ui/settings/ChosenTheme.kt`, `ui/settings/SettingsViewModel.kt`, `ui/Components.kt`, `ui/article/BlockView.kt:69`, `ui/article/ArticleScreen.kt:98`, `ui/list/ListScreen.kt:119,128`, `ui/sources/AddSourceScreen.kt:76,169`, `ui/sources/SourcesScreen.kt:53`; Tests `SettingsTest`, `SettingsScreenTest` (Emulator)

**Interfaces – Consumes:** `SchemeChoice`, `schemeColors` aus Task 1. **Produces:**

```kotlin
data class SettingsValues(val theme: ThemeChoice = SYSTEM, val textSize: TextSize = NORMAL, val hideAds: Boolean = true, val scheme: SchemeChoice = SchemeChoice.BLUE)
suspend fun Settings.setScheme(value: SchemeChoice)                    // key "scheme", stored by name; unknown -> BLUE
fun SettingsViewModel.onScheme(value: SchemeChoice)
val LocalScheme: ProvidableCompositionLocal<SchemeColors>              // default: Blue, light
@Composable fun ClearfeedTheme(dark: Boolean = isSystemInDarkTheme(), scheme: SchemeChoice = SchemeChoice.BLUE, content: @Composable () -> Unit)
@Composable fun MainButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit)  // at least 48 dp high, brand / onBrand
```

- Alle sechs `Button(` in `ui/` werden `MainButton`. `OutlinedButton` und `TextButton` bleiben.
- `ink` im Beitrag kommt aus `LocalScheme`.
- `ChosenTheme` setzt den Fensterhintergrund auf `surface` des gewählten Schemas; der Effekt hängt auch am Schema.

- [ ] **Step 1: Tests schreiben**

```kotlin
// SettingsTest: defaults, valuesSurviveRestart, unknownValueFallsBack also cover scheme ("PURPLE" -> BLUE)
// SettingsScreenTest
@Test fun schemeReachesWindowAndArticle()        // SAND + DARK: surface, window background and status bar icons; colour of a paragraph == ink of SAND dark
@Test fun firstPictureHasTheChosenScheme()       // SAND + DARK stored before setContent; record every surface composed -> only 0xFF221D17
@Test fun mainButtonIsYellowAndLinksAreNot()     // PEAR + LIGHT: pixel of the button 0xFFF2C12E, link span 0xFF7A5C00
```

- [ ] **Step 2:** `build.sh`, `device.sh data.SettingsTest ui.SettingsScreenTest` → FAIL. **Step 3:** Umsetzen. **Step 4:** Beide → PASS, dazu `device.sh ui.ListScreenTest ui.ArticleScreenTest ui.SourcesUiTest ui.ReadScreenTest`. **Step 5:** `grep -rnE "[^a-zA-Z]Button\(" app/src/main` findet nur noch die eine Stelle in `Components.kt`. Commit `feat: apply the chosen colour scheme`.

### Task 3: Zehn Schriften für Inhalte

**Files:** Create `ui/theme/ReadingFonts.kt`, 22 Dateien in `res/font`, 9 Lizenzdateien in `assets/licenses`; Modify `data/Settings.kt`, `ui/theme/Theme.kt`, `ui/settings/ChosenTheme.kt`, `SettingsViewModel.kt`, `ui/article/ArticleScreen.kt:60`, `ui/article/BlockView.kt:62,72`, `ui/list/ArticleRow.kt:73`, `ui/settings/SettingsScreen.kt:92`, `README.md`; Tests neu `FontFilesTest.kt` (PC), `ReadingFontsTest.kt` (Emulator), `SettingsTest`

**Interfaces – Produces:**

```kotlin
enum class FontChoice { INTER, ROBOTO, OPEN_SANS, LEXEND_DECA, ATKINSON, LORA, MERRIWEATHER, SOURCE_SERIF, LITERATA, JETBRAINS_MONO }   // data/Settings.kt
// SettingsValues gets: val font: FontChoice = FontChoice.INTER      key "font", unknown -> INTER
suspend fun Settings.setFont(value: FontChoice);  fun SettingsViewModel.onFont(value: FontChoice)
class ReadingStyles(val headline: TextStyle, val heading: TextStyle, val body: TextStyle, val rowTitle: TextStyle)
fun readingStyles(choice: FontChoice): ReadingStyles                  // built once per font
val LocalReading: ProvidableCompositionLocal<ReadingStyles>           // default: Inter
val FontChoice.label: String                                          // names, not translated
// ClearfeedTheme gets: font: FontChoice = FontChoice.INTER (after scheme)
```

`headline` ersetzt `Headline`, `body` ersetzt `Body`, `rowTitle` ersetzt `Title` in `ArticleRow`. `heading` gilt für Zwischenüberschriften **im Beitrag**; `SectionTitle` bleibt für „Heute“, Gruppen und Bildschirme in Inter. Größen, Zeilenhöhen und Buchstabenabstände bleiben wie heute, außer:

| Schrift | body | headline, heading: Abstand |
| --- | --- | --- |
| Merriweather | 15,5 sp, 1,6 em | −0,015 em |
| JetBrains Mono | 15 sp, 1,55 em | −0,03 em |
| Lora | wie Inter | −0,015 em |

Das ist das Verhältnis aus clearnotes (14,5 und 14 zu 15 px; 1,85 und 1,8 zu 1,9), auf 16 sp und 1,65 em übertragen.

**Dateien** (Quelle `C:\Users\localuser\code\clearnotes\webapp\fonts`; Name klein mit Unterstrich, z. B. `source_serif4_italic.ttf`). `inter.ttf` ist schon da und mit der Quelle identisch.

- Je Familie die Stärken Normal, SemiBold und Bold, aufrecht und kursiv, `wght` immer ausdrücklich gesetzt: Merriweather steht sonst auf 300.
- Achse `opsz`: `body` und `rowTitle` 16, `headline` und `heading` 32; Merriweather beginnt erst bei 18, dort 18 und 32. Inter behält 14 und 32. Schriften ohne `opsz` bekommen die Angabe nicht.
- Roboto: Regular → Normal, Medium → SemiBold, Bold → Bold.
- Lexend Deca hat keine Kursive, das System stellt schräg.
- Code im Beitrag bleibt `FontFamily.Monospace`.

- [ ] **Step 1: Tests schreiben**

```kotlin
// FontFilesTest
@Test fun everyFontHasItsLicense()              // 23 .ttf in res/font; 10 license files, not empty; OFL texts contain "SIL OPEN FONT LICENSE", Roboto's "Apache License"
@Test fun readmeNamesEveryFont()                // label of every FontChoice
// ReadingFontsTest
@Test fun interIsUnchanged()                    // headline 26/31 sp Bold -0.025 em; body 16 sp 1.65 em; rowTitle 16/21 sp SemiBold -0.01 em; heading == SectionTitle
@Test fun everyFontLoads()                      // each choice × weight × style through createFontFamilyResolver(context): resolves without exception
@Test fun fontsDiffer()                         // width of "Hamburgefonstiv 0123" at 100 px: 10 different values; rendered bitmap of bold differs from normal in each
@Test fun uprightAndItalicDiffer()              // rendered bitmap of "afgk" differs in each font
@Test fun missingLettersComeFromThePhone()      // "Привет مرحبا" in LEXEND_DECA and ATKINSON: Paint.hasGlyph for each letter
@Test fun fontInArticleAndListButNotInButtons() // LORA: fontFamily of title in list, headline, paragraph is Lora's; "Open in browser" and "Today" keep Inter
@Test fun nothingCutAtLargestSize()             // each font, TextSize.LARGEST, density font scale 2: headline, paragraph, list item without hasVisualOverflow
// SettingsTest: font like scheme
```

- [ ] **Step 2:** `build.sh`, `device.sh ui.ReadingFontsTest data.SettingsTest` → FAIL. **Step 3:** Dateien kopieren und mit `cmp` gegen die Quelle prüfen, dann umsetzen. README: Satz zu Inter ersetzen durch die Liste aller zehn Schriften mit Lizenz (Roboto Apache 2.0, übrige SIL OFL 1.1). **Step 4:** PASS, dazu alle übrigen Oberflächentests. **Step 5:** Commit `feat: ten typefaces for articles and headlines`.

### Task 4: Auswahl in den Einstellungen

**Files:** Create `ui/settings/AppearanceChoices.kt`; Modify `ui/settings/SettingsScreen.kt`, beide `strings.xml`; Test `SettingsScreenTest`

**Interfaces – Consumes:** alles aus Task 1 bis 3. **Produces:**

```kotlin
@Composable fun SchemeChoices(chosen: SchemeChoice, choose: (SchemeChoice) -> Unit)
@Composable fun FontRow(chosen: FontChoice, choose: (FontChoice) -> Unit)
```

Reihenfolge unter „Aussehen“: Wie das Handy / Hell / Dunkel, Farbschema, Schrift, Schriftgröße mit Beispielsatz.

- **Farbschema:** kleine Überschrift, darunter sechs Zeilen wie die vorhandene `Choice` (Auswahlpunkt, Name), am Ende der Zeile die Vorschau: 56 × 28 dp, Ecken 6 dp, Rand `outlineVariant`, links helle und rechts dunkle Fassung. Jede Hälfte zeigt `surface`, darauf einen Strich in `brand` und einen in `outlineVariant`. Die Vorschau ist für TalkBack unsichtbar. Zeilen statt Raster, weil sie auch bei 200 % und langen Namen passen.
- **Schrift:** eine Zeile „Schrift“ mit dem Namen der gewählten darunter, mindestens 48 dp, `Role.Button`. Sie öffnet einen Dialog mit zehn Auswahlzeilen, jeder Name in seiner Schrift, Liste scrollbar und beim Öffnen auf der gewählten. Antippen wählt und schließt, „Abbrechen“ ändert nichts.
- **Laden der Namen im Dialog:** eigene Familien mit nur Normal und `FontLoadingStrategy.Async`, sonst hält Merriweather (4,5 MB) das Öffnen auf. Bis dahin steht der Name in der Systemschrift. Im Beitrag und in der Liste wird dagegen sofort geladen, damit nichts umspringt.
- Der Beispielsatz nutzt `LocalReading.current.body`.

| Schlüssel | Englisch | Deutsch |
| --- | --- | --- |
| `color_scheme` | Color scheme | Farbschema |
| `scheme_blue` | Blue | Blau |
| `scheme_graphite` | Graphite | Graphit |
| `scheme_oled` | OLED Black | OLED-Schwarz |
| `scheme_sage` | Sage | Salbei |
| `scheme_sand` | Sand | Sand |
| `scheme_pear` | Pear | Birne |
| `font` | Font | Schrift |
| `text_sample` (neu gefasst) | This is how the text in articles looks. | So sieht der Text in den Beiträgen aus. |

Schriftnamen stehen nicht in `strings.xml`: Inter, Roboto, Open Sans, Lexend Deca, Atkinson Hyperlegible, Lora, Merriweather, Source Serif, Literata, JetBrains Mono.

- [ ] **Step 1: Tests schreiben**

```kotlin
@Test fun schemeChangesAtOnce()                 // ThemeChoice.LIGHT, tap "Sage": surface unchanged in light (white), primary 0xFF48705B; row selected; stored
@Test fun fontChangesSampleAndArticle()         // tap Font, "Lora": dialog gone, sample and opened article use Lora; stored
@Test fun fontDialogCancels()                   // Cancel and back: INTER stays
@Test fun everyFontCanBeReachedAt200Percent()   // font scale 2, 360 × 640 dp: scroll to each of the 10 names, no visual overflow
@Test fun schemeRowsFitAt200Percent()           // 360 dp: every name without overflow, row >= 48 dp
@Test fun fullStorageKeepsTheOldScheme()        // preferences.full = true: storage_full shown, BLUE stays
```

- [ ] **Step 2:** `build.sh`, `device.sh ui.SettingsScreenTest` → FAIL. **Step 3:** Umsetzen. **Step 4:** PASS. **Step 5:** Commit `feat: choose colour scheme and font`.

### Task 5: Gesamtprüfung

**Files:** im Projektordner `clearfeed.md`, `clearfeed-changelog.md`, `clearfeed-entscheidungen.md`, `clearfeed-funktionen.md`, `2026-12-23-clearfeed-stufe-4-plan.md`; Plan nach `docs/superpowers/plans/` im Repo

- [ ] **Step 1:** Alle Unit- und Gerätetests, dazu `./gradlew lintDebug lintRelease assembleTrial assembleRelease` → ohne Fehler. Einziges selbst angefordertes Recht bleibt `INTERNET`.
- [ ] **Step 2: Größe messen.** `app-trial.apk` vorher 2,6 MB. Erwartet rund 13 MB: Die neuen Schriften sind komprimiert etwa 10,5 MB groß, davon Merriweather 6,2 MB. Mehr als 14 MB → Ursache suchen. Wert ins Changelog.
- [ ] **Step 3: Tempo messen.** `trial` auf `emulator-5582`, 1.000 Beiträge, je fünf Kaltstarts mit Inter und mit Merriweather. Die Liste steht in beiden Fällen in unter 1 s. Reißt Merriweather die Grenze, Timo die Zahl nennen, nichts eigenmächtig streichen.
- [ ] **Step 4: Ansehen.** Screenshots von Liste, Beitrag (mit Link, Zitat, Code, Bild), Quellen und Einstellungen in allen 12 Kombinationen; je Schrift ein Beitrag mit fett und kursiv. Uhr und Akku oben erkennbar. Dazu ein Kaltstart mit App dunkel, Handy hell, Schema Sand als Bildschirmaufnahme, Bild für Bild: kein Weiß oder Navy zwischen Startbild und Liste.
- [ ] **Step 5: Update** über die vorhandene Test-App: Quellen, Gelesenes und Einstellungen sind noch da, Schema Blue, Schrift Inter.
- [ ] **Step 6:** Review des ganzen Zweigs mit `superpowers:requesting-code-review`, Funde beheben.
- [ ] **Step 7:** Kerndateien aktualisieren. Unter „Bekannte kleine Mängel“: Der kurze helle Start auf Android 8 bis 11 betrifft auch die Schemata. Im Plan zu Stufe 4 anpassen:
  - Task 2: `forText` arbeitet auf den Stilen aus `LocalReading`; `letterSpacing = 0` gilt für alle zehn Schriften.
  - Task 3: Lizenzseite nennt alle zehn Schriften, die Dateien aus `assets/licenses` ziehen gemeinsam nach `res/raw`; Einleitung „Schriften“ statt „eine Schrift“.
  - Task 4: Bedienhilfen-Prüfung läuft über alle Schemata, hell und dunkel.
  - Task 5: neue Texte samt der Schemanamen aus den Übersetzungen von clearnotes (`webapp/locales`).
- [ ] **Step 8:** Commit, Timo Bescheid geben. Auf dem Handy nach Freigabe des Wireless Debugging: Kaltstart mit Merriweather, OLED-Schwarz im Dunkeln.

## Mit der Freigabe entschieden

- **Die App wächst von etwa 2,6 auf rund 13 MB.** Mehr als die Hälfte des Zuwachses ist Merriweather. Ohne diese eine Schrift wären es knapp 7 MB. Verkleinern ginge nur unter anderem Namen. Der Plan nimmt sie unverändert auf, weil alle zehn gewünscht sind.
- **Kursives in Inter sieht etwas anders aus als bisher:** Bisher stellt das System den Text schräg, künftig nutzt die App wie clearnotes die echte Kursive.
- **Birne:** Knöpfe sind gelb, Links und Auswahlpunkte dunkles Gold, weil Gelb auf Weiß nicht lesbar ist.
- **Reihenfolge:** Dieser Plan kommt vor Stufe 4, damit deren Übersetzung, Lizenzseite und Bedienhilfen-Prüfung die neuen Teile gleich mitnehmen.
