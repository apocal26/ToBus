<div align="center">

<img src="docs/images/app_icon.png" alt="Logo ToBus" width="92" />

# ToBus

App Android per seguire in tempo reale autobus e tram **GTT a Torino**, con mappa live, widget per la schermata Home e avvisi di arrivo in diretta.

[![Ultima Release](https://img.shields.io/github/v/release/apocal26/ToBus?label=Release&color=FBBF24&style=flat-square)](https://github.com/apocal26/ToBus/releases/latest)
[![Android](https://img.shields.io/badge/Android-7.0%2B%20(API%2024--36)-10B981?style=flat-square)](https://github.com/apocal26/ToBus/releases)
[![Lingue](https://img.shields.io/badge/Lingue-IT%20%7C%20EN-38BDF8?style=flat-square)](#dettagli-tecnici)
[![Licenza](https://img.shields.io/badge/Licenza-MIT-94A3B8?style=flat-square)](LICENSE)

[**Scarica l'ultimo APK**](https://github.com/apocal26/ToBus/releases/latest) · [**Segnala un bug o proponi un'idea**](https://github.com/apocal26/ToBus/issues/new/choose)

</div>

> **Nota sul progetto:** **ToBus** è un progetto personale realizzato tramite **AI** (generazione e sviluppo assistito da intelligenza artificiale), pensato per uso quotidiano senza pubblicità né tracciamento.
> **Non è un'app ufficiale** e **non ha alcuna affiliazione** con GTT S.p.A., 5T, Muoversi a Torino (MaTO) o il Comune di Torino. Tutti i dati sui trasporti provengono dai feed e portali pubblici esistenti.

---

## Come funziona

### Mappa vettoriale, dettaglio mezzi e passaggi in fermata

Toccando un mezzo o una fermata direttamente sulla mappa si aprono i relativi pannelli di dettaglio in tempo reale:

<div align="center">
<table>
  <tr>
    <td align="center" width="50%">
      <img src="docs/images/vehicle_live_sheet.png" alt="Scheda dettaglio vettura live" width="320" />
      <br />
      <sub><b>Dettaglio vettura</b>: mostra numero di matricola, capolinea reale, fermata attuale, stato movimento, ritardo/anticipo e le fonti dati che hanno confermato la posizione.</sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/images/stop_arrivals_sheet.png" alt="Tabellone passaggi in fermata" width="320" />
      <br />
      <sub><b>Passaggi in fermata</b>: elenca tutte le linee in transito con tempi reali (<code>Live</code> + matricola e mirino GPS quando il bus trasmette la posizione) oppure orari programmati (<code>Stimato</code>).</sub>
    </td>
  </tr>
</table>
</div>

- **Multi-fonte e anti-duplicati**: incrocia **MaTO MQTT Live**, **GTT GTFS-RT** (`VehiclePositions` / `TripUpdates`), **BusOne Proxy** e **OTP GraphQL**, unificando lo stesso veicolo tra fonti diverse ed escludendo mezzi fuori percorso o dati obsoleti (con indicazione opzionale dei mezzi fermi in deposito).
- **Navigazione rapida dalla fermata**: toccando una corsa `Live` la mappa aggancia il mezzo in diretta e il gesto **Indietro** riporta subito alla fermata con i suoi passaggi; nella stessa scheda puoi aprire la **palina esatta su Google Maps** (tramite coordinate GPS precise, senza confondere la direzione opposta) oppure attivare un **avviso rapido** per il prossimo passaggio.
- **Linee e fermate preferite**: accessibili rapidamente sia dalla barra superiore nella mappa sia dal selettore linee/fermate.
- **Avvisi di servizio GTT**: pulsante dedicato agli avvisi attivi o imminenti filtrati sulla linea selezionata.

---

### Selezione linee e ricerca fermate

Dal pannello inferiore puoi cambiare linea al volo o cercare qualsiasi fermata di Torino per nome o numero palina:

<div align="center">
<table>
  <tr>
    <td align="center" width="50%">
      <img src="docs/images/line_picker.jpg" alt="Selettore linee GTT attive e preferite" width="320" />
      <br />
      <sub><b>Selettore linee</b>: elenca tutte le linee attive con il conteggio dei mezzi live su strada, le linee preferite salvate in cima e la ricerca immediata per numero o sigla.</sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/images/search_stops.jpg" alt="Ricerca fermate per nome o palina" width="320" />
      <br />
      <sub><b>Cerca fermata</b>: per ogni risultato mostra il numero di <code>#palina</code>, la direzione principale e tutte le linee in transito, con accesso diretto ai passaggi live.</sub>
    </td>
  </tr>
</table>
</div>

---

### Avvisi di servizio GTT e notifiche intelligenti

La campanella in alto apre il pannello degli avvisi ufficiali GTT, mentre dalle impostazioni puoi scegliere per quali categorie ricevere notifiche push sulle tue linee preferite e sulla rete:

<div align="center">
<table>
  <tr>
    <td align="center" width="50%">
      <img src="docs/images/service_alerts.png" alt="Pannello Avvisi GTT con filtri e ricerca" width="320" />
      <br />
      <sub><b>Avvisi GTT</b>: filtri rapidi per linea attiva, preferite, rete GTT e tipologia (disservizi, deviazioni, avvisi, info), con ricerca testuale e validità temporale sempre visibile.</sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/images/notifications_settings.png" alt="Impostazioni Notifiche e Avvisi" width="320" />
      <br />
      <sub><b>Notifiche e Avvisi</b>: ricevi solo i nuovi avvisi delle tue linee preferite scegliendo le categorie che ti interessano, senza duplicati né segnalazioni superflue.</sub>
    </td>
  </tr>
</table>
</div>

<br />

<div align="center">

<img src="docs/images/service_alert_notification.png" alt="Notifica push Avviso Rete GTT su sciopero e servizi regolari" width="360" />

<sub><b>Notifiche push GTT in tempo reale</b>: avvisi automatici su scioperi, servizi regolari, deviazioni o disservizi della rete e delle tue linee preferite, consegnati una sola volta senza duplicati.</sub>

</div>

---

### Avvisi di arrivo bus con Live Updates

Da **Impostazioni → Notifiche e Avvisi → Avvisi di arrivo bus** puoi creare regole opzionali per farti avvisare quando sta arrivando il tuo pullman, solo nei giorni e nelle fasce orarie che ti servono:

<div align="center">

<img src="docs/images/arrival_live_update.png" alt="Notifica Live Update su schermata di blocco con barra di avanzamento GPS" width="360" />

<sub><b>Live Update su schermata di blocco (Android 16/17)</b>: mostra distanza residua, fermate mancanti, orario stimato di arrivo e il bus che avanza in tempo reale verso la fermata.</sub>

</div>

- **Regole programmate o avviso al volo**: oltre alle fasce ricorrenti configurate nelle impostazioni, puoi attivare un **avviso singolo rapido** toccando la campanella accanto a qualsiasi linea nel pop-up di una fermata.
- **Zero spam**: fuori dalle fasce orarie impostate (uguali per tutta la settimana o personalizzate giorno per giorno) l'app resta completamente dormiente senza consumare batteria né usare il GPS del telefono.
- **Solo mezzi realmente tracciati via GPS**: segue la posizione reale del bus lungo il percorso fino alla fermata, chiudendosi automaticamente all'arrivo (o con un tocco su **Ferma**).
- **Aggiornamenti rapidi a schermo spento**: attivando il permesso opzionale **Sveglie esatte** nella pagina degli avvisi, il conteggio si aggiorna ogni pochi secondi anche con app chiusa.

---

### Stili di mappa e temi colore

Dalla sezione **Aspetto e Tema** puoi personalizzare lo stile della mappa (con supporto all'icona adattiva monocromatica **Material You** sulla schermata Home) e scegliere tra **4 palette di colori** per linee, fermate e bus (applicati sia nell'app sia nei widget):

<div align="center">

<img src="docs/images/appearance_themes.jpg" alt="Impostazioni Aspetto e Tema con stili mappa e palette colori" width="360" />

<sub><b>Aspetto e Tema</b>: palette <i>Classico</i>, <i>Smeraldo</i>, <i>Corallo</i> e <i>Cobalto</i> con distinzione opzionale dei colori per direzione di marcia.</sub>

</div>

<br />

<div align="center">
<table>
  <tr>
    <td align="center" width="25%">
      <img src="docs/images/map_dark.png" alt="Mappa Scuro" width="210" />
      <br />
      <sub><b>Scuro</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/images/map_positron.png" alt="Mappa Chiaro" width="210" />
      <br />
      <sub><b>Chiaro</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/images/map_voyager.png" alt="Mappa Classico" width="210" />
      <br />
      <sub><b>Classico</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/images/map_satellite.png" alt="Mappa Satellite" width="210" />
      <br />
      <sub><b>Satellite</b></sub>
    </td>
  </tr>
</table>
</div>

---

### Widget per la schermata Home

ToBus include **quattro widget Android nativi** (`Mappa 2×2`, `Mappa 4×2`, `Fermate Live` e `Avvisi Preferite`) personalizzabili nel **Widget Studio**, sincronizzati con il tema scelto e aggiornabili con un tocco:

<div align="center">
<table>
  <tr>
    <td align="center" width="50%" valign="middle">
      <img src="docs/images/widget_map_4x2.png" alt="Widget Home Mappa 4x2" width="380" />
      <br />
      <sub><b>Widget Mappa (4×2 e 2×2)</b>: mostra la linea scelta con i mezzi in tempo reale e ridimensionamento dinamico sulle linee più affollate; puoi filtrare una singola direzione o inquadrare intorno alla tua fermata preferita / alla tua zona (1,5–4 km).</sub>
    </td>
    <td align="center" width="50%" valign="middle">
      <img src="docs/images/widget_stops_live.png" alt="Widget Home Fermate Live" width="360" />
      <br />
      <sub><b>Widget Fermate Live</b>: mostra i prossimi passaggi di tutte le linee per le tue fermate preferite, distinguendo i tempi live da quelli programmati, con selettore rapido (<code>1/3 ›</code>) tra le fermate salvate.</sub>
    </td>
  </tr>
</table>
</div>

- **Personalizzazione per singolo widget Mappa**: quando aggiungi o riconfiguri un widget Mappa sulla Home puoi scegliere in modo indipendente linea fissa, direzione singola (o entrambe) e inquadratura (tutta la linea, intorno alla tua fermata preferita o intorno a te con raggio calibrato).
- **Widget Avvisi Preferite**: riepiloga direttamente nella schermata Home gli avvisi di servizio GTT e le deviazioni attive per le tue linee preferite.

---

## Aggiornamenti e Installazione

1. Scarica l'APK più recente dalla pagina [**GitHub Releases**](https://github.com/apocal26/ToBus/releases/latest) (variante `arm64-v8a` per la maggior parte degli smartphone moderni, oppure `universal`).
2. Installa il file su Android (`Android 7.0+`, API 24–36; Live Updates nativi su Android 16+). Poiché l'APK è distribuito fuori dal Play Store (sideload), Android o Play Protect possono mostrare il normale avviso di sicurezza per le app da fonti sconosciute.
3. Le versioni successive possono essere verificate e scaricate direttamente dall'app: ToBus seleziona automaticamente il pacchetto ottimizzato per l'architettura del telefono, lo scarica in background, verifica package e integrità, apre il normale prompt di conferma di Android e lo rimuove automaticamente al termine.

---

## Dettagli tecnici

- **Linguaggio e UI:** Kotlin, Jetpack Compose (Material 3)
- **Lingue supportate:** Italiano e Inglese (adattamento automatico alla lingua del dispositivo)
- **Mappa:** MapLibre GL Native (`android-sdk-opengl`)
- **Rete e dati:** OkHttp, client MQTT WebSocket per lo stream live MaTO, parser Protobuf GTFS-RT integrato, indicizzazione locale GTFS con gestione del calendario nel fuso `Europe/Rome`
- **Notifiche e background:** `Notification.ProgressStyle` promosso per Live Updates (Android 16+), `AlarmManager` a risveglio mirato nelle sole fasce configurate, servizio foreground temporaneo `dataSync` durante il tracciamento attivo e deduplica tramite impronte SHA-256 per gli avvisi GTT
- **Backup:** configurato per salvare solo preferenze, linee, fermate preferite e regole avvisi, escludendo cache pesanti di percorsi e mappe

### Comandi di sviluppo

```bash
# Test unitari offline
gradle :app:testDebugUnitTest

# Build APK debug
gradle :app:assembleDebug

# Build APK release firmata e minificata con R8
KEYSTORE_PATH=/percorso/keystore.jks \
STORE_PASSWORD=*** \
KEY_PASSWORD=*** \
gradle :app:assembleRelease -PtobusVersionName=1.0 -PtobusVersionCode=10000000
```

Il workflow GitHub Actions esegue i test unitari, compila automaticamente gli APK release firmati (`arm64-v8a`, `armeabi-v7a` e `universal`) e verifica allineamento e firma ad ogni tag `v*`.

---

- Hai trovato un bug, una fermata con dati imprecisi o sei il titolare di una fonte dati e vuoi segnalare/richiedere la rimozione di un endpoint? [**Apri una Issue su GitHub**](https://github.com/apocal26/ToBus/issues/new/choose).

## Fonti dati e crediti

ToBus è un'app **gratuita, senza pubblicità e senza tracciamento**, realizzata per uso personale senza alcuno scopo di lucro.

- **Dati TPL e orari:** fonte dati **GTT S.p.A.** ([gtt.to.it](https://www.gtt.to.it), uso non commerciale) integrata con endpoint pubblici di **5T / Muoversi a Torino (MaTO)** e [**BusOne Proxy**](https://busone.app) (uso non commerciale · fonte originale GTT) senza affiliazione ufficiale.
- **Mappe e geodati:** **© OpenStreetMap contributors** (licenza [ODbL](https://www.openstreetmap.org/copyright)), tile vettoriali e glyph via [**OpenFreeMap**](https://openfreemap.org) / [**OpenMapTiles**](https://openmaptiles.org), immagini satellitari **Tiles © Esri**.
- **Privacy e rete:** l'app non usa SDK di analytics, pubblicità o Gemini API (`metadata.json` e `.env.example` sono solo file residui del template AI Studio). Preferiti, alert e posizione restano in locale; le sole richieste di rete dirette (che espongono l'IP di connessione) sono verso GTT, BusOne, 5T/MaTO, OpenFreeMap/OSM, Esri, Overpass e GitHub Releases (per il controllo aggiornamenti).
- **Librerie e font:** **MapLibre Native Android** (BSD-2-Clause), **OkHttp**, **Kotlin / Coroutines / Jetpack Compose** (Apache-2.0), font **Outfit**, **Plus Jakarta Sans**, **Space Grotesk** e **JetBrains Mono** (SIL OFL 1.1).
- **Dettaglio tecnico completo degli endpoint:** vedi [`docs/DATA_SOURCES.md`](docs/DATA_SOURCES.md) e la checklist di verifica sul campo in [`docs/MANUAL_TEST.md`](docs/MANUAL_TEST.md).

## Licenza

- Codice sorgente di ToBus rilasciato sotto licenza [**MIT**](LICENSE). Le fonti dati esterne e le mappe restano soggette alle rispettive licenze e condizioni dei titolari.

