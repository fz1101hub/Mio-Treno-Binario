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

/// Sezione delle impostazioni: iCloud e file da passare a un altro telefono.
struct SezioneSincronizzazione: View {
    @EnvironmentObject private var ambiente: Ambiente
    @State private var icloud = SincroICloud.shared.attiva
    @State private var esporta = false
    @State private var importa = false
    @State private var documento = DocumentoMioTreno(testo: "")
    @State private var messaggio: String?

    var body: some View {
        Section {
            Toggle(isOn: $icloud) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(t(.sincroIcloud))
                    Text(t(.sincroIcloudNota)).font(.footnote).foregroundStyle(.secondary)
                }
            }
            .onChange(of: icloud) { _, nuovo in SincroICloud.shared.imposta(nuovo) }
        } header: {
            Text(t(.sincronizzazione))
        }
        Section {
            Button(t(.esportaFile)) {
                documento = DocumentoMioTreno(testo: ambiente.registro.esportaFile())
                esporta = true
            }
            Button(t(.importaFile)) { importa = true }
            if let messaggio {
                Text(messaggio).foregroundStyle(Binario.verde)
            }
        } header: {
            Text(t(.allineaTitolo))
        } footer: {
            Text(t(.allineaNota) + "\n" + t(.fileAvviso))
        }
        .fileExporter(isPresented: $esporta, document: documento, contentType: .json, defaultFilename: "mio-treno") { esito in
            if case .success = esito { messaggio = t(.fileSalvato) }
        }
        .fileImporter(isPresented: $importa, allowedContentTypes: [.json, .plainText, .data]) { esito in
            guard case .success(let url) = esito else { return }
            let accesso = url.startAccessingSecurityScopedResource()
            defer { if accesso { url.stopAccessingSecurityScopedResource() } }
            guard let testo = try? String(contentsOf: url, encoding: .utf8) else {
                messaggio = t(.fileNonValido)
                return
            }
            switch ambiente.registro.unisciDaFile(testo: testo) {
            case .uniti: messaggio = t(.datiUniti)
            case .uguali: messaggio = t(.datiGiaUguali)
            default: messaggio = t(.fileNonValido)
            }
        }
    }
}
