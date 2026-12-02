# Stato dello sviluppo

File di lavoro: chi riprende lo sviluppo (anche una sessione automatica) parte da qui.
Repository: `fz1101hub/mio-treno-binario`, push diretto su `main`.

## Riferimenti

- Progetto grafico (canvas): https://claude.ai/artifact/VJMXu7aewWMjsRGtkJLMrq (pagine «M3» = Android, «ios» = iPhone)
- Piano di lavoro: https://claude.ai/artifact/TR4uRxP1V5ddMhAriSkfEF
- Skill Alexa v20.2: progetto separato, già pronto

## Decisioni prese

- Core comune in Kotlin Multiplatform (`shared/`); iOS e Android sempre allineati nelle funzioni, ognuno con il suo aspetto nativo (iOS: Liquid Glass).
- Nessun server, nessuna pubblicità, open source Apache 2.0, copyright «Francesca».
- Identificativi: `it.miotreno.app` (Android, iOS), `it.miotreno.app.wear`, `it.miotreno.app.watchkitapp`.
- Lingue: it, en, fr, es, de, pt (come Palina). La build fallisce se manca una chiave di traduzione.
- Tutte le funzioni spente al primo avvio; si scelgono nel primo avvio o in Impostazioni › Funzioni (19 voci).
- Temi: si inserisce la scelta del tema; per ora c'è solo «Binario», gli altri 7 si sviluppano dopo.
- Sincronizzazione tra dispositivi: motore LWW (last-writer-wins) per campo, nel core comune; trasporto tramite iCloud / Google Drive dell'utente.
- Cotral: si usa anche senza licenza pubblicata, citando la fonte.
- Android Auto: resta (categoria POI: lista stazioni preferite con prossime partenze).
- CarPlay: widget small e Live Activity (iOS 26), niente app CarPlay completa (richiede entitlement).
- Google Cloud rimandato.
- Compilazione solo su GitHub Actions: nell'ambiente di sviluppo mancano Android SDK e Xcode, e Maven Central è bloccato.

## Fatto

- [x] Repository: LICENSE, NOTICE, README, questo file

## Prossimi passi (in ordine)

1. Scheletro Gradle: `settings.gradle.kts`, version catalog, wrapper generato offline con Gradle 8.14.3.
2. `shared/`: modelli (stazione, treno, fermata, avviso, abbonamento, preferiti), client ViaggiaTreno, motore di sincronizzazione LWW con test di convergenza, traduzioni (TSV → codice) con controllo chiavi mancanti.
3. Workflow GitHub Actions: `android.yml` (ubuntu: test + assemble di androidApp e wearApp), `ios.yml` (macOS: XCFramework + XcodeGen + xcodebuild per simulatori iOS e watchOS). I log degli errori vanno sul ramo `ci-risultati`, così si leggono via git.
4. `androidApp/`: Compose M3, schermate principali (Partenze, Dettaglio corsa, Pianifica, Preferiti, Impostazioni, Funzioni, Primo avvio).
5. `wearApp/`: prossimo treno dei preferiti, tile, complicazione.
6. `iosApp/`: SwiftUI con le stesse schermate, `project.yml` per XcodeGen, target watchOS.
7. Widget, Live Activity, Android Auto.

## Note per chi riprende

- Prima di tutto: `git pull`, leggere questo file, controllare il ramo `ci-risultati` per l'ultimo esito della CI.
- Aggiornare la sezione «Fatto» e «Prossimi passi» a ogni commit importante.
- Non mettere mai segreti nel repository (chiavi di firma, token).
