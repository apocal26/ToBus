# Fonti dati ed endpoint esterni di ToBus

Questo documento elenca tutte le fonti dati, API, stream e servizi di mappe contattati dall'app **ToBus**, il file sorgente corrispondente, la natura dell'endpoint e il comportamento in caso di errore o offline.

> **Nota**: questa mappatura descrive lo stato attuale del codice senza alterare il funzionamento dei feed. Eventuali revisioni o sostituzioni delle fonti saranno valutate separatamente.

---

## 1. Dati di trasporto (GTFS, GTFS-RT, Orari, Stream Live)

| Servizio / URL | Utilizzato in | Tipo di fonte | Uso in app | Stato legale / Note d'uso | Offline / Errore |
|---|---|---|---|---|---|
| `https://www.gtt.to.it/open_data/gtt_gtfs.zip` | `GttStaticRouteStore.kt` | Ufficiale (GTT S.p.A.) | Catalogo linee, fermate, tracciati e orari programmati | Open Data GTT (attribuzione richiesta, uso non commerciale secondo licenza GTT) | Usa cache GTFS locale su disco se presente |
| `https://proxy.busone.app/gtt/gtfs.zip` | `GttStaticRouteStore.kt` | Terza parte (BusOne Proxy) | Mirror primario per il pacchetto GTFS statico | Servizio di terze parti, nessun accordo formale esplicito | Fallback automatico su GTT ufficiale o cache locale |
| `https://percorsieorari.gtt.to.it/das_gtfsrt/vehicle_position.aspx` | `GttRealtimeRepository.kt` | Ufficiale (GTT S.p.A.) | Posizioni live mezzi (Protobuf GTFS-RT) | Feed pubblico GTT | Fallback su MaTO / BusOne e grace cache breve |
| `https://percorsieorari.gtt.to.it/das_gtfsrt/trip_update.aspx` / `trip_updates.aspx` | `GttRealtimeRepository.kt` | Ufficiale (GTT S.p.A.) | Ritardi e anticipi corsa (TripUpdates GTFS-RT) | Feed pubblico GTT | Fallback su proxy / orario statico GTFS |
| `https://percorsieorari.gtt.to.it/das_gtfsrt/alerts.aspx` | `GttRealtimeRepository.kt` | Ufficiale (GTT S.p.A.) | Avvisi di servizio e deviazioni GTT (ServiceAlerts) | Feed pubblico GTT | Mantiene cache locale degli ultimi avvisi |
| `https://proxy.busone.app/gtt/gtfs-rt/{vehicle-positions,trip-updates,service-alerts}.pb` | `GttRealtimeRepository.kt` | Terza parte (BusOne Proxy) | Mirror/ridondanza GTFS-RT (posizioni, ritardi, avvisi) | Servizio proxy di terze parti | Saltato se non raggiungibile; restano attivi GTT/MaTO |
| `wss://mapi.5t.torino.it[:443]/scre` | `MatoMqttLiveClient.kt` | Terza parte / Portale pubblico 5T (MaTO) | Stream WebSocket MQTT in tempo reale (posizioni bus al secondo) | Endpoint pubblico del portale Muoversi a Torino (non documentato per app terze; usa `Origin: https://mato.muoversiatorino.it`) | Riconnessione con backoff o fallback automatico su polling GTFS-RT |
| `https://mato.muoversiatorino.it/...`, `https://plan.muoversiatorino.it/...`, `https://map.5t.torino.it/...` (OTP GraphQL) | `GttMatoGraphQlClient.kt`, `GttStopArrivalsParser.kt`, `GttRouteGeometryService.kt`, `GttRealtimeRepository.kt` | Terza parte / Portale pubblico 5T (MaTO) | Geometrie percorsi, fermate e tabellone arrivi GraphQL OTP | Endpoint pubblico del portale MaTO (nessuna API key; non ufficiale) | Fallback su GTFS statico, Overpass OSM e GTT Palina |
| `https://www.gtt.to.it/cms/index.php?option=com_gtt&task=palina.getTransitiOld...` | `GttStopArrivalsParser.kt` | Portale web GTT | Tabellone passaggi alla palina (`PassaggiRT` / `Passaggi`) | Endpoint interno del sito web GTT (usa `Referer: https://www.gtt.to.it/cms/percorari/arrivi`) | Fallback su GraphQL MaTO, GTFS statico e stima GPS locale |

