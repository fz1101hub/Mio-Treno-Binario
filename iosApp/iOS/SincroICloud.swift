import Foundation
import Shared
import SwiftUI
import UniformTypeIdentifiers

/// Sincronizzazione tra i dispositivi Apple dell'utente con il suo iCloud (archivio chiave-valore).
/// Spenta finché l'utente non la accende. Nessun server di Mio Treno: i dati restano nel suo iCloud.
@MainActor
final class SincroICloud {
    static let shared = SincroICloud()

    private let negozio = NSUbiquitousKeyValueStore.default
    private let chiave = "registro"
    private let chiaveAttiva = "sincroIcloud"
    private var registro: Registro?

    var attiva: Bool { UserDefaults.standard.bool(forKey: chiaveAttiva) }

    func avvia(registro: Registro) {
        self.registro = registro
        NotificationCenter.default.addObserver(
            forName: NSUbiquitousKeyValueStore.didChangeExternallyNotification,
            object: negozio,
            queue: .main
        ) { _ in
            Task { @MainActor in SincroICloud.shared.ricevi() }
        }
        if attiva {
            negozio.synchronize()
            ricevi()
            invia()
        }
    }

    func imposta(_ accesa: Bool) {
        UserDefaults.standard.set(accesa, forKey: chiaveAttiva)
        if accesa {
            negozio.synchronize()
            ricevi()
            invia()
        }
    }

    func invia() {
        guard attiva, let registro else { return }
        negozio.set(registro.esporta(), forKey: chiave)
    }

    private func ricevi() {
        guard attiva, let json = negozio.string(forKey: chiave) else { return }
        _ = registro?.unisciDa(json: json)
    }
}

/// Il file di Mio Treno per allineare due telefoni a mano (anche iPhone con Android).
struct DocumentoMioTreno: FileDocument {
    static var readableContentTypes: [UTType] { [.json] }

    var testo: String

    init(testo: String) {
        self.testo = testo
    }

    init(configuration: ReadConfiguration) throws {
        guard let dati = configuration.file.regularFileContents, let testo = String(data: dati, encoding: .utf8) else {
            throw CocoaError(.fileReadCorruptFile)
        }
        self.testo = testo
    }

    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper {
        FileWrapper(regularFileWithContents: Data(testo.utf8))
    }
}
