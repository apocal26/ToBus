# Deviazioni disegnate

GTT annuncia le deviazioni solo a parole. ToBus ne disegna il percorso guardando **dove passano davvero i mezzi**. È una stima, e l'app lo scrive sempre.

> **Stato: spenta per tutti** (`DetourFeed.IS_ON = false`) finché non è stata verificata in giorni feriali. Per provarla: menu di debug, "Deviazioni disegnate (in prova)".

## Come funziona

1. **Un controllo su GitHub** (`.github/workflows/detours.yml`) parte cinque volte al giorno, segue per 50 minuti le posizioni GTT delle sole linee con un avviso di deviazione e ricorda gli ultimi 8 giorni.
2. **I mezzi disegnano** (`engine.py`): quando lasciano il percorso normale e lo riprendono più avanti, la strada fatta viene ricostruita sulle vie di OpenStreetMap e sui percorsi delle altre linee GTT.
3. **L'avviso conferma** (`notices.py`): si pubblica solo ciò che supera tutte le regole qui sotto.
4. Il risultato è un piccolo file, `detours.json`, nel ramo `detours-data`. **L'app** lo legge al massimo ogni due ore.

Nessuna chiave, nessuna intelligenza artificiale, nessun credito: solo Python senza librerie aggiuntive.

## Quando una deviazione si vede

| Regola | Dove |
|---|---|
| Almeno 3 mezzi diversi, nessun tratto non visto oltre 120 m | `engine.py` |
| Un avviso GTT attivo sulla linea, non a orario o a giorni ("tutti i mercoledì") | `notices.may_detour` |
| Almeno metà della strada nuova su vie nominate nell'avviso | `run.NAMED` |
| Almeno 5 degli ultimi 6 passaggi la percorrono: a lavori finiti sparisce anche se GTT non lo dice | `run.in_force` |
| File di meno di 48 ore, deviazione vista negli ultimi 7 giorni, avviso ancora pubblicato | `DrawnDetours` |
| Gli estremi toccano il percorso mostrato e questo non la contiene già | `DrawnDetours.fitting` |

Se una regola manca, resta l'avviso GTT di sempre. Arrivi, mezzi e avvisi di arrivo non usano mai questi dati.

## Come si legge sulla mappa

La strada deviata tiene il **colore del suo verso**, con un bordo rosso e frecce nel senso di marcia; il tratto non percorso diventa grigio. Tutta rossa non andava bene: dove i due versi passano nella stessa via non si distinguevano.

## Le fermate

- **Saltata** (✕ su grigio): fermata della linea lontana dalla strada nuova. Il testo dice "probabilmente non passa da qui".
- **Servita per ora** (✓ su verde): lo scrive GTT nell'avviso.
- **Non confermata** (? su bianco): fermata di altre linee sul lato giusto della strada nuova. Mai chiamarla "servita": una sosta non lo prova, perché i mezzi si fermano spesso anche ai semafori.

## Misure (mezzi veri del 25/12/2026, giorno festivo)

- Circa 540 casi con risposta nota (al motore si dà un percorso normale falso): 495 disegni giusti; 14 in cui è il tracciato GTT a non coincidere con i mezzi; 25 che finiscono un po' prima; 7 non trovati; 2 sbagliati di circa 50 m.
- 118 percorsi regolari per tutto il giorno: 2 falsi allarmi, entrambi senza un avviso e quindi non pubblicabili.
- Fermate provvisorie: su 353 indicate, 332 servite davvero (94%).

**Da verificare nei feriali.** I casi con risposta nota non sono deviazioni reali: di queste, nei giorni festivi, non ne è stata pubblicata nessuna. Dal 28/12 circolano 2, 6, 27, 50, 63, 66, 68 e 75. Le linee 91, 92 e 94 riprendono solo il 4/1/2027 con 6-8 corse al giorno: per raccogliere tre mezzi possono servire diversi giorni.

## Manutenzione

Di norma **niente**. Ogni esecuzione si vede nella scheda *Actions* del repository, "Detours".

- **Parte da sola solo dal ramo `main`.** Sui rami `chore/**` fa una prova di 3 minuti quando cambia il codice, senza pubblicare.
- **Un'esecuzione rossa ogni tanto** non è un problema: resta il file precedente. L'errore è scritto nella pagina dell'esecuzione. Se fallisce per più di due giorni le deviazioni spariscono dall'app, e basta.
- **GitHub sospende i controlli dopo 60 giorni senza attività nel repository.** I commit del controllo dovrebbero contare come attività, ma non è garantito: se si ferma, *Actions › Detours › Enable workflow*.
- **Togliere subito tutto:** *Actions › Detours › Run workflow*, spuntare "Emergency". L'app si aggiorna entro due ore, il controllo successivo può però ripubblicare: per fermarlo del tutto, *Disable workflow*.
- **Accendere la funzione per tutti:** `IS_ON = true` in `DetourFeed.kt` e una nuova versione dell'app.

Provare sul PC:

```bash
python3 -m unittest discover tools/detours
python3 tools/detours/run.py --state /tmp/detours --out /tmp/detours.json --minutes 5
```
