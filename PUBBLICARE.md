# Pubblicare Mio Treno

Il workflow **Rilascio** (scheda Actions › Rilascio › Run workflow, oppure un tag `v1.2.3`) prepara le versioni per
gli store. Finché mancano le chiavi compila soltanto, senza firmare: serve a controllare che tutto funzioni.
Le chiavi si mettono **solo** nei secret del repository (Settings › Secrets and variables › Actions):
non vanno mai scritte nei file, nelle issue o in chat.

## Android e Wear OS (Google Play)

1. Crea la chiave di firma, una volta sola, e conservala in un posto sicuro. Con la firma di Google Play questa è la chiave di
   *caricamento*: se si perde si può chiedere a Google di cambiarla, ma ci vogliono giorni:
   ```
   keytool -genkeypair -v -keystore miotreno.jks -alias miotreno -keyalg RSA -keysize 4096 -validity 10000
   ```
2. Aggiungi quattro secret:
   - `ANDROID_KEYSTORE_BASE64`: il file in base64 (`base64 -i miotreno.jks` su Mac, `base64 -w0 miotreno.jks` su Linux)
   - `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` (`miotreno`), `ANDROID_KEY_PASSWORD`
3. Avvia **Rilascio**: nell'artifact `mio-treno-rilascio-android-N` ci sono `mio-treno-telefono.aab` e
   `mio-treno-orologio.aab`.
4. In Play Console crea l'app (pacchetto `it.miotreno.app`), carica `mio-treno-telefono.aab` nel test interno;
   aggiungi il fattore di forma **Wear OS** e carica `mio-treno-orologio.aab` (stesso pacchetto, numero di versione
   diverso: lo fa già la build).
5. **Prova chiusa.** Con un account personale creato dopo il 13 novembre 2023, prima della produzione servono almeno 12 persone
   iscritte alla prova chiusa per 14 giorni di fila ([Google](https://support.google.com/googleplay/android-developer/answer/14151465)).
   Conviene cominciare da qui.
6. Dichiarazioni che Play Console chiederà, per le funzioni che le usano (tutte spente all'inizio):
   - **Sveglie esatte** (`SCHEDULE_EXACT_ALARM`) e **schermo intero** (`USE_FULL_SCREEN_INTENT`): funzione Sveglia. Senza la
     dichiarazione per lo schermo intero il permesso non è automatico.
   - **Servizio in primo piano «specialUse»**: Segui un treno (notifica fissa con ritardo e binario fino all'arrivo). Google
     vuole una descrizione, che cosa succede se si interrompe (gli avvisi di ritardo e binario arrivano tardi) e un **video**
     che mostri «Segui» dal tocco alla notifica.
   - **Posizione** solo mentre si usa l'app: stazione e fermate vicine, viaggio da dove sei e «Indirizzi e mezzi pubblici», minuti a piedi e Quando
     uscire, Arrivo in stazione, «Su che treno sono?», Stima, sveglia di fermata, stazioni vicine su Android Auto. Nessuna posizione in
     background.
   - **Calendario** in sola lettura: funzione Calendario.
   - **Sicurezza dei dati**: nessun dato raccolto né condiviso con noi. Il testo degli indirizzi (Google) e la voce di «Detta»
     (servizio vocale) li elabora il telefono su richiesta di chi usa l'app: la tabella da cui copiare è in [PRIVACY.md](PRIVACY.md).
   - **Informazioni governative** (gli scioperi del Ministero): nella descrizione dello store vanno la fonte,
     `scioperi.mit.gov.it`, e la frase «Mio Treno non rappresenta un ente pubblico».
   - **Android Auto**: categoria POI, con la sua revisione.
   - Indirizzo dell'informativa sulla privacy: `https://github.com/fz1101hub/Mio-Treno-Binario/blob/main/PRIVACY.md`.
7. Schermate: telefono, tablet da 7 e 10 pollici, orologio Wear OS.

### Gli APK di prova

Gli APK del ramo `apk-prova` sono la versione ottimizzata (R8), come quella degli store: li mette lì il workflow «Telefono virtuale», solo se
l'app funziona su Android 8, 12, 14 e 16 e sull'orologio. Si aggiornano uno sull'altro solo se hanno la stessa firma. Serve una chiave di prova (non è quella
degli store) nel secret `ANDROID_PROVA_KEYSTORE_BASE64`:

```
keytool -genkeypair -keystore prova.jks -alias androiddebugkey -storepass android -keypass android \
  -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Mio Treno prova"
base64 -w0 prova.jks    # su Mac: base64 -i prova.jks
```

Senza, ogni build ha una firma diversa: per aggiornare bisogna disinstallare la versione di prima (prima conviene esportare i dati
con «Allinea»).

## iPhone e Apple Watch (TestFlight e App Store)

1. Serve l'Apple Developer Program. Il Team ID è in developer.apple.com › Account › Membership.
2. In App Store Connect crea l'app con il bundle ID `it.miotreno.app`. Al primo archivio firmato Xcode registra da
   solo gli identificativi dell'app, dei widget e dell'orologio, il gruppo `group.it.miotreno.app` e iCloud
   (chiave-valore).
3. In App Store Connect › Utenti e accessi › Integrazioni crea una **chiave API** con ruolo *App Manager* e scarica
   il file `.p8` (si scarica una volta sola). Se il rilascio si ferma su «Cloud signing permission error» serve il ruolo *Admin*,
   oppure un certificato di distribuzione creato prima. La firma non è mai stata provata: meglio non farlo il giorno del lancio.
4. Aggiungi quattro secret: `ASC_KEY_P8` (il contenuto del file .p8), `ASC_KEY_ID`, `ASC_ISSUER_ID`, `APPLE_TEAM_ID`.
5. Avvia **Rilascio**: l'archivio viene firmato e caricato su TestFlight. Da lì si installa sull'iPhone con l'app
   TestFlight, e l'Apple Watch riceve la sua app insieme.
6. In App Store Connect, prima dell'invio: stato di **commerciante (DSA)** per l'Unione europea, **questionario sull'età**, **App
   Privacy** («Dati non raccolti», con [PRIVACY.md](PRIVACY.md) come indirizzo), schermate per iPhone, iPad e Apple Watch.
7. Nota per la revisione: spiega che orari e ritardi arrivano da fonti pubbliche, citate in «Fonti dei dati», e che l'app non è di
   Trenitalia, RFI o Italo. Le interfacce di ViaggiaTreno, lefrecce.it e Italo non hanno condizioni d'uso per terzi: Apple può
   chiedere un'autorizzazione (regola 5.2.2). Gli orari ufficiali sul telefono sono invece dati aperti.

## Numeri di versione

Il numero di build è il numero del run di **Rilascio** (sempre crescente). Il nome è quello del tag (`v1.2.3` →
`1.2.3`) o, senza tag, `0.1.<run>`. Dopo la 1.0.0 si parte **sempre da un tag**: senza, il nome tornerebbe indietro e App Store
Connect lo rifiuta.

Un rilascio si ferma se gli orari mancano o hanno più di dieci giorni: in quel caso si avviano prima «Orari ufficiali» e «Orari delle
città».
