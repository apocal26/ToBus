<div align="center">

<img src="docs/images/hero.webp" alt="ToBus, i bus di Torino in tempo reale" width="100%" />

<br /><br />

[![Scarica l'APK](https://img.shields.io/badge/Scarica%20l'APK-FFB000?style=for-the-badge&logo=android&logoColor=0B0F17)](https://github.com/apocal26/ToBus/releases/latest)

[![Ultima versione](https://img.shields.io/github/v/release/apocal26/ToBus?label=Versione&color=FFB000&style=flat-square)](https://github.com/apocal26/ToBus/releases/latest)
[![Android 7.0+](https://img.shields.io/badge/Android-7.0%2B-34D399?style=flat-square)](#installazione)
[![Lingue](https://img.shields.io/badge/Lingue-IT%20%7C%20EN-38BDF8?style=flat-square)](#per-sviluppatori)
[![CI](https://github.com/apocal26/ToBus/actions/workflows/ci.yml/badge.svg)](https://github.com/apocal26/ToBus/actions/workflows/ci.yml)
[![Licenza](https://img.shields.io/badge/Licenza-GPLv3-94A3B8?style=flat-square)](LICENSE)

[Novità](#novità-della-120) · [Funzioni](#cosa-puoi-fare) · [Deviazioni](#se-la-linea-devia-vedi-dove-passa) · [Avvisi](#il-bus-ti-avvisa-quando-arriva) · [Widget](#widget) · [Aspetto](#due-stili-quattro-mappe) · [Installazione](#installazione) · [Privacy](#privacy-fonti-e-note-legali)

</div>

**ToBus è un'app Android gratuita che mostra dove sono davvero i mezzi di Torino e quando arrivano alla tua fermata.** Niente pubblicità, niente registrazione, nessun dato raccolto.

> [!NOTE]
> Progetto personale e open source, sviluppato con il supporto dell'AI. Non è un'app ufficiale e non è affiliata a GTT S.p.A., 5T, Muoversi a Torino (MaTO) o al Comune di Torino.

## Perché ToBus

Capita di aspettare un bus che sull'app risulta in arrivo, ma che in realtà è fermo in deposito o ha una posizione vecchia di minuti. ToBus **confronta più fonti pubbliche** e mostra solo i mezzi davvero in servizio. E ti dice sempre quanto fidarti:

| | Cosa significa |
|:--|:--|
| 🟢 **Live** | Previsione in tempo reale; se il mezzo è noto, ne vedi anche il numero |
| ⚪ **Stimato** | Orario programmato: il mezzo non è ancora tracciato |
| 🚦 **Dati non disponibili** | Le fonti non rispondono: l'app lo dice, invece di scrivere "nessun arrivo" |

## Cosa puoi fare

<img src="docs/images/screens.webp" alt="Gli arrivi a una fermata, gli orari di oggi e gli avvisi GTT" width="100%" />

<br />

<table>
<tr>
<td width="58%" valign="middle">

**🗺️ Segui i mezzi sulla mappa**<br />
Tutti i mezzi di una linea, con direzione, prossima fermata e capolinea.

**🚏 Guarda gli arrivi**<br />
Tutte le linee di una fermata. Tocca un passaggio `Live` per vedere quel mezzo muoversi.

**🔎 Trova qualsiasi fermata**<br />
Per nome, numero di palina, linea o vicino a te, oppure inquadrando il codice QR della palina. Accenti e apostrofi non contano.

**🚇 Anche la metro**<br />
Stazioni e orari della metropolitana, come per ogni altra fermata. (Senza tracciamento Live dei mezzi, non fornito da GTT)

**⚠️ Deviazioni e disservizi**<br />
Gli avvisi GTT filtrati per le tue linee. Una fermata sospesa o spostata è segnalata ovunque.

</td>
<td width="42%" align="center" valign="middle">

<img src="docs/images/demo.webp" alt="I tram della linea 4 in giro, nelle due direzioni" width="270" />

</td>
</tr>
</table>

## Se la linea devia, vedi dove passa

<table>
<tr>
<td width="54%" valign="middle">

GTT annuncia le deviazioni solo a parole. ToBus ne **disegna la strada** guardando dove passano davvero i mezzi.

- **Il percorso nuovo** ha un bordo rosso e le frecce nel senso di marcia; il tratto non più percorso diventa un tratteggio grigio.
- **✕** fermata saltata · **✓** servita per ora, lo dice GTT · **?** il mezzo passa da lì, ma la fermata non è confermata.
- **È una stima, e l'app lo scrive.** Si vede solo se l'hanno percorsa almeno tre mezzi diversi e c'è un avviso GTT in vigore. Quando i mezzi tornano sulla strada di sempre, sparisce.

Molte deviazioni di lunga durata sono già nel percorso ufficiale: lì non c'è niente da aggiungere. [Come funziona](docs/DEVIAZIONI.md).

</td>
<td width="46%" align="center" valign="middle">

<img src="docs/images/detour.webp" alt="Una deviazione vera della linea 17 in due stili: il percorso stimato, il tratto non più percorso tratteggiato e le fermate saltate" width="380" />

</td>
</tr>
</table>

## Il bus ti avvisa quando arriva

<table>
<tr>
<td width="50%" align="center"><img src="docs/images/arrival_live_update.webp" alt="Notifica di arrivo sulla schermata di blocco" width="380" /></td>
<td width="50%" valign="middle">

**Al volo:** tocca la campanella accanto a una linea e l'app segue il prossimo mezzo.

**Tutti i giorni:** scegli fermata, giorni e fascia oraria, e l'avviso parte da solo.

Minuti, distanza e avanzamento restano sulla **schermata di blocco** finché il mezzo arriva. Su Android 16 e successivi è una Live Update nativa.

Fuori dagli orari scelti l'avviso non lavora in background.

</td>
</tr>
</table>

## Widget

<img src="docs/images/widgets.webp" alt="Widget Mappa, Fermate e Avvisi" width="100%" />

<br />

Puoi averne più di uno, ciascuno con la sua linea o la sua fermata. Si aggiornano con un tocco e seguono lo stile dell'app.

## Due stili, quattro mappe

<img src="docs/images/themes.webp" alt="La scheda di un tram in Liquid Glass e in Material Expressive" width="100%" />

A sinistra **Liquid Glass**, a destra **Material Expressive**. Tutti e due hanno il tema chiaro e quello scuro.

<br /><br />

<img src="docs/images/maps.webp" alt="Mappa scura, chiara, classica e satellitare" width="100%" />

Scura, chiara, classica e satellitare.

<br />

Puoi scegliere anche tra quattro combinazioni di colori, con tinte diverse per andata e ritorno. L'app si adatta ai tablet e ai testi grandi, e puoi portare impostazioni, preferiti e avvisi su un telefono nuovo con un file di backup.

## Novità della 1.2.0

- **Dati più affidabili.** Meno corse doppie, sparite o assegnate alla direzione sbagliata. Al ritorno della rete tutto si aggiorna da solo.
- **Deviazioni disegnate sulla mappa,** ricavate da dove passano davvero i mezzi.
- **Fermate sospese o spostate** segnalate nella scheda, negli avvisi salvati, nelle notifiche e nel widget.
- **Codice QR della palina:** lo inquadri e si aprono i passaggi di quella fermata.
- **Avvisi di arrivo più puntuali**, che resistono a brevi assenze di segnale.
- **Nuovo effetto vetro** con riflessi e sfocatura veri, più semplice sui telefoni meno recenti o con il risparmio energetico.
- **Tutto risponde al dito:** schede, selettori e interruttori si trascinano, con vibrazioni dedicate.
- **Widget ridisegnati**, con i minuti di attesa in grande evidenza.
- **Luoghi riconoscibili:** stazioni, metro, ospedali e musei hanno il proprio simbolo, e compaiono un po' alla volta avvicinandosi.
- **Mappa più chiara:** frecce sul verso di marcia, andata e ritorno affiancate, colori più leggibili di giorno, foto aeree della Regione Piemonte.

L'elenco completo è nelle [note di rilascio](docs/NOTE_RILASCIO_1.2.0.md).

## Installazione

1. Dal telefono apri la pagina [**Releases**](https://github.com/apocal26/ToBus/releases/latest).
2. Scarica il file **`arm64-v8a`**, adatto a quasi tutti i telefoni recenti. Se non è compatibile, scarica **`universal`**.
3. Apri il file e conferma.

Serve Android **7.0 o successivo**. ToBus non è sul Play Store, quindi Android mostrerà il normale avviso per le app installate da fuori. Poi non serve tornare qui: l'app può cercare le nuove versioni, scaricarle e verificarle da sola.

## Privacy, fonti e note legali

<details>
<summary><b>Privacy, attribuzioni e avvertenze</b></summary>

<br />

### Privacy

ToBus non ha account e non ha server propri: preferiti, impostazioni e avvisi restano sul telefono. Non contiene pubblicità, statistiche d'uso o strumenti di tracciamento.

La posizione viene usata solo quando la chiedi tu, per centrare la mappa, trovare le fermate vicine o inquadrare il widget "Intorno a me", e le coordinate GPS non vengono inviate a nessuno. La fotocamera è facoltativa e serve solo a leggere il codice QR della palina: le immagini restano sul telefono e non vengono salvate. Il testo completo è nell'[informativa privacy](https://apocal26.github.io/ToBus/privacy.html). Per funzionare, l'app si collega direttamente alle fonti pubbliche dei trasporti, ai servizi di mappe e a GitHub per gli aggiornamenti. Come per qualsiasi sito, questi servizi vedono l'indirizzo IP e ciò che viene richiesto: per esempio la zona di mappa inquadrata o la fermata aperta.

### Fonti dati e attribuzioni

- Dati dei trasporti e orari: **GTT S.p.A.** ([gtt.to.it](https://www.gtt.to.it), uso non commerciale), con endpoint pubblici di **5T / Muoversi a Torino (MaTO)** e [**BusOne Proxy**](https://busone.app) (uso non commerciale, fonte originale GTT). Nessuna affiliazione ufficiale.
- Mappe: **© OpenStreetMap contributors** (licenza [ODbL](https://www.openstreetmap.org/copyright)), tile e font via [**OpenFreeMap**](https://openfreemap.org) e [**OpenMapTiles**](https://openmaptiles.org), ortofoto **© Regione Piemonte, AGEA 2024** ([CC BY 4.0](https://creativecommons.org/licenses/by/4.0/deed.it)).
- Librerie: **MapLibre Native Android** (BSD-2-Clause), **OkHttp**, **Kotlin**, **Coroutines**, **Jetpack Compose** e **ZXing** (Apache-2.0), alcune icone da **Material Icons** (Apache-2.0), font **Outfit** e **Bricolage Grotesque** (SIL OFL 1.1).
- Elenco completo degli endpoint: [`docs/DATA_SOURCES.md`](docs/DATA_SOURCES.md).

### Avvertenze

Posizioni e orari dipendono dalle fonti esterne e possono essere in ritardo, incompleti o temporaneamente non disponibili. L'app è fornita così com'è, a scopo informativo.

Quanto è precisa: circa 6.000 passaggi di mezzi con GPS, alle fermate controllate dal 27 al 30 dicembre 2026, confrontati con ciò che l'app scriveva. 96 su 100 erano annunciati in diretta nei 12 minuti prima. Quando ne mancano 3 o meno lo scarto mediano è di 1,1 minuti, contando i mezzi visti passare; più il mezzo è lontano, più la previsione è incerta.

Per segnalare un problema, proporre un'idea o, se rappresenti una delle fonti dati, chiedere modifiche o la rimozione di un endpoint, [**apri una Issue**](https://github.com/apocal26/ToBus/issues/new/choose).

</details>

**In breve:** nessun account, nessun server nostro, nessun tracciamento. Dati **GTT S.p.A.**, **5T / MaTO** e **[BusOne](https://busone.app)**; mappe **© OpenStreetMap contributors**, [OpenFreeMap](https://openfreemap.org) e [OpenMapTiles](https://openmaptiles.org); ortofoto **© Regione Piemonte, AGEA 2024**.

## Per sviluppatori

<details>
<summary><b>Tecnologie, compilazione e documenti</b></summary>

<br />

- **Kotlin e Jetpack Compose**, con due stili grafici selezionabili nell'app; mappa con MapLibre Native.
- **Dati in tempo reale** da MQTT (MaTO) e GTFS-RT, con riserve GraphQL, BusOne e palina GTT; orari GTFS indicizzati sul telefono.
- **Unione delle fonti** con filtri per mezzi doppi, fermi, in deposito o fuori linea.
- **Test** unitari e di interfaccia con Robolectric, su risposte reali ridotte.

```bash
./gradlew :app:testDebugUnitTest   # test
./gradlew :app:assembleDebug       # APK di debug
```

Serve JDK 21. A ogni tag `v*` GitHub Actions esegue i test, compila gli APK firmati e ne verifica la firma.

| Documento | Contenuto |
|:--|:--|
| [`ARCHITETTURA.md`](docs/ARCHITETTURA.md) | Come è organizzato il codice e dove mettere le mani |
| [`DATA_SOURCES.md`](docs/DATA_SOURCES.md) | Fonti, endpoint e regole sui dati |
| [`DEVIAZIONI.md`](docs/DEVIAZIONI.md) | Come vengono disegnate le deviazioni, regole e misure |
| [`MANUAL_TEST.md`](docs/MANUAL_TEST.md) | Controlli da fare sul telefono |

</details>

Hai trovato un problema o hai un'idea? [**Apri una segnalazione**](https://github.com/apocal26/ToBus/issues/new/choose).

## Licenza

Copyright © 2026 apocal26

Dalla versione 1.2.0 il codice di ToBus è distribuito con licenza [**GNU GPL versione 3**](LICENSE) (`GPL-3.0-only`): puoi usarlo, modificarlo e ridistribuirlo, ma chi distribuisce una versione modificata deve renderne disponibile il codice con la stessa licenza. È fornito senza alcuna garanzia. Le versioni fino alla 1.1.0 restano sotto licenza MIT.

Dati, mappe e librerie di terze parti restano soggetti alle rispettive licenze.