---

## 2. Mappe, Geometrie e Sfondo Cartografico

| Servizio / URL | Utilizzato in | Tipo di fonte | Uso in app | Licenza / Attribuzione | Offline / Errore |
|---|---|---|---|---|---|
| `https://tiles.openfreemap.org/planet` & `.../fonts/{fontstack}/{range}.pbf` | `TurinVectorStyleBuilder.kt` | Servizio pubblico OpenFreeMap | Tile vettoriali OpenMapTiles e glyph per mappa interattiva MapLibre | OpenFreeMap / OpenMapTiles / © OpenStreetMap contributors (ODbL) | Tile già caricate restano in cache MapLibre; overlay linee/bus restano visibili |
| `https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/...` (e `services.arcgisonline.com`) | `TurinVectorStyleBuilder.kt`, `MapTileManager.kt` | Servizio Esri ArcGIS Online | Livello mappa Satellite (in app e widget) | Esri Terms of Use · `Tiles © Esri` | Fallback su tile grigie/vuote senza crash |
| `https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_{Dark,Light}_Gray_Base/...` | `MapTileManager.kt` | Servizio Esri ArcGIS Online | Sfondo raster ad alta leggibilità per i widget Home (`Scuro`, `Chiaro`) | Esri Terms of Use · `Tiles © Esri` | Fallback su OSM Voyager/Standard o griglia neutra |
| `https://tile.openstreetmap.org/{z}/{x}/{y}.png` & `https://{sub}.tile.openstreetmap.fr/osmfr/{z}/{x}/{y}.png` | `MapTileManager.kt` | OpenStreetMap / OSM France | Sfondo raster widget (`Classico` / Voyager) e fallback widget | © OpenStreetMap contributors (ODbL); rispettare Tile Usage Policy | Cache locale su disco dei tile widget |
| `https://overpass-api.de/api/interpreter`, `https://overpass.private.coffee/api/interpreter`, `https://maps.mail.ru/osm/tools/overpass/api/interpreter` | `GttRealtimeRepository.kt` (passati a `GttDepotGeometryService.kt`) | Istanze pubbliche Overpass OSM | Poligoni dei depositi GTT a Torino (cache persistente su disco) | © OpenStreetMap contributors (ODbL) | Cache su disco o poligoni di fallback predefiniti |

---

## 3. Rete di servizio e aggiornamenti app

| Servizio / URL | Utilizzato in | Tipo di fonte | Uso in app | Note | Offline / Errore |
|---|---|---|---|---|---|
| `https://connectivitycheck.gstatic.com/generate_204`, `https://clients3.google.com/generate_204` | `GttServiceOutageDetector.kt` | Google Connectivity Check | Verifica se l'assenza di mezzi dipende da rete assente del dispositivo o da un disservizio GTT | Nessun dato utente inviato (`GET /generate_204`) | Segnala assenza connettività invece di falso outage GTT |
| `https://api.github.com/repos/{owner}/{repo}/releases/latest` | `AppUpdateChecker.kt` | GitHub REST API | Controllo opzionale nuove release (max 1 volta ogni 24h o su richiesta manuale) | Solo lettura release pubbliche | Ignora silenziosamente se offline |
| `https://github.com/...`, `https://objects.githubusercontent.com/...`, `https://release-assets.githubusercontent.com/...` | `AppUpdateChecker.kt`, `AppUpdateDownloader.kt` | GitHub Releases CDN | Download in-app dell'APK (solo se avviato dall'utente), con verifica host HTTPS e magic bytes ZIP/APK | Avvia il normale installer di sistema tramite `FileProvider` | Mostra errore esplicito e ripulisce file parziali `.part` |
