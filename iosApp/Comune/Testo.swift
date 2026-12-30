import Foundation
import Shared
import SwiftUI

/// Testo tradotto (le traduzioni sono in shared/testi/testi.tsv).
func t(_ chiave: Chiave) -> String { Testi.shared.t(chiave: chiave) }
func t(_ chiave: Chiave, _ a: String) -> String { Testi.shared.t(chiave: chiave, a: a) }
func t(_ chiave: Chiave, _ a: String, _ b: String) -> String { Testi.shared.t(chiave: chiave, a: a, b: b) }

/// "17:05" in ora italiana.
func oraMinuti(_ epochMs: Int64) -> String { OraRoma.shared.oraMinuti(epochMs: epochMs) }

/// I colori di un ritardo sulle superfici scure (orologio, Live Activity, widget del treno seguito).
extension GravitaRitardo {
    var chiaro: Color {
        switch self {
        case .molto: Color(red: 1, green: 180 / 255, blue: 171 / 255)
        case .poco: Color(red: 1, green: 184 / 255, blue: 107 / 255)
        case .inOrario: Color(red: 126 / 255, green: 226 / 255, blue: 176 / 255)
        default: Color(white: 0.72)
        }
    }
}

func adesso() -> Int64 { Int64(Date().timeIntervalSince1970 * 1000) }

extension Calendar {
    /// Il calendario dei treni: con il telefono in un altro fuso, «oggi» resta quello italiano.
    static let italiano: Calendar = {
        var c = Calendar(identifier: .gregorian)
        c.locale = Calendar.current.locale
        c.firstWeekday = Calendar.current.firstWeekday
        c.timeZone = TimeZone(identifier: "Europe/Rome") ?? .current
        return c
    }()
}

/// La lingua scelta solo per Mio Treno in Impostazioni di iOS («English»); nil se è quella dell'iPhone.
func linguaScelta() -> String? {
    guard let dominio = Bundle.main.bundleIdentifier.flatMap({ UserDefaults.standard.persistentDomain(forName: $0) }),
          let codice = (dominio["AppleLanguages"] as? [String])?.first else { return nil }
    return Testi.shared.nomeLingua(l: Lingua.companion.daCodice(codice: codice))
}

/// Lingua dell'app: la prima di quelle scelte sul dispositivo che l'app conosce, come fa iOS per permessi e Siri.
func impostaLingua() {
    let scelta = Locale.preferredLanguages.first { Testi.shared.conosce(codice: $0) } ?? Locale.preferredLanguages.first ?? "it"
    Testi.shared.lingua = Lingua.companion.daCodice(codice: scelta)
    Testi.shared.unisciNumeri = true
}

/// Dati che l'app lascia al widget, nel gruppo condiviso tra app ed estensioni.
enum DatiWidget {
    static let gruppo = "group.it.miotreno.app"
    private static let chiaveCodice = "widget.codice"
    private static let chiaveNome = "widget.nome"

    static func stazione() -> Stazione? {
        guard let archivio = UserDefaults(suiteName: gruppo),
              let codice = archivio.string(forKey: chiaveCodice),
              let nome = archivio.string(forKey: chiaveNome) else { return nil }
        return Stazione(codice: codice, nome: nome)
    }

    private static let chiaveTratte = "widget.tratte"

    /// Le tratte salvate, nell'ordine dell'app: una riga ciascuna, con i campi separati da una tabulazione.
    static func tratte() -> [Tratta] {
        (UserDefaults(suiteName: gruppo)?.stringArray(forKey: chiaveTratte) ?? []).compactMap { riga in
            let parti = riga.components(separatedBy: "\t")
            guard parti.count >= 5 else { return nil }
            let casaLavoro: CasaLavoro? = parti.count < 6 ? nil : [CasaLavoro.andata, .ritorno].first { $0.name == parti[5] }
            return Tratta(
                id: parti[0], da: Stazione(codice: parti[1], nome: parti[2]), a: Stazione(codice: parti[3], nome: parti[4]), casaLavoro: casaLavoro
            )
        }
    }

    /// La prima tratta salvata.
    static func tratta() -> Tratta? { tratte().first }

