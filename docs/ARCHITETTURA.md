# Architettura di ToBus

Un solo modulo Android (`app`), con sorgenti in `app/src/main/java/com/tobus/` e varianti Google Play in `app/src/play/` (`-PtobusStore=play`). Tutti i percorsi sotto partono da `app/src/main/java/com/tobus/`. Per le regole sui feed e i casi reali leggi `docs/DATA_SOURCES.md`; per le deviazioni disegnate leggi `docs/DEVIAZIONI.md`.

## Per cambiare X, vai in Y

| Se devi cambiare... | Cartella e file principali |
|---|---|
| Avvio, Activity, scorciatoie e barra | `ToBusApplication.kt`, `MainActivity.kt`, `app/ToBusAppChrome.kt`, `launcher/AppShortcutsManager.kt` |
| Stato UI, polling, cambio linea e coordinatori | `ui/state/ToBusViewModel.kt`, `ui/state/ToBusUiState.kt`, `ui/state/ToBusViewModelLiveSync.kt`, `ui/state/ToBusViewModelSettings.kt`, `ui/state/StopFocusCoordinator.kt`, `ui/state/AlertNotificationsCoordinator.kt`, `ui/state/MapLocationController.kt`, `ui/state/AppUpdateCoordinator.kt`, `ui/state/WidgetPreviewCoordinator.kt` |
| Feed live GTFS-RT/BusOne e MaTO MQTT/GraphQL | `data/realtime/GttRealtimeRepository.kt`, `data/realtime/GttRealtimeRepositoryFetchLive.kt`, `data/realtime/GttRealtimeRepositoryDiagnostics.kt`, `data/realtime/MatoLiveOverlay.kt`, `data/realtime/feeds/GttRealtimeHttpFeeds.kt`, `data/realtime/gtfsrt/GtfsRtProtobufParser.kt`, `data/realtime/mato/MatoMqttLiveClient.kt`, `data/realtime/mato/MatoMqttCodec.kt`, `data/realtime/mato/MatoMqttSocketAndSubscriptions.kt`, `data/realtime/mato/GttMatoGraphQlClient.kt`, `data/realtime/mato/MatoEndpointHealth.kt` |
| Fusione fonti, cinematica, salute e filtro mappa | `data/realtime/merge/GttVehicleMergeEngine.kt`, `data/realtime/merge/GttVehicleMergeKinematics.kt`, `data/realtime/merge/GttMovementTracker.kt`, `data/realtime/health/SourceHealthTracker.kt`, `data/realtime/health/GttServiceOutageDetector.kt`, `data/realtime/cache/GttRepositoryDiskCache.kt`, `data/realtime/VehiclesOnMap.kt` |
| Arrivi alla fermata (palina, MaTO, riconciliazione) | `data/arrivals/GttStopArrivalsCoordinator.kt`, `data/arrivals/GttStopArrivalsParser.kt`, `data/arrivals/GttStopArrivalsReconciler.kt`, `data/arrivals/LastPalinaBoards.kt`, `data/arrivals/LiveTrackedLines.kt` |
| Orari GTFS, ricerca fermate, percorsi e depositi | `data/timetable/GttStaticRouteStore.kt`, `data/timetable/GtfsStaticScheduleAndSearch.kt`, `data/timetable/GtfsStaticStopTimetableExtractor.kt`, `data/routes/GttRouteGeometryService.kt`, `data/depots/GttDepotGeometryService.kt` |
| Modelli di dominio, regole flotta e deviazioni | `data/model/transit/TransitModels.kt`, `data/model/fleet/GttFleetAnalyzer.kt`, `data/model/fleet/GttFleetPhantomFilter.kt`, `data/model/fleet/RoutePassMatcher.kt`, `data/model/settings/WidgetAndSettingsModels.kt`, `data/model/servicealerts/ServiceAlertModels.kt`, `data/model/arrivalalerts/StopArrivalAlertModels.kt`, `data/model/detours/DrawnDetour.kt`, `data/model/detours/DetoursDrivenNoMore.kt`, `data/remote/DetourFeed.kt` |
| Preferenze, backup, kill-switch fonti, avvisi ToBus | `data/preferences/ToBusPreferences.kt`, `data/preferences/ToBusConfigBackupCodec.kt`, `data/remote/SourceSwitch.kt`, `data/remote/AppNotice.kt`, `data/remote/AppIdentity.kt`, `data/remote/NetworkReturnWatcher.kt` |
| Aggiornamenti in-app e diagnostica crash | `data/update/AppUpdateChecker.kt`, `data/update/AppUpdateDownloader.kt`, `data/diagnostics/CrashDiagnosticsStore.kt`, `data/diagnostics/ToBusDiagnosticsLog.kt` |
| Ora di Torino, nomi linee, lingua | `core/TurinTime.kt`, `core/LineDisplayName.kt`, `core/AppLocale.kt` |
| Mappa interattiva, MapLibre e sfondo cartografico | `ui/map/MapScreen.kt`, `ui/map/DynamicIslandBottomHost.kt`, `ui/map/PassingLines.kt`, `ui/map/maplibre/InteractiveTurinMap.kt`, `ui/map/maplibre/TurinVectorStyleBuilder.kt`, `ui/map/maplibre/DetourMapLayers.kt`, `ui/map/maplibre/MapLibreSatelliteClouds.kt`, `map/MapTileManager.kt`, `map/TransitMapBitmapRenderer.kt`, `map/PiedmontOrthophoto.kt`, `map/VectorTile.kt`, `map/PlainMapPainter.kt` |
| Linee, ricerca fermate, schede e orari | `ui/linepicker/LinePickerSheet.kt`, `ui/stopsearch/StopSearchCards.kt`, `ui/stopcard/StopArrivalsInspectorCard.kt`, `ui/timetable/StopLineTimetableDialog.kt`, `ui/vehiclecard/VehicleCard.kt` |
| Avvisi GTT e avvisi di arrivo (notifiche e UI) | `notifications/StopArrivalAlertEngine.kt`, `notifications/StopArrivalLiveTrackingService.kt`, `notifications/StopArrivalAlertScheduler.kt`, `notifications/StopArrivalLiveNotifier.kt`, `notifications/FavoriteAlertsReceiver.kt`, `notifications/StopNoticeStore.kt`, `ui/arrivalalerts/StopArrivalAlertsScreen.kt`, `ui/arrivalalerts/QuickOneShotAlertDialog.kt`, `ui/arrivalalerts/StopArrivalAlertEditorSheet.kt`, `ui/servicealerts/MapAlertsDialog.kt`, `ui/servicealerts/TimetableServiceNotice.kt` |
| Widget Home e anteprime | `widget/BusMapWidgetProvider.kt`, `widget/BusMapWidgetUpdater.kt`, `widget/StopArrivalsWidgetProvider.kt`, `widget/FavoriteAlertsWidgetProvider.kt`, `widget/WidgetMiniatures.kt`, `widget/WidgetMapCredit.kt`, `ui/widgetconfig/WidgetStudioPreviews.kt` |
| Impostazioni, primo avvio, update UI e debug | `ui/settings/SettingsScreen.kt`, `ui/settings/SettingsSections.kt`, `ui/onboarding/ToBusOnboardingScreen.kt`, `ui/update/UpdateAvailableDialog.kt`, `ui/update/AppNoticeUi.kt`, `ui/debug/HiddenDebugMenuDialog.kt` |
| Stili `LIQUID_GLASS` e `MATERIAL_EXPRESSIVE` | `ui/glass/GlassDesignSystem.kt`, `ui/glass/DynamicIslandMorph.kt`, `ui/expressive/MaterialExpressiveComponents.kt`, `ui/theme/Theme.kt`, `ui/icons/ToBusIcons.kt`, `ui/foundation/`, `ui/illustration/` |

