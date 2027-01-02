# Deviazioni disegnate

GTT annuncia le deviazioni solo a parole. ToBus ne disegna il percorso guardando **dove passano davvero i mezzi**. È una stima, e l'app lo scrive sempre.

> **Stato: attiva dalla 1.2.0** (`DetourFeed.IS_ON = true`), dopo le prove del 27, 28 e 29/12/2026 su tutta la rete.

## Come funziona

1. **Un controllo su GitHub** (`.github/workflows/detours-watch.yml`) segue dalle 6 alle 20 le posizioni GTT delle sole linee con un avviso di deviazione e ricorda gli ultimi 8 giorni. Sono giri di 115 minuti, uno ogni due ore. Ogni 10 minuti ricontrolla tutto con le stesse regole e, **se un disegno cambia, lo pubblica subito**.
2. **I mezzi disegnano** (`engine.py`): quando lasciano il percorso normale e lo riprendono più avanti, la strada fatta viene ricostruita sulle vie di OpenStreetMap e sui percorsi delle altre linee GTT.
3. **L'avviso conferma** (`notices.py`): si pubblica solo ciò che supera tutte le regole qui sotto.
4. Il risultato è un piccolo file, `detours.json`, nel ramo `detours-data`. **L'app** lo legge al massimo ogni 10 minuti.

Nessuna chiave, nessuna intelligenza artificiale, nessun credito: solo Python senza librerie aggiuntive.

## Quando una deviazione si vede

