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
    /// Quando parte davvero: dopo, la riga sparisce da sola.
    var quandoMs: Int64 = .max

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
    /// Quando sono arrivati i dati (la voce può essere quella preparata per dopo).
    var letti: Date?
    /// L'ultimo giro non è riuscito: si mostrano i treni di prima, e si riprova presto.
    var vecchia = false

    func alle(_ ms: Int64) -> VoceWidget {
        VoceWidget(
            date: Date(timeIntervalSince1970: Double(ms) / 1000), stazione: stazione, righe: righe.filter { $0.quandoMs > ms - 60_000 }, errore: errore,
            letti: letti ?? date
        )
    }
    /// Il tocco apre il tabellone di questa stazione.
    var indirizzo: URL? {
        guard let s = DatiWidget.stazione(), let dove = "\(s.codice)|\(s.nome)".addingPercentEncoding(withAllowedCharacters: .alphanumerics) else { return nil }
        return URL(string: "miotreno://stazione?dove=\(dove)")
    }
}

/// Prepara le voci di widget e complicazioni (iPhone e Apple Watch): scarica le partenze
/// della stazione scelta dall'app, una voce per ogni partenza, e chiede un nuovo giro fra venti minuti.
struct FornitorePartenze: TimelineProvider {
    /// Uno solo: tiene in memoria l'elenco delle stazioni di RFI.
    private static let monitor = MonitorRfi()
    @MainActor private static var ultima: VoceWidget?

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
            // iOS concede 40–70 giri al giorno: i treni partiti spariscono da soli, senza chiederne altri.
            let dopo = Set(voce.righe.map { $0.quandoMs }.filter { $0 < .max }).sorted().map { $0 + 60_000 }.filter { $0 > adesso() }
            #if os(iOS)
            ControlCenter.shared.reloadAllControls()
            #endif
            completion(Timeline(entries: [voce] + dopo.map(voce.alle), policy: .after(Date().addingTimeInterval((voce.errore || voce.vecchia ? 8 : 20) * 60))))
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
            let nuova = VoceWidget(
                date: Date(),
                stazione: stazione.nomeBello,
                righe: future.prefix(10).map { r in
                    RigaWidget(
                        id: r.idCorsa, orario: r.orario, ritardo: r.ritardo, soppresso: r.soppresso,
                        luogo: r.luogoBello, binario: r.binario, cambiato: r.binarioCambiato, quandoMs: r.soppresso ? r.orarioMs : r.previstoMs
                    )
                },
                errore: false
            )
            Self.ultima = nuova
            return nuova
        } catch {
            // Restano gli ultimi treni letti che devono ancora partire, con la loro ora.
            if let ultima = Self.ultima, ultima.stazione == stazione.nomeBello, Date().timeIntervalSince(ultima.date) < 3 * 3_600 {
                var ancora = ultima.alle(adesso())
                ancora.vecchia = true
                if !ancora.righe.isEmpty { return ancora }
            }
            return VoceWidget(date: Date(), stazione: stazione.nomeBello, righe: [], errore: true)
        }
    }
}
