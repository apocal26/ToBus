# Fonti dati ed endpoint esterni di ToBus

Questo documento elenca tutte le fonti dati, API, stream e servizi di mappe contattati dall'app **ToBus**, il file sorgente corrispondente, la natura dell'endpoint e il comportamento in caso di errore o offline.

> **Nota**: questa mappatura descrive lo stato attuale del codice senza alterare il funzionamento dei feed. Eventuali revisioni o sostituzioni delle fonti saranno valutate separatamente.

---

## 1. Dati di trasporto (GTFS, GTFS-RT, Orari, Stream Live)

| Servizio / URL | Utilizzato in | Tipo di fonte | Uso in app | Stato legale / Note d'uso | Offline / Errore |
|---|---|---|---|---|---|
| `https://www.gtt.to.it/open_data/gtt_gtfs.zip` | `GttStaticRouteStore.kt` | Ufficiale (GTT S.p.A.) | Catalogo linee, fermate, tracciati e orari programmati | Open Data GTT (attribuzione richiesta, uso non commerciale secondo licenza GTT) | Usa cache GTFS locale su disco se presente |
| `https://proxy.busone.app/gtt/gtfs.zip` | `GttStaticRouteStore.kt` | Terza parte (BusOne Proxy) | Mirror di fallback per il pacchetto GTFS statico (invia `X-BusOne-Client` e `X-BusOne-Use: nonprofit`) | Servizio di terze parti, nessun accordo formale esplicito | Fallback automatico dopo GTT ufficiale o uso cache locale |
| `https://percorsieorari.gtt.to.it/das_gtfsrt/vehicle_position.aspx` | `GttRealtimeHttpFeeds.kt` | Ufficiale (GTT S.p.A.) | Posizioni live mezzi (Protobuf GTFS-RT) | Feed pubblico GTT | Fallback su MaTO / BusOne e grace cache breve |
| `https://percorsieorari.gtt.to.it/das_gtfsrt/trip_update.aspx` / `trip_updates.aspx` | `GttRealtimeHttpFeeds.kt` | Ufficiale (GTT S.p.A.) | Ritardi e anticipi corsa (TripUpdates GTFS-RT) | Feed pubblico GTT | Fallback su proxy / orario statico GTFS |
| `https://percorsieorari.gtt.to.it/das_gtfsrt/alerts.aspx` | `GttRealtimeHttpFeeds.kt` | Ufficiale (GTT S.p.A.) | Avvisi di servizio e deviazioni GTT (ServiceAlerts) | Feed pubblico GTT | Gli avvisi iniziati da oltre 10-14 giorni ma ancora in vigore (al massimo un anno) compaiono solo per la linea selezionata, in una sezione richiudibile, mai in badge, notifiche o widget. Mantiene la cache locale degli ultimi avvisi; il proxy BusOne per gli avvisi risponde 404 al 24/12/2026 |
| `https://proxy.busone.app/gtt/gtfs-rt/{vehicle-positions,trip-updates,service-alerts}.pb` | `GttRealtimeHttpFeeds.kt` | Terza parte (BusOne Proxy) | Mirror/ridondanza GTFS-RT (invia `X-BusOne-Client` e `X-BusOne-Use: nonprofit`) | Servizio proxy di terze parti (uso non commerciale) | Saltato se non raggiungibile; restano attivi GTT/MaTO |
| `wss://mapi.5t.torino.it[:443]/scre` | `MatoMqttLiveClient.kt`, `MatoMqttCodec.kt`, `MatoMqttSocketAndSubscriptions.kt` | Terza parte / Portale pubblico 5T (MaTO) | Stream WebSocket MQTT in tempo reale (posizioni bus al secondo) | Endpoint pubblico non documentato per app terze; usa `Origin: https://mato.muoversiatorino.it` e `User-Agent` browser mobile | Riconnessione con backoff o fallback automatico su polling GTFS-RT |
| `https://plan.muoversiatorino.it/otp/routers/mato/index/graphql` | `GttRealtimeHttpFeeds.kt`, `GttMatoGraphQlClient.kt`, `GttStopArrivalsParser.kt` | Terza parte / Portale pubblico 5T (MaTO) | Prima scelta per tabellone arrivi e catalogo linee GraphQL OTP. Non espone `vehiclePositions` e comprende altri gestori piemontesi: non è usato per le geometrie | Endpoint pubblico del portale MaTO (nessuna API key; non ufficiale; invia `Origin: https://mato.muoversiatorino.it`). Unico funzionante al 24/12/2026 | Fallback su `mato.*`, GTFS statico e GTT Palina |
| `https://mato.muoversiatorino.it/otp/{gtfs/v1,routers/mato/index/graphql,routers/default/index/graphql}`, `https://plan.muoversiatorino.it/otp/gtfs/v1` | `GttRealtimeHttpFeeds.kt`, `GttMatoGraphQlClient.kt`, `GttStopArrivalsParser.kt`, `GttRouteGeometryService.kt` | Terza parte / Portale pubblico 5T (MaTO) | Riserva per arrivi e catalogo; posizioni live (`vehiclePositions`) e geometrie percorsi | Al 24/12/2026 `mato.*` risponde 403 e `plan.*/otp/gtfs/v1` 503 | Pausa condivisa (`MatoEndpointHealth.kt`): 30 minuti dopo 401/403/404/405/410, 5 minuti dopo 429/502/503/504. Fallback su GTFS statico, Overpass OSM e GTT Palina |
| `https://www.gtt.to.it/cms/index.php?option=com_gtt&task=palina.getTransitiOld...` | `GttStopArrivalsParser.kt` | Portale web GTT | Tabellone passaggi alla palina (`PassaggiRT` / `Passaggi`) | Endpoint interno del sito web GTT (usa `Referer: https://www.gtt.to.it/cms/percorari/arrivi`) | Fallback su GraphQL MaTO, GTFS statico e stima GPS locale |

