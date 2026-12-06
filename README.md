<div align="center">

<img src="docs/images/app_icon.png" alt="Logo ToBus" width="92" />

# ToBus

**Segui in tempo reale autobus e tram GTT a Torino**, con mappa live anti-fantasma, widget per la schermata Home e avvisi di arrivo direttamente sulla schermata di blocco.

[![Ultima Release](https://img.shields.io/github/v/release/apocal26/ToBus?label=Release&color=FBBF24&style=flat-square)](https://github.com/apocal26/ToBus/releases/latest)
[![Android](https://img.shields.io/badge/Android-7.0%2B-10B981?style=flat-square)](#come-installarla)
[![Gratis](https://img.shields.io/badge/Gratis-Zero%20Pubblicit%C3%A0-F59E0B?style=flat-square)](#privacy-fonti-dati-e-note-legali)
[![Lingue](https://img.shields.io/badge/Lingue-IT%20%7C%20EN-38BDF8?style=flat-square)](#dettagli-tecnici)
[![Licenza](https://img.shields.io/badge/Licenza-MIT-94A3B8?style=flat-square)](LICENSE)

[**Scarica l'ultimo APK**](https://github.com/apocal26/ToBus/releases/latest) · [**Come installarla**](#come-installarla) · [**Segnala un bug o proponi un'idea**](https://github.com/apocal26/ToBus/issues/new/choose)

</div>

> **Trasparenza sul progetto:** **ToBus** è un progetto personale, gratuito e open-source realizzato con sviluppo assistito da **AI**, nato per l'uso quotidiano senza pubblicità, senza account e senza tracciamento.
> **Non è un'app ufficiale** e **non ha alcuna affiliazione** con GTT S.p.A., 5T, Muoversi a Torino (MaTO) o il Comune di Torino.

---

## Cosa distingue ToBus da altre app

- **Posizioni davvero affidabili:** incrocia in automatico più fonti pubbliche in tempo reale (con aggiornamenti fino a ogni pochi secondi) e riconosce i mezzi fermi in deposito, duplicati o bloccati per evitare di aspettare in fermata a vuoto.
- **Avviso di arrivo in diretta sulla schermata di blocco:** attiva una notifica con barra GPS che segue il tuo bus fermata dopo fermata, al volo con un tocco dalla palina oppure solo nei giorni e negli orari in cui ti serve, senza consumare batteria fuori fascia.
- **Widget Home nativi e davvero utili:** mappa live configurabile per singola linea, direzione o zona, tabellone delle fermate preferite e riepilogo degli avvisi GTT, tutti sincronizzati col tuo tema.
- **Gratis, open-source e zero pubblicità:** nessun banner invasivo, nessun abbonamento, esportazione/ripristino delle tue impostazioni in locale e aggiornamenti diretti dall'app.

---

## Funzionalità principali

### Mappa live, dettaglio mezzi e passaggi in fermata

Toccando un bus o una fermata sulla mappa si aprono subito i pannelli in tempo reale:

<div align="center">
<table>
  <tr>
    <td align="center" width="50%">
      <img src="docs/images/vehicle_live_sheet.png" alt="Scheda dettaglio vettura live" width="320" />
      <br />
      <sub><b>Dettaglio vettura</b>: numero di matricola, capolinea reale, fermata attuale, stato del movimento, ritardo/anticipo e fonti che hanno confermato la posizione.</sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/images/stop_arrivals_sheet.png" alt="Tabellone passaggi in fermata" width="320" />
      <br />
      <sub><b>Passaggi in fermata</b>: tutte le linee in arrivo, distinguendo chiaramente i passaggi reali (<code>Live</code> con matricola e mirino GPS) dagli orari programmati (<code>Stimato</code>).</sub>
    </td>
  </tr>
</table>
</div>

- **Incrocio multi-fonte automatico:** unifica lo stesso veicolo tra più fonti pubbliche eliminando duplicati, mezzi fuori servizio o segnali vecchi (con indicazione opzionale dei mezzi fermi in deposito).
- **Navigazione comoda dalla fermata:** tocca un passaggio `Live` per agganciare quel bus sulla mappa e usa il gesto **Indietro** per tornare subito alla fermata; dalla stessa scheda puoi aprire la **palina esatta su Google Maps** oppure attivare un **avviso rapido** per il prossimo passaggio.
- **Preferiti sempre a portata di mano:** linee e fermate preferite accessibili con un tocco dalla barra in alto sulla mappa.

<details>
<summary>Guarda la demo</summary>

<br />

<div align="center">
<table>
  <tr>
    <td align="center" width="50%">
      <img src="docs/images/demo_live_map.gif" alt="Mappa live Linea 10 e dettaglio vetture su ToBus" width="300" />
      <br />
      <sub><b>Mappa live e dettaglio vetture</b>: mezzi aggiornati in tempo reale con stato del segnale, capolinea reale e fonti di conferma.</sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/images/demo_stop_to_bus.gif" alt="Passaggi in fermata Politecnico e aggancio bus in diretta su ToBus" width="300" />
      <br />
      <sub><b>Dalla fermata al bus in un tocco</b>: tabellone arrivi in tempo reale, aggancio diretto del mezzo sulla mappa e ritorno rapido alla fermata.</sub>
    </td>
  </tr>
</table>
</div>

</details>

---

### Selezione linee e ricerca fermate

Dal pannello in alto puoi cambiare linea al volo o cercare qualsiasi fermata di Torino per nome o numero di palina:

<div align="center">
<table>
  <tr>
    <td align="center" width="50%">
      <img src="docs/images/line_picker.jpg" alt="Selettore linee GTT attive e preferite" width="320" />
      <br />
      <sub><b>Selettore linee</b>: tutte le linee attive con il numero di mezzi su strada in quel momento, le tue preferite in cima e ricerca immediata per numero o sigla.</sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/images/search_stops.jpg" alt="Ricerca fermate per nome o palina" width="320" />
      <br />
      <sub><b>Cerca fermata</b>: mostra numero di <code>#palina</code>, direzione e tutte le linee in transito, aprendo subito il tabellone dei passaggi live.</sub>
    </td>
  </tr>
</table>
</div>

---

### Avvisi GTT e notifiche senza spam

La campanella in alto raccoglie gli avvisi di servizio GTT su scioperi, deviazioni e disservizi. Nelle impostazioni puoi scegliere quali categorie ricevere come notifica push sulle tue linee preferite e sulla rete:

<div align="center">
<table>
  <tr>
    <td align="center" width="50%">
      <img src="docs/images/service_alerts.png" alt="Pannello Avvisi GTT con filtri e ricerca" width="320" />
      <br />
      <sub><b>Avvisi GTT</b>: filtri rapidi per linea attiva, preferite, rete GTT e tipologia (disservizi, deviazioni, avvisi, info), con ricerca e date di validità sempre chiare.</sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/images/notifications_settings.png" alt="Impostazioni Notifiche e Avvisi" width="320" />
      <br />
      <sub><b>Notifiche mirate</b>: scegli quali categorie ricevere per le tue linee preferite; ogni avviso viene consegnato una sola volta, senza duplicati.</sub>
    </td>
  </tr>
</table>
</div>

<br />

<div align="center">

<img src="docs/images/service_alert_notification.png" alt="Notifica push Avviso Rete GTT su sciopero e servizi regolari" width="360" />

<sub><b>Notifiche push GTT</b>: avvisi automatici su scioperi, servizi regolari, deviazioni o disservizi della rete e delle tue linee preferite.</sub>

</div>

---

### Avvisi di arrivo bus con Live Updates

Puoi seguire l'avvicinamento del tuo bus direttamente dalla schermata di blocco in due modi:

1. **Al volo dalla fermata:** tocca la campanella accanto a qualsiasi linea nel pop-up di una fermata per attivare un avviso singolo sul prossimo bus in arrivo (funziona subito anche a schermo spento).
2. **Programmato per fascia oraria:** da **Impostazioni → Notifiche e Avvisi → Avvisi di arrivo bus** imposti i giorni e la fascia oraria in cui prendi il pullman (uguale tutta la settimana o diversa giorno per giorno).

<div align="center">

<img src="docs/images/arrival_live_update.png" alt="Notifica Live Update su schermata di blocco con barra di avanzamento GPS" width="360" />

<sub><b>Live Update su schermata di blocco (Android 16/17)</b>: distanza residua, fermate mancanti, orario stimato di arrivo e barra del bus che avanza in tempo reale.</sub>

</div>

- **Risparmio batteria reale:** fuori dalle fasce orarie impostate l'app resta completamente dormiente e non usa il GPS del telefono.
- **Solo bus davvero in arrivo:** segue la posizione GPS reale lungo il percorso e chiude la notifica da sola quando il mezzo arriva (oppure con un tocco su **Ferma**).
- **Permesso opzionale "Sveglie esatte":** per gli avvisi *programmati* che devono partire da soli a telefono in tasca e app chiusa, attivando **Sveglie esatte** dentro la pagina degli avvisi ottieni aggiornamenti fluidi ogni pochi secondi anche a schermo spento (senza quel permesso funzionano comunque, ma con aggiornamenti meno frequenti).

---

### Stili di mappa e temi colore

In **Impostazioni → Aspetto e Tema** puoi cambiare lo stile della mappa (con supporto all'icona monocromatica **Material You**) e scegliere tra **4 palette di colori** applicate sia nell'app sia nei widget:

<div align="center">

<img src="docs/images/appearance_themes.jpg" alt="Impostazioni Aspetto e Tema con stili mappa e palette colori" width="360" />

<sub><b>Aspetto e Tema</b>: palette <i>Classico</i>, <i>Smeraldo</i>, <i>Corallo</i> e <i>Cobalto</i>, con colori distinti opzionali per direzione di andata e ritorno.</sub>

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

ToBus include **3 widget Android nativi** (`Mappa 2×2`, `Fermate Live` e `Avvisi Preferite`) aggiornabili con un tocco e sincronizzati con il tema scelto:

<div align="center">
<table>
  <tr>
    <td align="center" width="50%" valign="middle">
      <img src="docs/images/widget_map_4x2.png" alt="Widget Home Mappa 4x2" width="380" />
      <br />
      <sub><b>Widget Mappa </b>: mostra la linea scelta in tempo reale; puoi mettere più widget diversi sulla Home, ognuno con la sua linea, direzione singola o doppia e inquadratura (tutta la linea, intorno a una fermata preferita o intorno a te).</sub>
    </td>
    <td align="center" width="50%" valign="middle">
      <img src="docs/images/widget_stops_live.png" alt="Widget Home Fermate Live" width="360" />
      <br />
      <sub><b>Widget Fermate Live</b>: mostra i prossimi passaggi di tutte le linee per le tue fermate preferite, distinguendo i tempi live da quelli programmati, con cambio rapido (<code>1/3 ›</code>) tra le fermate salvate.</sub>
    </td>
  </tr>
</table>
</div>

- **Widget Avvisi Preferite:** mostra direttamente sulla Home le deviazioni e gli avvisi GTT attivi per le tue linee preferite.
- **Backup portatile:** dalle impostazioni puoi esportare e reimportare in un secondo le tue preferenze, linee/fermate preferite e regole avvisi quando cambi telefono.

---

## Come installarla

ToBus è distribuita gratuitamente qui su GitHub (non è sul Play Store):

1. Apri la pagina [**GitHub Releases**](https://github.com/apocal26/ToBus/releases/latest) dal telefono o tablet.
2. Scarica l'APK **`arm64-v8a`** (va bene per quasi tutti gli smartphone Android recenti). Se il telefono è molto vecchio o dice che il pacchetto non è compatibile, scarica **`universal`**.
3. Apri il file scaricato e conferma l'installazione.
   - *Nota:* essendo un'app installata fuori dal Play Store, Android o Play Protect mostrano il normale avviso sulle "origini sconosciute". Il codice sorgente è completamente pubblico qui su GitHub e gli APK vengono compilati automaticamente tramite GitHub Actions ad ogni release per la totale trasparenza.
4. **Aggiornamenti futuri automatici:** non serve tornare su GitHub ogni volta. ToBus controlla opzionalmente le nuove versioni, scarica in app il pacchetto giusto per il tuo telefono, ne verifica l'integrità e apre la normale schermata di conferma di Android.

*Requisiti:* Android **7.0 o superiore** (Live Updates nativi su schermata di blocco su **Android 16+**).

---

## Privacy, fonti dati e note legali

ToBus è un progetto indipendente, **gratuito, senza pubblicità, senza tracciamento e senza alcuno scopo di lucro**.

### Privacy
- **Nessun account e nessun server proprietario:** linee preferite, fermate, impostazioni e regole avvisi restano esclusivamente sul tuo dispositivo (con supporto opzionale al backup di sistema Android o esportazione manuale in JSON).
- **Nessun analytics né SDK pubblicitari:** l'app non integra strumenti di profilazione o annunci.
- **Posizione GPS:** usata solo su tua richiesta per centrare la mappa o inquadrare il widget "Intorno a me"; l'ultima posizione nota resta esclusivamente in memoria locale sul dispositivo (esclusa dal backup cloud di sistema) e non viene mai inviata a server di terze parti.
- **Connessioni dirette:** per funzionare, il telefono contatta direttamente le fonti pubbliche di trasporto, mappe e GitHub Releases (esponendo solo il normale indirizzo IP di connessione verso quei servizi).

### Fonti dati e attribuzioni
- **Dati TPL e orari:** fonte dati **GTT S.p.A.** ([gtt.to.it](https://www.gtt.to.it), uso non commerciale) integrata con endpoint pubblici di **5T / Muoversi a Torino (MaTO)** e [**BusOne Proxy**](https://busone.app) (uso non commerciale con User-Agent identificativo dell'app · fonte originale GTT), senza alcuna affiliazione ufficiale.
- **Mappe e geodati:** **© OpenStreetMap contributors** (licenza [ODbL](https://www.openstreetmap.org/copyright)), tile vettoriali e glyph via [**OpenFreeMap**](https://openfreemap.org) / [**OpenMapTiles**](https://openmaptiles.org), immagini satellitari e basemap widget **Tiles © Esri**.
- **Librerie e font open-source:** **MapLibre Native Android** (BSD-2-Clause), **OkHttp**, **Kotlin / Coroutines / Jetpack Compose** (Apache-2.0), font **Outfit** (SIL OFL 1.1).
- **Mappa completa di tutti gli endpoint:** consulta [`docs/DATA_SOURCES.md`](docs/DATA_SOURCES.md).

### Disclaimer e contatti
- **Nessuna garanzia sul servizio:** i dati in tempo reale e gli orari dipendono integralmente dalle fonti esterne di trasporto e possono subire ritardi, interruzioni o imprecisioni. L'app è fornita *"così com'è"* a puro supporto informativo.
- **Segnalazioni o richieste dei titolari delle fonti:** hai trovato un bug, un dato impreciso su una fermata oppure rappresenti il titolare di una fonte dati e vuoi segnalare/richiedere la modifica o la rimozione di un endpoint? [**Apri una Issue su GitHub**](https://github.com/apocal26/ToBus/issues/new/choose).

---

## Dettagli tecnici

<details>
<summary>Architettura, stack tecnologico e comandi di build (per sviluppatori)</summary>

- **Linguaggio e UI:** Kotlin, Jetpack Compose (Material 3)
- **Lingue supportate:** Italiano e Inglese (adattamento automatico alla lingua di sistema)
- **Mappa:** MapLibre GL Native (`android-sdk-opengl`)
- **Rete e dati:** OkHttp, client MQTT WebSocket per lo stream live MaTO, parser Protobuf GTFS-RT integrato (`VehiclePositions`, `TripUpdates`, `ServiceAlerts`), fallback OTP GraphQL / BusOne Proxy / GTT Palina e indicizzazione locale GTFS con gestione del calendario nel fuso `Europe/Rome`
- **Notifiche e background:** `Notification.ProgressStyle` promosso per Live Updates (Android 16+), `AlarmManager` a risveglio mirato nelle sole fasce configurate, servizio foreground temporaneo `dataSync` durante il tracciamento attivo e deduplica SHA-256 per gli avvisi GTT
- **Backup:** regole Android Auto Backup configurate per salvare solo preferenze, preferiti e regole avvisi, escludendo cache pesanti di percorsi e mappe
- **Checklist test sul campo:** [`docs/MANUAL_TEST.md`](docs/MANUAL_TEST.md)

### Comandi di sviluppo

```bash
# Test unitari e UI (Robolectric) offline
gradle :app:testDebugUnitTest

# Build APK debug
gradle :app:assembleDebug

# Build APK release firmata e minificata con R8
KEYSTORE_PATH=/percorso/keystore.jks \
STORE_PASSWORD=*** \
KEY_PASSWORD=*** \
gradle :app:assembleRelease -PtobusVersionName=1.0 -PtobusVersionCode=10000000
```

Il workflow GitHub Actions esegue la suite di test, compila automaticamente gli APK release firmati (`arm64-v8a`, `armeabi-v7a` e `universal`) e verifica allineamento e firma ad ogni tag `v*`.

</details>

## Licenza

Il codice sorgente di ToBus è rilasciato sotto licenza [**MIT**](LICENSE). Le fonti dati esterne, le mappe e le librerie di terze parti restano soggette alle rispettive licenze e condizioni dei titolari.
