# Stato dello sviluppo

File di lavoro: chi riprende lo sviluppo (anche una sessione automatica) parte da qui.
Repository: `fz1101hub/Mio-Treno-Binario`, push diretto su `main`.

## Riferimenti

- Progetto grafico (canvas): https://claude.ai/artifact/VJMXu7aewWMjsRGtkJLMrq (pagine «M3» = Android, «iPhone» = iOS)
- Piano di lavoro: https://claude.ai/artifact/TR4uRxP1V5ddMhAriSkfEF
- Skill Alexa v20.3: progetto separato, già pronto

## Come si compila e come si leggono gli esiti

Tutto gira su GitHub Actions (nell'ambiente di sviluppo mancano Android SDK e Xcode, e Maven Central è bloccato).

| Workflow | Cosa fa | Esito su `ci-risultati` |
|---|---|---|
| `android.yml` | test del core (JVM), APK Android e Wear OS | `android/` (ESITO.txt, errori.txt, coda.txt, test/) |
| `ios.yml` | XCFramework del core, XcodeGen, build simulatori iPhone e Watch | `ios/` (ESITO.txt, *.errori.txt, *.coda.txt) |
| `telefono.yml` | «Telefono virtuale»: l'app ottimizzata (R8) usata davvero su Android 8, 12, 14 e 16 e su Wear OS | `telefono/` (esito.md e immagini di ogni passo); se va tutto bene gli APK vanno sul ramo `apk-prova` |
| `orari.yml` | orario ferroviario per Pianifica (lunedì e giovedì) | `orari/` (rapporto.md, orario.bin); per le app sul ramo `dati-treni` |
| `citta.yml` | orari di metro, tram e bus (lunedì); con «esplora» guarda che cosa c'è nel catalogo nazionale | `citta/`, pacchetti sul ramo `orari-citta`; per le app sul ramo `dati-citta` |
| `ricognizione.yml` | versioni disponibili di librerie, Xcode e simulatori | `ricognizione/` |
| `rilascio.yml` | build di rilascio firmate (se ci sono i secret), TestFlight | `rilascio/android`, `rilascio/ios` |

Leggere un esito: `git fetch origin ci-risultati && git show origin/ci-risultati:android/ESITO.txt`.
Gli APK di prova sono sul ramo `apk-prova`: la versione ottimizzata, pubblicata solo se i telefoni virtuali la usano senza errori. Anche
`ios.yml` usa l'app su un iPhone simulato (`iosApp/Percorso`, immagini in `telefono/iphone`).

**Dati per le app.** I rami `dati-treni` e `dati-citta` hanno una cartella per formato (`MTO2`, `MTU2`) e un commit solo
(`.github/scripts/pubblica-dati.sh`): un'app vecchia continua a trovare il suo formato. Se una fonte sta per finire o non si aggiorna più,
`tools/orari/controlla_scadenze.py` fa diventare rosso il lavoro e GitHub manda una mail.

**Versione ottimizzata.** R8 è acceso per entrambe le app nel `build.gradle.kts` della radice, con le regole in `gradle/r8.pro`: senza quelle
regole WorkManager e i widget si chiudono all'avvio, e se ne accorgono solo i telefoni virtuali.

Per compilare in locale con gli orari dentro l'app (servono `gh` e `GITHUB_REPOSITORY=fz1101hub/Mio-Treno-Binario`):
`bash .github/scripts/orario-pubblicato.sh androidApp/src/main/assets/orario/orario.bin` (prende anche `linee.bin`) e
`bash .github/scripts/citta-pubblicate.sh androidApp/src/main/assets/citta` (le cartelle esatte sono in `android.yml` e `ios.yml`).

## Versioni

Kotlin 2.4.21, AGP 9.5.3, Gradle 9.9.3, Compose BOM 2025.10.01, Ktor 3.3.1, kotlinx-serialization 1.13.0,
Xcode 26.0.1 in CI per il framework. Con AGP 9 le app Android usano il Kotlin integrato (niente plugin
`kotlin-android`) e `shared/` usa il plugin `com.android.kotlin.multiplatform.library` (blocco `kotlin { android {} }`).

## Decisioni prese

- Core comune in Kotlin Multiplatform (`shared/`); iOS e Android sempre allineati nelle funzioni, ognuno con il suo aspetto nativo (iOS: Liquid Glass).
- Nessun server, nessuna pubblicità, open source Apache 2.0, copyright «Francesca».
- Identificativi: `it.miotreno.app` (Android, Wear OS con lo stesso id, iOS), `it.miotreno.app.watchkitapp`.
- Lingue: it, en, fr, es, de, pt. Testi unici in `shared/testi/testi.tsv`; la build fallisce se manca una traduzione.
- Tutte le 19 funzioni spente al primo avvio; si scelgono nel primo avvio o in Impostazioni › Funzioni.
- Temi: c'è la voce Tema con «Binario»; gli altri 7 si sviluppano dopo.
- Sincronizzazione: motore LWW per voce con orologio ibrido (`shared/.../sincro`). Telefono → orologio:
  Data Layer su Wear OS, WatchConnectivity su Apple Watch. Tra dispositivi Apple: iCloud. Tra telefoni qualsiasi: Allinea.
- Cotral: si usa anche senza licenza pubblicata, citando la fonte.
- Android Auto: resta (categoria POI). CarPlay: widget small e Live Activity, niente app completa.
- Google Cloud rimandato.
- **Il tempo reale vince** (deciso con Francesca il 28 dicembre 2026). Quando lefrecce.it, ViaggiaTreno o il flusso di un'azienda rispondono, vale
  quello che dicono loro. L'orario sul telefono serve senza rete, per le imprese che lefrecce.it non vende (Italo, le ferrovie
  regionali) e per «Dove vado in giornata». Per i treni di Trenitalia e Trenitalia Tper (`PackOrario.suLefrecce`) `UnisciSoluzioni` non
  aggiunge quelli che lefrecce.it non propone: quel giorno non viaggiano. `TempoRealeVeroTest` controlla a ogni build che i due orari
  abbiano gli stessi treni, che ViaggiaTreno risponda e che i suoi ritardi siano quelli dei monitor di RFI.
- **Due fonti per la partenza.** Nell'ultima mezz'ora binario e ritardo di dove si sale si confermano con il monitor di RFI della stazione
  (`ViaggiaTreno.confermato`, `InterpreteMonitor.conferma`; nei tabelloni `TabelloneCompleto`). Il binario del monitor vince: il 28 dicembre 2026
  a 2 minuti dalla partenza ViaggiaTreno ne aveva ancora uno vecchio. Il ritardo resta quello di ViaggiaTreno, che è al minuto (il monitor va di 5
  in 5), tranne quando non lo sa ancora o è rimasto indietro. Se ViaggiaTreno non risponde bastano i monitor; se non rispondono nemmeno loro
  l'app scrive «Ritardi non disponibili», mai «Tempo reale» (`SaluteFonti.aggiornati`).

