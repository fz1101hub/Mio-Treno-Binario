import Shared
import SwiftUI
import WidgetKit

/// Un treno della tratta, già pronto da mostrare nel widget.
struct RigaTrattaWidget: Identifiable {
    let id: Int
    let partenza: String
    let arrivo: String
    let ritardo: Int32?
    let soppresso: Bool
    let cambi: String
    let binario: String?
}

struct VoceTratta: TimelineEntry {
    let date: Date
    let nome: String?
    let righe: [RigaTrattaWidget]
    let errore: Bool
}

/// Scarica i prossimi treni della prima tratta salvata, nel verso giusto per l'ora (dalle 13 il ritorno).
struct FornitoreTratta: TimelineProvider {
    func placeholder(in context: Context) -> VoceTratta {
        VoceTratta(
            date: Date(),
            nome: "Roma Ostiense → Roma Tiburtina",
            righe: [
                RigaTrattaWidget(id: 0, partenza: "7:42", arrivo: "8:01", ritardo: 0, soppresso: false, cambi: t(.diretto), binario: "4"),
                RigaTrattaWidget(id: 1, partenza: "7:57", arrivo: "8:16", ritardo: 6, soppresso: false, cambi: t(.diretto), binario: "4"),
                RigaTrattaWidget(id: 2, partenza: "8:12", arrivo: "8:31", ritardo: nil, soppresso: false, cambi: t(.diretto), binario: nil),
            ],
            errore: false
        )
    }

    func getSnapshot(in context: Context, completion: @escaping (VoceTratta) -> Void) {
        if context.isPreview {
            completion(placeholder(in: context))
            return
        }
        Task { @MainActor in completion(await carica()) }
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<VoceTratta>) -> Void) {
        Task { @MainActor in
            let voce = await carica()
            completion(Timeline(entries: [voce], policy: .after(Date().addingTimeInterval(15 * 60))))
            // Il controllo del Centro di Controllo non ha un orologio suo: si rinfresca con il widget.
            ControlCenter.shared.reloadControls(ofKind: ControlloTreno.tipo)
        }
    }

    @MainActor
    private func carica() async -> VoceTratta {
        impostaLingua()
        guard let salvata = DatiWidget.tratta() else {
            return VoceTratta(date: Date(), nome: nil, righe: [], errore: false)
        }
        let tratta = salvata.versoDelMomento(adessoMs: adesso(), girare: DatiWidget.ritornoDalle13)
        do {
            let treni = try await ProssimiTreni.shared.cerca(
                leFrecce: LeFrecce(), viaggiaTreno: ViaggiaTreno(), tratta: tratta, quanti: 3
            )
            let righe = treni.enumerated().map { i, p in
                RigaTrattaWidget(
                    id: i,
                    partenza: p.soluzione.partenza,
                    arrivo: p.soluzione.arrivo,
                    ritardo: p.ritardo?.int32Value,
                    soppresso: p.soppresso,
                    cambi: Formati.shared.cambi(numero: p.soluzione.cambi),
                    binario: p.binario
                )
            }
            return VoceTratta(date: Date(), nome: tratta.nome, righe: righe, errore: false)
        } catch {
            return VoceTratta(date: Date(), nome: tratta.nome, righe: [], errore: true)
        }
    }
}

struct VistaWidgetTratta: View {
    @Environment(\.widgetFamily) private var famiglia
    let voce: VoceTratta

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(voce.nome ?? t(.appNome))
                .font(.caption.weight(.bold))
                .lineLimit(famiglia == .systemSmall ? 2 : 1)
            if voce.nome == nil {
                Text(t(.nessunaTratta)).font(.caption2).foregroundStyle(.secondary)
            } else if voce.errore {
                Text(t(.erroreRete)).font(.caption2).foregroundStyle(.secondary)
            } else if voce.righe.isEmpty {
                Text(t(.nessunTreno)).font(.caption2).foregroundStyle(.secondary)
            } else {
                ForEach(voce.righe.prefix(quante)) { r in
                    RigaVistaTratta(riga: r, compatta: famiglia != .systemMedium)
                }
            }
            Spacer(minLength: 0)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private var quante: Int {
        switch famiglia {
        case .accessoryRectangular: return 2
        case .systemSmall: return 2
        default: return 3
        }
    }
}

private struct RigaVistaTratta: View {
    let riga: RigaTrattaWidget
    let compatta: Bool

    var body: some View {
        HStack(spacing: 6) {
            Text(compatta ? riga.partenza : "\(riga.partenza)–\(riga.arrivo)")
                .font(.subheadline.weight(.bold))
                .strikethrough(riga.soppresso)
            if riga.soppresso {
                Text(t(.soppresso)).font(.caption.weight(.bold)).foregroundStyle(Binario.errore)
            } else if let ritardo = riga.ritardo {
                Text(ritardo > 0 ? t(.ritardoMinuti, String(ritardo)) : "0′")
                    .font(.caption.weight(.bold))
                    .foregroundStyle(StatoRitardo(ritardo: ritardo, soppresso: false).colore)
            }
            Spacer(minLength: 4)
            if !compatta {
                Text(riga.cambi).font(.caption).foregroundStyle(.secondary).lineLimit(1)
            }
            if let b = riga.binario {
                Text(t(.binario, b)).font(.caption).foregroundStyle(.secondary)
            }
        }
    }
}

struct WidgetTratta: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "it.miotreno.tratta", provider: FornitoreTratta()) { voce in
            VistaWidgetTratta(voce: voce)
                .containerBackground(.fill.tertiary, for: .widget)
        }
        .configurationDisplayName(t(.widgetTrattaTitolo))
        .description(t(.widgetTrattaDescrizione))
        .supportedFamilies([.systemSmall, .systemMedium, .accessoryRectangular])
    }
}
