import SwiftUI
import UIKit
import XCTest
import Shared
@testable import MioTreno

/// Fotografa le viste SwiftUI come le vede l'iPhone (simulatore iPhone 17 Pro, 402 × 874 punti), per confrontarle
/// con le tavole «iOS-*» del progetto grafico. Le immagini vanno nella cartella della variabile SCHERMATE (in CI
/// `TEST_RUNNER_SCHERMATE`), poi sul ramo ci-risultati, cartella schermate-ios/.
@MainActor
enum Fotografo {
    static let cartella: URL = {
        let percorso = ProcessInfo.processInfo.environment["SCHERMATE"] ?? (NSTemporaryDirectory() + "schermate-ios")
        let url = URL(fileURLWithPath: percorso)
        try? FileManager.default.createDirectory(at: url, withIntermediateDirectories: true)
        return url
    }()

    static func prepara() {
        Testi.shared.lingua = Lingua.companion.daCodice(codice: "it")
    }

    /// Mette la vista in una finestra a tutto schermo, aspetta che si disegni e salva «nome.png».
    static func foto<V: View>(_ nome: String, scuro: Bool = false, caso: XCTestCase? = nil, @ViewBuilder _ vista: () -> V) {
        prepara()
        guard let scena = UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene }).first else {
            XCTFail("nessuna scena")
            return
        }
        let finestra = UIWindow(windowScene: scena)
        finestra.frame = scena.screen.bounds
        finestra.overrideUserInterfaceStyle = scuro ? .dark : .light
        let ospite = UIHostingController(rootView: vista().tint(Binario.verde))
        finestra.rootViewController = ospite
        finestra.windowLevel = .alert + 1
        finestra.makeKeyAndVisible()
        ospite.view.layoutIfNeeded()
        RunLoop.main.run(until: Date().addingTimeInterval(0.6))
        let formato = UIGraphicsImageRendererFormat()
        formato.scale = 2
        let immagine = UIGraphicsImageRenderer(bounds: finestra.bounds, format: formato).image { _ in
            finestra.drawHierarchy(in: finestra.bounds, afterScreenUpdates: true)
        }
        finestra.isHidden = true
        if let dati = immagine.pngData() {
            try? dati.write(to: cartella.appendingPathComponent(nome + ".png"))
        }
        if let caso {
            let allegato = XCTAttachment(image: immagine)
            allegato.name = nome
            allegato.lifetime = .keepAlways
            caso.add(allegato)
        }
    }
}