## Fatto

- [x] Repository: LICENSE, NOTICE, README, questo file
- [x] CI: Android/Wear OS, iOS/watchOS, ricognizione; esiti sul ramo `ci-risultati`
- [x] `shared/`: modelli, client ViaggiaTreno (HTTPS, e HTTP solo dove è lui a rimandarci), interprete tollerante, ora italiana,
      sincronizzazione LWW, 19 funzioni, regole indennizzo e puntualità, testi in 6 lingue — 29 test verdi
- [x] Android: partenze/arrivi (aggiornamento ogni minuto, ritardatari di 2 ore prima), treno per numero,
      andamento, preferiti, funzioni, informazioni, primo avvio, tema chiaro e scuro
- [x] Wear OS: partenze delle stazioni preferite ricevute dal telefono
- [x] iPhone e Apple Watch: stesse schermate in SwiftUI
- [x] Navigazione come nel canvas: schede Pianifica / Partenze / Per te (impostazioni dall'icona in Per te)
- [x] Pianifica con lefrecce.it: soluzioni con cambi, prezzo, dettaglio tratte, stato di ogni treno
- [x] Widget prossime partenze: Glance (Android), WidgetKit (iPhone: Home, blocco, CarPlay small)
- [x] Wear OS: tile e complicazione; Apple Watch: complicazioni e Smart Stack (estensione WidgetKit)
- [x] Sincronizzazione: iCloud chiave-valore su iPhone (spenta di default), file «Allinea» su entrambe
- [x] Segui un treno: Android con notifica fissa (servizio in primo piano «specialUse», aggiornata ogni minuto);
      iPhone con Live Activity (blocco e Dynamic Island) aggiornata dall'app e al ritorno in primo piano
- [x] Tratte salvate (stella nei risultati), in Per te con i prossimi tre treni e il Ritorno
- [x] Funzioni non ancora sviluppate mostrate spente con «In arrivo» (`Funzione.DISPONIBILI` nel core)
- [x] Segui: avvisi una volta sola (binario, ritardo +5′, soppressione), Live Update Android 16,
      aggiornamento in background su iPhone (BGAppRefreshTask)
- [x] Italo in Viaggio: treni Italo nei tabelloni delle stazioni servite e corse Italo apribili
- [x] Funzioni disponibili: Vista semplice, Piano B, Riepilogo del mattino, Spese per il 730, Cambio orario,
      Il tuo mese, Il tuo anno, Indennizzo dell'abbonamento, Viaggi di lavoro, Lavori e bus sostitutivi,
      Calendario, Accessibilità e Sala Blu, Stima, Arrivo in stazione, Non perdere l'ultimo treno, Sveglia
- [x] Riepilogo del mattino: Android con sveglia inesatta alle 7:30 (feriali); iPhone con notifiche
      programmate e aggiornamento in background verso le 7:15
- [x] Android Auto (categoria POI): stazioni preferite e prossime partenze con ritardo e binario
- [x] Abbonamento (Per te › Abbonamento): tessera con scadenza, promemoria per il rinnovo (nessuno / 1 / 3 / 7
      giorni prima, alle 9; spento all'inizio), storico sincronizzato e spese per il 730 (19% fino a 250 €)
- [x] Orari salvati: «Salva orario» (menu ⋯) in risultati, tabellone e corsa; fotografie che si aprono senza
      rete, solo su questo dispositivo (file `orari.json`, massimo 30), da rinominare o eliminare in Per te
- [x] Widget «La tua tratta» (Glance e WidgetKit): prossimi tre treni della prima tratta, dalle 13 il ritorno
- [x] Funzione Cambio orario: in Per te, dal mese prima a una settimana dopo il cambio (seconda domenica di
      dicembre e giugno), confronto dei treni di punta di ogni tratta tra il martedì prima e quello dopo
- [x] Diario dei viaggi (`viaggi.json`, solo sul dispositivo): ogni treno seguito fino all'arrivo diventa un viaggio
- [x] Funzioni Il tuo mese / Il tuo anno in treno: viaggi, in orario, minuti persi, barre per settimana o mese,
      treno più e meno affidabile, ritardo più lungo; elenco dei viaggi del mese con eliminazione
- [x] Funzione Indennizzo dell'abbonamento (misure ART, delibera 106/2018): stima dal diario dei viaggi del mese
      (almeno 5 viaggi; spetta se ≥ 10% oltre 15 minuti o soppressi), importo 10% (annuale: 1/12 del 10%)
- [x] Funzione Viaggi di lavoro: i viaggi del diario si segnano come lavoro con il prezzo; esportazione CSV
      (separatore «;», totale in fondo) con «Salva file» su Android e condivisione su iPhone
- [x] Funzione Lavori e bus sostitutivi: in Per te gli avvisi RFI (feed RSS nazionale) degli ultimi 30 giorni che
      nominano le stazioni delle tratte o le loro città; la sera (18:30, sveglia inesatta su Android, BGAppRefresh
      su iPhone) una notifica per gli avvisi nuovi. La prima volta segna come visti quelli già presenti
- [x] Funzione Calendario: legge sul telefono gli appuntamenti dei prossimi 14 giorni con un luogo; se la città
      è un'altra, propone il treno dalla stazione della prima tratta che arriva 30 minuti prima (a lefrecce
      va solo il nome della città). Permesso chiesto quando si accende (READ_CALENDAR; EventKit accesso completo)
- [x] Funzione Accessibilità e Sala Blu: in Per te tempi di prenotazione, numeri (02 32 32 32, 800 90 60 60),
      Sala Blu Online e stato di ascensori e rampe RFI; promemoria nei risultati di Pianifica. Lo stato degli
      ascensori per stazione non ha un'API pubblica: per ora è un collegamento alla pagina RFI
- [x] Funzione Stima: nella schermata del treno, a richiesta, la posizione del telefono (una volta, permesso
      «mentre usi l'app») confrontata con l'orario del tratto tra l'ultima fermata passata e la prossima;
      coordinate delle due stazioni da ViaggiaTreno (`regione` + `dettaglioStazione`), oltre 3 km non vale
- [x] Funzione Arrivo in stazione, versione senza background: tornando nell'app (al massimo ogni 15 minuti) legge
      la posizione una volta; se sei entro 600 m da una tua stazione, Partenze si apre su quella
- [x] Funzione Non perdere l'ultimo treno, versione senza posizione: dalle 18 in Per te gli ultimi due treni del
      ritorno della prima tratta, fino alle 3 di notte
- [x] Funzione Sveglia (decisione di Francesca del 2/12: va bene una sveglia dell'app). Ora, giorni, treno della
      mattina (scelto tra quelli della prima tratta) e anticipo se c'è sciopero. 75 minuti prima controlla
      ViaggiaTreno (treno soppresso → sveglia anticipata della differenza col treno prima) e gli avvisi RFI
      (sciopero). Mai più tardi. Android: `setAlarmClock` + notifica a schermo intero che ripete il suono
      (permessi «Sveglie e promemoria» e schermo intero). iPhone: AlarmKit (iOS 26) con sveglia settimanale;
      quella anticipata si aggiunge se iOS lascia girare il controllo in background
- [x] Aggiornamento a Kotlin 2.4.21, AGP 9.5.3 e Gradle 9.9.3 (provato su un ramo a parte, tutto verde)
- [x] Indennizzo per i biglietti singoli (come nel canvas): nella schermata di un treno arrivato in ritardo, quanto
      spetta (bonus Frecce 30–59′, 25% da 60′, 50% da 120′), dove chiederlo (Trenitalia; Italo lo riconosce da sola)
      e «Ricordamelo stasera» (notifica alle 20)
- [x] Workflow **Rilascio**: AAB/APK di rilascio per telefono e orologio (firmati con i secret ANDROID_*),
      archivio iPhone per dispositivo (firmato e caricato su TestFlight con i secret APPLE_*/ASC_*). Senza secret
      compila soltanto. Istruzioni per Francesca in PUBBLICARE.md
- [x] Orologi: «Le tue tratte» su Wear OS e Apple Watch, con i prossimi tre treni nel verso giusto per l'ora
- [x] Icona dell'app su iPhone e Apple Watch (asset catalog, 1024 px, stesso treno bianco su verde dell'icona Android)

## Com'è fatta l'app (dicembre 2026)

Ogni schermata ha due parti: la logica e i testi già pronti nel core, il disegno nativo su ogni piattaforma. Così Android,
iPhone, orologi e widget dicono le stesse cose.

- `shared/.../core/schermate/Scheda*.kt`: per ogni schermata un `object` con le funzioni che preparano una «Pagina…»
  (stringhe pronte, colori come stato). Una funzione nuova si comincia sempre da qui, con la sua prova in `commonTest`.
- Android: `androidApp/.../ui/Schermo*.kt`, con `Contenuto…` (senza rete, dati fissi: serve alle prove) e `Schermata…`
  (collegata ai dati). Una prova per tavola in `SchermateTest.kt` (foto M3-* su `ci-risultati/schermate-android/`).
- iPhone: `iosApp/iOS/*.swift`, stesso schema (`Contenuto…` e `Vista…`), una prova per tavola in
  `iosApp/Schermate/SchermateTest.swift` (foto iOS-* su `ci-risultati/schermate-ios/`).
- Orologi, widget, complicazioni e tile usano `Polso` (`SchedaPolso.kt`) e `SchedaWidget`; Siri e l'assistente `core/voce`.
- Notifiche: ognuna apre la sua schermata. Android `MainActivity.APRI` + `APRIBILI`, iPhone `Tocchi.dove` + `Radice.apriRichiesta`:
  gli stessi nomi («mattino», «avvisi», «lavori», «abbonamento», «bonus», «spese730», «indennizzo», «agenda», «pianoB:…», «treno:…»).
- Testi dell'app in `shared/testi/testi.tsv`; quelli che iOS legge da file (frasi di Siri, permessi, opzioni dei widget) in
  `iosApp/lingue.tsv`, poi `python3 -I tools/ios/lingue.py`.

Schermate fatte su entrambe dalle loro tavole, oltre a quelle elencate sopra: Piano B, Indennizzo e Riepilogo del ritardo
(immagine da condividere o salvare), Widget della tratta con le sue scelte (ogni widget le sue), Sincronizzazione, Allinea
(codice QR o file, con conferma se il file arriva da un'altra app), Copie di sicurezza (una al giorno per 7 giorni e una prima di
ogni importazione), Viaggi in programma (importazione dal testo della mail, scioperi del giorno, promemoria), Ferrovie regionali
(dall'orario sul telefono, `LineeRegionali.kt`), Treni all'estero (Svizzera da transport.opendata.ch; Francia e Riviera, sotto), Vista semplice, Siri e
controlli rapidi, Android Auto con la mappa, barra del viaggio di Android 16 (`NotificationCompat.ProgressStyle`).

### Avvisi, sveglie e lavoro in background

- **Treno seguito**: le regole sono tutte in `core/seguito/Seguito.kt` (`ControlloAvvisi`, che si salva e si riprende). Android:
  `ServizioSegui` (servizio in primo piano, svegliato da allarmi di sistema, riparte dopo un riavvio). iPhone: `GestoreSegui` con una
  sola Live Activity.
- **Sveglia**: `core/sveglia/Sveglia.kt` decide, `SvegliaAndroid`/`SvegliaAvvio` (anche prima di sbloccare il telefono) e
  `GestoreSveglia.swift` (AlarmKit, da iOS 26) suonano. Non posticipa mai.
- **Controlli ad app chiusa**: Android con sveglie inesatte (`SveglieInesatte`); iPhone con un solo identificativo
  `it.miotreno.app.controlli` (`Sfondo.swift`): iOS ne accetta uno in attesa per volta, quindi si tengono le scadenze di ogni controllo
  e si chiede la più vicina. Quelli scaduti si fanno anche aprendo l'app.
- **Dati solo di questo telefono**: `PaginaFunzioni.SOLO_QUI` e le chiavi della sveglia non si esportano e non si accettano dagli
  altri dispositivi. «Cancella tutto» passa da `MioTrenoApp.cancellaTutto()` e dal suo gemello su iPhone. Resta
  solo una marca (`StatoSincronizzato.azzerato`): le voci più vecchie non valgono più su nessun dispositivo. Un file o un codice
  importato a mano riporta invece i dati.
- **Widget dell'iPhone e orologi**: non aprono l'orario intero; l'app lascia loro i viaggi dei prossimi tre giorni
  (`OrarioSulTelefono.preparaWidget`, `MioTrenoApp.preparaViaggi` → `CalcoloSalvato`). Senza viaggi dicono di aprire l'app (`Polso.vuoto`).
- **Prossimi treni** (`ProssimiTreni.cerca`): prima quelli in ritardo che devono ancora partire (dal tabellone), poi lefrecce.it e
  l'orario sul telefono.

### Francia, Cotral, andata e ritorno

- **Francia e Riviera**: gli orari vengono da Open Data SNCF (ODbL) e stanno nell'indice sul telefono, solo le corse che toccano la
  Riviera o il Fréjus (`zona` in `tools/orari/pack.json`). `core/fonti/Francia.kt` legge i flussi GTFS-Realtime di
  transport.data.gouv.fr senza registrazione (ritardi SNCF: circa 220 KB, al massimo ogni due minuti e solo se si guarda un treno
  francese in viaggio o in partenza entro 75 minuti; avvisi: circa 160 KB, ogni quarto d'ora e solo in «Francia e Riviera»;
  Trenitalia France: 3 KB) con un lettore protobuf di poche righe, e li unisce alle fermate dell'orario. Il binario da Ventimiglia,
  Milano Porta Garibaldi e Torino Porta Susa viene dal monitor di RFI (60 KB la prima, 300 le altre: lì solo negli ultimi 20 minuti),
  che ai TER a volte dà un numero suo: vale anche l'ora. `ViaggiaTreno.andamento…` li serve come gli altri treni (`codiceOrigine`
  «FRANCIA»), quindi dettaglio, segui e tratte funzionano.
  Il workflow «Orari ufficiali» scrive in `tempo-reale.json` quanto pesano i flussi e il monitor e un esempio, per accorgersi se cambiano.
- **Widget dell'iPhone e orologi** non hanno l'orario intero (3 MB). Il telefono lascia loro i viaggi delle tratte salvate per tre
  giorni (`CalcoloSalvato.prepara`, una ventina di byte per treno): all'Apple Watch con `Collegamento` (application context), a Wear OS
  con il Data Layer (`/viaggi`). Per i ritardi francesi bastano la salita e la discesa (`Francia.stato(tappa)`). L'orologio li chiede
  prima al telefono, che risponde in meno di 2 KB (`Polso.serveIlTelefono`, `domanda`, `rispondi`: `sendMessage` su Apple,
  `sendRequest` su Wear OS); se non è vicino scarica il flusso da solo. Le complicazioni dell'Apple Watch non possono parlare con
  l'iPhone e scaricano sempre da sole.
- **OrarioTratta**: l'orario di una tratta per primo e ultimo treno, sveglia e assistente: lefrecce.it più l'orario sul telefono.
- **Cotral**: Roma–Lido e Roma–Viterbo dal GTFS di Cotral (solo http, senza licenza dichiarata: si cita la fonte). Fra Montebello e
  Morlupo ci sono i lavori e il GTFS non ha i bus: la linea è divisa in tre, com'è davvero. Nessuna fonte per i ritardi.
- **Andata e ritorno**: la pillola di Pianifica aggiunge giorno e ora del ritorno (`SchedaPianifica.ritorno`: le 18, mai prima
  dell'andata); nei risultati «Andata» e «Ritorno» tengono ciascuno la sua ricerca (`PianoViaggio.verso`).

### Indirizzi e mezzi pubblici (nel codice «Porta a porta»)

Il nome che si legge nell'app è cambiato il 26 dicembre 2026; classi, commenti e chiavi dei testi usano ancora quello di prima.

Tutto sul telefono, senza Transitous né altri intermediari (deciso con Francesca il 25 dicembre 2026).

- **Dati.** Il workflow «Orari delle città» (`.github/workflows/citta.yml`, ogni lunedì e a ogni modifica di `tools/citta/`) scarica i
  GTFS elencati in `tools/citta/citta.json` da chi li pubblica e `costruisci_citta.py` li riduce a un pacchetto «MTU2» per città: le
  corse con lo stesso percorso e gli stessi tempi sono un profilo solo, di cui restano le partenze. Roma con tutti i bus pesa 0,4 MB, quasi
  tutte le altre meno di 0,15. I pacchetti sono sui rami `orari-citta` e `dati-citta`, il rapporto su `ci-risultati/citta/`.
- **Nell'app c'è solo l'elenco** (deciso con Francesca il 26 dicembre 2026): `indice.json`, 30 KB compressi, con dove sono le fermate di ogni
  città a caselle di due chilometri (`celle`). `RetiUrbane` sceglie da lì la città di un punto e scarica il suo pacchetto la prima volta che
  serve; poi resta sul telefono e si aggiorna una volta a settimana. Così il numero di città non pesa sull'app. Senza rete si va a piedi o con
  le mappe, e sotto i risultati c'è scritto quale città manca (`RicercaSoluzioni.manca`). Di una stazione lontana la città non si scarica.
- **Fonti.** Oltre ai GTFS delle aziende, il National Access Point (`"nap"` in `citta.json`, NeTEx convertiti qui). `catalogo_nap.py` legge
  tutto il catalogo: `esplora` dice che cosa c'è di nuovo rispetto a `nap.json`, `guarda` come sono scritti i nomi e lascia il GTFS convertito in
  `ci-risultati/citta-esplora/`. Senza orario pubblicato, scaduto o con una licenza che non lo permette (le Marche: non commerciale, nessuna
  opera derivata): l'elenco è `senzaOrario` in `citta.json`, e nell'app in «Fonti dei dati».
- **Giorni non pubblicati.** Molte città pubblicano poche settimane, a volte solo alcune linee (le metro di Roma): dopo l'ultimo giorno
  vale quello dell'ultimo giorno uguale, linea per linea, e l'app dice che gli orari sono indicativi.
- **Core** (`core/citta`): `Estrai` (deflate senza librerie), `ReteUrbana` (lettura e giornate), `CercaUrbana` (RAPTOR in avanti e
  all'indietro, al massimo 4 mezzi, a piedi 4,5 km/h con un terzo di strada in più), `RetiUrbane` (sceglie la città di un punto,
  scarica e aggiorna solo quelle usate), `PortaAPorta` (le stazioni le sceglie `Pianificatore.soluzioniPorta`, che parte e
  arriva in più stazioni insieme). Un indirizzo è una `Stazione` con codice «luogo:lat,lon» (`Luogo`).
- **Schermate.** `Soluzione.prima` e `dopo` sono la strada in città, `SchedaUrbana` la scrive; senza treni il viaggio è tutto in
  `prima`. Gli indirizzi li cerca il servizio del telefono: `Indirizzi.kt` (Geocoder) e `PortaAPorta.swift` (MKLocalSearch).
- **Ritardi in diretta.** Le città con `"diretta"` in `citta.json` hanno accanto al pacchetto un file `<id>.vivo` («MTV1»): i codici di linea e di
  fermata e gli indirizzi dei flussi GTFS-Realtime. `FonteDiretta` li legge al massimo ogni mezzo minuto e solo mentre si guarda una fermata o un
  viaggio; `Diretta` abbina ogni corsa all'orario (linea, fermata, minuto previsto) e la ricerca conta i ritardi veri. Dove il mezzo non
  si trova resta «orario». Torino non scrive la linea né la fermata: la linea viene dal flusso delle posizioni (la dicono otto
  corse su dieci), la corsa dall'ora di partenza, la fermata dal suo numero. Parma non scrive il ritardo: è l'ora prevista meno l'orario. `citta.yml` con «esplora» e `guarda: diretta` dice che cosa pubblica ogni flusso in quel momento.
- **Fermate.** «Treni | Bus e metro» in Partenze: `Fermate` (core/citta) unisce le paline con lo stesso nome vicine, `SchedaFermate` scrive le pagine.
- **Bus in ritardo.** `PortaAPorta.viva()` rifà i conti di un viaggio aperto: se il bus fa perdere il treno, `StradaViva.rischio` ha un'altra strada.
- **Piano B** aggiunge la stessa tratta con metro e bus se la funzione è accesa.
- `PortaVeraTest` prova il giro Roma–Milano scaricando gli orari veri, come un telefono, e apre tutti i pacchetti.
- **Emilia-Romagna.** L'orario di Trenitalia Tper, che fa i regionali, non è fra i dati aperti di nessuno (Trenitalia, Regione, NAP: cercato il 26 e il
  28 dicembre 2026). È però nel PDF dell'orario regionale di Trenitalia, tutti i quadri dall'1 al 26, con i bus sostitutivi. Lo legge
  `tools/orari/orario_pdf.py`: i giorni vengono dalle note e dalla fascia a sinistra delle ore, e quello che non si capisce fa saltare il treno.
  Provato sui treni di Trenitalia, che stanno negli stessi quadri e sono anche nel NAP: stessi giorni, stesse ore. Se il PDF cambia forma il
  lettore si ferma e resta l'orario di prima. Se manca del tutto, le stazioni entrano nell'indice senza corse e con il cambio a 0
  («senzaOrario» in `pack.json`): lì vicino `PortaAPorta.piuComode` chiede a lefrecce.it anche fra le due stazioni più comode, e senza
  rete i risultati dicono che quei treni mancano. Per provare il lettore su un PDF nuovo: «Orari ufficiali» con `prendi: Regionale_Emilia`.

### Audit del 24 dicembre 2026

Tre revisioni indipendenti (core, Android e Wear OS, iPhone e Apple Watch), un centinaio di segnalazioni, corrette in sei gruppi:
treno seguito, sveglie e promemoria, dati, schermate Android, schermate iPhone, fonti e calcoli. Una quarta revisione ha poi
controllato solo le correzioni: 15 punti, corretti. Restano fuori: la firma fissa degli
APK di prova (serve un secret, vedi PUBBLICARE.md) e le condizioni che dipendono dalle fonti (il motivo dei ritardi su ViaggiaTreno).

### Audit del 25 dicembre 2026

Sei revisioni indipendenti, ognuna su una parte sola: Porta a porta e orari delle città, core, Android, iPhone e Apple Watch, schermate
contro le tavole, pubblicazione (licenze, privacy, CI). Corrette in ordine: core e orari, Android, iPhone, CI e documenti; poi una settima
revisione solo sulle correzioni. Le regole nuove da ricordare:

- **Giorni di festa** (`tools/orari/calendario.py`). Vale sempre quello che la fonte dichiara, anche un orario ridotto alla vigilia o a Santo
  Stefano. Si copiano, dal giorno uguale più vicino, solo i giorni dopo la fine dell'orario e, per metro, tram e bus di città, quelli
  quasi vuoti in mezzo (la metro M1 di Torino di gennaio): da lì in poi l'app dice «orari indicativi». Le ferrovie in mezzo non si toccano.
- **Stesso numero, treni diversi.** `ViaggiaTreno.scegli` vuole la stazione: se nessun treno con quel numero ci passa, è null.
- **Navigazione Android.** Si passa sempre da `indietro()` e `vai()`: controllano che la schermata sia viva, un doppio tocco non svuota la pila.
- **Aggiornamenti a schermo.** `MentreSiVede` (Android) e `.mentreSiVede` (iPhone) sono l'unico modo di rileggere una fonte: si fermano fuori
  dalla schermata.
- **iPhone bloccato.** `ArchivioFile.bloccato`: a telefono mai sbloccato i dati non si leggono, quindi non si scrivono.
- **Mail del biglietto su iPhone.** L'estensione `iosApp/Condividi` legge il testo e lo lascia nel gruppo condiviso (`DatiWidget.lascia`, più di uno): i dati li scrive
  solo l'app, che apre «Viaggi in programma» da confermare. Su Android è l'intent `SEND` di `MainActivity`.
- **Rilasci.** `orario-pubblicato.sh` e `citta-pubblicate.sh` fermano «Rilascio» se gli orari mancano o hanno più di dieci giorni.

**Quando una fonte cambia.** Il rapporto (`ci-risultati/orari/rapporto.md`, `ci-risultati/citta/rapporto.md`) dice quale non risponde o non si legge.
L'indirizzo si cambia in `tools/orari/pack.json` o `tools/citta/citta.json`, l'attribuzione anche in `LICENZE-DATI.md`; il push rifà gli orari. I codici delle
linee regionali senza ViaggiaTreno sono in `LineeRegionali.kt`: se una fonte cambia i `route_id`, vanno rivisti lì.

### Funzioni aggiunte il 27 dicembre 2026

Chieste da Francesca, dentro alle funzioni che c'erano già (l'elenco resta di 19):

- **Fermate vicine** e **ritardi veri dei bus**: sopra, in «Indirizzi e mezzi pubblici».
- **Scioperi di bus e metro**: lo stesso calendario del Ministero (`core/fonti/Scioperi.kt`), solo per le regioni e le province delle città usate. Il
  calendario ha cambiato indirizzo: la pagina `scioperi.mit.gov.it/scioperi?per_page=100` li ha tutti, il feed solo i primi venti.
- **L'ultimo treno che porta a casa**: con l'indirizzo di casa (facoltativo, mai fuori dal telefono) `UltimoTreno.finoACasa` scarta i treni dopo i quali
  non c'è più un mezzo.
- **Ti conviene l'abbonamento?**: `Conviene` (core/abbonamento), i viaggi del diario per il biglietto di lefrecce.it contro il prezzo scritto dall'utente.
- **Dove vado in giornata**: `Gite` (core/gita) e `SchedaGite`, un giro solo dell'orario sul telefono. In Per te. Niente mete con cambi.
- **Avvisa chi ti aspetta**: `Seguito.messaggio` prepara il testo; lo manda chi usa l'app, dal foglio di condivisione.

### Funzioni aggiunte il 29 dicembre 2026

Cinque funzioni chieste da Francesca («Ok sviluppale tutte»), tutte dentro pagine che c'erano già: l'elenco delle funzioni resta di diciannove.

- **Arrivo entro**: in Pianifica l'orologio ha «Parto alle | Arrivo entro» (`PianoViaggio.entro`); a voce, «devo essere a Milano entro le 9:30» (`Dettato`).
  Nessuna fonte cerca per ora di arrivo: `RicercaSoluzioni.cercaEntro` chiede da un po' prima, quanto lo dice l'orario sul telefono
  (`ArrivoEntro.ultime`), e lefrecce.it resta quella che decide i suoi treni. `ArrivoEntro.etichette`: comodo è un treno che, col ritardo di adesso o
  con quello solito, arriva almeno cinque minuti prima; «quello prima» deve anche arrivare prima; gli altri che arrivano a pelo sono «Al limite». Il
  ritorno di un'andata e ritorno si cerca sempre per ora di partenza.
- **Su che treno sono?**: nella ricerca per numero. `SuCheTreno.candidati` cerca nell'orario i tratti fra due fermate che passano da qui a quest'ora
  (con la direzione e la velocità, se il GPS le dà), `riconosci` ne controlla quattordici con ViaggiaTreno: quello vero è dove dovrebbe essere col suo
  ritardo. Fra due fermate lontane `Tracciati` ricostruisce la linea dalle stazioni in mezzo, dove fermano gli altri treni (Roma–Napoli da Formia o da
  Cassino): la retta sbaglia anche di trenta chilometri. Accanto a una stazione la tolleranza è di due o tre chilometri. Provato su 600 corse
  dell'orario con ritardi inventati: è il primo nel 90% dei casi e fra i quattro mostrati nel 97%.
- **Binario di solito**: `PuntualitaFermata.diSolitoAlBinario` (almeno cinque volte e sei su dieci), in Partenze, tabellone, dettaglio, viaggio con cambio
  e Il mio mattino, solo se il binario non c'è ancora. Nei risultati no: lì si sceglie il treno, non il binario.
- **Com'è la linea adesso**: `LineaAdesso`, in Partenze. Quali treni sono per strada lo dice l'orario, come stanno il tabellone degli arrivi (due
  richieste ogni quattro minuti). Un treno che doveva partire da più di dieci minuti e che ViaggiaTreno non ha ancora visto conta come in ritardo.
- **A metà strada**: in «Dove vado in giornata» si aggiunge la stazione dell'altra persona (`Gite.aMetaStrada`): solo treni diretti per tutti e due,
  una stazione per città, almeno due ore e mezza insieme.
- `CinqueVeroTest` (solo in CI) prova arrivo entro, treno riconosciuto e linea con le fonti vere.

Altre quattro dello stesso giorno («Sviluppa tutto»), anche queste dentro pagine che c'erano già:

- **Avviso quando esce il binario**: seguendo un treno, `ControlloAvvisi.controllaBinario` avvisa anche la prima volta che il binario si sa (prima solo se
  cambiava), dove si sale. A bordo no: lo dice l'arrivo. Vale lo stesso interruttore, «Quando esce o cambia il binario».
- **Il treno di sempre**: in fondo a «Treni preferiti», un interruttore per treno e i giorni (`TrenoDiSempre`, `SceltaSempre`: resta sul telefono). Mezz'ora
  prima e dodici minuti prima guarda il treno e scrive solo per un ritardo da cinque minuti in su, una soppressione, una fermata saltata, o se oggi non
  c'è — e quest'ultima solo se manca anche dal tabellone della stazione, perché ViaggiaTreno a volte risponde vuoto. Propone un altro treno se arriva
  prima. Le feste valgono come la domenica. Android: `ControlloSempre` con `SveglieInesatte`; iPhone: `GestoreSempre` dentro `Sfondo`, quando iOS lo concede.
- **Quanto ti serve per cambiare treno**: 5, 10, 15 o 20 minuti in Preferenze di viaggio (`PreferenzeViaggio.cambio`, `TempoCambio`). Fino a dieci basta quello che
  prevede l'orario anche se è meno; chi ne chiede di più ne ha bisogno comunque, e un cambio stretto è «a rischio» anche senza ritardi.
- **Con una tappa**: la pillola «Solo andata» di Pianifica apre un menu (solo andata, andata e ritorno, con una tappa); a voce «passando per Bologna»,
  «fermandomi tre ore a Bologna» (`Dettato.via`; «via Bologna» solo fuori dall'italiano, dove è una strada). Nessuna fonte cerca così:
  `RicercaSoluzioni.cercaVia` cerca i due pezzi e `PassandoPer.combina` li mette insieme, con l'ultimo treno utile per arrivare alla tappa e il primo che
  arriva dopo la sosta. «Di passaggio» un treno che prosegue resta uno solo. `Soluzione.sosta` dice dove ci si ferma: non è un cambio e non è mai «a rischio».
  Non si combina con «Arrivo entro».
  I due pezzi si chiedono insieme (`RicercaSoluzioni.conTappa`): quando si arriva alla tappa e quanto è fitta la linea dopo lo dice intanto l'orario sul
  telefono. In fila, le richieste a lefrecce.it facevano aspettare dieci secondi; così due o tre più di una ricerca normale.
- **Treni preferiti, Italo**: il servizio di Italo conosce solo i treni già in viaggio. Prima della partenza è «non si sa»; «Non circola» lo dice solo l'orario.
- **Su quale altro treno si può salire** (`AltroTreno`, segnalato da Francesca il 29 dicembre): su Frecce, Intercity e Italo il biglietto vale solo per il
  treno prenotato. Un altro treno si propone solo se il proprio è soppresso o ha almeno un'ora di ritardo, solo della stessa impresa, e dicendo di
  chiederlo al personale. Per un regionale, solo altri regionali, con il promemoria del biglietto digitale (l'ora si cambia fino alla partenza). Vale per
  Piano B, treno di sempre, riepilogo, voce, sveglia e «Se la perdi». Fonti: offerte commerciali, assistenza e «Viaggiare con il Regionale» su trenitalia.com.
- ViaggiaTreno lascia vuota la categoria delle Frecce nell'andamento: la sigla si prende dalla descrizione o dal numero composto.
- `QuattroVeroTest` e `CinqueVeroTest` (solo in CI) provano le funzioni nuove con le fonti vere. `jvmTest` non usa mai i risultati salvati da Gradle: con
  la stessa versione dava per buone le prove di ore prima. Per rifarle: `gh workflow run android.yml --ref main`.
- Provate il pomeriggio del 29 dicembre, con i treni in viaggio: «Il treno di sempre» 0 falsi allarmi su 124 treni e, corretta Bologna, tutti i ritardi detti (7 su 81 treni); «Su che treno
  sono» il treno vero primo in 28 casi su 39 e fra i quattro mostrati in 38, «Sei su questo treno» 9 volte su 9 giusto. Da lì vengono: la fermata trovata anche per
  ora (Bologna alta velocità ha un altro codice), il voto che conta anche la tolleranza, `sicuro` più severo, e in «Com'è la linea» i treni già
  arrivati chiesti uno per uno, perché dal tabellone spariscono.

Altre nove la sera del 29 dicembre («Ok sviluppa tutto e di anche qual'é il lato migliore dove sedersi a livello turistico e di vista»), sempre dentro pagine che
c'erano già:

- **Le linee vere** (`linee.bin`, 270 KB nell'app, formato «MTL1» descritto in `tools/linee/costruisci_linee.py`): il tracciato fra una fermata e l'altra, le
  gallerie, e per ogni tratto che cosa si vede da ogni lato. Lo costruisce il workflow «Linee e panorami» (`linee.yml`) da OpenStreetMap, Wikidata e dal modello
  del terreno Copernicus, tirando una linea dal treno a ogni luogo per vedere se un monte lo copre. Cambia di rado: si lancia a mano o quando cambiano gli
  script. `core/linee`: `Linee` (lettura e strada più veloce), `Finestrino` (treno per treno: quando passa, dove cambia verso, il sole), `Sole`.
- **Siediti a destra** (`SchedaFinestrino`): nel dettaglio e in ogni treno di un viaggio con cambio il lato migliore per la vista, e quello all'ombra. A Roma
  Termini, Firenze e Milano il treno cambia verso: destra e sinistra si contano dalla partenza. **Dal finestrino**: che cosa si vede, a che ora, e le gallerie.
- **In viaggio**: «Fra 3 min a destra: Lago Trasimeno» e la prossima galleria, con i minuti che scendono anche senza rete. A scelta, un avviso per i posti più
  belli (`OpzioniSegui.finestrino`, spento all'inizio; su iPhone sono notifiche programmate, `AvvisiProgrammati.VISTE`).
- **La carrozza giusta** (`Uscite`): appena scesi l'app chiede dov'era l'uscita; la volta dopo dice «Sali in testa», girando testa e coda se il treno arriva
  dall'altra parte. Per questo il viaggio finito resta in «In viaggio» per un'ora (`DatiUtente.appenaFinito`).
- **Stesso treno** (`Insieme`): in «Dove vado in giornata», in due, i treni su cui viaggiare insieme verso la stessa città, anche se uno dei due deve
  raggiungerlo con un regionale.
- **La tua Italia in treno** (`SchedaItalia`): in «Il tuo anno in treno» la mappa con le linee percorse e i chilometri veri. `Viaggio.fermate` serve a questo; i
  viaggi di prima si riconoscono dai nomi delle stazioni.
- **Il tuo biglietto** (`Biglietto`, `Tariffa`): seguendo un treno si può dire che tariffa si ha; Piano B, avvisi e treno di sempre propongono un altro treno solo se
  il biglietto lo permette (`AltroTreno.soglia`), e il digitale regionale ha il promemoria per cambiare l'ora in tempo. Regole lette il 29 dicembre 2026 su
  trenitalia.com e italotreno.com: vanno ricontrollate quando cambiano le offerte.
- **I tuoi diritti** nel Piano B e nella notifica, da un'ora di ritardo o se il treno è soppresso (Reg. UE 2021/782).
- `LineeVereTest` (con i file della CI) controlla sulla carta geografica: Adriatico, Tirreno e Ionio dal lato giusto, il Trasimeno a destra e Assisi a sinistra.
  `NomiPerSwiftTest` ferma due classi pubbliche con lo stesso nome in pacchetti diversi: su iPhone una diventa «Nome_» e l'app non si compila.
- Trovato così: dal 26 dicembre `citta-pubblicate.sh` cancellava `orario.bin` dall'app per iPhone (su iPhone i dati stanno tutti nella stessa cartella). L'app
  lo riscaricava al primo avvio con la rete. Ora non cancella niente, e `testDatiDentroLApp` si ferma se manca uno dei file.
- Non si sanno: le linee all'estero, Bergamo–Seriate e il traghetto dello Stretto. Se dopo la linea si conosce di nuovo, il posto consigliato vale fino a lì, e la
  pagina lo dice: non si sa com'è girato il treno quando riparte.

Idee sconsigliate e lasciate fuori: treni affollati, avvisi sui prezzi, mappa dei treni in movimento.

### Audit del 29 dicembre 2026

Cinque revisioni indipendenti (core: treni e viaggi; core: orari, città e linee; Android e Wear OS; iPhone e Apple Watch; CI, testi e documenti). Ogni punto è
stato verificato prima di correggerlo; i casi del core sono in `AuditTest`, quelli sulle linee in `LineeVereTest`. Le regole nuove da ricordare:

- **Solo la corsa di quel giorno.** `andamentoDellaTappa` può dare il treno di oggi per un viaggio di domani: va bene per il percorso e i binari previsti, non per
  ritardi, soppressioni e «Segui». Per seguire si usa `ViaggiaTreno.daSeguire`; per il resto si guarda `diQuestaCorsa`.
- **Un treno che non ferma dove sali o dove scendi è come soppresso** (`ViaggiaTreno.salta`): prossimi treni, dettaglio, preferiti, sveglia, treno di sempre.
- **Piano B a bordo**: se il treno finisce prima, si riparte da dove si ferma e i diritti sono quelli di un viaggio interrotto. A bordo di un treno in ritardo che arriva
  non si propone niente.
- **Le inversioni** (`Finestrino.strade`): in tre minuti un treno non inverte. Se le strade più corte lo farebbero invertire si cerca quella che tira dritto
  (`Linee.dritto`, il raccordo di Pisa: `costruisci_linee.raccordi` la mette nel file), poi si prova senza la fermata, che allora è nel posto sbagliato. La
  metropolitana (`railway=subway`) vale solo dove non c'è altro: era sempre la strada più corta, e i treni passavano sotto Milano e Torino.
- **Il posto delle stazioni** (`POSIZIONI` e `CODICI` in `costruisci_orari.py`): una quarantina di stazioni del catalogo erano lontane dai binari o al posto di
  un'altra. Il rapporto (`ci-risultati/orari/costruzione.txt`) elenca quelle che l'archivio mette altrove e le fermate di seguito nella stessa stazione;
  `controlla_indice.py` avvisa se una stazione non ha posto o un treno dovrebbe volare.
- **Testa o coda** (`Uscite`): se di una delle due volte non si sa da che parte arriva il treno non si dice niente, e si richiede.
- **I dati pubblicati** (`ramo-di-prima.sh`): se il ramo di prima c'è ma non si legge, il lavoro si ferma. Una città che perde più di metà della rete tiene il pacchetto di prima.
- **iPhone**: un avviso a orario suona una volta sola anche se il ritardo cresce (`segui.suonati`), tranne la sveglia di fermata suonata più di un quarto d'ora troppo presto; «oggi» è sempre quello italiano (`Calendar.italiano`).
- **Android**: se il sistema non lascia ripartire il servizio di «Segui», lo fa una sveglia esatta, tre volte al massimo; poi si chiede.

Una sesta revisione ha guardato solo le correzioni: undici punti, corretti. Un viaggio con cambio mai chiuso ora finisce tutto nel diario (`SeguitoScaduto.iSeguenti`), e il
Piano B a bordo cerca dai treni che partono dopo l'arrivo.

Da decidere con Francesca, perché toccano il workflow «Rilascio»: controllare che nell'app finale ci siano gli orari e le linee, far girare i test prima di firmare, e
fissare le azioni esterne al loro commit.

## Prossimi passi

1. Aspettano Francesca:
   - **Biglietto** e **Convalida**: alcuni biglietti veri (PDF o email Trenitalia/Italo).
   - **Google Drive** (sincronizzazione tra telefoni Android): serve un progetto Google Cloud.
   - **Temi** oltre Binario; **Arrivo in stazione** e **Ultimo treno** con la posizione in background (per ora no).
2. Nelle tavole ma non nelle fonti: in Lavori l'ora dei lavori e il treno che cambia (il feed RFI dà titolo, data e regione).
3. Schermate per gli store; icona in formato Icon Composer per Liquid Glass.

## Note tecniche

- Testi: chiavi camelCase nel TSV (mai due maiuscole di fila), in Kotlin diventano `Chiave.IN_ORARIO`,
  in Swift `.inOrario`.
- iOS: le funzioni Kotlin `suspend` si chiamano da Swift con `try await` sul main actor.
- iOS: gruppo condiviso `group.it.miotreno.app` tra app, widget e complicazioni (serve abilitarlo
  nel proprio team Apple quando si firma l'app).

- Orario sul telefono: il workflow «Orari ufficiali» (`.github/workflows/orari.yml`, ogni lunedì e giovedì, e a mano) scarica
  le fonti di `tools/orari/pack.json` direttamente da chi le pubblica (`tools/orari/aggiorna_orari.py`): Trenord
  (Regione Lombardia), Alto Adige (Open Data Hub), EAV, TFT (Regione Toscana), Trento–Malè (Trentino Trasporti),
  ARST, Genova–Casella (AMT, copia https di MobilityData), Cotral, SNCF (solo le corse vicine all'Italia), FAL, Ferrotramviaria, Ferrovie del Gargano e Mi.Co.Tra.
  (NeTEx del NAP CCISS, convertiti con `tools/orari/netex_gtfs.py`); Italo e Trenitalia dalla conversione GTFS di
  Clément Desouche, all'ultimo commit; Trenitalia Tper dal PDF dell'orario regionale (`tools/orari/orario_pdf.py`). Ogni file si controlla (tabelle GTFS, corse ferroviarie nei prossimi 14
  giorni); se non va resta quello della settimana prima (cache della CI). `tools/orari/costruisci_orari.py` fa
  l'indice «MTO2» (stazioni dal catalogo curato, codici ViaggiaTreno), pubblicato su `ci-risultati/orari/` con il
  rapporto (`rapporto.md`, `archivi.json`); le build Android e di rilascio lo prendono con
  `.github/scripts/orario-pubblicato.sh` solo se il formato è quello che `Orario.kt` legge. Cambiando formato, il
  push su `tools/orari/` rifà l'indice.
- Aggiornamento nell'app: una volta a settimana (due con rete a consumo) `MioTrenoApp.aggiornaOrarioSeServe` legge
  `MTO2/orario.json` del ramo `dati-treni` su raw.githubusercontent.com (repository pubblico, nessun server nostro) e, se `primoGiorno`
  è più nuovo dell'orario in uso, scarica `orario.bin` (`core/orario/AggiornamentoOrario.kt`): vale solo se formato,
  lunghezza e SHA-256 tornano, `Orario.leggi` lo accetta (ogni riferimento nei limiti) e non ha meno della metà
  delle corse. Si salva in `noBackupFilesDir/orario/` e si usa subito; all'avvio vince il più nuovo fra questo e
  quello dentro l'app. Le Fonti mostrano il giorno dell'orario in uso.
- `core/orario/Orario.kt` legge l'indice, `Pianificatore.kt` calcola i viaggi (Connection Scan): cambio 5 minuti,
  10 nei grandi nodi, a piedi fra stazioni vicine (600 m, 4,5 km/h + 2 min), niente attese oltre 2 ore, lo stesso
  treno in due fonti vince quella «locale». Pianifica unisce lefrecce (prezzi) e il telefono; i treni Italo hanno
  sigla `ITA` e il tempo reale da Italo; le ferrovie che ViaggiaTreno non segue (`ViaggiaTreno.SENZA_VIAGGIATRENO`)
  non si chiedono per numero, per gli altri l'andamento vale solo se l'orario torna (`ViaggiaTreno.corrisponde`).
  Le stazioni fuori ViaggiaTreno («eav:6003», «NC000969») si trovano nella ricerca di Pianifica.

## Note per chi riprende

- Prima di tutto: `git pull`, leggere questo file, controllare il ramo `ci-risultati` per l'ultimo esito della CI.
- Aggiornare «Fatto» e «Prossimi passi» a ogni commit importante.
- Non mettere mai segreti nel repository (chiavi di firma, token).
- Swift non vede i valori predefiniti dei parametri Kotlin: per le classi usate da Swift serve un costruttore senza di essi.
