import Foundation
import WidgetKit
import Shared

/// Una riga di widget o complicazione, già pronta da mostrare.
struct RigaWidget: Identifiable {
    let id: String
    let orario: String
    let ritardo: Int32
    let soppresso: Bool
    let luogo: String
    let binario: String?
    let cambiato: Bool

    /// "0′", "+5′" o "Soppresso".
    var ritardoBreve: String {
        if soppresso { return t(.soppresso) }
        return ritardo > 0 ? t(.ritardoMinuti, String(ritardo)) : "0′"
    }

    /// Per VoiceOver: «17:40, Torino P. Nuova, 5 minuti di ritardo, Binario 12».
    var voce: String {
        let ritardoDetto = Polso.shared.ritardoAVoce(ritardo: KotlinInt(int: ritardo), soppresso: soppresso)
        return [orario, luogo, ritardoDetto, binario.map { t(.vsBinario, $0) }].compactMap { $0 }.joined(separator: ", ")
    }

    var stato: StatoRitardo { StatoRitardo(ritardo: ritardo, soppresso: soppresso) }
}

struct VoceWidget: TimelineEntry {
    let date: Date
    let stazione: String?
    let righe: [RigaWidget]
    let errore: Bool
    /// Il tocco apre il tabellone di questa stazione.
    var indirizzo: URL? {
        guard let s = DatiWidget.stazione(), let dove = "\(s.codice)|\(s.nome)".addingPercentEncoding(withAllowedCharacters: .alphanumerics) else { return nil }
        return URL(string: "miotreno://stazione?dove=\(dove)")
    }
}

/// Prepara le voci di widget e complicazioni (iPhone e Apple Watch): scarica le partenze
/// della stazione scelta dall'app e chiede un nuovo giro tra 10 minuti.
struct FornitorePartenze: TimelineProvider {
    /// Uno solo: tiene in memoria l'elenco delle stazioni di RFI.
    private static let monitor = MonitorRfi()

    func placeholder(in context: Context) -> VoceWidget {
        VoceWidget(
            date: Date(),
            stazione: "Roma Termini",
            righe: [
                RigaWidget(id: "1", orario: "17:40", ritardo: 5, soppresso: false, luogo: "Torino P. Nuova", binario: "12", cambiato: false),
                RigaWidget(id: "2", orario: "17:52", ritardo: 0, soppresso: false, luogo: "Napoli Centrale", binario: "9", cambiato: false),
                RigaWidget(id: "3", orario: "18:05", ritardo: 0, soppresso: false, luogo: "Fiumicino Aeroporto", binario: "23", cambiato: true),
            ],
            errore: false
        )
    }

    func getSnapshot(in context: Context, completion: @escaping (VoceWidget) -> Void) {
        if context.isPreview {
            completion(placeholder(in: context))
            return
        }
        Task { @MainActor in completion(await carica()) }
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<VoceWidget>) -> Void) {
        Task { @MainActor in
            let voce = await carica()
            completion(Timeline(entries: [voce], policy: .after(Date().addingTimeInterval(10 * 60))))
        }
    }

    @MainActor
    private func carica() async -> VoceWidget {
        impostaLingua()
        guard let stazione = DatiWidget.stazione() else {
            return VoceWidget(date: Date(), stazione: nil, righe: [], errore: false)
        }
        do {
            let adessoMs = adesso()
            // Con i treni delle altre imprese dal monitor di RFI, come nel tabellone dell'app.
            let righe = try await TabelloneCompleto.shared.carica(viaggiaTreno: ViaggiaTreno(), monitor: Self.monitor, tipo: .partenze, stazione: stazione, adessoMs: adessoMs)
            let future = righe.filter { $0.previstoMs >= adessoMs - 60_000 || $0.soppresso }
            return VoceWidget(
                date: Date(),
                stazione: stazione.nomeBello,
                righe: future.prefix(4).map { r in
                    RigaWidget(
                        id: r.idCorsa, orario: r.orario, ritardo: r.ritardo, soppresso: r.soppresso,
                        luogo: r.luogoBello, binario: r.binario, cambiato: r.binarioCambiato
                    )
                },
                errore: false
            )
        } catch {
            return VoceWidget(date: Date(), stazione: stazione.nomeBello, righe: [], errore: true)
        }
    }
}
