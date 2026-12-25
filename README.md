# Mio Treno

App gratuita e open source per chi viaggia in treno in Italia: orari, ritardi in tempo reale, binari, avvisi e abbonamento. Niente pubblicità, niente account, niente server nostri.

iPhone e Android hanno le stesse funzioni, ognuno con il suo aspetto; gli orologi mostrano quello che serve al polso (treno seguito, prossime partenze, preferiti):

| Piattaforma | Cartella | Interfaccia |
|---|---|---|
| Android | `androidApp/` | Jetpack Compose, Material 3 |
| Wear OS | `wearApp/` | Compose for Wear OS |
| iPhone e iPad | `iosApp/` | SwiftUI (Liquid Glass su iOS 26) |
| Apple Watch | `iosApp/` (target watchOS) | SwiftUI |
| Logica comune | `shared/` | Kotlin Multiplatform |

Lingue: italiano, inglese, francese, spagnolo, tedesco, portoghese.

## Principi

- **Nessun server.** L'app parla direttamente con le fonti pubbliche (ViaggiaTreno, lefrecce.it, Italo, avvisi RFI, orari ufficiali, aziende di trasporto delle città…). I tuoi dati restano sui tuoi dispositivi; tra dispositivi Apple si sincronizzano con il tuo iCloud se lo accendi, con gli altri telefoni si allineano con un codice QR o un file.
- **Tutto spento al primo avvio.** Scegli tu le funzioni che ti servono.
- **Fonti dichiarate.** Ogni dato dice da dove viene e quando è stato letto. Mio Treno non è un'app ufficiale di Trenitalia, RFI, Italo, di altre aziende di trasporto o di enti pubblici.
- **Nessun dato raccolto.** Chi riceve che cosa è scritto voce per voce in [PRIVACY.md](PRIVACY.md).

## Provare l'app

- **Android**: dal telefono apri
  [mio-treno-telefono.apk](https://github.com/fz1101hub/Mio-Treno-Binario/raw/apk-prova/mio-treno-telefono.apk)
  e installalo (Android chiede di consentire le app da questa fonte). È l'ultima build verde di `main`, in versione di
  prova; l'APK per l'orologio Wear OS è nello stesso ramo `apk-prova`. Gli stessi file sono anche nell'artifact
  `mio-treno-apk-debug` del workflow «Android e Wear OS».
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

Il codice è Apache License 2.0: vedi [LICENSE](LICENSE) e [NOTICE](NOTICE). Gli orari hanno le licenze di chi li pubblica: vedi [LICENZE-DATI.md](LICENZE-DATI.md).
