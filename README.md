<div align="center">

<img src="docs/images/hero_banner.png" alt="ToBus, autobus, tram e metro di Torino in tempo reale" width="100%" />

<br />

[![Ultima Release](https://img.shields.io/github/v/release/apocal26/ToBus?label=Release&color=FBBF24&style=flat-square)](https://github.com/apocal26/ToBus/releases/latest)
[![Android](https://img.shields.io/badge/Android-7.0%2B-10B981?style=flat-square)](#come-installarla)
[![Gratis](https://img.shields.io/badge/Gratis-Zero%20Pubblicit%C3%A0-F59E0B?style=flat-square)](#privacy-fonti-dati-e-note-legali)
[![Lingue](https://img.shields.io/badge/Lingue-IT%20%7C%20EN-38BDF8?style=flat-square)](#dettagli-tecnici)
[![Licenza](https://img.shields.io/badge/Licenza-MIT-94A3B8?style=flat-square)](LICENSE)

<br />

[**Scarica l'APK**](https://github.com/apocal26/ToBus/releases/latest) · [**Funzionalità**](#cosa-puoi-fare-con-tobus) · [**Live Updates**](#avvisi-di-arrivo-sulla-schermata-di-blocco) · [**Widget**](#widget-per-la-schermata-home) · [**Come installarla**](#come-installarla) · [**Segnala un bug**](https://github.com/apocal26/ToBus/issues/new/choose)

</div>

<br />

> **Nota sul progetto:** ToBus è un'app personale, gratuita e open source, sviluppata con il supporto dell'AI per seguire ogni giorno autobus, tram e metro a Torino. Non ha pubblicità, non chiede account e non raccoglie dati.
> Non è un'app ufficiale e non è affiliata a GTT S.p.A., 5T, Muoversi a Torino (MaTO) o al Comune di Torino.

---

## Cosa puoi fare con ToBus

- **Seguire mezzi davvero attendibili:** l'app incrocia automaticamente più fonti pubbliche in tempo reale (con aggiornamenti frequenti tramite MQTT e feed GTT) ed elimina duplicati, segnali bloccati o mezzi fuori servizio. Se un tram o un bus è fermo in deposito o deviato fuori linea, te lo dice chiaramente.
- **Controllare i passaggi in fermata:** cerca qualsiasi fermata per nome o numero di palina, guarda quali passaggi sono calcolati sulla posizione reale del bus (`Live`) e quali arrivano dagli orari programmati (`Stimato`), e tocca un arrivo `Live` per agganciare subito quel mezzo sulla mappa.
- **Ricevere avvisi sulla schermata di blocco:** imposta una notifica che segue il tuo bus fermata dopo fermata, al volo con un tocco sulla campanella oppure nei giorni e orari in cui ti serve per scuola o lavoro.
- **Tenere tutto sulla Home:** aggiungi widget per la mappa live, le fermate preferite e gli avvisi di servizio, tutti sincronizzati con i colori che scegli.
- **Usarla senza account né pubblicità:** preferiti, impostazioni e regole restano solo sul telefono, con backup manuale in JSON e aggiornamenti diretti in app.

---

## Come funziona nell'uso di tutti i giorni

<div align="center">

<img src="docs/images/showcase_screens.png" alt="Ricerca fermate, tabellone arrivi, avvisi GTT e impostazioni di ToBus" width="100%" />

</div>

### Mappa, fermate e metro
- **Selettore linee rapido:** vedi subito tutte le linee attive con il numero di mezzi in strada, tieni in cima le tue preferite e filtra per numero o sigla.
- **Ricerca fermate:** trova qualsiasi fermata per nome o codice `#palina`, visualizza direzione e linee in transito e apri subito il tabellone degli arrivi.
- **Supporto Metro Torino:** stazioni e orari della linea `METRO` sono integrati nella stessa ricerca e sulla stessa mappa, con indicazioni dedicate.
- **Dettaglio vettura completo:** toccando un bus o un tram vedi numero di matricola, capolinea reale, fermata attuale, stato del movimento (in corsa, al capolinea, in deposito o fuori linea), ritardo o anticipo quando disponibile e fonti che confermano la posizione.
- **Scorciatoie pratiche:** dalla scheda di una fermata puoi aprirla su Google Maps, salvarla tra le preferite o impostare un avviso rapido per il prossimo arrivo. Dopo aver seguito un bus sulla mappa, il gesto Indietro ti riporta subito al tabellone.
- **Comoda anche su tablet:** su schermi ampi la barra di navigazione e i pannelli si adattano in automatico all'orientamento orizzontale.

<details>
<summary><b>Guarda due brevi demo della mappa live</b></summary>

<br />

<div align="center">
<table>
  <tr>
    <td align="center" width="50%">
      <img src="docs/images/demo_live_map.gif" alt="Mappa live e dettaglio vetture su ToBus" width="300" />
      <br />
      <sub>Mezzi aggiornati in tempo reale con stato del segnale, capolinea reale e fonti di conferma.</sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/images/demo_stop_to_bus.gif" alt="Passaggi in fermata e aggancio bus in diretta su ToBus" width="300" />
      <br />
      <sub>Dal tabellone della fermata al singolo bus sulla mappa con un tocco.</sub>
    </td>
  </tr>
</table>
</div>

</details>

### Avvisi GTT più puliti
La sezione avvisi raccoglie scioperi, deviazioni e disservizi GTT con filtri rapidi per linea attiva, linee preferite, rete e categoria.
Gli avvisi continui sulla capienza raggiunta ("posti disponibili non garantiti") non intasano più la lista: quando il feed indica la vettura interessata, l'informazione compare direttamente sul mezzo sulla mappa e dentro il suo pop-up, incrociata anche con il dato `occupancy_status` GTFS-RT.

---

## Avvisi di arrivo sulla schermata di blocco

Puoi farti avvisare quando il bus sta per arrivare in due modi:

1. **Al volo dalla fermata:** tocca la campanella accanto a una linea nella scheda fermata per seguire il prossimo mezzo in arrivo.
2. **Programmato per fascia oraria:** da **Impostazioni → Notifiche e Avvisi → Avvisi di arrivo bus** scegli i giorni e gli orari (uguali tutta la settimana o diversi giorno per giorno).

<div align="center">
<table>
  <tr>
    <td align="center" width="50%" valign="middle">
      <img src="docs/images/arrival_live_update.png" alt="Notifica Live Update su schermata di blocco con barra GPS" width="360" />
      <br />
      <sub><b>Live Update (Android 16/17):</b> distanza residua, fermate mancanti, orario stimato e barra di avanzamento.</sub>
    </td>
    <td align="center" width="50%" valign="middle">
      <img src="docs/images/service_alert_notification.png" alt="Notifica push Avviso Rete GTT" width="360" />
      <br />
      <sub><b>Avvisi mirati sulle preferite:</b> ogni notifica su scioperi, deviazioni o disservizi arriva una sola volta.</sub>
    </td>
  </tr>
</table>
</div>

Fuori dalle fasce orarie impostate l'app resta spenta e non consuma batteria. Per gli avvisi programmati che devono partire da soli anche con l'app chiusa, puoi attivare il permesso opzionale **Sveglie esatte** per ottenere aggiornamenti più frequenti (senza quel permesso funzionano comunque, ma a intervalli più lunghi).

---

## Widget per la schermata Home

ToBus include **3 widget Android nativi**, tutti aggiornabili con un tocco e sincronizzati col tema dell'app:

<div align="center">
<table>
  <tr>
    <td align="center" width="50%" valign="middle">
      <img src="docs/images/widget_map_4x2.png" alt="Widget Home Mappa 4x2" width="380" />
      <br />
      <sub><b>Widget Mappa:</b> puoi aggiungerne più di uno sulla Home, ciascuno con la propria linea, direzione singola o doppia e inquadratura (tutta la linea, fermata preferita o intorno a te).</sub>
    </td>
    <td align="center" width="50%" valign="middle">
      <img src="docs/images/widget_stops_live.png" alt="Widget Home Fermate Live" width="360" />
      <br />
      <sub><b>Widget Fermate Live:</b> mostra i prossimi passaggi delle tue fermate preferite, separando i tempi live da quelli programmati, con cambio rapido tra le fermate (<code>1/3 ›</code>).</sub>
    </td>
  </tr>
</table>
</div>

Il terzo widget, **Avvisi Preferite**, porta direttamente sulla Home le deviazioni e i disservizi GTT delle linee che ti interessano. Quando cambi telefono puoi esportare e reimportare impostazioni, preferiti e regole avvisi in un file JSON locale.

---

## Aspetto, temi e mappe

Dalle impostazioni puoi scegliere tra due stili completi: **Liquid Glass** (vetro scuro traslucido) e **Material Expressive** (forme dinamiche e colori Material You presi dal sistema, in modalità chiara o scura). La prima apertura è guidata da una breve introduzione interattiva saltabile in qualsiasi momento, mentre nelle schede dei mezzi e delle fermate compaiono piccole icone isometriche animate che riflettono lo stato reale (in corsa, al capolinea, in deposito o con arrivo imminente).

<div align="center">

<img src="docs/images/showcase_themes.png" alt="Stili Liquid Glass, Material Expressive scuro e Material Expressive chiaro" width="100%" />

</div>

<br />

Con **Tema di sistema** attivo, la mappa passa da chiara a scura seguendo il telefono. In alternativa puoi fissare uno dei **4 stili di mappa** e scegliere tra 4 palette di colori (*Classico*, *Smeraldo*, *Corallo*, *Cobalto*), con colori distinti opzionali per andata e ritorno:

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

## Come installarla

ToBus è distribuita gratuitamente qui su GitHub (non è sul Play Store):

1. Apri [**GitHub Releases**](https://github.com/apocal26/ToBus/releases/latest) dal telefono o tablet.
2. Scarica **`arm64-v8a`** (adatto alla quasi totalità degli smartphone Android recenti). Se il dispositivo è più datato o segnala incompatibilità, usa **`universal`**.
3. Apri il file scaricato e conferma l'installazione.
   - *Nota:* fuori dal Play Store Android mostra il normale avviso sulle "origini sconosciute". Il codice è pubblico e gli APK vengono compilati e firmati automaticamente tramite GitHub Actions a ogni release.
4. **Aggiornamenti in app:** ToBus controlla opzionalmente le nuove versioni stabili, scarica il file giusto per il tuo dispositivo, ne verifica l'integrità e apre la schermata di aggiornamento di Android. Chi vuole provare le pre-release beta può abilitarle dal menu di debug.

*Requisiti:* Android **7.0 o superiore** (Live Updates nativi su schermata di blocco su **Android 16+**).

---

## Privacy, fonti dati e note legali

ToBus è gratuita, senza pubblicità, senza tracciamento e senza scopo di lucro.

### Privacy
- **Nessun account e nessun server proprietario:** linee preferite, fermate, impostazioni e regole avvisi restano sul dispositivo (con backup Android opzionale ed esportazione locale in JSON).
- **Nessun analytics né SDK pubblicitari:** nessuna profilazione e nessun tracker di terze parti.
- **Posizione GPS:** usata solo su richiesta per centrare la mappa, trovare le fermate vicine o inquadrare il widget "Intorno a me". Resta solo in memoria locale.
- **Connessioni dirette:** per funzionare, l'app contatta direttamente le fonti pubbliche di trasporto, mappe e GitHub Releases (esponendo solo il normale indirizzo IP verso quei servizi).

### Fonti dati e attribuzioni
- **Dati TPL e orari:** fonte dati **GTT S.p.A.** ([gtt.to.it](https://www.gtt.to.it), uso non commerciale), integrata con endpoint pubblici di **5T / Muoversi a Torino (MaTO)** e [**BusOne Proxy**](https://busone.app) (uso non commerciale con User-Agent identificativo dell'app, fonte originale GTT), senza alcuna affiliazione ufficiale.
- **Mappe e geodati:** **© OpenStreetMap contributors** (licenza [ODbL](https://www.openstreetmap.org/copyright)), tile vettoriali e glyph via [**OpenFreeMap**](https://openfreemap.org) / [**OpenMapTiles**](https://openmaptiles.org), immagini satellitari e basemap widget **Tiles © Esri**.
- **Librerie e font open source:** **MapLibre Native Android** (BSD-2-Clause), **OkHttp**, **Kotlin / Coroutines / Jetpack Compose** (Apache-2.0), font **Outfit** (SIL OFL 1.1).
- **Elenco completo degli endpoint:** [`docs/DATA_SOURCES.md`](docs/DATA_SOURCES.md).

### Disclaimer e contatti
I dati in tempo reale e gli orari dipendono dalle fonti esterne e possono subire ritardi o interruzioni. L'app è fornita "così com'è" a scopo informativo.  
Per segnalare un bug, proporre una funzione o chiedere la modifica o la rimozione di un endpoint, [**apri una Issue su GitHub**](https://github.com/apocal26/ToBus/issues/new/choose).

---

## Dettagli tecnici

<details>
<summary><b>Architettura, stack e comandi di sviluppo</b></summary>

- **Linguaggio e UI:** Kotlin, Jetpack Compose (Material 3 / Expressive), supporto runtime a due stili grafici (`Liquid Glass` e `Material Expressive` con colori dinamici Material You).
- **Lingue:** Italiano e Inglese (selezione automatica dalla lingua di sistema).
- **Mappa:** MapLibre GL Native (`android-sdk-opengl`), con icone separate per depositi GTT, mezzi fuori linea e stato di affollamento.
- **Rete e dati:** OkHttp, client MQTT WebSocket per lo stream live MaTO, parser Protobuf GTFS-RT (`VehiclePositions` con `occupancy_status`, `TripUpdates`, `ServiceAlerts`), fallback OTP GraphQL, BusOne Proxy e GTT Palina, con indicizzazione GTFS locale nel fuso `Europe/Rome`.
- **Notifiche e background:** `Notification.ProgressStyle` per Live Updates (Android 16+), `AlarmManager` attivo solo nelle fasce configurate, servizio foreground temporaneo `dataSync`, deduplica SHA-256 per gli avvisi GTT e filtro intelligente per gli avvisi di capienza.
- **Componenti grafici:** badge procedurali (`InteractiveVehicleBadge`, `InteractiveStopSignBadge`) e pass onboarding (`TurinBoardingPassCard`) disegnati con cache `drawWithCache` senza allocazioni per frame.
- **Aggiornamenti:** controllo release GitHub con verifica integrità APK e canale beta pre-release opzionale dal menu di debug.
- **Backup:** regole Android Auto Backup limitate a preferenze, preferiti e regole avvisi (escluse le cache pesanti).
- **Checklist test sul campo:** [`docs/MANUAL_TEST.md`](docs/MANUAL_TEST.md).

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

GitHub Actions esegue la suite di test, compila gli APK release firmati (`arm64-v8a`, `armeabi-v7a`, `universal`) e verifica allineamento e firma a ogni tag `v*`.

</details>

## Licenza

Il codice sorgente di ToBus è rilasciato sotto licenza [**MIT**](LICENSE). Fonti dati esterne, mappe e librerie di terze parti restano soggette alle rispettive licenze.
