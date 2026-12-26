import XCTest

/// Usa Mio Treno su un iPhone virtuale come farebbe una persona: primo avvio, ricerca, dettaglio, le tre schede, le
/// Impostazioni, il telefono girato, i caratteri grandissimi, il tema scuro e la riapertura. Ogni passo lascia una fotografia
/// (cartella PERCORSO); la prova fallisce se l'app si chiude da sola o se qualcosa che si deve toccare non c'è.
/// Su Android lo stesso giro è in .github/prove/telefono.py.
final class PercorsoTest: XCTestCase {
    private let app = XCUIApplication()
    private static var numero = 0

    override func setUp() {
        continueAfterFailure = false
        app.launchArguments = ["-AppleLanguages", "(it)", "-AppleLocale", "it_IT"]
    }

    private func foto(_ nome: String) {
        guard let cartella = ProcessInfo.processInfo.environment["PERCORSO"] else { return }
        Self.numero += 1
        let dati = XCUIScreen.main.screenshot().pngRepresentation
        try? dati.write(to: URL(fileURLWithPath: cartella).appendingPathComponent(String(format: "%02d-%@.png", Self.numero, nome)))
    }

    /// Il primo elemento da toccare con quel nome (intero, o che comincia così).
    private func trova(_ nome: String, inizio: Bool = false, secondi: TimeInterval = 15) -> XCUIElement? {
        let come = inizio ? NSPredicate(format: "label BEGINSWITH %@", nome) : NSPredicate(format: "label == %@", nome)
        let fine = Date().addingTimeInterval(secondi)
        repeat {
            for tipo in [app.buttons, app.staticTexts] {
                let e = tipo.matching(come).firstMatch
                if e.exists && e.isHittable { return e }
            }
            RunLoop.current.run(until: Date().addingTimeInterval(0.5))
        } while Date() < fine
        return nil
    }

    private func tocca(_ nome: String, inizio: Bool = false, secondi: TimeInterval = 15, scorri: Int = 0) {
        var e = trova(nome, inizio: inizio, secondi: secondi)
        var giri = scorri
        while e == nil && giri > 0 {
            app.swipeUp()
            giri -= 1
            e = trova(nome, inizio: inizio, secondi: 1)
        }
        guard let e else {
            foto("manca")
            let visti = app.buttons.allElementsBoundByIndex.prefix(40).map(\.label).joined(separator: " · ")
            return XCTFail("non trovo «\(nome)»; bottoni: \(visti)")
        }
        e.tap()
    }

    private func scegliStazione(_ scritto: String, _ nome: String) {
        let campo = app.searchFields.firstMatch
        XCTAssertTrue(campo.waitForExistence(timeout: 10), "manca il campo della stazione")
        campo.tap()
        campo.typeText(scritto)
        tocca(nome, inizio: true, secondi: 25)
    }

    /// Le domande di iOS (notifiche, posizione), se arrivano.
    private func consenti() {
        let molla = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        for nome in ["Consenti", "Allow", "Consenti durante l’uso dell’app", "Allow While Using App"] {
            let b = molla.buttons[nome]
            if b.waitForExistence(timeout: 1.5) { return b.tap() }
        }
    }

    private func viva(_ dopo: String) {
        XCTAssertEqual(app.state, .runningForeground, "l'app si è chiusa: \(dopo)")
    }

