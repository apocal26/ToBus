<div align="center">

<img src="docs/images/hero_banner.png" alt="ToBus, autobus, tram e metro di Torino in tempo reale" width="100%" />

<br />

[![Ultima Release](https://img.shields.io/github/v/release/apocal26/ToBus?label=Release&color=FBBF24&style=flat-square)](https://github.com/apocal26/ToBus/releases/latest)
[![Android](https://img.shields.io/badge/Android-7.0%2B-10B981?style=flat-square)](#come-installarla)
[![Gratis](https://img.shields.io/badge/Gratis-Zero%20Pubblicit%C3%A0-F59E0B?style=flat-square)](#privacy-fonti-dati-e-note-legali)
[![Lingue](https://img.shields.io/badge/Lingue-IT%20%7C%20EN-38BDF8?style=flat-square)](#dettagli-tecnici)
[![Licenza](https://img.shields.io/badge/Licenza-GPLv3-94A3B8?style=flat-square)](LICENSE)

<br />

[**Scarica l'APK**](https://github.com/apocal26/ToBus/releases/latest) · [**Funzioni**](#cosa-fa-tobus) · [**Avvisi di arrivo**](#avvisi-di-arrivo-sulla-schermata-di-blocco) · [**Widget**](#widget-per-la-schermata-home) · [**Installazione**](#come-installarla) · [**Segnala un problema**](https://github.com/apocal26/ToBus/issues/new/choose)

</div>

<br />

ToBus è un'app Android gratuita per seguire in tempo reale autobus, tram e metro di Torino. Mostra dove si trovano davvero i mezzi, quando arrivano alla tua fermata e ti avvisa sulla schermata di blocco quando il tuo bus si sta avvicinando. Non ha pubblicità, non chiede di registrarsi e non raccoglie dati.

> ToBus è un progetto personale e open source, sviluppato con il supporto dell'AI. Non è un'app ufficiale e non è affiliata a GTT S.p.A., 5T, Muoversi a Torino (MaTO) o al Comune di Torino.

---

## Cosa fa ToBus

Le app dei trasporti spesso mostrano bus che non esistono più, mezzi fermi in deposito o posizioni vecchie di minuti. ToBus confronta in automatico più fonti pubbliche in tempo reale e tiene solo i mezzi davvero in servizio. Se un tram è rientrato in deposito o un bus è deviato fuori dal percorso, lo vedi indicato chiaramente invece di aspettarlo per niente.

Con l'app puoi:

- vedere sulla mappa tutti i mezzi di una linea, con direzione, fermata attuale e capolinea reale;
- cercare qualsiasi fermata per nome o numero di palina e vedere i prossimi passaggi;
- distinguere a colpo d'occhio gli arrivi calcolati sulla posizione reale del bus (`Live`) da quelli presi dagli orari (`Stimato`);
- ricevere una notifica che segue il tuo bus fermata dopo fermata fino all'arrivo;
- leggere gli avvisi GTT su scioperi, deviazioni e disservizi, filtrati per le linee che usi;
- tenere mappa, fermate preferite e avvisi direttamente sulla schermata Home con i widget.

### Novità della 1.2.0

- **Fermate sospese o spostate:** gli avvisi GTT compaiono sulla scheda fermata, negli avvisi salvati, nelle notifiche e nel widget Fermate.
- **Ritorno della rete e stato dati chiaro:** mappa e fermate si aggiornano da soli appena torna la connessione, e in assenza di dati GTT l'app lo segnala chiaramente invece di dire "nessun arrivo".
- **Mappa più leggibile:** sulle mappe chiare percorso e mezzi usano tinte più scure e coerenti, e dove andata e ritorno condividono la stessa via le due linee sono affiancate.
- **Vetro adattivo e controlli trascinabili:** l'effetto vetro si semplifica con il risparmio energetico attivo, e selettori e interruttori rispondono anche al trascinamento.
- **Widget rinnovati:** il widget Fermate ha il formato a tabellone con i minuti in evidenza, il widget Avvisi è più leggibile e il widget Mappa 2×2 inquadra i capolinea senza coprirli con i comandi.

---

## Mappa, fermate e arrivi

<div align="center">

<img src="docs/images/showcase_screens.png" alt="Ricerca fermate, tabellone arrivi, avvisi GTT e impostazioni di ToBus" width="100%" />

</div>

Dal selettore in alto scegli la linea: vedi subito quante vetture sono in strada in quel momento e le tue linee preferite restano in cima. Toccando un mezzo sulla mappa si apre la sua scheda con numero di vettura, destinazione, fermata più vicina, stato (in movimento, al capolinea, in deposito) e le fonti che hanno confermato la posizione.

Toccando una fermata compare il tabellone con tutte le linee in arrivo. Se un passaggio è `Live`, basta un tocco per seguire quel bus sulla mappa, e con il gesto Indietro torni al tabellone. Dalla stessa scheda puoi salvare la fermata tra le preferite, aprirla su Google Maps o attivare un avviso per il prossimo arrivo.

Anche la **metropolitana** è integrata: stazioni e orari della linea `METRO` si cercano e si consultano come qualsiasi altra fermata. Su tablet l'interfaccia si adatta allo schermo orizzontale.

<details>
<summary><b>Guarda due brevi demo</b></summary>

<br />

<div align="center">
<table>
  <tr>
    <td align="center" width="50%">
      <img src="docs/images/demo_live_map.gif" alt="Mappa live e dettaglio vetture su ToBus" width="300" />
      <br />
      <sub>Mezzi aggiornati in tempo reale con capolinea e fonti di conferma.</sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/images/demo_stop_to_bus.gif" alt="Dal tabellone della fermata al bus sulla mappa" width="300" />
      <br />
      <sub>Dal tabellone della fermata al bus sulla mappa con un tocco.</sub>
    </td>
  </tr>
</table>
</div>

</details>

### Avvisi GTT senza confusione

La campanella in alto raccoglie gli avvisi di servizio GTT, con filtri per linea attiva, linee preferite e tipo di avviso. GTT pubblica di continuo anche avvisi del tipo "capacità posti non garantita sul mezzo 2430", che da soli non dicono nulla a chi li legge. ToBus li toglie dalla lista e li mostra direttamente sul bus interessato, se lo stai seguendo sulla mappa.

Dalle impostazioni puoi scegliere quali categorie di avvisi ricevere come notifica, e ogni avviso arriva una sola volta.

---

## Avvisi di arrivo sulla schermata di blocco

Puoi farti avvisare quando il bus sta per arrivare in due modi. Il più rapido è toccare la campanella accanto a una linea nella scheda di una fermata: l'app segue il prossimo mezzo in arrivo. Se invece prendi sempre lo stesso bus per andare a scuola o al lavoro, da **Impostazioni → Notifiche e Avvisi → Avvisi di arrivo alla fermata** imposti giorni e orari, e la notifica parte da sola.

<div align="center">
<table>
  <tr>
    <td align="center" width="50%" valign="middle">
      <img src="docs/images/arrival_live_update.png" alt="Notifica di arrivo sulla schermata di blocco con barra di avanzamento" width="360" />
      <br />
      <sub>Tempo e distanza dal bus, prossima fermata e barra di avanzamento in tempo reale.</sub>
    </td>
    <td align="center" width="50%" valign="middle">
      <img src="docs/images/service_alert_notification.png" alt="Notifica di un avviso della rete GTT" width="360" />
      <br />
      <sub>Notifiche sugli avvisi GTT delle linee che ti interessano.</sub>
    </td>
  </tr>
</table>
</div>

La notifica si chiude da sola quando il bus arriva, oppure con un tocco su **Ferma**. Fuori dagli orari che hai scelto l'app non lavora in background e non consuma batteria. Su Android 16 e successivi la notifica appare come Live Update nativo.

---

## Widget per la schermata Home

<div align="center">
<table>
  <tr>
    <td align="center" width="50%" valign="middle">
      <img src="docs/images/widget_map_4x2.png" alt="Widget mappa" width="380" />
      <br />
      <sub><b>Mappa</b>: una linea in tempo reale. Puoi aggiungerne più di uno, ognuno con la sua linea e inquadratura.</sub>
    </td>
    <td align="center" width="50%" valign="middle">
      <img src="docs/images/widget_stops_live.png" alt="Widget fermate preferite" width="360" />
      <br />
      <sub><b>Fermate Live</b>: i prossimi passaggi delle tue fermate preferite, scorrendo tra una e l'altra.</sub>
    </td>
  </tr>
</table>
</div>

C'è anche un terzo widget, **Avvisi Preferite**, che mostra le deviazioni e i disservizi in corso sulle tue linee. Tutti si aggiornano con un tocco e seguono lo stile **Liquid Glass** o **Material Expressive** (chiaro o scuro) usando i colori scelti nell'app.

---

## Aspetto e personalizzazione

L'app offre due stili grafici: **Liquid Glass**, scuro e traslucido, e **Material Expressive**, che prende i colori dal tuo telefono e funziona sia in chiaro che in scuro.

<div align="center">

<img src="docs/images/showcase_themes.png" alt="Stile Liquid Glass e stile Material Expressive scuro e chiaro" width="100%" />

</div>

<br />

La mappa può seguire automaticamente il tema del telefono oppure restare fissa su uno dei quattro stili disponibili. Puoi anche scegliere tra quattro combinazioni di colori per linee e mezzi, con colori diversi per andata e ritorno.

<div align="center">
<table>
  <tr>
    <td align="center" width="25%">
      <img src="docs/images/map_dark.jpg" alt="Mappa scura" width="200" />
      <br />
      <sub><b>Scuro</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/images/map_positron.jpg" alt="Mappa chiara" width="200" />
      <br />
      <sub><b>Chiaro</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/images/map_voyager.jpg" alt="Mappa classica" width="200" />
      <br />
      <sub><b>Classico</b></sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/images/map_satellite.jpg" alt="Mappa satellitare" width="200" />
      <br />
      <sub><b>Satellite</b></sub>
    </td>
  </tr>
</table>
</div>

Quando cambi telefono puoi esportare impostazioni, preferiti e avvisi in un file e reimportarli sul nuovo dispositivo.

---

## Come installarla

ToBus non è sul Play Store: si scarica gratuitamente da qui.

1. Dal telefono apri la pagina [**Releases**](https://github.com/apocal26/ToBus/releases/latest).
2. Scarica il file **`arm64-v8a`**, adatto a quasi tutti gli smartphone recenti. Se il telefono è più vecchio o segnala che il file non è compatibile, scarica **`universal`**.
3. Apri il file e conferma l'installazione.

Android mostrerà il normale avviso per le app installate fuori dal Play Store. Il codice è pubblico e ogni versione viene compilata automaticamente da GitHub.

Non serve tornare qui per aggiornare: l'app può controllare da sola le nuove versioni, scaricarle e verificarle prima dell'installazione.

Serve Android **7.0 o successivo**.

---

## Privacy, fonti dati e note legali

### Privacy

ToBus non ha account e non ha server propri: preferiti, impostazioni e avvisi restano sul telefono. Non contiene pubblicità, statistiche d'uso o strumenti di tracciamento.

La posizione viene usata solo quando la chiedi tu, per centrare la mappa, trovare le fermate vicine o inquadrare il widget "Intorno a me", e le coordinate GPS non vengono inviate a nessuno. Per funzionare, l'app si collega direttamente alle fonti pubbliche dei trasporti, ai servizi di mappe e a GitHub per gli aggiornamenti. Come per qualsiasi sito, questi servizi vedono l'indirizzo IP e ciò che viene richiesto: per esempio la zona di mappa inquadrata o la fermata aperta.

### Fonti dati e attribuzioni

- Dati dei trasporti e orari: **GTT S.p.A.** ([gtt.to.it](https://www.gtt.to.it), uso non commerciale), con endpoint pubblici di **5T / Muoversi a Torino (MaTO)** e [**BusOne Proxy**](https://busone.app) (uso non commerciale, fonte originale GTT). Nessuna affiliazione ufficiale.
- Mappe: **© OpenStreetMap contributors** (licenza [ODbL](https://www.openstreetmap.org/copyright)), tile e font via [**OpenFreeMap**](https://openfreemap.org) e [**OpenMapTiles**](https://openmaptiles.org), ortofoto **© Regione Piemonte, AGEA 2024** ([CC BY 4.0](https://creativecommons.org/licenses/by/4.0/deed.it)).
- Librerie: **MapLibre Native Android** (BSD-2-Clause), **OkHttp**, **Kotlin**, **Coroutines** e **Jetpack Compose** (Apache-2.0), font **Outfit** e **Bricolage Grotesque** (SIL OFL 1.1).
- Elenco completo degli endpoint: [`docs/DATA_SOURCES.md`](docs/DATA_SOURCES.md).

### Avvertenze

Posizioni e orari dipendono dalle fonti esterne e possono essere in ritardo, incompleti o temporaneamente non disponibili. L'app è fornita così com'è, a scopo informativo.

Per segnalare un problema, proporre un'idea o, se rappresenti una delle fonti dati, chiedere modifiche o la rimozione di un endpoint, [**apri una Issue**](https://github.com/apocal26/ToBus/issues/new/choose).

---

## Dettagli tecnici

<details>
<summary><b>Per sviluppatori</b></summary>

<br />

- Kotlin e Jetpack Compose (Material 3), con due stili grafici selezionabili a runtime
- Italiano e inglese, in base alla lingua del sistema
- Mappa con MapLibre GL Native (`android-sdk-opengl`)
- Dati in tempo reale da stream MQTT WebSocket (MaTO) e feed GTFS-RT (`VehiclePositions`, `TripUpdates`, `ServiceAlerts`), con fallback OTP GraphQL, BusOne Proxy e GTT Palina; GTFS statico indicizzato in locale nel fuso `Europe/Rome`
- Unione delle fonti con filtri per mezzi duplicati, fermi, in deposito o fuori linea
- Notifiche di arrivo con `Notification.ProgressStyle` (Live Updates su Android 16+), `AlarmManager` attivo solo nelle fasce configurate e servizio foreground temporaneo `dataSync`
- Deduplica degli avvisi GTT tramite hash SHA-256
- Aggiornamenti tramite GitHub Releases con verifica dell'integrità del pacchetto
- Android Auto Backup limitato a preferenze, preferiti e regole avvisi
- Checklist per i test sul campo: [`docs/MANUAL_TEST.md`](docs/MANUAL_TEST.md)

```bash
# Test unitari e UI (Robolectric)
gradle :app:testDebugUnitTest

# APK di debug
gradle :app:assembleDebug

# APK release firmato e minificato con R8
KEYSTORE_PATH=/percorso/keystore.jks \
STORE_PASSWORD=*** \
KEY_PASSWORD=*** \
gradle :app:assembleRelease -PtobusVersionName=1.0 -PtobusVersionCode=10000000
```

A ogni tag `v*`, GitHub Actions esegue i test, compila gli APK firmati (`arm64-v8a`, `armeabi-v7a`, `universal`) e ne verifica allineamento e firma.

</details>

## Licenza

Copyright © 2026 apocal26

Dalla versione 1.2.0 il codice di ToBus è distribuito con licenza [**GNU GPL versione 3**](LICENSE) (`GPL-3.0-only`): puoi usarlo, modificarlo e ridistribuirlo, ma chi distribuisce una versione modificata deve renderne disponibile il codice con la stessa licenza. È fornito senza alcuna garanzia. Le versioni fino alla 1.1.0 restano sotto licenza MIT.

Dati, mappe e librerie di terze parti restano soggetti alle rispettive licenze.
