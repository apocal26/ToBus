# Checklist di test manuale sul campo — ToBus

Questa checklist serve per verificare manualmente su dispositivo reale tutte le funzionalità che non possono essere testate completamente dai soli test unitari JVM (UI Jetpack Compose, MapLibre GL, Widget Android, Live Updates Android 16+, permessi e rete mobile reale).

---

## 1. Avvio, mappa e selezione linea

- [ ] **Cold start**: aprire l'app da zero; verificare che la mappa si centri su Torino senza scatti e che i tracciati/fermate si carichino correttamente.
- [ ] **Cambio linea**: aprire il selettore linee, cercare una linea (es. `4`, `15`, `55`, `VE1`) e verificare che tracciato, fermate e mezzi live si aggiornino.
- [ ] **Ricerca fermate**: cercare una fermata sia per nome (es. `Porta Nuova`) sia per numero palina (es. `#317`), aprire la scheda passaggi e controllare distinzione tra passaggi **Live** e **Stimati**.
- [ ] **Tap su mezzo e deposito**: toccare un mezzo in movimento, verificare matricola, capolinea, stato e fonti; verificare che un mezzo su strada adiacente a un deposito NON venga classificato falsamente in deposito.

## 2. Temi, stili mappa e accessibilità

- [ ] **Stili mappa**: testare `Scuro`, `Chiaro`, `Classico` e `Satellite` verificando la leggibilità di strade, tracciato linea, fermate e badge mezzi.
- [ ] **Palette colori**: cambiare tra `Classico`, `Smeraldo`, `Corallo` e `Cobalto` e verificare che si aggiornino coerentemente UI, tracciati su mappa, schermata Impostazioni e widget Home.
- [ ] **Rotazione e schermo ridotto**: ruotare il telefono o aprire in split-screen; verificare che fogli inferiori e controlli restino utilizzabili senza tagli.
- [ ] **Crediti e licenze**: in fondo a Impostazioni aprire **Crediti, fonti dati e licenze**, verificare i testi (IT e EN) e che i link esterni aprano il browser.

## 3. Avvisi di arrivo bus (Live Updates & allarmi)

- [ ] **Ricerca linea nell'editor**: verificare che appaiano ricerca + preferite (senza griglia ingombrante) e che cercando `METRO` compaia l'avviso che non è tracciata via GPS.
- [ ] **Strada dell'anticipo**: nell'editor avvisi trascinare il mezzo tra 5 e 15 minuti (scatto a ogni pulsante), tirarlo oltre la palina e oltre il fondo (si tende, scricchiola e torna), toccarlo da fermo (campanella o luci). Con *Riduci animazioni* si sposta senza molle; TalkBack legge solo i pulsanti.
- [ ] **Linee senza posizione**: scegliendo la linea 40 (editor e avviso rapido dalla fermata 1829) compare che l'avviso potrebbe non arrivare; con la linea 4 no.
- [ ] **Telefono su un altro fuso** (es. New York): palina, avviso rapido, avvisi settimanali, notifica e widget mostrano tutti l'ora di Torino.
- [ ] **STAR 1 e STAR 2**: cercando "star 2" o "st2" compare una sola linea, "STAR 2"; il nome è per esteso anche in alto sulla mappa, nella palina (fermata 1949), nei widget e nelle notifiche.
- [ ] **Modalità singola vs tutti i bus nella fascia**:
  - Creare una regola in modalità *Primo bus disponibile*: alla conclusione della corsa sulla fermata la finestra di oggi si chiude senza riaprirsi.
  - Creare una regola in modalità *Tutti i bus nella fascia*: al passaggio del primo bus, i bus successivi nella stessa fascia vengono tracciati correttamente.
- [ ] **Permessi Android**: verificare comportamento con permesso `POST_NOTIFICATIONS` negato/concesso e gestione del permesso opzionale *Sveglie esatte*.
- [ ] **Eliminazione regola**: toccare il cestino e verificare che compaia la finestra di conferma prima della cancellazione.

## 4. Widget schermata Home e aggiornamenti app

- [ ] **Widget Mappa 2×2 e 4×2**: aggiungere alla Home, verificare aggiornamento manuale, colori coerenti col tema scelto e nessuna sovrapposizione testi.
- [ ] **Widget Fermate Live**: aggiungere più fermate preferite e testare il selettore rapido (`1/N ›`) sul widget.
- [ ] **Widget Avvisi Preferite**: verificare visualizzazione avvisi attivi o stato *Servizio regolare*.
- [ ] **Updater in-app**: verificare *Controlla aggiornamenti* con rete attiva e comportamento offline senza crash.
