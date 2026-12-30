import Shared
import SwiftUI
import UIKit
import UniformTypeIdentifiers

/// «Condividi» da Mail o Messaggi: il testo della conferma arriva all'app, che lo legge in «Viaggi in programma».
/// L'estensione non tocca i dati, che scrive solo l'app: lascia il testo nel gruppo condiviso.
@objc(CondividiBiglietto)
final class CondividiBiglietto: UIViewController {
    override func viewDidLoad() {
        super.viewDidLoad()
        impostaLingua()
        view.backgroundColor = .systemBackground
        Task { @MainActor in
            let testo = await testoCondiviso()
            let letto = testo.flatMap { LettoreBiglietto.shared.leggi(testo: $0, adessoMs: adesso()) }
            if letto != nil, let testo { DatiWidget.lascia(biglietto: testo) }
            mostra(letto.map { SchedaAgenda.shared.trovato(v: $0) })
        }
    }

    /// Il testo scelto: come allegato di testo, o come testo dell'elemento (dipende dall'app da cui si condivide).
    private func testoCondiviso() async -> String? {
        var pezzi: [String] = []
        for elemento in extensionContext?.inputItems.compactMap({ $0 as? NSExtensionItem }) ?? [] {
            var trovato = false
            for allegato in elemento.attachments ?? [] where allegato.hasItemConformingToTypeIdentifier(UTType.plainText.identifier) {
                guard let dato = try? await allegato.loadItem(forTypeIdentifier: UTType.plainText.identifier),
                      let testo = Self.testo(dato) else { continue }
                pezzi.append(testo)
                trovato = true
            }
            if !trovato, let testo = elemento.attributedContentText?.string { pezzi.append(testo) }
        }
        let insieme = pezzi.joined(separator: "\n").trimmingCharacters(in: .whitespacesAndNewlines)
        return insieme.isEmpty ? nil : String(insieme.prefix(20_000))
    }

    private static func testo(_ dato: Any) -> String? {
        if let testo = dato as? String { return testo }
        if let testo = dato as? NSAttributedString { return testo.string }
        if let byte = dato as? Data { return String(data: byte, encoding: .utf8) }
        if let file = dato as? URL, file.isFileURL { return try? String(contentsOf: file, encoding: .utf8) }
        return nil
    }

    private func mostra(_ trovato: String?) {
        let pagina = UIHostingController(rootView: PaginaCondivisa(trovato: trovato) { [weak self] in
            self?.extensionContext?.completeRequest(returningItems: nil)
        })
        addChild(pagina)
        pagina.view.frame = view.bounds
        pagina.view.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        view.addSubview(pagina.view)
        pagina.didMove(toParent: self)
    }
}

private struct PaginaCondivisa: View {
    /// «Trovato: Frecciarossa 9530, venerdì 4 dicembre, 8:10 → 9:46»; nil se nel testo non c'è un viaggio.
    let trovato: String?
    let chiudi: () -> Void

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    Label(trovato ?? t(.agendaNonTrovato), systemImage: trovato == nil ? "exclamationmark.triangle" : "checkmark.circle")
                        .font(.headline).foregroundStyle(trovato == nil ? Binario.avviso : Binario.ok)
                    if trovato != nil { Text(t(.condivisoPronto)).font(.body) }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(20)
            }
            .navigationTitle(t(.agendaTitolo))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button(t(.chiudi), action: chiudi) } }
        }
    }
}
