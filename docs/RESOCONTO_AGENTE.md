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
