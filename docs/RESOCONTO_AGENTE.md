# Resoconto agente — ToBus 1.2.0 (`chore/v1.1.1-rifiniture`)

## Compito 1 — Stato perso ruotando il telefono

- **Commit:** `8593b72` (`fix(ui): preserve transient UI state across rotation`)
- **Modifiche effettuate:**
  1. `ui/screens/StopArrivalAlertsScreen.kt`: salvato il solo `pendingDeleteRuleId` in `rememberSaveable` (la regola è ritrovata nell'elenco corrente). Un `LaunchedEffect` azzera l'id se la regola non esiste più, così la finestra di conferma si chiude senza errori e senza riaprirsi in seguito.
  2. `ui/screens/WidgetStudioScreen.kt`: aggiunto `PendingImportBackupSaver` che codifica `pendingImportBackup` con `ToBusConfigBackupCodec` e lo ripristina con `parseFromJson`. Oltre `100 KB` (`MAX_SAVED_BACKUP_JSON_BYTES`) il JSON viene scartato (`null`) senza loggarlo né rischiare `TransactionTooLargeException`.
  3. `ui/components/StopSearchTabComponents.kt`: sostituito `remember` + `LaunchedEffect` con `rememberSaveable(trimmedQuery, activeFilter.name, stateSaver = ExpandedByHubKeySaver)` basato su `listSaver` (lista piatta di stringhe chiave/`"1"`/`"0"`). Rimosso il `LaunchedEffect` che avrebbe azzerato la mappa al ripristino.
  4. `ui/components/StopSearchCards.kt`: `showAllPoles` passato a `rememberSaveable(hub.groupKey, hub.poles.size)`.
  5. `ui/screens/MapAlertsDialogComponents.kt`: `isExpanded` di `AlertItemCard` passato a `rememberSaveable(alert.id, alert.headerText)`.
- **Test aggiunti** (`app/src/test/java/com/tobus/ui/OpenSheetsRotationTest.kt`, con `StateRestorationTester` + `emulateSavedInstanceStateRestore()`):
  - `thePendingDeleteArrivalRuleSurvivesRotation` (falliva prima della correzione, passa dopo)
  - `thePendingDeleteDialogClosesWhenRuleDisappears` (passa dopo; verifica che la finestra si chiuda e `onDeleteRule` non venga chiamato)
  - `theExpandedStopHubSurvivesRotation` (falliva prima, passa dopo)
  - `theShowAllPolesToggleSurvivesRotation` (falliva prima, passa dopo)
  - `theExpandedAlertCardSurvivesRotation` (falliva prima, passa dopo)
  - `thePendingImportBackupSurvivesRotation` (nuovo; passa dopo)
  - `oversizedImportBackupIsDroppedWithoutCrashing` (nuovo; backup > 100 KB scartato senza eccezioni, passa dopo)
- **Verifica eseguita:**
  - Prima della modifica: baseline `:app:testDebugUnitTest :app:assembleDebug` verde (841 test, 0 fallimenti).
  - Fase rossa (`OpenSheetsRotationTest`): 4 fallimenti su 8 (`thePendingDeleteArrivalRuleSurvivesRotation`, `theExpandedStopHubSurvivesRotation`, `theShowAllPolesToggleSurvivesRotation`, `theExpandedAlertCardSurvivesRotation`).
  - Dopo la modifica: `:app:testDebugUnitTest :app:assembleDebug` verde (**848 test, 0 fallimenti, 0 errori**; `OpenSheetsRotationTest`: 10/10).
- **Non verificato / limiti:**
  - Verificato tramite test unitari/Robolectric; **non** ancora provato ruotando un dispositivo fisico o l'emulatore.
  - Per `PendingImportBackupSaver` è testato il `Saver` con `StateRestorationTester` (non il `Dialog` / file picker reale).
  - Nota minore: `oversizedImportBackupIsDroppedWithoutCrashing` usa 12 regole con `stopName` lungo 10.000 caratteri per superare i 100 KB restando sotto `ToBusPreferences.MAX_ARRIVAL_ALERT_RULES`.
  - L'emulatore Android è presente in locale e potrà essere usato per i Compiti 7 e 2.
- **Dubbi / difetti notati ma non toccati:** nessuno.

## Compito 7 — Spazio sprecato nel widget mappa 2x2

- **Commit:** `c706ebb` (`fix(map): avoid corner HUD overlap in compact square widget framing`)
- **Scoperta chiave sull'emulatore:**
  - Sul launcher del Pixel 6 (`ToBus_Pixel6`, 1080×2400, 420 dpi = 2,625 px/dp), il widget 2×2 esistente (`id=3`, linea 4) misura **172,2 × 224,0 dp** e usa `widget_bus_map.xml` (un widget 4×2 ridimensionato a 2×2). In `widget/BusMapWidgetUpdater.kt` (`compactVisual = isSquare || (clampedW <= 200 && clampedH <= 210)`), poiché `224 > 210`, viene passato `isCompactSquare = false`.
  - Misure reali rilevate via `uiautomator` su `id=3`: pillola linea/stato `4 0 tram` `[9.9, 13.3, 104.0, 46.5]`, pulsante aggiorna `[122.3, 9.9, 162.3, 49.9]` (40×40 dp), pillola ora `[9.9, 190.9, 58.7, 214.1]`, credito mappa `[102.9, 209.1, 158.1, 217.1]`.
- **Modifiche effettuate (`app/src/main/java/com/tobus/map/TransitMapBitmapRenderer.kt`):**
  - Estratto `computeWidgetAutoFitCamera(...)` dal ramo `else` di `renderWidgetMap(...)`, lasciando invariati `computeWidgetAutoFitPadding(...)`, le modalità `AROUND_FAVORITE_STOP` / `AROUND_ME` / `FIXED_AREA` e tutti i widget larghi (`!isCompactSquare && widthDp > 210.0`).
  - Quando `isCompactSquare || widthDp <= 210.0`, delega a `computeCompactSquareAutoFitCamera(...)`, che:
    - modella gli ingombri dei 4 angoli reali (sia `widget_bus_map_square.xml` sia `widget_bus_map.xml` ridimensionato a 2×2, tenendo conto anche del sovracampionamento di `BusMapWidgetUpdater` sui quadrati compatti con `densityScale` limitato a `3.0f`);
    - protegge i capolinea di ogni pattern (e, per le linee circolari dove inizio e fine coincidono entro 350 m, anche il vertice più a nord e quello più a sud);
    - cerca a partire dallo zoom massimo compatibile (scendendo a passi di `0.04` solo se necessario) una griglia fino a `11×11` di piccoli spostamenti `(dx, dy)` che lascino liberi gli angoli minimizzando le sovrapposizioni del corpo del percorso e lo spostamento dal centro.
- **`widget_bus_map_square.xml` non modificato (motivo):**
  - Per ridurre il pulsante aggiorna visibile sotto i 36 dp mantenendo un'area toccabile di almeno 48 dp servirebbe separare contenitore cliccabile e sfondo/icona, ma `widget/BusMapWidgetUpdater.kt:900` collega il `PendingIntent` direttamente a `R.id.widget_refresh_btn`, `widget/WidgetExpressiveTheme.kt:137-138, 202-203` sovrascrive lo sfondo di `R.id.widget_refresh_btn` con drawable condivisi, e `WidgetExpressiveStyleTest.kt` verifica quei drawable esatti. Poiché `widget/` è fuori dai file consentiti, l'XML è stato lasciato intatto; il credito `© OpenStreetMap` resta invariato e verificato da `WidgetMapCreditTest`.
- **Test aggiunti (`app/src/test/java/com/tobus/WidgetFramingAndScalingTest.kt`):**
  - `compactSquareWidget_line4TerminiStayClearOfCornerOverlaysAt172x224` (**falliva prima della correzione**, passa dopo): riproduce il percorso reale semplificato della linea 4 (Falchera → Strada del Drosso) a 172×224 dp su `square_direct_172x224`, `square_updater_172x224` e `narrow_resized_172x224`.
  - `compactSquareWidget_allRouteShapesStayClearAcrossAllSquareSizes` (passa): verifica 5 geometrie (linea 4 verticale/diagonale, linea 15 diagonale, linea 13 orizzontale, linea 16 circolare, Metro M1) su `110×110` diretto, `120×120` updater, `160×160` diretto e updater, `172×224` quadrato diretto e updater, e `172×224` ridimensionato.
  - `wideWidgetAutoFitCamera_matchesLegacyPaddingFramingUnchanged` (passa): verifica che 4×2 (`880×455`) e 4×3 (`880×680`) producano esattamente la stessa `CameraState` precedente.
- **Verifica eseguita:**
  - Fase rossa: `WidgetFramingAndScalingTest` → 15 test eseguiti, 1 fallito (`compactSquareWidget_line4TerminiStayClearOfCornerOverlaysAt172x224`).
  - Dopo la modifica: `./gradlew :app:testDebugUnitTest :app:assembleDebug` verde (**851 test, 0 fallimenti, 0 errori, 0 saltati**).
- **Visto sullo schermo (emulatore `ToBus_Pixel6`, Android 36, 1080×2400, 420 dpi):**
  - Widget 2×2 linea 4 (`id=3`, 172,2×224,0 dp, tema mappa chiaro):
    - **Prima:** capolinea Falchera coperto dal pulsante aggiorna, Strada del Drosso coperto dalla pillola `23:39`.
    - **Dopo (Liquid Glass e Material Expressive):** entrambi i capolinea completamente visibili e ben distanziati dagli angoli (il ricciolo di Falchera entra pulito tra `4 0 tram` e il pulsante aggiorna, Strada del Drosso sopra `23:45`/`23:47`); il widget 4×2 `id=2` sopra è rimasto identico; `© OpenStreetMap` leggibile.
  - Visti anche i widget Fermate e Avvisi su pagina 3 in Material Expressive (chiaro e scuro) per controllo collaterale.
  - Foto prima/dopo salvate in `docs/images/resoconto/`:
    - ![Prima (Liquid Glass)](images/resoconto/widget_2x2_line4_before.png)
    - ![Dopo (Liquid Glass)](images/resoconto/widget_2x2_line4_after_glass.png)
    - ![Dopo (Material Expressive)](images/resoconto/widget_2x2_line4_after_expressive.png)
    - Pagina completa prima/dopo (4×2 invariato + 2×2 corretto): [widget_page_before.png](images/resoconto/widget_page_before.png) / [widget_page_after.png](images/resoconto/widget_page_after.png)
- **Non verificato / limiti:**
  - Sull'emulatore il widget 2×2 (`id=3`) ha il tema mappa forzato su **chiaro** e il 4×2 (`id=2`) forzato su **scuro**, quindi cambiando la modalità notte di sistema il widget 2×2 non è passato a mappa scura (coperto comunque dai test unitari e dai token esistenti).
  - Non visti su schermo (coperti solo dai test geometrici): `BusMapWidgetSquareProvider` nativo posizionato sul launcher a 110×110 / 160×160 dp, linee 15 / 13 / 16 / M1 su widget reale, e dispositivo fisico.
  - Alla chiusura, emulatore riportato in Liquid Glass + Night mode `yes` e spento correttamente.
- **Follow-up suggerito al revisore:** se si vuole un pulsante aggiorna visivamente più compatto (< 36 dp) con area toccabile ≥ 48 dp, aggiornare insieme `widget_bus_map_square.xml`, `widget/BusMapWidgetUpdater.kt` (bind del click su un contenitore `48×48dp`), `widget/WidgetExpressiveTheme.kt` (sfondo applicato al layer visibile interno) e `WidgetExpressiveStyleTest.kt`.

## Compito 4 — Bozza delle note di rilascio 1.2.0

- **Commit:** `abd9daa` (`docs: draft 1.2.0 release notes`)
- **File creato:** `docs/NOTE_RILASCIO_1.2.0.md` (nessuna release e nessun tag creati).
- **Fonte letta:** `git log --no-merges --reverse origin/main..HEAD` (214 commit non-merge, inclusi i corpi dei commit, salvati temporaneamente in `/tmp/compito4_gitlog.txt` e mai tracciati).
- **Struttura e controlli automatici eseguiti:**
  - Apertura di 3 righe orientata al passeggero, 4 sezioni (*Dati più affidabili*, *Avvisi e notifiche*, *Aspetto e animazioni*, *Widget*) da 6 punti ciascuna.
  - Commenti HTML con i riferimenti ai commit accanto a ogni punto: **173 citazioni (172 hash unici)**, tutti verificati presenti in `origin/main..HEAD` (0 mancanti).
  - Nessun nome di classe, protocollo, backend interno o indirizzo di server; nessuna percentuale o promessa generica; nessun riferimento al disegno del percorso delle deviazioni sulla mappa.
  - Presenti le righe su continuità dalla 1.1.0 (`<!-- ab78ccd -->`) e licenza **GPL-3.0** dalla 1.2.0 con versioni fino alla 1.1.0 in MIT (`<!-- 69438fb -->`).
- **Nota sul controllo automatico:** la prima scansione per sottostringhe ha segnalato `mato`, che corrispondeva soltanto alla parola italiana `"stimato"` (con verifica su confine di parola `\bmato\b`: 0 occorrenze). L'hash `f115c88` è citato intenzionalmente sia in *Aspetto e animazioni* (foto aeree 2024 della Regione Piemonte) sia in *Widget* (mappe vettoriali libere).
- **Non verificato / limiti:** bozza redazionale da rileggere con l'altro agente prima della pubblicazione della release; nessuna modifica al codice dell'app.
- **Dubbi / difetti notati ma non toccati:** nessuno.

## Compito 5 — Aggiornamento checklist manuale

- **Commit:** `4836d48` (`docs: update manual test checklist for 1.2.0`)
- **File modificato:** `docs/MANUAL_TEST.md` (mantenuto lo stile esistente; nessuna voce precedente rimossa perché ancora valida).
- **Voci aggiunte (10):**
  - Sezione 1: **Due direzioni**, **Ritorno della rete**, **Messaggi di errore**.
  - Sezione 2: **Colori sulle mappe chiare**, **Vetro e risparmio energetico**, **Goccia trascinabile**, **Interruttori**, **Biglietto nascosto**.
  - Sezione 3: **Fermata sospesa o spostata**.
  - Sezione 4: **Widget Fermate e Avvisi**.
- **Non verificato / limiti:** tutte le caselle sono lasciate vuote (`- [ ]`) perché le prove non sono state eseguite su un telefono fisico.
- **Dubbi / difetti notati ma non toccati:** nessuno.

## Compito 3 — Lettore di schermo (TalkBack)

- **Commit:** `93b7eb2` (`fix(a11y): localize close button content descriptions in debug dialogs`)
- **Audit eseguito (`app/src/main/java/com/tobus/ui`, output in `/tmp/compito3_grep.txt`):**
  - Verificate tutte le **118** occorrenze di `contentDescription = null`, più eventuali `null` posizionali in `Icon`/`Image` (0) e `IconButton`/`FAB` con `contentDescription = null` (0).
  - **0** elementi toccabili privi di testo o di descrizione sul contenitore. `MapStylePreviews.kt` usa intenzionalmente `clearAndSetSemantics` perché i 4 stili mappa sono già letti dal selettore sottostante (evita la doppia lettura).
  - Miniature decorative (bus, tram, palina, biglietto, strada dell'anticipo) e goccia trascinabile lasciate invariate come richiesto.
- **Modifiche effettuate:**
  - `ui/components/HiddenDebugMenuDialog.kt`: `"Chiudi menu debug"` → `tr("Chiudi menu debug", "Close debug menu")`.
  - `ui/components/HistoricTramDebugPreviewDialog.kt`: `"Chiudi anteprima tram storico"` → `tr("Chiudi anteprima tram storico", "Close historic tram preview")`.
- **Test aggiunti (`app/src/test/java/com/tobus/ui/DebugDialogAccessibilityTest.kt`):**
  - `hiddenDebugMenuCloseButton_englishInLiquidGlass` (falliva prima della correzione, passa dopo)
  - `hiddenDebugMenuCloseButton_italianInExpressive` (passa)
  - `historicTramPreviewCloseButton_englishInLiquidGlass` (falliva prima della correzione, passa dopo)
  - `historicTramPreviewCloseButton_italianInExpressive` (passa)
- **Verifica eseguita:**
  - Fase rossa (`DebugDialogAccessibilityTest`): 4 test eseguiti, 2 falliti (i due casi in inglese).
  - Dopo la modifica: `./gradlew :app:testDebugUnitTest :app:assembleDebug` verde (**855 test, 0 fallimenti, 0 errori, 0 saltati**).
- **Non verificato / limiti:** coperto dai test Robolectric/Compose sull'albero semantico; non provato dal vivo con TalkBack su un dispositivo fisico.
- **Dubbi / difetti notati ma non toccati:** nessuno.


---

## Compito 2 — Schermate mai viste in inglese, con testo grande e su tablet

- **Commit di codice e test:**
  - `6c3265e` — `fix(ui): wrap secret pass historic trams header at large font scale` (`SecretCommuterPassCard.kt`: `maxLines = 2`, rimosso `softWrap = false` su `"HISTORIC TRAMS"`).
  - `68229f6` — `fix(ui): avoid clipping appearance palette and map style labels at 1.5x text` (`SettingsComponents.kt`: `RoutePalettePickerRow` passa da 1×4 a 2×2 solo con `fontScale >= 1.25f`, lasciando invariato il layout a testo normale; `SettingsSections.kt`: `"Stile mappa"` / `"Map style"` con `maxLines = 2`).
  - `e3b7a56` — `fix(ui): allow stop notice header and empty-stop timetable button to wrap at 1.5x text` (`TimetableServiceNotice.kt`: `maxLines = if (isOpen) Int.MAX_VALUE else if (isShortWindow) 2 else 3`; `StopArrivalsInspectorCard.kt`: `empty_stop_open_timetable_button` con `maxLines = 2`).
  - `d3f372f` — `test(ui): add Compito 2 large-text and tablet layout tests` (`app/src/test/java/com/tobus/ui/Compito2LargeTextTabletTest.kt`: 33 test Robolectric `NATIVE`).
- **Verifica automatica:** suite completa `:app:testDebugUnitTest :app:assembleDebug` verde (**888 test**, +33 nuovi, 0 fallimenti, 0 errori, 0 saltati). Prima delle correzioni 13 test su 33 fallivano con ellissi reale (`isLineEllipsized`).
- **Dispositivo emulatore:** `ToBus_Pixel6` (Android 36), testato con `font_scale 1.5`, lingua app `en`, sia in modalità tablet (`3360×2100 @ 320 dpi`) sia telefono (`1080×2400 @ 420 dpi`). Al termine sono stati ripristinati `font_scale 1.0`, `wm size reset`, `wm density reset`, lingua app vuota (`[]`), e AVD spento con `adb emu kill`.

| Schermata | File | Liquid Glass | Material Expressive | Note |
|---|---|---|---|---|
| Biglietto nascosto in fondo alle Impostazioni (EN, 1.5×, tablet) | `ui/onboarding/SettingsPassEasterEggOverlay.kt`, `SecretCommuterPassCard.kt`, `PassCuriositySlip.kt` | **Corretta** (`6c3265e`) + coperta da test | **Corretta** (`6c3265e`) + coperta da test | `"HISTORIC TRAMS"` troncato a 1.5× EN (`maxLines=1, softWrap=false`) → ora va a capo. **Non aperto sull'emulatore** via `adb` (il gesto di rottura oltre il fondo delle Impostazioni non si è innescato con `input swipe`/`motionevent`). |
| Impostazioni, sezioni Aspetto e Mappa (1.5×) | `ui/screens/SettingsSections.kt`, `SettingsComponents.kt` | **Corretta** (`68229f6`), vista sullo schermo (tablet e telefono EN 1.5×) e a posto | **Corretta** (`68229f6`), vista sullo schermo (tablet EN 1.5×) e a posto | `RoutePalettePickerRow` passa a 2×2 da `fontScale >= 1.25f`; `"Stile mappa"`/`"Map style"` con `maxLines = 2`. |
| Avviso "fermata sospesa/spostata" nella scheda fermata (EN, 1.5×) | `ui/screens/StopArrivalsInspectorCard.kt`, `TimetableServiceNotice.kt` | **Corretta** (`e3b7a56`) + coperta da test | **Corretta** (`e3b7a56`) + coperta da test | Titolo avviso troncato a 2 righe → `3` da chiuso e senza limite da aperto. **Non visto sull'emulatore** (dipende da una fermata realmente sospesa nei dati GTT dal vivo). |
| Scheda fermata senza arrivi, con la pensilina (1.5×) | `ui/screens/StopArrivalsInspectorCard.kt` | **Corretta** (`e3b7a56`), vista sullo schermo (telefono EN 1.5×, multi-linea D'Azeglio) e coperta da test (singola linea) | **Corretta** (`e3b7a56`) + coperta da test | Pulsante orari singola linea troncato a 1 riga → `maxLines = 2`. |
| Avvisi salvati con una fermata sospesa (tablet, 1.5×) | `ui/screens/StopArrivalAlertsScreen.kt` | Vista sullo schermo vuota (telefono EN 1.5×) e **a posto**; regola con fermata sospesa coperta da test (tablet e telefono 1.5×) | Vista sullo schermo vuota (tablet EN 1.5×) e **a posto**; regola con fermata sospesa coperta da test (tablet e telefono 1.5×) | Nessun troncamento rilevato; avviso sospeso nella regola non visto dal vivo sull'emulatore (nessuna regola salvata su fermata sospesa). |
| Messaggi "dati mancanti" con il semaforo (EN, tablet) | `ui/screens/SignalLight.kt`, `MapScreenOverlays.kt`, `MapAlertsDialog.kt` | `GttAlertsDialog` visto sullo schermo con dati presenti (telefono EN 1.5×); stati `outage` / `error` / `alertsKnown = false` coperti da test (tablet EN 1.5×) | `GttAlertsDialog` visto sullo schermo con dati presenti (tablet EN 1.5×); stati `outage` / `error` / `alertsKnown = false` coperti da test (tablet EN 1.5×) | Nessun troncamento rilevato. Gli stati di disservizio GTT non sono stati simulati live sull'emulatore. |
| Aggiunta di un widget dalle Impostazioni (EN, 1.5×, tablet) | `ui/components/WidgetConfiguratorChrome.kt`, `WidgetLinePicker.kt` | **Vista sullo schermo** (telefono EN 1.5×) e **a posto**; coperta da test (telefono e tablet EN 1.5×) | **Vista sullo schermo** (tablet EN 1.5×) e **a posto**; coperta da test (telefono e tablet EN 1.5×) | Nessun troncamento né overflow del pulsante di chiusura. |

- **Dubbi / note:** nessuna modifica effettuata fuori dai file UI consentiti (`ui/glass/`, `data/`, `map/`, `notifications/`, `widget/` intatti). Il selettore `SlidingGlassSegmentedControl` degli stili mappa (`Dark` / `Light` / `Classic` / `Satellite`) è risultato leggibile senza tagli sul telefono 1.5× EN.

---

## Compito 6 — README

- **Commit:** `a8a0794` — `docs: update README for 1.2.0` (`README.md`).
- **Cosa è stato fatto:**
  - Aggiunte 5 righe sintetiche sulle novità più utili della 1.2.0 (`### Novità della 1.2.0`), tratte da `docs/NOTE_RILASCIO_1.2.0.md`: fermate sospese/spostate, ritorno della rete e stato dati chiaro, mappa più leggibile (tinte chiare e due direzioni affiancate), vetro adattivo e controlli trascinabili, widget rinnovati.
  - Aggiornate 2 frasi non più allineate: `Avvisi di arrivo bus` → `Avvisi di arrivo alla fermata` (coerente con `SettingsSections.kt:695,731`) e `seguono sia lo stile **Material Expressive** sia **Liquid Glass** (chiaro o scuro)` → `seguono lo stile **Liquid Glass** o **Material Expressive** (chiaro o scuro)` (coerente con il resto del README).
  - Non toccati immagini, sezione privacy, fonti dati, note legali e licenza.
- **Test aggiunti:** nessuno (solo documentazione); eseguito `./gradlew :app:testDebugUnitTest :app:assembleDebug` (`BUILD SUCCESSFUL`).
- **Verificato / non verificato:** verificato `git diff README.md` e la coerenza dei contenuti con `docs/NOTE_RILASCIO_1.2.0.md` e `SettingsSections.kt` (nessun riferimento a disegno del percorso delle deviazioni, classi, protocolli, URL o promesse); nessuna verifica su dispositivo necessaria.
- **Dubbi / note:** tutti i 7 compiti (1, 7, 4, 5, 3, 2, 6) risultano completati sul branch `chore/v1.1.1-rifiniture`, pronto per la revisione dell'altro agente.
