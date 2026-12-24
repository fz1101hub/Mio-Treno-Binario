import Shared
import SwiftUI
import WidgetKit

struct VoceSeguito: TimelineEntry {
    let date: Date
    let treno: SeguitoBreve?
    var errore = false
}

/// Il treno che stai seguendo: ritardo e arrivo senza aprire l'app (tavola iOS-Home).
struct FornitoreSeguito: TimelineProvider {
    static let esempio = SeguitoBreve(
        sigla: "FR 9518", destinazione: "Torino P. Nuova", titolo: "Scendi tra 4 fermate", ritardo: 6, soppresso: false, arrivo: "22:11", binario: "17"
    )

    func placeholder(in context: Context) -> VoceSeguito { VoceSeguito(date: Date(), treno: Self.esempio) }

    func getSnapshot(in context: Context, completion: @escaping (VoceSeguito) -> Void) {
        if context.isPreview {
            completion(placeholder(in: context))
            return
        }
        Task { @MainActor in completion(await carica().0) }
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<VoceSeguito>) -> Void) {
        Task { @MainActor in
            let (voce, ancora) = await carica()
            // Senza un treno seguito il widget aspetta: è l'app a svegliarlo quando ne segui uno.
            completion(Timeline(entries: [voce], policy: ancora ? .after(Date().addingTimeInterval(5 * 60)) : .never))
        }
    }

    @MainActor
    private func carica() async -> (VoceSeguito, Bool) {
        impostaLingua()
        guard let treno = DatiWidget.seguito() else { return (VoceSeguito(date: Date(), treno: nil), false) }
        // Per un treno francese servono le sue fermate, che l'app lascia insieme ai viaggi.
        DatiWidget.usaSoluzioni()
        do {
            let stato = try await Polso.shared.seguito(viaggiaTreno: ViaggiaTreno(), treno: treno)
            return (VoceSeguito(date: Date(), treno: stato), stato != nil)
        } catch {
            return (VoceSeguito(date: Date(), treno: nil, errore: true), true)
        }
    }
}

struct VistaWidgetSeguito: View {
    @Environment(\.widgetFamily) private var famiglia
    let voce: VoceSeguito

    var body: some View {
        if let s = voce.treno {
            if famiglia == .accessoryRectangular {
                VStack(alignment: .leading, spacing: 1) {
                    Text("\(s.sigla) \(s.ritardoTesto)").font(.headline).lineLimit(1)
                    Text(s.titolo).font(.caption).lineLimit(1)
                    Text(sotto(s)).font(.caption).lineLimit(1)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            } else {
                VStack(alignment: .leading, spacing: 4) {
                    Text(t(.trenoSeguito)).font(.caption).foregroundStyle(chiaro)
                    Text(s.sigla).font(.title3.weight(.bold)).lineLimit(1).minimumScaleFactor(0.7)
                    Text(s.ritardoTesto).font(.footnote.weight(.bold)).foregroundStyle(Color(esadecimale: 0x003A28))
                        .padding(.horizontal, 9).padding(.vertical, 3).background(s.gravita.chiaro, in: Capsule())
                    Spacer(minLength: 0)
                    if !s.arrivo.isEmpty { Text(t(.attivitaArrivo, s.arrivo)).font(.footnote) }
                    Text([s.destinazione, s.binario.map { t(.binario, $0) }].compactMap { $0 }.joined(separator: " · ")).font(.footnote).lineLimit(1).minimumScaleFactor(0.7)
                }
                .foregroundStyle(.white)
                .frame(maxWidth: .infinity, alignment: .leading)
                .accessibilityElement(children: .combine)
            }
        } else {
            VStack(alignment: .leading, spacing: 4) {
                Text(t(.trenoSeguito)).font(.caption.weight(.semibold))
                Text(t(voce.errore ? .erroreRete : .nessunTrenoSeguito)).font(.caption)
                Spacer(minLength: 0)
            }
            .foregroundStyle(famiglia == .accessoryRectangular ? Color.primary : .white)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
    }

    private let chiaro = Color(esadecimale: 0xC9F2E1)

    private func sotto(_ s: SeguitoBreve) -> String {
        [s.arrivo.isEmpty ? nil : t(.attivitaArrivo, s.arrivo), s.binario.map { t(.binario, $0) }].compactMap { $0 }.joined(separator: " · ")
    }
}

struct WidgetSeguito: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "it.miotreno.seguito", provider: FornitoreSeguito()) { voce in
            VistaWidgetSeguito(voce: voce)
                .containerBackground(Color(esadecimale: 0x003A28), for: .widget)
                .widgetURL(URL(string: "miotreno://viaggio"))
        }
        .configurationDisplayName(t(.trenoSeguito))
        .description(t(.widgetSeguitoDescrizione))
        .supportedFamilies([.systemSmall, .accessoryRectangular])
    }
}