    func test1_primoAvvioERicerca() {
        app.launch()
        foto("primo-avvio")
        if trova("Iniziamo", secondi: 20) != nil {
            tocca("Iniziamo")
            tocca("Casa", inizio: true)
            scegliStazione("Roma Ostiense", "Roma Ostiense")
            tocca("Lavoro", inizio: true)
            scegliStazione("Roma Tiburtina", "Roma Tiburtina")
            foto("casa-e-lavoro")
            tocca("Avanti")
            foto("funzioni")
            tocca("Avanti")
            foto("dati")
            tocca("Fatto")
        }
        XCTAssertNotNil(trova("Cerca soluzioni", secondi: 15), "dopo il primo avvio non si arriva a Pianifica")
        foto("pianifica")
        tocca("Da:", inizio: true)
        scegliStazione("Milano Centrale", "Milano Centrale")
        tocca("A:", inizio: true)
        scegliStazione("Roma Termini", "Roma Termini")
        tocca("Cerca soluzioni")
        let riga = app.buttons.matching(NSPredicate(format: "label MATCHES %@", "(?s).*\\d{1,2}:\\d\\d.*\\d{1,2}:\\d\\d.*")).firstMatch
        let trovati = riga.waitForExistence(timeout: 60)
        foto("risultati")
        XCTAssertTrue(trovati, "nessun risultato")
        riga.tap()
        RunLoop.current.run(until: Date().addingTimeInterval(4))
        foto("dettaglio")
        XCTAssertTrue(trova("Segui il viaggio", secondi: 10) != nil || trova("Metti in agenda", inizio: true, secondi: 1) != nil || scorriFinoASegui(), "nel dettaglio manca «Segui»")
        viva("dettaglio")
    }

    private func scorriFinoASegui() -> Bool {
        for _ in 0..<4 {
            app.swipeUp()
            for nome in ["Segui", "Metti"] where trova(nome, inizio: true, secondi: 1) != nil { return true }
        }
        return false
    }

    func test2_schedeEImpostazioni() {
        app.launch()
        for nome in ["Partenze", "Per te", "Pianifica"] {
            let scheda = app.tabBars.buttons[nome]
            XCTAssertTrue(scheda.waitForExistence(timeout: 20), "manca la scheda \(nome)")
            scheda.tap()
            RunLoop.current.run(until: Date().addingTimeInterval(3))
            consenti()
            foto("scheda-" + nome.replacingOccurrences(of: " ", with: "-"))
            viva(nome)
        }
        app.tabBars.buttons["Per te"].tap()
        tocca("Impostazioni", inizio: true, scorri: 5)
        RunLoop.current.run(until: Date().addingTimeInterval(1))
        foto("impostazioni")
        tocca("Funzioni", inizio: true, scorri: 2)
        RunLoop.current.run(until: Date().addingTimeInterval(1))
        foto("funzioni-elenco")
        viva("Funzioni")
    }

    func test3_giratoESparita() {
        app.launch()
        XCTAssertTrue(app.tabBars.buttons["Pianifica"].waitForExistence(timeout: 20))
        XCUIDevice.shared.orientation = .landscapeLeft
        RunLoop.current.run(until: Date().addingTimeInterval(2))
        foto("in-orizzontale")
        viva("in orizzontale")
        XCUIDevice.shared.orientation = .portrait
        RunLoop.current.run(until: Date().addingTimeInterval(1))
        XCUIDevice.shared.press(.home)
        RunLoop.current.run(until: Date().addingTimeInterval(2))
        app.activate()
        XCTAssertTrue(app.tabBars.buttons["Pianifica"].waitForExistence(timeout: 15))
        // Chiusa e riaperta: i dati ci sono ancora e il primo avvio non torna.
        app.terminate()
        app.launch()
        XCTAssertTrue(app.tabBars.buttons["Pianifica"].waitForExistence(timeout: 20), "riaperta, l'app ricomincia da capo")
        XCTAssertNil(trova("Iniziamo", secondi: 1))
    }

    func test4_caratteriGrandissimiEScuro() {
        app.launchArguments += ["-UIPreferredContentSizeCategoryName", "UICTContentSizeCategoryAccessibilityXXL"]
        XCUIDevice.shared.appearance = .dark
        app.launch()
        for nome in ["Pianifica", "Partenze", "Per te"] {
            let scheda = app.tabBars.buttons[nome]
            XCTAssertTrue(scheda.waitForExistence(timeout: 20))
            scheda.tap()
            RunLoop.current.run(until: Date().addingTimeInterval(2))
            foto("grandissimi-" + nome.replacingOccurrences(of: " ", with: "-"))
            viva(nome)
        }
        XCUIDevice.shared.appearance = .light
    }
}