## Il viaggio di un dato, dalla fonte allo schermo

### Mezzi sulla mappa
1. **Rete e interruttori:** tutte le richieste OkHttp passano da `data/remote/SourceSwitch.kt`, che blocca le fonti spente in `config/sources.json` senza cambiare i chiamanti. `data/remote/NetworkReturnWatcher.kt` rilancia subito il refresh al ritorno della connessione.
2. **Raccolta:** `GttRealtimeRepositoryFetchLive.fetchLiveVehiclesImpl` interroga in parallelo `GttRealtimeHttpFeeds` (GTFS-RT GTT e BusOne Proxy) e `GttMatoGraphQlClient`, e legge lo stream WebSocket di `MatoMqttLiveClient`.
3. **Salute, fusione e movimento:** `SourceHealthTracker` e `GttServiceOutageDetector` rilevano feed congelati o guasti; `GttVehicleMergeEngine` e `GttVehicleMergeKinematics` fondono le fonti e bloccano salti impossibili; `GttMovementTracker` arricchisce ritardi, direzione in movimento e depositi (`GttDepotGeometryService`, `GttFleetAnalyzer`).
4. **Cache e filtro finale:** `GttRepositoryDiskCache` salva le cache compatte (`active_lines_v1.tsv`, `vehicle_movement_state_v1.json`, `widget_line_vehicles_v1.json`). `LiveFeedSnapshot.vehiclesOnMap` (`data/realtime/VehiclesOnMap.kt`) applica il filtro finale su fantasmi e mezzi inattivi (stesso passo eseguito dalle prove in `ToBus-Tools`).
5. **UI e mappa:** `ToBusViewModelLiveSync` aggiorna `_uiState` (`ToBusUiState`) e `_linePickerState` (`LinePickerUiState`), mentre `GttRouteGeometryService` carica i tracciati da `GttStaticRouteStore` (ripiego Overpass OSM escluso su Play). `MapScreen` alimenta `InteractiveTurinMap`, `DynamicIslandBottomHost` e `VehicleCard`. Le deviazioni seguono `DetourFeed` → `DetoursDrivenNoMore` → `DetourMapLayers`.

