# Checklist di test manuale sul campo — ToBus

Questa checklist serve per verificare manualmente su dispositivo reale tutte le funzionalità che non possono essere testate completamente dai soli test unitari JVM (UI Jetpack Compose, MapLibre GL, Widget Android, Live Updates Android 16+, permessi e rete mobile reale).

---

## 1. Avvio, mappa e selezione linea

- [ ] **Cold start**: aprire l'app da zero; verificare che la mappa si centri su Torino senza scatti e che i tracciati/fermate si carichino correttamente.
- [ ] **Cambio linea**: aprire il selettore linee, cercare una linea (es. `4`, `15`, `55`, `VE1`) e verificare che tracciato, fermate e mezzi live si aggiornino.
- [ ] **Ricerca fermate**: cercare una fermata sia per nome (es. `Porta Nuova`) sia per numero palina (es. `#317`), aprire la scheda passaggi e controllare distinzione tra passaggi **Live** e **Stimati**.
- [ ] **Tap su mezzo e deposito**: toccare un mezzo in movimento, verificare matricola, capolinea e stato; verificare che un mezzo su strada adiacente a un deposito NON venga classificato falsamente in deposito.
- [ ] **Due direzioni**: aprire una linea in cui andata e ritorno passano sulla stessa via; verificare che le due linee siano affiancate e non sovrapposte.
- [ ] **Percorso**: cambiando linea il tracciato si disegna da un capolinea all'altro; da vicino le frecce indicano il verso e stanno al centro della linea; i nomi di vie e quartieri restano leggibili sopra il percorso.
- [ ] **Luoghi sulla mappa**: con tutta la città sullo schermo pochi luoghi, avvicinandosi compaiono gli altri; stazioni, metro, ospedali, università, musei e stadi hanno simboli diversi, nei quattro stili di mappa.
- [ ] **Cerca fermata**: il pulsante in alto apre la ricerca; nella scheda fermata **Orari** è visibile accanto a ogni linea.
- [ ] **Deviazione disegnata** (solo a funzione accesa, vedi `DEVIAZIONI.md`): aprire una linea deviata; verificare percorso normale e "percorso stimato", fermate saltate con la ✕, fermate mai provate con il "?", mai la parola "servita" senza che lo dica GTT; toccando una fermata si apre il perché.
- [ ] **Ritorno della rete**: attivare la modalità aereo per 30 secondi con una linea aperta; tolta la modalità aereo, verificare che mezzi e fermata si aggiornino da soli in pochi secondi senza toccare nulla.
- [ ] **Rete persa con la mappa aperta**: modalità aereo per 90 secondi; dopo circa un minuto la pillola in alto deve dire di quanti minuti fa sono le posizioni e comparire l'avviso sulla connessione; tolta la modalità aereo, torna "In diretta".
- [ ] **Primo avvio**: con l'app appena installata, finita l'introduzione e scelta la linea compare il suggerimento sulla mappa; aprendo un mezzo o una fermata sparisce e non torna più.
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

- [ ] **Widget Mappa 2×2 e 4×2**: aggiungere alla Home, verificare aggiornamento manuale, colori coerenti col tema scelto e nessuna sovrapposizione testi.
- [ ] **Widget Fermate Live**: aggiungere più fermate preferite e testare il selettore rapido (`1/N ›`) sul widget.
- [ ] **Widget Avvisi Preferite**: verificare visualizzazione avvisi attivi o stato *Servizio regolare*.
- [ ] **Widget Fermate e Avvisi**: verificare il nuovo aspetto nei due stili (`Liquid Glass` e `Material Expressive`), con il telefono in tema chiaro e scuro.
- [ ] **Avviso ToBus** (solo quando se ne pubblica uno, vedi `DATA_SOURCES.md`): all'apertura compare una volta con l'etichetta "Avviso ToBus"; dopo *Ho capito* non torna, ma resta in cima agli avvisi fino alla scadenza.
- [ ] **Updater in-app**: verificare *Controlla aggiornamenti* con rete attiva e comportamento offline senza crash.
