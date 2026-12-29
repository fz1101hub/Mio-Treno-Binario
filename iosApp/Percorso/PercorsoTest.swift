import CoreLocation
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
        // Dove sedersi: la sera è «Viaggi con il buio», ma la pagina si apre lo stesso.
        let posti = ["Siediti a", "Un lato vale l'altro", "Viaggi con il buio"]
        var posto = unoDi(posti, secondi: 12)
        if posto == nil {
            app.swipeUp()
            posto = unoDi(posti, secondi: 5)
        }
        if let posto, let e = contiene(posto, secondi: 2) {
            e.tap()
            RunLoop.current.run(until: Date().addingTimeInterval(1.5))
            foto("dal-finestrino")
            XCTAssertTrue(app.navigationBars["Dal finestrino"].exists || contiene("Destra e sinistra guardando avanti", secondi: 3) != nil, "non si apre «Dal finestrino»")
            app.navigationBars.buttons.firstMatch.tap()
            RunLoop.current.run(until: Date().addingTimeInterval(1))
        } else {
            XCTFail("nel dettaglio manca il posto dove sedersi")
        }
        // La sera il primo treno è di domani: al posto di «Segui» c'è «Aggiungi ai viaggi in programma».
        XCTAssertTrue(trova("Segui il viaggio", secondi: 10) != nil || trova("Aggiungi ai viaggi", inizio: true, secondi: 1) != nil || scorriFinoASegui(), "nel dettaglio manca «Segui»")
        viva("dettaglio")
    }

    private func scorriFinoASegui() -> Bool {
        for _ in 0..<4 {
            app.swipeUp()
            for nome in ["Segui", "Aggiungi ai viaggi"] where trova(nome, inizio: true, secondi: 1) != nil { return true }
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

    /// Il primo elemento la cui etichetta contiene [pezzo], anche dentro a una riga letta tutta insieme.
    private func contiene(_ pezzo: String, secondi: TimeInterval) -> XCUIElement? {
        let come = NSPredicate(format: "label CONTAINS %@", pezzo)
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

    func test5_inGiornata() {
        app.launch()
        XCTAssertTrue(app.tabBars.buttons["Per te"].waitForExistence(timeout: 20))
        app.tabBars.buttons["Per te"].tap()
        tocca("Dove vado in giornata", inizio: true, scorri: 5)
        let meta = contiene("primo treno", secondi: 30)
        foto("in-giornata")
        guard let meta else { return XCTFail("nessuna meta in giornata") }
        meta.tap()
        let riga = app.buttons.matching(NSPredicate(format: "label MATCHES %@", "(?s).*\\d{1,2}:\\d\\d.*\\d{1,2}:\\d\\d.*")).firstMatch
        let trovati = riga.waitForExistence(timeout: 60)
        foto("dalla-meta-ai-treni")
        XCTAssertTrue(trovati, "dalla meta non si arriva ai treni")
        viva("in giornata")
    }

    /// Che cosa risponde da un iPhone il flusso dei ritardi di Roma: con le regole di iOS sulle connessioni può andare diversamente da Android.
    private func scriviDiretta() {
        guard let cartella = ProcessInfo.processInfo.environment["PERCORSO"],
              let url = URL(string: "https://romamobilita.it/sites/default/files/rome_rtgtfs_trip_updates_feed.pb") else { return }
        let fine = expectation(description: "diretta")
        URLSession.shared.dataTask(with: url) { dati, risposta, errore in
            let r = risposta as? HTTPURLResponse
            let testo = "stato \(r?.statusCode ?? 0), \(dati?.count ?? 0) byte, \(r?.value(forHTTPHeaderField: "Last-Modified") ?? "senza data"), errore: \(errore.map { "\($0)" } ?? "nessuno")"
            try? testo.write(to: URL(fileURLWithPath: cartella).appendingPathComponent("diretta.txt"), atomically: true, encoding: .utf8)
            fine.fulfill()
        }.resume()
        wait(for: [fine], timeout: 60)
    }

    func test6_busEMetro() {
        scriviDiretta()
        XCUIDevice.shared.location = XCUILocation(location: CLLocation(latitude: 41.8766, longitude: 12.4823))
        app.launch()
        XCTAssertTrue(app.tabBars.buttons["Per te"].waitForExistence(timeout: 20))
        app.tabBars.buttons["Per te"].tap()
        tocca("Impostazioni", inizio: true, scorri: 5)
        tocca("Funzioni", inizio: true, scorri: 2)
        let interruttore = app.switches.matching(NSPredicate(format: "label BEGINSWITH %@", "Indirizzi e mezzi pubblici")).firstMatch
        for _ in 0..<12 where !(interruttore.exists && interruttore.isHittable) { app.swipeUp() }
        guard interruttore.exists else { return XCTFail("manca l'interruttore di «Indirizzi e mezzi pubblici»") }
        // Il tasto è a destra: toccando il testo non cambia.
        if interruttore.value as? String != "1" { interruttore.coordinate(withNormalizedOffset: CGVector(dx: 0.93, dy: 0.5)).tap() }
        RunLoop.current.run(until: Date().addingTimeInterval(1))
        foto("funzione-accesa")
        app.tabBars.buttons["Partenze"].tap()
        tocca("Bus e metro")
        if let usa = trova("Usa la mia posizione", secondi: 5) {
            usa.tap()
            consenti()
        }
        let fermata = contiene("Piramide", secondi: 60)
        RunLoop.current.run(until: Date().addingTimeInterval(4))
        foto("fermate-vicine")
        guard let fermata else { return XCTFail("non arrivano le fermate vicine a Piramide") }
        fermata.tap()
        var aperta = trova("Parti da qui", secondi: 12)
        foto("una-fermata")
        if aperta == nil {
            app.swipeUp()
            aperta = trova("Parti da qui", secondi: 5)
        }
        XCTAssertNotNil(aperta, "non si apre la fermata")
        viva("Bus e metro")
    }

    /// Il primo dei pezzi che compare.
    private func unoDi(_ pezzi: [String], secondi: TimeInterval) -> String? {
        let fine = Date().addingTimeInterval(secondi)
        repeat {
            for p in pezzi where contiene(p, secondi: 0) != nil { return p }
            RunLoop.current.run(until: Date().addingTimeInterval(0.5))
        } while Date() < fine
        return nil
    }

    func test7_arrivoEntroTrenoEMetaStrada() {
        XCUIDevice.shared.location = XCUILocation(location: CLLocation(latitude: 41.9010, longitude: 12.5018))
        app.launch()
        XCTAssertTrue(app.tabBars.buttons["Pianifica"].waitForExistence(timeout: 20))
        // «Devo essere a Roma entro quest'ora», domani.
        tocca("Da:", inizio: true)
        scegliStazione("Milano Centrale", "Milano Centrale")
        tocca("A:", inizio: true)
        scegliStazione("Roma Termini", "Roma Termini")
        tocca("Adesso")
        tocca("Arrivo entro")
        foto("scelta-arrivo-entro")
        tocca("Fatto")
        tocca("Cerca soluzioni")
        let etichetta = unoDi(["L'ultimo comodo", "Al limite"], secondi: 60)
        foto("arrivo-entro")
        XCTAssertNotNil(etichetta, "nessun treno che arriva in tempo")
        viva("arrivo entro")
        app.navigationBars.buttons.firstMatch.tap()

        // A Termini: secondo l'ora c'è un treno, più d'uno o nessuno, ma una risposta sì.
        tocca("Altro", inizio: true)
        tocca("Cerca un treno per numero")
        tocca("Su che treno sono?", inizio: true)
        consenti()
        let risposta = unoDi(["Sei su questo treno", "Potresti essere su", "Da qui adesso non passa"], secondi: 60)
        foto("su-che-treno-sono")
        XCTAssertNotNil(risposta, "nessuna risposta a «Su che treno sono?»")
        viva("su che treno sono")

        app.tabBars.buttons["Per te"].tap()
        tocca("Dove vado in giornata", inizio: true, scorri: 5)
        tocca("Vi incontrate in due?", inizio: true)
        scegliStazione("Pisa Centrale", "Pisa Centrale")
        let posto = contiene("insieme", secondi: 30)
        foto("a-meta-strada")
        XCTAssertNotNil(posto, "nessun posto a metà strada")
        viva("a metà strada")
        // Da Roma e da Pisa a Genova: gli Intercity della Tirrenica passano da tutte e due.
        tocca("Stesso treno")
        tocca("Dove andate", inizio: true)
        scegliStazione("Genova Piazza Principe", "Genova Piazza Principe")
        let insieme = unoDi(["treni insieme", "Un treno insieme"], secondi: 30)
        foto("stesso-treno")
        XCTAssertNotNil(insieme, "nessun treno da prendere insieme")
        viva("stesso treno")
    }

    func test8_tappaETrenoDiSempre() {
        app.launch()
        XCTAssertTrue(app.tabBars.buttons["Pianifica"].waitForExistence(timeout: 20))
        tocca("Da:", inizio: true)
        scegliStazione("Milano Centrale", "Milano Centrale")
        tocca("A:", inizio: true)
        scegliStazione("Roma Termini", "Roma Termini")
        tocca("Solo andata")
        RunLoop.current.run(until: Date().addingTimeInterval(1))
        foto("scelta-tappa")
        tocca("Con una tappa")
        tocca("Tappa a", inizio: true)
        scegliStazione("Bologna Centrale", "Bologna Centrale")
        RunLoop.current.run(until: Date().addingTimeInterval(1))
        foto("con-una-tappa")
        tocca("Cerca soluzioni")
        // «tappa a Bologna» è già nel titolo: i viaggi sono quelli con «1 tappa».
        let tappa = contiene("1 tappa", secondi: 60)
        foto("risultati-tappa")
        guard let tappa else { return XCTFail("nessun viaggio con la tappa a Bologna") }
        viva("viaggio con una tappa")
        // Il primo treno fra i preferiti, poi «Il treno di sempre».
        tappa.press(forDuration: 1.5)
        tocca("Aggiungi ai preferiti")
        app.tabBars.buttons["Per te"].tap()
        tocca("Treni preferiti", inizio: true, scorri: 5)
        let interruttore = app.switches.matching(NSPredicate(format: "label MATCHES %@", "(?s)\\d{1,2}:\\d\\d · .*")).firstMatch
        for _ in 0..<6 where !(interruttore.exists && interruttore.isHittable) { app.swipeUp() }
        guard interruttore.waitForExistence(timeout: 5) else { foto("manca"); return XCTFail("manca l'interruttore del treno di sempre") }
        interruttore.coordinate(withNormalizedOffset: CGVector(dx: 0.93, dy: 0.5)).tap()
        consenti()
        let giorni = trova("Giorni", secondi: 5)
        foto("treno-di-sempre")
        XCTAssertNotNil(giorni, "acceso un treno non escono i giorni")
        viva("il treno di sempre")
    }
}
