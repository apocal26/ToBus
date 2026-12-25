# Compiti per un altro agente AI

Documento di lavoro temporaneo: si cancella quando i compiti sono chiusi. Scritto il 25/12/2026.

Sei un agente che continua lo sviluppo di **ToBus**, app Android (Kotlin, Jetpack Compose) che mostra bus, tram e metro di Torino in
tempo reale. La prossima versione è la **1.2.0**. Un altro agente segue i dati, il vetro e le deviazioni, e rivedrà il tuo lavoro prima
di unirlo. Qui sotto trovi tutto il necessario: non serve esplorare il progetto da capo.

## Prima di cominciare

```bash
git fetch origin
git checkout -b chore/v1.1.1-rifiniture origin/chore/v1.1.1
```

Lavora **solo** su `chore/v1.1.1-rifiniture`. Il nome dice 1.1.1 per motivi storici: la versione è la 1.2.0.

Serve JDK 21 e l'Android SDK (`JAVA_HOME` e `ANDROID_HOME` impostati). Prima di toccare qualcosa, e prima di ogni commit:

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Al 25/12 sera i test sono 829, tutti verdi. La CI di GitHub parte da sola a ogni push sui branch `chore/**`, in inglese e in UTC: un test
che controlla testi italiani deve chiamare `AppLocale.setTestLocaleOverride(true)` prima e `setTestLocaleOverride(null)` in `@After`.

### Vietato

