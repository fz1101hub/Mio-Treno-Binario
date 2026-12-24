import Foundation
import Shared

/// Testo tradotto (le traduzioni sono in shared/testi/testi.tsv).
func t(_ chiave: Chiave) -> String { Testi.shared.t(chiave: chiave) }
func t(_ chiave: Chiave, _ a: String) -> String { Testi.shared.t(chiave: chiave, a: a) }
func t(_ chiave: Chiave, _ a: String, _ b: String) -> String { Testi.shared.t(chiave: chiave, a: a, b: b) }

/// "17:05" in ora italiana.
func oraMinuti(_ epochMs: Int64) -> String { OraRoma.shared.oraMinuti(epochMs: epochMs) }

func adesso() -> Int64 { Int64(Date().timeIntervalSince1970 * 1000) }

/// Lingua dell'app dalla lingua del dispositivo.
func impostaLingua() {
    Testi.shared.lingua = Lingua.companion.daCodice(codice: Locale.preferredLanguages.first ?? "it")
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

    private static let chiaveTratta = "widget.tratta"

    /// La prima tratta salvata, per il widget della tratta.
    static func tratta() -> Tratta? {
        guard let archivio = UserDefaults(suiteName: gruppo),
              let parti = archivio.stringArray(forKey: chiaveTratta), parti.count == 5 else { return nil }
        return Tratta(
            id: parti[0],
            da: Stazione(codice: parti[1], nome: parti[2]),
            a: Stazione(codice: parti[3], nome: parti[4])
        )
    }

    private static let chiaveRitorno = "widget.ritornoDalle13"

    /// «Dalle 13 mostra il ritorno» (acceso finché l'app non dice il contrario).
    static var ritornoDalle13: Bool {
        UserDefaults(suiteName: gruppo)?.object(forKey: chiaveRitorno) as? Bool ?? true
    }

    /// Salva la tratta del widget e il verso; restituisce true se è cambiato qualcosa.
    static func salvaTratta(_ tratta: Tratta?, girare: Bool) -> Bool {
        guard let archivio = UserDefaults(suiteName: gruppo) else { return false }
        let versoCambiato = ritornoDalle13 != girare
        if versoCambiato { archivio.set(girare, forKey: chiaveRitorno) }
        let parti = tratta.map { [$0.id, $0.da.codice, $0.da.nome, $0.a.codice, $0.a.nome] }
        if archivio.stringArray(forKey: chiaveTratta) == parti { return versoCambiato }
        archivio.set(parti, forKey: chiaveTratta)
        return true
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