**Numero della fermata.** Palina GTT e MaTO (`gtt:<numero>`) usano il codice stampato sulla palina (`stop_code`), mai lo `stop_id` del GTFS: lo stesso numero come ID indica un'altra fermata. Verificato il 24/12/2026 su 120 fermate: 120 corrette per codice, nessuna per ID.

**Direzione di una fermata.** Se la fermata è sul percorso caricato vale la direzione di quel percorso. Se manca (variante), la sola vicinanza inganna: di solito il palo più vicino è quello sul lato opposto della strada. La direzione si accetta solo se la fermata sta a destra del senso di marcia, altrimenti resta sconosciuta. Verificato sul GTFS del 24/12/2026, 13.978 coppie fermata-linea: errori da 486 a 22.

**Corse programmate senza mezzi in circolazione.** Se una linea non ha nessun mezzo live in città, le sue corse entro 15 minuti sono nascoste come probabili fantasmi. La regola vale solo per le linee che pubblicano posizioni: molte (40, 70, 41, 1510 e altre) non lo fanno mai, e le loro corse sparivano poco prima del passaggio. L'app impara quali linee sono tracciate dal feed (`LiveTrackedLines.kt`, memoria di 14 giorni); per le altre mostra l'orario ufficiale GTT, sempre come "Stimato". Misura del 24/12/2026, ore 14:50-15:30, 80 rilevazioni: 34 linee con corse in corso e mai un mezzo; linee tracciate rimaste senza mezzi in 4 casi su 6161. Limite: per le linee non tracciate nessuna fonte conferma che la corsa sia davvero partita.

Gli avvisi di arrivo seguono solo mezzi con posizione dal vivo: su queste linee non possono partire. L'editor e l'avviso rapido lo dicono prima (`looksWithoutLivePositions`), e un avviso rapido che finisce non afferma più che "la linea è senza mezzi in servizio". L'avvertimento compare solo se il registro conosce almeno 40 linee, per non accusare linee semplicemente ferme (di notte o appena installata l'app).

**Nome mostrato e codice della linea.** I feed chiamano ST1 e ST2 le linee che paline e tabelle indicano come STAR 1 e STAR 2. L'app mostra sempre il nome per esteso (`lineDisplayName`) e la ricerca accetta entrambi, ma chiavi, preferiti, widget, avvisi e backup restano sul codice del feed. Ogni nuovo testo che mostra una linea deve passare da `lineDisplayName`.

**Ora di Torino.** Orari di palina, tabellone, fasce degli avvisi, widget e date delle comunicazioni sono sempre in ora di Torino (`TurinTime.kt`), anche con il telefono su un altro fuso. Solo log e diagnostica seguono il telefono.

**Avvisi di arrivo solo dal vivo.** Scelta di prodotto: gli avvisi non ripiegano sull'orario programmato nelle linee senza posizione. Se il mezzo seguito smette di trasmettere per 110 secondi a più di 380 m dalla fermata, l'avviso continua a cercare fino alla fine della fascia: di solito il mezzo non è ancora passato (in 110-150 secondi il 60% di quelli in movimento percorre meno di 500 m, feed GTT del 24/12/2026). Sotto i 380 m il silenzio porta invece all'annuncio "in arrivo", ma solo quando l'ultima stima dal vivo lo avrebbe fatto scattare (tra 35 e 110 secondi): 96 interruzioni su 121 oltre i 35 secondi finiscono entro un minuto.

**Regola per gli arrivi in fermata.** Se la palina GTT dà passaggi in tempo reale per una linea, per quella linea gli arrivi live di MaTO sono ignorati: prevedono gli stessi mezzi a distanza di minuti e senza matricola, quindi comparirebbero come mezzi in più (fermata 40, linea 33, 24/12/2026 ore 14:50: 6 arrivi live invece di 3). MaTO è usato per intero se la palina non risponde e completa le linee per cui la palina non ha passaggi in tempo reale.

---

## 2. Mappe, Geometrie e Sfondo Cartografico

