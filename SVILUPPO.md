# Stato dello sviluppo

File di lavoro: chi riprende lo sviluppo (anche una sessione automatica) parte da qui.
Repository: `fz1101hub/Mio-Treno-Binario`, push diretto su `main`.

## Riferimenti

- Progetto grafico (canvas): https://claude.ai/artifact/VJMXu7aewWMjsRGtkJLMrq (pagine «M3» = Android, «iPhone» = iOS)
- Piano di lavoro: https://claude.ai/artifact/TR4uRxP1V5ddMhAriSkfEF
- Skill Alexa v20.2: progetto separato, già pronto

## Come si compila e come si leggono gli esiti

Tutto gira su GitHub Actions (nell'ambiente di sviluppo mancano Android SDK e Xcode, e Maven Central è bloccato).

| Workflow | Cosa fa | Esito su `ci-risultati` |
|---|---|---|
| `android.yml` | test del core (JVM), APK Android e Wear OS | `android/` (ESITO.txt, errori.txt, coda.txt, test/) |
| `ios.yml` | XCFramework del core, XcodeGen, build simulatori iPhone e Watch | `ios/` (ESITO.txt, *.errori.txt, *.coda.txt) |
| `ricognizione.yml` | versioni disponibili di librerie, Xcode e simulatori | `ricognizione/` |

Leggere un esito: `git fetch origin ci-risultati && git show origin/ci-risultati:android/ESITO.txt`.
Gli APK di prova sono negli artifact del workflow Android («mio-treno-apk-debug»).

## Versioni

Kotlin 2.2.21, AGP 8.13.2, Gradle 8.14.3, Compose BOM 2025.10.01, Ktor 3.3.1, Xcode 26.0.1 in CI.
Sono di fine 2025, scelte perché note e stabili. Esistono Kotlin 2.4 e AGP 9.5 (dicembre 2026):
l'aggiornamento è un passo a sé (AGP 9 cambia il plugin KMP per Android e integra Kotlin).

## Decisioni prese

- Core comune in Kotlin Multiplatform (`shared/`); iOS e Android sempre allineati nelle funzioni, ognuno con il suo aspetto nativo (iOS: Liquid Glass).
- Nessun server, nessuna pubblicità, open source Apache 2.0, copyright «Francesca».
- Identificativi: `it.miotreno.app` (Android, Wear OS con lo stesso id, iOS), `it.miotreno.app.watchkitapp`.
- Lingue: it, en, fr, es, de, pt. Testi unici in `shared/testi/testi.tsv`; la build fallisce se manca una traduzione.
- Tutte le 19 funzioni spente al primo avvio; si scelgono nel primo avvio o in Impostazioni › Funzioni.
- Temi: c'è la voce Tema con «Binario»; gli altri 7 si sviluppano dopo.
- Sincronizzazione: motore LWW per voce con orologio ibrido (`shared/.../sincro`). Telefono → orologio:
  Data Layer su Wear OS, WatchConnectivity su Apple Watch. Tra telefoni (iCloud / Google Drive): da fare.
- Cotral: si usa anche senza licenza pubblicata, citando la fonte.
- Android Auto: resta (categoria POI). CarPlay: widget small e Live Activity, niente app completa.
- Google Cloud rimandato.

## Fatto

- [x] Repository: LICENSE, NOTICE, README, questo file
- [x] CI: Android/Wear OS, iOS/watchOS, ricognizione; esiti sul ramo `ci-risultati`
- [x] `shared/`: modelli, client ViaggiaTreno (HTTPS con ripiego HTTP), interprete tollerante, ora italiana,
      sincronizzazione LWW, 19 funzioni, regole indennizzo e puntualità, testi in 6 lingue — 29 test verdi
- [x] Android: partenze/arrivi (aggiornamento ogni minuto, ritardatari di 2 ore prima), treno per numero,
      andamento, preferiti, funzioni, informazioni, primo avvio, tema chiaro e scuro
- [x] Wear OS: partenze delle stazioni preferite ricevute dal telefono
- [x] iPhone e Apple Watch: stesse schermate in SwiftUI

## Prossimi passi (in ordine)

1. ~~CI iOS verde~~ fatto: iPhone e Watch compilano, l'app Watch è incorporata in quella iPhone.
2. Pianifica (soluzioni con cambio da lefrecce.it) e Italo (Italo in Viaggio).
3. Widget (Glance su Android, WidgetKit su iOS), tile Wear OS, complicazioni Apple Watch, Live Activity / Live Update.
4. Sincronizzazione tra telefoni: iCloud key-value / CloudKit su iOS, Google Drive (cartella app) su Android.
5. Funzioni facoltative, una alla volta, a partire da quelle già accese nel canvas: riepilogo, lavori, stazione, bonus…
6. Icone dell'app vere (iOS AppIcon) e schermate per gli store.
7. Aggiornamento a Kotlin 2.4 / AGP 9.

## Note per chi riprende

- Prima di tutto: `git pull`, leggere questo file, controllare il ramo `ci-risultati` per l'ultimo esito della CI.
- Aggiornare «Fatto» e «Prossimi passi» a ogni commit importante.
- Non mettere mai segreti nel repository (chiavi di firma, token).
- Swift non vede i valori predefiniti dei parametri Kotlin: per le classi usate da Swift serve un costruttore senza di essi.
