import Foundation
import Shared

/// Gli oggetti condivisi dall'app (iPhone e Apple Watch): dati dell'utente e accesso alle fonti.
@MainActor
final class Ambiente: ObservableObject {
    let registro: Registro
    let dati: DatiUtente
    let viaggiaTreno = ViaggiaTreno()
    let leFrecce = LeFrecce()

    /// Cambia a ogni modifica dei dati: le viste lo osservano per aggiornarsi.
    @Published private(set) var stato: StatoSincronizzato

    init() {
        Testi.shared.lingua = Lingua.companion.daCodice(codice: Locale.preferredLanguages.first ?? "it")
        let archivio = ArchivioFile(nome: "dati.json")
        registro = Registro(archivio: archivio, dispositivo: Ambiente.idDispositivo())
        dati = DatiUtente(registro: registro)
        stato = registro.stato
        Collegamento.shared.avvia(registro: registro)
        registro.osserva { [weak self] nuovo in
            self?.stato = nuovo
            Collegamento.shared.invia()
        }
    }

    /// Un identificativo casuale di questo dispositivo, solo per la sincronizzazione.
    private static func idDispositivo() -> String {
        let chiave = "idDispositivo"
        if let id = UserDefaults.standard.string(forKey: chiave) { return id }
        #if os(watchOS)
        let prefisso = "watch-"
        #else
        let prefisso = "ios-"
        #endif
        let nuovo = prefisso + String(UUID().uuidString.prefix(8)).lowercased()
        UserDefaults.standard.set(nuovo, forKey: chiave)
        return nuovo
    }
}

/// Salva i dati in un file nella cartella dell'app, in modo atomico.
final class ArchivioFile: NSObject, Archivio {
    private let url: URL

    init(nome: String) {
        let cartella = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        try? FileManager.default.createDirectory(at: cartella, withIntermediateDirectories: true)
        url = cartella.appendingPathComponent(nome)
    }

    func leggi() -> String? {
        try? String(contentsOf: url, encoding: .utf8)
    }

    func scrivi(testo: String) {
        try? testo.write(to: url, atomically: true, encoding: .utf8)
    }
}

/// Testo tradotto (le traduzioni sono in shared/testi/testi.tsv).
func t(_ chiave: Chiave) -> String { Testi.shared.t(chiave: chiave) }
func t(_ chiave: Chiave, _ a: String) -> String { Testi.shared.t(chiave: chiave, a: a) }
func t(_ chiave: Chiave, _ a: String, _ b: String) -> String { Testi.shared.t(chiave: chiave, a: a, b: b) }

/// "17:05" in ora italiana.
func oraMinuti(_ epochMs: Int64) -> String { OraRoma.shared.oraMinuti(epochMs: epochMs) }

func adesso() -> Int64 { Int64(Date().timeIntervalSince1970 * 1000) }