| Regola | Dove |
|---|---|
| Almeno 3 mezzi diversi, nessun tratto non visto oltre 120 m | `engine.py` |
| Fino a 200 m non visti solo se almeno 5 mezzi concordano **e** lo stesso avviso nomina le strade di quel tratto; mai al posto di un percorso visto per intero (17 del 2/1/2027: sei mezzi d'accordo, scartati per 136 m) | `engine.py`, `run.py` |
| Un avviso GTT attivo sulla linea, non a giorni o a ore che si ripetono ("tutti i mercoledì"). I lavori di un solo giorno, da almeno 4 ore, valgono nelle loro ore | `notices.may_detour` |
| Almeno metà della strada nuova su vie nominate nell'avviso | `run.NAMED` |
| Almeno 5 degli ultimi 6 passaggi la percorrono: a lavori finiti sparisce anche se GTT non lo dice | `run.in_force` |
| Nessun mezzo visto dal telefono sul tratto lasciato fuori: basta uno che ci avanzi di 80 m e il disegno sparisce subito | `data/model/detours/DetoursDrivenNoMore.kt` (`DetoursDrivenNoMore`) |
| File di meno di 48 ore, deviazione vista negli ultimi 7 giorni, avviso ancora pubblicato | `data/model/detours/DrawnDetour.kt` (`DrawnDetours`) |
| Gli estremi toccano il percorso mostrato e questo non la contiene già | `data/model/detours/DrawnDetour.kt` (`DrawnDetours.fitting`) |

Se una regola manca, resta l'avviso GTT di sempre. Arrivi, mezzi e avvisi di arrivo non usano mai questi dati.

## Come si legge sulla mappa

La strada deviata tiene il **colore del suo verso**, con un sottile bordo rosso e le stesse frecce del percorso; il tratto non percorso viene tolto dalla linea e resta come un tratteggio grigio sottile, uno solo se i due versi lasciano la stessa via. Larghezza e posto sono quelli del percorso normale, e i due capi vengono portati **nel solo disegno** fin sulla linea (`joinedToRoute`): larga il doppio e staccata di qualche metro sembrava un errore (30/12/2026). Quando la linea si traccia, la deviazione parte appena la penna arriva al bivio. Tutta rossa non andava bene: dove i due versi passano nella stessa via non si distinguevano.

## Le fermate

- **Saltata** (✕ su grigio): fermata della linea lontana dalla strada nuova. Il testo dice "probabilmente non passa da qui".
- **Servita per ora** (✓ su verde): lo scrive GTT nell'avviso. Di solito con il numero; a parole solo nella forma "corso IV Novembre dopo via Caprera (in comune con linea 10)", come per la 17 nei giorni di partita (2/1/2027). Vale se sulla strada nuova c'è **una sola** fermata di quella linea con quel nome, percorsa nello stesso verso e davvero prima o dopo l'incrocio. Una fermata che non è nell'orario GTT non si può mostrare.
- **Non confermata** (? su bianco): fermata di altre linee sul lato giusto della strada nuova. Mai chiamarla "servita": una sosta non lo prova, perché i mezzi si fermano spesso anche ai semafori.

## Misure

### Deviazioni vere (registrazioni del 27, 28 e 29/12/2026, tutta la rete)

Rifacendo passare tre giorni interi di posizioni negli stessi orari del controllo su GitHub:

| Linea | Che cosa è successo davvero | Che cosa si pubblica |
|---|---|---|
| 68+ | Largo Dora Firenze e corso Regio Parco al posto del ponte, nei due feriali | Da lunedì alle 9:40 a martedì sera: 10 mezzi, 22 passaggi, 94% su vie nominate da GTT, nessun mezzo sul percorso normale |
| VE1 e 42 | Via De Sanctis e via Monginevro, domenica; finita lunedì mattina | VE1 domenica pomeriggio, poi più nulla. La 42 ha avuto troppo pochi mezzi nelle ore seguite |
| STAR 1 | Corso Vittorio e via XX Settembre, solo martedì dalle 7 alle 18 | Martedì alle 17:40; sparisce alle 18 |

- **Nessuna deviazione falsa** in 20 pubblicazioni simulate. Senza la regola dell'avviso sarebbero uscite la 72 e la 43, che hanno solo varianti di percorso non scritte nell'orario.
- **Quasi tutte le altre annunciate** (2, 6, 27, 63, 66, 68, 75) sono già nel percorso ufficiale GTT: la mappa normale è giusta e non c'è nulla da disegnare. Vedere poche deviazioni è quindi normale.
- **Spegnimento dal telefono:** mai scattato per errore in tre giorni sulla 68+; sulla 42 alle 11:10 del lunedì in cui i lavori sono finiti, sulla STAR 1 alle 18:32. Se il tratto lasciato fuori è corto (68+: 116 m) può non accorgersene: allora decide il controllo successivo.
- **Un solo autobus con il segnale disturbato** aveva fatto girare la 68+ attorno a un isolato: ora chi è visto sul percorso normale non può confermare un disegno che passa altrove (`engine.judge`).
- **Fermate non confermate, perché 18 m:** nell'orario GTT, tra le fermate sul lato giusto della strada, quelle entro 15 m sono della linea 94 volte su 100, quelle tra 18 e 24 m una su sei. Allargare aggiungerebbe quasi solo fermate dietro l'angolo.

### Prove con risposta nota (mezzi veri del 25/12/2026, giorno festivo)

- Circa 540 casi con risposta nota (al motore si dà un percorso normale falso): 495 disegni giusti; 14 in cui è il tracciato GTT a non coincidere con i mezzi; 25 che finiscono un po' prima; 7 non trovati; 2 sbagliati di circa 50 m.
- 118 percorsi regolari per tutto il giorno: 2 falsi allarmi, entrambi senza un avviso e quindi non pubblicabili.
- Fermate provvisorie: su 353 indicate, 332 servite davvero (94%).

**Limiti noti.** Le linee con pochi mezzi (91, 92, 94: 6-8 corse al giorno) possono richiedere giorni per raccoglierne tre. I percorsi limitati, dove il mezzo torna indietro prima del capolinea, non si disegnano: resta l'avviso GTT.

### Pubblicare durante il giro (2/1/2027)

Il 2/1/2027 la 17 era deviata dalle 9 per una partita. Il giro delle 8:13 la seguiva già, ma si pubblicava solo alla fine: la deviazione non poteva comparire prima delle 11:33. Tre giorni registrati, rigiocati con le stesse regole nei due modi:

| Linea | 80 minuti, pubblicati alla fine | Giri attaccati, controllo ogni 10 minuti |
|---|---|---|
| 42, domenica 27 | 17:33 | 12:03 |
| VE1, domenica 27 | 17:33 | 16:13 |
| 68+, lunedì 28 | 9:33 | 9:13 |
| STAR 1, martedì 29: compare | 17:33 | 16:13 |
| STAR 1, martedì 29: sparisce (lavori fino alle 18) | 19:33 | 18:03 |

Oltre 200 controlli invece di 18: **le stesse deviazioni, nessuna in più e nessuna che va e viene**. Il tempo che resta è quello in cui passano tre mezzi diversi, e non si accorcia.

Un controllo anticipato non pubblica se mancano le strade di OpenStreetMap o la memoria dei giorni prima: resta il file precedente.

## Manutenzione

Di norma **niente**. Ogni esecuzione si vede nella scheda *Actions* del repository, "Detours".

- **Perché una deviazione non è disegnata?** Lo dice il registro dell'esecuzione, una riga per linea e verso: `too few` (servono più mezzi), `agree on nothing` (i mezzi non fanno la stessa strada, con il numero massimo d'accordo), `in force False` (gli ultimi mezzi sono tornati sul percorso normale), `named` sotto 50% (la strada nuova non è quella scritta nell'avviso). Quasi sempre è giusto così.

- **Chi la fa partire:** un servizio cron esterno, con `workflow_dispatch`, alle 6:13, 8:13 e così via ogni due ore. Gli orari scritti nel workflow sono solo una riserva: GitHub li rispetta di rado. Se il servizio passa `minutes`, deve valere 115.
- **Parte da sola solo dal ramo `main`.** Sui rami `chore/**` fa una prova di 3 minuti quando cambia il codice, senza pubblicare.
- **Un'esecuzione rossa ogni tanto** non è un problema: resta il file precedente. L'errore è scritto nella pagina dell'esecuzione. Se fallisce per più di due giorni le deviazioni spariscono dall'app, e basta.
- **GitHub sospende i controlli dopo 60 giorni senza attività nel repository.** I commit del controllo dovrebbero contare come attività, ma non è garantito: se si ferma, *Actions › Detours › Enable workflow*.
- **Togliere subito tutto:** *Actions › Detours › Run workflow*, spuntare "Emergency": ferma anche il giro in corso. L'app si aggiorna entro 10 minuti circa (mezz'ora fino alla rc_4), il controllo successivo può però ripubblicare: per fermarlo del tutto, *Disable workflow*.
- **Spegnere la funzione in una nuova versione:** `IS_ON = false` in `app/src/main/java/com/tobus/data/remote/DetourFeed.kt`. Il resto dell'app non se ne accorge.

Provare sul PC:

```bash
python3 -m unittest discover tools/detours
python3 tools/detours/run.py --state /tmp/detours --out /tmp/detours.json --minutes 5
```