    private static let chiaveRitorno = "widget.ritornoDalle13"

    /// «Dalle 13 mostra il ritorno» (acceso finché l'app non dice il contrario).
    static var ritornoDalle13: Bool {
        UserDefaults(suiteName: gruppo)?.object(forKey: chiaveRitorno) as? Bool ?? true
    }

    /// Salva le tratte dei widget e il verso; restituisce true se è cambiato qualcosa.
    static func salvaTratte(_ tratte: [Tratta], girare: Bool) -> Bool {
        guard let archivio = UserDefaults(suiteName: gruppo) else { return false }
        let versoCambiato = ritornoDalle13 != girare
        if versoCambiato { archivio.set(girare, forKey: chiaveRitorno) }
        let righe = tratte.map { [$0.id, $0.da.codice, $0.da.nome, $0.a.codice, $0.a.nome, $0.casaLavoro?.name ?? ""].joined(separator: "\t") }
        if (archivio.stringArray(forKey: chiaveTratte) ?? []) == righe { return versoCambiato }
        archivio.set(righe, forKey: chiaveTratte)
        return true
    }

    private static let chiaveSeguito = "widget.seguito"

    /// Il treno seguito, per il suo widget; nil se non c'è o se il viaggio è finito.
    static func seguito() -> TrenoSeguito? {
        DatiUtente.companion.seguitoDa(testo: UserDefaults(suiteName: gruppo)?.string(forKey: chiaveSeguito), adessoMs: adesso())
    }

    /// Salva il treno seguito com'è nei dati; restituisce true se è cambiato.
    static func salvaSeguito(_ valore: String?) -> Bool {
        guard let archivio = UserDefaults(suiteName: gruppo), archivio.string(forKey: chiaveSeguito) != valore else { return false }
        archivio.set(valore, forKey: chiaveSeguito)
        return true
    }

    /// I viaggi già calcolati dall'app dell'iPhone per le tratte salvate (Italo, ferrovie regionali, treni francesi): widget e
    /// Apple Watch non hanno l'orario intero. All'orologio arrivano con Collegamento.
    private static var fileSoluzioni: URL? {
        FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: gruppo)?.appendingPathComponent("soluzioni.json")
    }

    static func salvaSoluzioni(_ testo: String) {
        guard let file = fileSoluzioni else { return }
        try? testo.write(to: file, atomically: true, encoding: .utf8)
    }

    static func soluzioni() -> String? { fileSoluzioni.flatMap { try? String(contentsOf: $0, encoding: .utf8) } }

    /// Da chiamare nei widget e sull'orologio prima di cercare i treni.
    static func usaSoluzioni() { ProssimiTreni.shared.calcolo = CalcoloSalvato(testo: soluzioni()) }

    /// Le conferme di biglietti condivise da un'altra app (estensione Condividi), finché l'app non le prende: andata e ritorno possono arrivare una
    /// dopo l'altra.
    private static let chiaveBiglietti = "biglietti.condivisi"

    static func lascia(biglietto: String) {
        guard let archivio = UserDefaults(suiteName: gruppo) else { return }
        let altri = (archivio.stringArray(forKey: chiaveBiglietti) ?? []).filter { $0 != biglietto }
        archivio.set(Array((altri + [biglietto]).suffix(8)), forKey: chiaveBiglietti)
    }

    /// Il primo da leggere, tolto dall'elenco.
    static func prendiBiglietto() -> String? {
        guard let archivio = UserDefaults(suiteName: gruppo), var tutti = archivio.stringArray(forKey: chiaveBiglietti), !tutti.isEmpty else { return nil }
        let primo = tutti.removeFirst()
        archivio.set(tutti, forKey: chiaveBiglietti)
        return primo
    }

    /// Salva la stazione del widget; restituisce true se è cambiata.
    static func salva(_ stazione: Stazione?) -> Bool {
        guard let archivio = UserDefaults(suiteName: gruppo) else { return false }
        if archivio.string(forKey: chiaveCodice) == stazione?.codice { return false }
        archivio.set(stazione?.codice, forKey: chiaveCodice)
        archivio.set(stazione?.nome, forKey: chiaveNome)
        return true
    }
}
