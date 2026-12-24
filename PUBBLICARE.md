# Pubblicare Mio Treno

Il workflow **Rilascio** (scheda Actions › Rilascio › Run workflow, oppure un tag `v1.2.3`) prepara le versioni per
gli store. Finché mancano le chiavi compila soltanto, senza firmare: serve a controllare che tutto funzioni.
Le chiavi si mettono **solo** nei secret del repository (Settings › Secrets and variables › Actions):
non vanno mai scritte nei file, nelle issue o in chat.

## Android e Wear OS (Google Play)

1. Crea la chiave di firma, una volta sola, e conservala in un posto sicuro (se si perde non si può più aggiornare l'app):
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
5. Dichiarazioni che Play Console chiederà, per le funzioni che le usano (tutte spente all'inizio):
   - **Sveglie esatte** (`SCHEDULE_EXACT_ALARM`) e **schermo intero** (`USE_FULL_SCREEN_INTENT`): funzione Sveglia.
   - **Servizio in primo piano «specialUse»**: Segui un treno (notifica fissa con ritardo e binario fino all'arrivo).
   - **Posizione** solo mentre si usa l'app: Stima e Arrivo in stazione. Nessuna posizione in background.
   - **Calendario** in sola lettura: funzione Calendario.
   - Sicurezza dei dati: nessun dato raccolto né condiviso; tutto resta sul dispositivo (sincronizzazione solo
     tra i dispositivi dell'utente, con file o iCloud).

### Gli APK di prova

Gli APK del ramo `apk-prova` si aggiornano uno sull'altro solo se hanno la stessa firma. Serve una chiave di prova (non è quella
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
   il file `.p8` (si scarica una volta sola).
4. Aggiungi quattro secret: `ASC_KEY_P8` (il contenuto del file .p8), `ASC_KEY_ID`, `ASC_ISSUER_ID`, `APPLE_TEAM_ID`.
5. Avvia **Rilascio**: l'archivio viene firmato e caricato su TestFlight. Da lì si installa sull'iPhone con l'app
   TestFlight, e l'Apple Watch riceve la sua app insieme.

## Numeri di versione

Il numero di build è il numero del run di **Rilascio** (sempre crescente). Il nome è quello del tag (`v1.2.3` →
`1.2.3`) o, senza tag, `0.1.<run>`.
