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