- Commit, push, merge o PR verso `main`; push su `chore/v1.1.1`; force push; tag `v*`; avviare `release-apk.yml`.
- Toccare `backup/ui-2026-12-25` (copia di sicurezza dell'interfaccia).
- Modificare: `data/` (salvo leggere), `map/`, `notifications/`, `widget/`, `ui/glass/`, il ViewModel, l'updater, la firma,
  `applicationId`, `build.gradle.kts`, i workflow. Un errore lì può far perdere un bus a qualcuno.
- Indebolire, saltare o cancellare test. Se un test sembra sbagliato, scrivilo nel resoconto e lascialo com'è.
- Togliere o "semplificare" animazioni, molle, vibrazioni ed effetti vetro: sono voluti.
- Aggiungere dipendenze, chiavi o servizi. Mettere dati personali in codice, commit o documenti.
- Interrogare i servizi di trasporto con script tuoi.

Se per finire un compito serve uscire da questi limiti, fermati su quel compito, scrivi perché e passa al successivo.

### Regole del progetto

- **Due stili**: ogni schermata esiste in `LIQUID_GLASS` (scuro, vetro) e `MATERIAL_EXPRESSIVE` (chiaro/scuro, colori del telefono).
  Una modifica vale solo se funziona in entrambi: `ToBusTheme(visualStyle = AppVisualStyle.…)`, `ToBusThemeTokens.isExpressive`.
- **Testi**: sempre `tr("italiano", "english")` (`data/model/AppLocale.kt`), frasi brevi, punto di vista del passeggero.
- **Codice**: commenti in inglese che spiegano il *perché* e il caso reale, non il *cosa*. Niente refactoring di contorno.
- **Commit**: uno per intervento, stile `fix(ui): …` / `docs: …`, in inglese, così ciascuno si annulla da solo con `git revert`.
- **Prova prima**: per un difetto scrivi il test che fallisce, poi la correzione. Se non lo riproduci, scrivilo e passa oltre.
- **Onestà**: distingui sempre "visto sullo schermo", "coperto da un test" e "non verificato".

I percorsi qui sotto partono da `app/src/main/java/com/tobus/`; i test da `app/src/test/java/com/tobus/`.

---

## Compito 1. Quello che si perde ruotando il telefono

**Problema.** Alcuni stati sono in `remember`: ruotando, Android ricrea l'activity e li azzera. L'utente vede sparire una finestra di
conferma o richiudersi ciò che aveva aperto.

| File | Variabile | Come salvarla |
|---|---|---|
| `ui/screens/StopArrivalAlertsScreen.kt:151` | `pendingDeleteRule: StopArrivalAlertRule?` | Salva solo l'`id` in `rememberSaveable` e ritrova la regola nell'elenco corrente |
| `ui/screens/WidgetStudioScreen.kt:200` | `pendingImportBackup: ToBusConfigBackup?` | Salva il testo JSON già letto e ridecodificalo con il codec esistente (`ToBusConfigBackupCodec`) |
| `ui/components/StopSearchTabComponents.kt:187` | `expandedByHubKey: Map<String, Boolean>` | `rememberSaveable` con un `Saver` che usa una lista di stringhe |
| `ui/components/StopSearchCards.kt:531` | `showAllPoles` | `rememberSaveable(hub.groupKey, hub.poles.size)` |
| `ui/screens/MapAlertsDialogComponents.kt:784` | `isExpanded` di un avviso | `rememberSaveable(alert.id, alert.headerText)` |

**Casi limite.**
- La regola da eliminare non esiste più al ritorno: la finestra si chiude, nessun errore, non si elimina altro.
- Il backup è troppo grande per lo stato salvato (Android ne accetta poco, qualche centinaio di KB in tutto): oltre 100 KB non salvarlo,
  la conferma si chiude come oggi. Un'eccezione qui farebbe chiudere l'app. Il JSON non va mai scritto nei log.
- Gli elementi stanno in liste pigre: la chiave dell'elemento deve essere stabile, o lo stato finisce sulla riga sbagliata.
- Lascia stare `isDragging…`, `isDismissing…` e gli stati di caricamento: devono azzerarsi.

**Verifica.** Aggiungi i casi a `ui/OpenSheetsRotationTest.kt`, che usa già `StateRestorationTester` ed
`emulateSavedInstanceStateRestore()`: stesso schema, un test per riga, più "regola sparita" e "backup troppo grande". Il contenuto di un
`Dialog` sfugge al tester: prova il composable interno, come fa già `theTimetableKeepsTheChosenDay`.

**Fatto quando** ogni test nuovo falliva prima della correzione e passa dopo.

## Compito 2. Schermate mai viste in inglese, con testo grande e su tablet

**Problema.** Le parti più recenti sono state guardate in italiano, su un telefono, con testo normale. Potrebbero tagliare parole.

**Da guardare**, nei due stili:

| Schermata | File | Non ancora vista con |
|---|---|---|
| Biglietto nascosto in fondo alle Impostazioni | `ui/onboarding/SettingsPassEasterEggOverlay.kt` | inglese, testo grande, tablet |
| Impostazioni, sezioni Aspetto e Mappa | `ui/screens/SettingsSections.kt` | testo grande |
| Avviso "fermata sospesa/spostata" nella scheda fermata | `ui/screens/StopArrivalsInspectorCard.kt` | inglese, testo grande |
| Scheda fermata senza arrivi, con la pensilina | `ui/screens/StopArrivalsInspectorCard.kt` | testo grande |
| Avvisi salvati con una fermata sospesa | `ui/screens/StopArrivalAlertsScreen.kt` | tablet, testo grande |
| Messaggi "dati mancanti" con il semaforo | `ui/screens/SignalLight.kt`, `MapScreenOverlays.kt`, `MapAlertsDialog.kt` | inglese, tablet |
| Aggiunta di un widget dalle Impostazioni | `ui/components/WidgetConfiguratorChrome.kt`, `WidgetLinePicker.kt` | inglese, testo grande, tablet |

**Come.** Con un emulatore (Android 14 o più recente):

```bash
adb shell settings put system font_scale 1.5
adb shell wm size 3360x2100
adb shell wm density 320
```

La lingua si cambia per la sola app dalle impostazioni di Android. Alla fine rimetti a posto: `font_scale 1.0`, `wm size reset`,
`wm density reset`. Il biglietto si apre continuando a scorrere oltre il fondo delle Impostazioni.
Senza emulatore usa i test: guarda `ui/LargeTextLabelsTest.kt`, che misura se un'etichetta viene tagliata.

**Correggi solo** testo tagliato, sovrapposto o irraggiungibile, con la modifica più piccola: `maxLines` + `softWrap`, `FlowRow`,
`weight(1f, fill = false)`, scorrimento. Non cambiare gerarchia, colori, forme o dimensioni con testo normale. Attenzione:
`widthIn(max = …)` messo dopo `fillMaxWidth()` non ha effetto. Una parola che va a capo da sola non è un difetto.

**Fatto quando** hai una riga per ogni casella della tabella: vista e a posto, corretta (con commit), o non verificata e perché.

## Compito 3. Lettore di schermo (TalkBack)

**Problema.** Nel codice ci sono circa 119 `contentDescription = null`. Quasi tutti sono giusti: l'icona è decorativa accanto a un testo.
Vanno trovati quelli su un elemento **toccabile senza alcun testo**.

**Passi.**
1. `grep -rn "contentDescription = null" app/src/main/java/com/tobus/ui` e, per ciascuno, guarda se il contenitore toccabile ha un testo
   o una sua descrizione.
2. Le miniature disegnate (bus, tram, palina, biglietto, strada dell'anticipo) sono decorative: non aggiungere descrizioni.
3. In `ui/components/HiddenDebugMenuDialog.kt:226` e `HistoricTramDebugPreviewDialog.kt:171` la descrizione è solo italiana: usa `tr`.
4. La goccia che si trascina nei selettori è un di più: con TalkBack si sceglie toccando l'opzione, e così deve restare.

**Verifica.** Un test per ogni correzione, sul modello di `ui/SelectedStateAccessibilityTest.kt`. Non aggiungere descrizioni a elementi il
cui testo viene già letto: TalkBack lo direbbe due volte.

## Compito 4. Bozza delle note di rilascio 1.2.0

**File da creare:** `docs/NOTE_RILASCIO_1.2.0.md`, in italiano. Non creare la release né il tag.

**Fonte:** `git log --no-merges --reverse origin/main..HEAD` (circa 200 commit). Leggi anche il corpo dei commit, non solo il titolo.

**Per chi:** chi prende il bus, non chi programma. Quindi:
- apri con 3 o 4 righe su ciò che cambia davvero nell'uso quotidiano;
- poi quattro sezioni: *Dati più affidabili*, *Avvisi e notifiche*, *Aspetto e animazioni*, *Widget*; al massimo 6 punti ciascuna;
- raggruppa: dieci correzioni sullo stesso argomento sono un punto solo, con un esempio concreto;
- non nominare classi, protocolli o indirizzi di server;
- niente percentuali o promesse ("dati perfetti", "mai più ritardi"): solo fatti che si trovano nei commit;
- una riga sulla licenza: dalla 1.2.0 ToBus è **GPL-3.0**, le versioni fino alla 1.1.0 restano MIT;
- una riga: preferiti, avvisi e widget della 1.1.0 restano al loro posto.

**Non scrivere** che l'app disegna il percorso delle deviazioni: è in prova e non è nell'app.

**Verifica.** Accanto a ogni punto metti in un commento HTML (`<!-- abc1234 -->`) i commit da cui viene, così chi rivede può controllare.

## Compito 5. Aggiornare la checklist manuale

**File:** `docs/MANUAL_TEST.md`. Mantieni forma e stile: una casella, nome in grassetto, cosa fare, cosa deve succedere.

Aggiungi, togliendo eventuali voci ormai superate:

- **Ritorno della rete**: modalità aereo per 30 secondi con una linea aperta; tolta la modalità aereo, mezzi e fermata si aggiornano da
  soli in pochi secondi, senza toccare nulla.
- **Goccia trascinabile**: nella barra in basso, nelle schede Linee/Fermate, nei selettori delle Impostazioni e negli avvisi il dito
  trascina la goccia, che si allunga, scatta a ogni voce, si schiaccia ai bordi e sceglie dove la lasci. Toccare funziona come prima e
  scorrere la pagina partendo da un selettore non cambia nulla.
- **Interruttori**: si accendono e si spengono anche trascinando.
- **Colori sulle mappe chiare**: con `Chiaro` e `Classico` percorso, mezzi e pallini di direzione hanno tinte più scure e uguali tra loro.
- **Due direzioni**: dove andata e ritorno passano sulla stessa via, le due linee sono affiancate, non sovrapposte.
- **Vetro e risparmio energetico**: con il risparmio energetico attivo il vetro diventa più semplice e tutto resta leggibile.
- **Biglietto nascosto**: oltre il fondo delle Impostazioni; si gira, stampa curiosità da strappare, e chiudendolo esce verso il basso.
- **Fermata sospesa o spostata**: il motivo compare nella scheda, nell'editor degli avvisi, nella notifica e nel widget.
- **Messaggi di errore**: con i server GTT irraggiungibili l'app dice che i dati mancano, mai "nessun arrivo".
- **Widget Fermate e Avvisi**: nuovo aspetto, nei due stili, con telefono in tema chiaro e scuro.

Spunta solo ciò che hai provato davvero su un telefono: se non ne hai uno, lascia tutte le caselle vuote.

## Compito 6. README (solo se avanza tempo)

`README.md` descrive la 1.1.0. Aggiorna le frasi non più vere e aggiungi al massimo 5 righe sulle novità più utili, prese dal compito 4.
Non toccare le immagini, la sezione privacy, le fonti dati e le note legali.

---

## Ordine e consegna

Ordine: 1, 4, 5, 3, 2, 6. Meglio tre compiti chiusi bene che sei a metà. Fai push dopo ogni compito e controlla che la CI sia verde.

Alla fine crea `docs/RESOCONTO_AGENTE.md` con, per ogni compito: cosa è stato fatto e in quale commit; quali test sono stati aggiunti; cosa
hai visto davvero e su che dispositivo; cosa resta o non hai potuto verificare; dubbi e difetti notati ma non toccati. Non unire il
branch: lo farà l'altro agente dopo averlo rivisto.