| Servizio / URL | Utilizzato in | Tipo di fonte | Uso in app | Licenza / Attribuzione | Offline / Errore |
|---|---|---|---|---|---|
| `https://tiles.openfreemap.org/planet` & `.../fonts/{fontstack}/{range}.pbf` | `TurinVectorStyleBuilder.kt` | Servizio pubblico OpenFreeMap | Tile vettoriali OpenMapTiles e glyph per mappa interattiva MapLibre | OpenFreeMap / OpenMapTiles / © OpenStreetMap contributors (ODbL) | Tile già caricate restano in cache MapLibre; overlay linee/bus restano visibili |
| `https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/...` (e `services.arcgisonline.com`) | `TurinVectorStyleBuilder.kt`, `MapTileManager.kt` | Servizio Esri ArcGIS Online | Livello mappa Satellite (in app e widget) | Esri Terms of Use · `Tiles © Esri` | Fallback su tile grigie/vuote senza crash |
| `https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_{Dark,Light}_Gray_Base/...` (e `services.arcgisonline.com`) | `MapTileManager.kt` | Servizio Esri ArcGIS Online | Sfondo raster ad alta leggibilità per i widget Home (`Scuro`, `Chiaro`) | Esri Terms of Use · `Tiles © Esri` | Fallback su OSM Voyager/Standard o griglia neutra |
| `https://tile.openstreetmap.org/{z}/{x}/{y}.png` & `https://{sub}.tile.openstreetmap.fr/osmfr/{z}/{x}/{y}.png` | `MapTileManager.kt` | OpenStreetMap / OSM France | Sfondo raster widget (`Classico` / Voyager) e fallback widget | © OpenStreetMap contributors (ODbL); rispettare Tile Usage Policy | Cache locale su disco dei tile widget |
| `app/src/main/assets/gtt_depots_osm_bundled.json` | `GttDepotGeometryService.kt` | Dati statici integrati (estratti da OpenStreetMap) | Tutti i 7/7 depositi principali GTT di Torino + `Sassi` (8 poligoni verificati: `Gerbido`, `San Paolo`, `Venaria`, `Tortona`, `Nizza`, `Novara`, `Fiochetto`, `Sassi`) caricati a 0 ms senza traffico di rete | © OpenStreetMap contributors (ODbL) | Sempre disponibile offline; aggiornabile manualmente via Overpass/Nominatim |
| `https://overpass-api.de/api/interpreter`, `https://maps.vk.com/osm/tools/overpass/api/interpreter` | `GttRealtimeHttpFeeds.kt` (`GttDepotGeometryService.kt`, `GttRouteGeometryService.kt`) | Istanze pubbliche Overpass OSM | Fallback tracciati e refresh manuale depositi GTT (non chiamato automaticamente al primo avvio grazie al file integrato) | © OpenStreetMap contributors (ODbL); `User-Agent` con email di contatto | Fallback su poligoni integrati, Nominatim OSM o cache su disco |
| `https://nominatim.openstreetmap.org/{search,reverse}` | `GttDepotGeometryService.kt` | Servizio pubblico Nominatim OSM | Fallback ricerca/reverse lookup durante eventuale refresh manuale depositi GTT (spaziatura ≥ 1.050 ms tra richieste, stop su HTTP 403/429) | © OpenStreetMap contributors (ODbL); soggetto a Nominatim Usage Policy (`User-Agent` con contatto) | Poligoni integrati in app, cache su disco o coordinate seed di fallback |

**Credito sui widget mappa.** Le mappe dei widget mostrano una riga di testo in basso a destra (`WidgetMapCredit.kt`), volutamente minima: 7 dp, senza riquadro e indipendente dalla dimensione dei caratteri di sistema. Se cambiano i server in `MapTileManager.kt`, aggiornare anche il testo.

---

## 3. Rete di servizio e aggiornamenti app

| Servizio / URL | Utilizzato in | Tipo di fonte | Uso in app | Note | Offline / Errore |
|---|---|---|---|---|---|
| `https://connectivitycheck.gstatic.com/generate_204`, `https://clients3.google.com/generate_204` | `GttServiceOutageDetector.kt` | Google Connectivity Check | Verifica se l'assenza di mezzi dipende da rete assente del dispositivo o da un disservizio GTT | Nessun dato utente inviato (`GET /generate_204`) | Segnala assenza connettività invece di falso outage GTT |
| `https://api.github.com/repos/{owner}/{repo}/releases?per_page=20` (fallback `/releases/latest`) | `AppUpdateChecker.kt` | GitHub REST API | Controllo opzionale nuove release stabili o beta (max 1 volta ogni 24h o su richiesta manuale) | Solo lettura release pubbliche | Ignora silenziosamente se offline o rate-limitato |
| `https://github.com/...`, `https://objects.githubusercontent.com/...`, `https://release-assets.githubusercontent.com/...` | `AppUpdateChecker.kt`, `AppUpdateDownloader.kt` | GitHub Releases CDN | Download in-app dell'APK (solo se avviato dall'utente), con verifica intera catena redirect HTTPS, dimensione attesa, header ZIP/APK (`PK\x03\x04`), `packageName`, blocco downgrade (`versionCode`) e firma certificato SHA-256 | Avvia il normale installer di sistema tramite `FileProvider` (cache `apk_updates/`) | Mostra errore esplicito e ripulisce file temporanei `.part` / `.verify.apk` |
