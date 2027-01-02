# Checklist di test manuale sul campo — ToBus

Questa checklist serve per verificare manualmente su dispositivo reale tutte le funzionalità che non possono essere testate completamente dai soli test unitari JVM (UI Jetpack Compose, MapLibre GL, Widget Android, Live Updates Android 16+, permessi e rete mobile reale).

---

## 1. Avvio, mappa e selezione linea

- [ ] **Cold start**: aprire l'app da zero; verificare che la mappa si centri su Torino senza scatti e che i tracciati/fermate si carichino correttamente.
- [ ] **Cambio linea**: aprire il selettore linee, cercare una linea (es. `4`, `15`, `55`, `VE1`) e verificare che tracciato, fermate e mezzi live si aggiornino senza che la mappa si scurisca (il riquadro di caricamento compare solo all'apertura).
- [ ] **Scelta della linea**: la pillola in basso apre un'unica finestra con Linee e Fermate. In alto *Le tue linee*, poi metro e tram, bus, notturne, extraurbane e in fondo le linee senza mezzi ora. Le preferite mostrano il loro mezzo, e si muove solo quello della linea scelta. *Aggiungi linea* si vede solo senza preferite, poi basta *Modifica*: ogni tocco riempie o svuota la stella e la linea resta al suo posto; la barra con *Fine* resta ferma mentre si scorre. *Modifica* aggiunge, sposta e toglie. Con 12 linee salvate la tredicesima è rifiutata con un messaggio e nessuna sparisce. Tenere premuta una linea è la via rapida. Il tasto indietro esce prima dalla modifica e poi dalla finestra.
- [ ] **Finestre con la maniglia** (linee e fermate, fermata, mezzo, orari): non hanno la X; si chiudono trascinando, toccando fuori, con indietro e toccando la maniglia, che TalkBack legge come "Chiudi". Le schermate intere e gli editor tengono la X.
- [ ] **Pillola in basso, movimento**: passare più volte da Mappa a Impostazioni e ritorno; le scritte non si accorciano in "2…", la pillola non resta vuota e non passa sopra il GPS; in Impostazioni *Mappa* resta sola al centro. Premere a lungo "2 direzioni": cresce senza essere tagliata a sinistra.
- [ ] **Posizione e mezzi vicini**: senza posizione sopra la barra non c'è nessuna fila di mezzi; toccando il GPS accanto alla linea appare, con le distanze e il più vicino per primo. *Impostazioni > Mappa > Mezzi vicini a te* la toglie. Con TalkBack la fila c'è sempre.
- [ ] **Anellino dell'aggiornamento**: accanto a "15 tram in giro" si riempie in circa 25 secondi, poi il pallino fa un piccolo battito. Senza rete non batte.
- [ ] **Linee fatte scorrere in fretta** (telefono vero, vetro, meglio un Pixel 6): passare veloci tra le preferite sulla pillola per 20 secondi. Il numero segue il dito, la mappa si muove per la prima linea e per quella su cui ci si ferma, l'app non si chiude. Uno scorrimento solo cambia linea subito.
- [ ] **Tastiera in Linee e Fermate**: toccando la ricerca la finestra sale una volta sola e il campo resta sempre visibile; linguette e preferite non si chiudono. Tra Linee e Fermate l'elenco esce ed entra dal lato della linguetta.
- [ ] **Limite delle preferite** (12 linee, 6 fermate): una in più viene rifiutata con un messaggio, nessuna sparisce. "Fine" riporta in cima alle preferite.
- [ ] **Linea che non è in elenco**: scrivere `16`: escono 16CD e 16CS, e l'offerta di seguire la "16" resta piccola in fondo; scrivere un codice che non trova niente: diventa il pulsante principale.
- [ ] **Ricerca fermate**: cercare una fermata sia per nome (es. `Porta Nuova`) sia per numero palina (es. `#317`), aprire la scheda passaggi e controllare distinzione tra passaggi **Live** e **Stimati**.
- [ ] **QR della fermata**: nel campo di ricerca vuoto, l'icona a destra apre il lettore; il permesso si chiede solo dopo "Usa la fotocamera". Inquadrare una palina vera apre la sua scheda; un altro codice dice che non è di GTT; negando il permesso si legge come continuare. Ruotare il telefono e uscire e rientrare: l'immagine resta dritta.
- [ ] **Tap su mezzo e deposito**: toccare un mezzo in movimento, verificare che il titolo sia la destinazione, con linea e matricola piccole sotto, e lo stato; sui tram storici resta il numero del tram; verificare che un mezzo su strada adiacente a un deposito NON venga classificato falsamente in deposito.
- [ ] **Due direzioni**: aprire una linea in cui andata e ritorno passano sulla stessa via; verificare che le due linee siano affiancate e non sovrapposte.
- [ ] **Percorso**: cambiando linea il tracciato si disegna da un capolinea all'altro; da vicino le frecce indicano il verso e stanno al centro della linea; i nomi di vie e quartieri restano leggibili sopra il percorso.
- [ ] **Luoghi sulla mappa**: con tutta la città sullo schermo pochi luoghi, avvicinandosi compaiono gli altri; stazioni, metro, ospedali, università, musei e stadi hanno simboli diversi, nei quattro stili di mappa.
- [ ] **Cerca fermata**: sul telefono è nella finestra della pillola in basso, su tablet anche il pulsante in alto la apre; nella scheda fermata **Orari** è visibile accanto a ogni linea.
- [ ] **Metro senza doppioni**: scegliendo la METRO ogni stazione ha un solo segno, col suo nome; sulle altre linee la M della mappa resta.
- [ ] **Deviazione disegnata** (solo a funzione accesa, vedi `DEVIAZIONI.md`): aprire una linea deviata; verificare percorso normale e "percorso stimato", fermate saltate con la ✕, fermate mai provate con il "?", mai la parola "servita" senza che lo dica GTT; toccando una fermata si apre il perché. La strada nuova è larga come il percorso, attaccata ai due capi e con frecce piccole; il "?" sta solo nel segno, non nel nome; "percorso stimato" si legge a ogni ingrandimento da vicino. Passando da un'altra linea alla linea deviata, la deviazione si traccia insieme al percorso.
- [ ] **Ritorno della rete**: attivare la modalità aereo per 30 secondi con una linea aperta; tolta la modalità aereo, verificare che mezzi e fermata si aggiornino da soli in pochi secondi senza toccare nulla.
- [ ] **Rete persa con la mappa aperta**: modalità aereo per 90 secondi; dopo circa un minuto la pillola in alto deve dire di quanti minuti fa sono le posizioni e comparire l'avviso sulla connessione; tolta la modalità aereo, torna "In diretta".
- [ ] **Primo avvio**: tre passi (i gesti, le tue linee, il lettore); nell'ultimo la scheda entra trascinandola, toccandola o con *Apri la mappa*. Nessun permesso viene chiesto prima della mappa: la posizione al tocco del GPS, le notifiche creando il primo avviso. Con l'app appena installata, finita l'introduzione e scelta la linea compare il suggerimento sulla mappa; aprendo un mezzo o una fermata sparisce e non torna più.
- [ ] **Fonti dei dati**: nel menu di debug (scheda Test) accendere "Fonti sulla mappa e sui mezzi"; la scheda del mezzo elenca le fonti. Spento, non si vedono.
- [ ] **Messaggi di errore**: con i server GTT irraggiungibili, verificare che l'app dica che i dati mancano e non mostri mai "nessun arrivo".

## 2. Temi, stili mappa e accessibilità

- [ ] **Stili mappa**: testare `Scuro`, `Chiaro`, `Classico` e `Satellite` verificando la leggibilità di strade, tracciato linea, fermate e badge mezzi.
- [ ] **Colori sulle mappe chiare**: selezionare `Chiaro` e `Classico`; verificare che percorso, mezzi e pallini di direzione abbiano tinte più scure e uguali tra loro.
- [ ] **Vetro e risparmio energetico**: attivare il risparmio energetico; verificare che il vetro diventi più semplice e tutto resti leggibile.
- [ ] **Goccia trascinabile**: nella barra in basso, nelle schede Linee/Fermate, nei selettori delle Impostazioni e negli avvisi, trascinare la goccia con il dito; verificare che si allunghi, scatti a ogni voce, si schiacci ai bordi e scelga dove la lasci, che toccare funzioni come prima e che scorrere la pagina partendo da un selettore non cambi nulla.
- [ ] **Finestre tirate in su**: con l'elenco linee, l'elenco fermate e gli orari aperti, trascinare la maniglia verso l'alto; verificare che in basso non compaia nessun taglio.
- [ ] **Interruttori**: trascinare gli interruttori; verificare che si accendano e si spengano anche trascinando.
- [ ] **Tessera in fondo alle Impostazioni**: scorrere oltre il fondo; verificare che la tessera si giri, dica "Non è un titolo di viaggio", mostri le curiosità e che chiudendola esca verso il basso.
- [ ] **Palette colori**: cambiare tra `Classico`, `Smeraldo`, `Corallo` e `Cobalto` e verificare che si aggiornino coerentemente UI, tracciati su mappa, schermata Impostazioni e widget Home.
- [ ] **Bordi degli elenchi che scorrono**: nella scheda Fermate, filtri, ricerche recenti e fermate preferite sfumano al bordo della finestra, senza tagli netti, e le schede si fermano allineate al margine; con una sola fermata preferita la scheda occupa tutta la larghezza.
- [ ] **Pieghevole in formato passaporto** (Z Fold8: fuori 1248×1972, dentro 1848×2448 nei due versi): linee e fermate usano la larghezza, niente testo tagliato; aprendo e chiudendo il telefono la schermata si adatta.
- [ ] **Barra in basso con testo grande** (1.6 e 2.0): pillola e GPS crescono insieme, i pallini delle preferite non toccano le scritte, i mezzi e i crediti della mappa non finiscono sotto la barra.
- [ ] **Scelta della linea su tablet e con il telefono in orizzontale**: selettore e ricerca stanno sulla stessa riga; su tablet le colonne aumentano e la pillola resta in alto a sinistra.
- [ ] **Rotazione e schermo ridotto**: ruotare il telefono o aprire in split-screen; verificare che fogli inferiori e controlli restino utilizzabili senza tagli.
- [ ] **Crediti e licenze**: in fondo a Impostazioni aprire **Crediti, fonti dati e licenze**, verificare i testi (IT e EN) e che i link esterni aprano il browser.

## 3. Avvisi di arrivo bus (Live Updates & allarmi)

- [ ] **Ricerca linea nell'editor**: verificare che appaiano ricerca + preferite (senza griglia ingombrante) e che cercando `METRO` compaia l'avviso che non è tracciata via GPS.
- [ ] **Strada dell'anticipo**: nell'editor avvisi trascinare il mezzo tra 5 e 15 minuti (scatto a ogni pulsante), tirarlo oltre la palina e oltre il fondo (si tende, scricchiola e torna), toccarlo da fermo (campanella o luci). Con *Riduci animazioni* si sposta senza molle; TalkBack legge solo i pulsanti.
- [ ] **Linee senza posizione**: scegliendo la linea 40 (editor e avviso rapido dalla fermata 1829) compare che l'avviso potrebbe non arrivare; con la linea 4 no.
- [ ] **Telefono su un altro fuso** (es. New York): palina, avviso rapido, avvisi settimanali, notifica e widget mostrano tutti l'ora di Torino.
- [ ] **STAR 1 e STAR 2**: cercando "star 2" o "st2" compare una sola linea, "STAR 2"; il nome è per esteso anche in alto sulla mappa, nella palina (fermata 1949), nei widget e nelle notifiche.
- [ ] **Linee barrate**: 17/, 58/, 13+ e 68+ si leggono così ovunque (mappa, palina, widget, notifiche); cercando "17b" o "17/" esce la stessa linea.
- [ ] **Modalità singola vs tutti i bus nella fascia**:
  - Creare una regola in modalità *Primo bus disponibile*: alla conclusione della corsa sulla fermata la finestra di oggi si chiude senza riaprirsi.
  - Creare una regola in modalità *Tutti i bus nella fascia*: al passaggio del primo bus, i bus successivi nella stessa fascia vengono tracciati correttamente.
- [ ] **Permessi Android**: verificare comportamento con permesso `POST_NOTIFICATIONS` negato/concesso e gestione del permesso opzionale *Sveglie esatte*.
- [ ] **Eliminazione regola**: toccare il cestino e verificare che compaia la finestra di conferma prima della cancellazione.
- [ ] **Fermata sospesa o spostata**: aprire una fermata sospesa o spostata; verificare che il motivo compaia nella scheda, nell'editor degli avvisi, nella notifica e nel widget.

## 4. Widget schermata Home e aggiornamenti app

- [ ] **Pagina dei widget**: sul telefono *Impostazioni → Aggiungi o regola i widget* apre anteprima, pulsante e opzioni; indietro (freccia e gesto) torna allo stesso punto delle impostazioni. Su tablet resta tutto affiancato.
- [ ] **Widget Mappa 2×2 e 4×2**: aggiungere alla Home, verificare aggiornamento manuale, colori coerenti col tema scelto e nessuna sovrapposizione testi.
- [ ] **Widget Fermate Live**: aggiungere più fermate preferite e testare il selettore rapido (`1/N ›`) sul widget.
- [ ] **Widget Avvisi Preferite**: verificare visualizzazione avvisi attivi o stato *Servizio regolare*.
- [ ] **Widget Fermate e Avvisi**: verificare il nuovo aspetto nei due stili (`Liquid Glass` e `Material Expressive`), con il telefono in tema chiaro e scuro.
- [ ] **Avviso ToBus** (solo quando se ne pubblica uno, vedi `DATA_SOURCES.md`): all'apertura compare una volta con l'etichetta "Avviso ToBus"; dopo *Ho capito* non torna, ma resta in cima agli avvisi fino alla scadenza.
- [ ] **Updater in-app**: verificare *Controlla aggiornamenti* con rete attiva e comportamento offline senza crash.
