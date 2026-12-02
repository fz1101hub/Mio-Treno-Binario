# Mio Treno

App gratuita e open source per chi viaggia in treno in Italia: orari, ritardi in tempo reale, binari, avvisi e abbonamento. Niente pubblicità, niente account, niente server nostri.

Piattaforme, tutte con le stesse funzioni e l'aspetto nativo di ognuna:

| Piattaforma | Cartella | Interfaccia |
|---|---|---|
| Android | `androidApp/` | Jetpack Compose, Material 3 |
| Wear OS | `wearApp/` | Compose for Wear OS |
| iPhone e iPad | `iosApp/` | SwiftUI (Liquid Glass su iOS 26) |
| Apple Watch | `iosApp/` (target watchOS) | SwiftUI |
| Logica comune | `shared/` | Kotlin Multiplatform |

Lingue: italiano, inglese, francese, spagnolo, tedesco, portoghese.

## Principi

- **Nessun server.** L'app parla direttamente con le fonti pubbliche (ViaggiaTreno, avvisi RFI, orari Cotral…). I tuoi dati restano sui tuoi dispositivi e si sincronizzano solo tramite il tuo iCloud o il tuo Google Drive, se lo vuoi.
- **Tutto spento al primo avvio.** Scegli tu le funzioni che ti servono.
- **Fonti dichiarate.** Ogni dato dice da dove viene e quando è stato letto. Mio Treno non è un'app ufficiale di Trenitalia, RFI, Italo o Cotral.

## Provare l'app

- **Android e Wear OS**: apri l'ultimo run riuscito del workflow «Android e Wear OS» nella scheda Actions e scarica
  l'artifact `mio-treno-apk-debug`. Contiene l'APK per il telefono e quello per l'orologio (versioni di prova, non firmate per il Play Store).
- **iPhone e Apple Watch**: serve un Mac con Xcode 26. Dopo `./gradlew :shared:assembleSharedDebugXCFramework`
  e `cd iosApp && xcodegen generate`, apri `MioTreno.xcodeproj`, scegli il tuo Apple ID in «Signing» e avvia sul telefono.
  Per TestFlight serve l'account sviluppatore Apple.
- **Store**: come preparare le versioni firmate per Google Play e TestFlight è in [PUBBLICARE.md](PUBBLICARE.md).

## Compilare

La compilazione gira su GitHub Actions (`.github/workflows/`).

- Android e Wear OS: `./gradlew :androidApp:assembleDebug :wearApp:assembleDebug`
- Logica comune, test: `./gradlew :shared:allTests`
- iOS e watchOS (su Mac): `./gradlew :shared:assembleSharedXCFramework`, poi `cd iosApp && xcodegen && xcodebuild …` (vedi il workflow `ios.yml`)

Lo stato del lavoro e le decisioni prese sono in [SVILUPPO.md](SVILUPPO.md).

## Licenza

Apache License 2.0: vedi [LICENSE](LICENSE) e [NOTICE](NOTICE).