### Arrivi alla fermata e orari
1. `StopFocusCoordinator` interroga `GttStopArrivalsCoordinator`, che unisce Palina GTT (con memoria breve di 2 minuti in `LastPalinaBoards`), MaTO GraphQL, `TripUpdates` e orario statico `GtfsStaticScheduleAndSearch`.
2. `GttStopArrivalsReconciler` abbina i passaggi ai mezzi reali lungo la polilinea (`RoutePassMatcher`), nasconde le corse senza mezzi solo sulle linee tracciate (`LiveTrackedLines`) e mantiene separati `Live` e `Stimato`.
3. `StopArrivalsInspectorCard` disegna la scheda; il tabellone di giornata in `StopLineTimetableDialog` legge direttamente `GtfsStaticStopTimetableExtractor`.

### Notifiche e widget
- **Avvisi di arrivo:** `StopArrivalAlertScheduler` sveglia `StopArrivalAlertEngine`, che segue solo mezzi GPS dal vivo e avvia `StopArrivalLiveTrackingService` (con un proprio `MatoMqttLiveClient` dedicato) e `StopArrivalLiveNotifier` finché il mezzo passa.
- **Avvisi preferite:** `FavoriteAlertsReceiver` (con backup JobScheduler) controlla in background gli avvisi GTT e aggiorna `FavoriteAlertsWidgetProvider`.
- **Widget Home:** `BusMapWidgetProvider` (`BusMapWidgetUpdater` + `TransitMapBitmapRenderer` + `MapTileManager` / `PlainMapPainter` / `PiedmontOrthophoto`), `StopArrivalsWidgetProvider` (con `StopNoticeStore`) e `FavoriteAlertsWidgetProvider` condividono le miniature disegnate da `WidgetMiniatures`.

## Chi possiede quale stato

- **`data/preferences/ToBusPreferences.kt` (singleton):** unico proprietario delle `SharedPreferences`. Separa `tobus_torino_prefs` (impostazioni, preferite, avvisi, esportabili via `ToBusConfigBackupCodec`) da `tobus_device_local_prefs` (ultima posizione, configurazione dei singoli widget, avvisi ToBus chiusi, mai inclusi nei backup).
- **`data/realtime/GttRealtimeRepository.kt` (singleton):** possiede i client OkHttp, `matoMqttClient`, `staticRouteStore`, `routeGeometryService`, `depotGeometryService`, `movementTracker`, `sourceHealthTracker`, `outageDetector`, `kinematicTracker`, `verifiedDropoutGraceCache` e `pipelineLock` (la consegna del polling è serializzata su `pipelineLock`).
- **`ui/state/ToBusViewModel.kt`:** unico proprietario di `_uiState` (`ToBusUiState`), `_linePickerState` (`LinePickerUiState`, separato per non ricomporre il selettore a ogni tick della mappa), `_drawnDetours` e `_updateProgress`. I coordinatori (`StopFocusCoordinator`, `AlertNotificationsCoordinator`, `MapLocationController`, `AppUpdateCoordinator`, `WidgetPreviewCoordinator`) scrivono nello stesso `_uiState`. `lineSwitchEpoch`, `routeLoadSeq` e `liveRefreshSeq` scartano le risposte di linee precedenti; `PassingLines` limita i cambi linea rapidi.
- **Stato di processo e background:** `SourceSwitch` (fonti spente e `AppNotice`), `DetourFeed` (cache `detours.json`), `AppLocale` (`overrideModeFlow`, mai `MutableState` Compose in `<clinit>`), `CrashDiagnosticsStore` (installato in `ToBusApplication`), `StopArrivalAlertEngine` e `StopArrivalLiveTrackingService` (tracce attive persistite in `ToBusPreferences`), `StopNoticeStore` (fermate sospese o spostate per widget e notifiche).

## Che cosa non si tocca

Senza permesso esplicito di chi mantiene il progetto (vedi `AGENTS.md`), restano intatti:
- **Identità Android e dati salvati:** `applicationId`, classi esposte in `AndroidManifest.xml`, nomi dei file `SharedPreferences`, chiavi e formato di preferiti/avvisi/widget/backup, canali e ID di notifiche e `JobScheduler`, etichetta interna `"GTT Ufficiale"`, `testTag` verificati dai test.
- **Sicurezza, rilascio e interruttori globali:** `main`, tag `v*`, workflow di rilascio, firma, controlli certificato/downgrade di `AppUpdateDownloader`, regole ProGuard, nuove dipendenze, `config/sources.json`, `DetourFeed.IS_ON`.
- **Contratti tecnici sensibili:** costruttore privato e campo `httpClient` di `GttRealtimeRepository` e `wsClient` di `MatoMqttLiveClient` (usati per nome da `SondaMappaTest` in `ToBus-Tools`); ordine dei `remember`/`rememberSaveable` in Compose, parametri `() -> Float` letti in fase di disegno, e filtro `PassingLines` sui gesti rapidi.
- **Regola di crescita:** una funzione nuova va in un file suo, piccolo e nella cartella del suo argomento, mai in coda a un file oltre le 700 righe.
