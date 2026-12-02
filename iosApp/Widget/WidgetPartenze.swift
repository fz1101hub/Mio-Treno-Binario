import SwiftUI
import WidgetKit
import Shared

/// Una riga del widget, già pronta da mostrare.
struct RigaWidget: Identifiable {
    let id: String
    let orario: String
    let ritardo: Int32
    let soppresso: Bool
    let luogo: String
    let binario: String?
    let cambiato: Bool
}

struct VoceWidget: TimelineEntry {
    let date: Date
    let stazione: String?
    let righe: [RigaWidget]
    let errore: Bool
}

/// Prepara le voci del widget: scarica le partenze da ViaggiaTreno e chiede un nuovo giro tra 10 minuti.
struct FornitorePartenze: TimelineProvider {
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
            let righe = try await ViaggiaTreno().tabelloneConRitardatari(tipo: .partenze, codiceStazione: stazione.codice)
            return VoceWidget(
                date: Date(),
                stazione: stazione.nomeBello,
                righe: righe.prefix(4).map { r in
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

struct VistaWidgetPartenze: View {
    @Environment(\.widgetFamily) private var famiglia
    let voce: VoceWidget

    var body: some View {
        switch famiglia {
        case .accessoryInline:
            if let r = voce.righe.first {
                Text("\(r.orario) \(testoRitardo(r)) · \(r.luogo)")
            } else {
                Text(t(.appNome))
            }
        case .accessoryRectangular:
            VStack(alignment: .leading, spacing: 1) {
                Text(voce.stazione ?? t(.appNome)).font(.caption2.weight(.semibold)).lineLimit(1)
                ForEach(voce.righe.prefix(2)) { r in
                    Text("\(r.orario) \(testoRitardo(r)) \(r.binario.map { t(.binario, $0) } ?? "")")
                        .font(.caption)
                        .lineLimit(1)
                }
            }
        default:
            VStack(alignment: .leading, spacing: 4) {
                HStack {
                    Text(voce.stazione ?? t(.appNome))
                        .font(.caption.weight(.bold))
                        .lineLimit(1)
                    Spacer(minLength: 4)
                    Text(voce.date, style: .time)
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                }
                if voce.stazione == nil {
                    Text(t(.nessunaPreferita)).font(.caption2).foregroundStyle(.secondary)
                } else if voce.errore {
                    Text(t(.erroreRete)).font(.caption2).foregroundStyle(.secondary)
                } else if voce.righe.isEmpty {
                    Text(t(.nessunTreno)).font(.caption2).foregroundStyle(.secondary)
                }
                ForEach(voce.righe.prefix(famiglia == .systemSmall ? 3 : 4)) { r in
                    RigaVistaWidget(riga: r, compatta: famiglia == .systemSmall)
                }
                Spacer(minLength: 0)
            }
        }
    }

    private func testoRitardo(_ r: RigaWidget) -> String {
        if r.soppresso { return t(.soppresso) }
        return r.ritardo > 0 ? t(.ritardoMinuti, String(r.ritardo)) : "0′"
    }
}

private struct RigaVistaWidget: View {
    let riga: RigaWidget
    let compatta: Bool

    var body: some View {
        let s = StatoRitardo(ritardo: riga.ritardo, soppresso: riga.soppresso)
        HStack(spacing: 6) {
            Text(riga.orario).font(.subheadline.weight(.bold)).monospacedDigit()
            Text(riga.soppresso ? s.testo : (riga.ritardo > 0 ? s.testo : "0′"))
                .font(.caption.weight(.bold))
                .foregroundStyle(s.colore)
            if !compatta {
                Text(riga.luogo).font(.caption).lineLimit(1)
            }
            Spacer(minLength: 2)
            if let b = riga.binario {
                Text(b)
                    .font(.caption.weight(.bold))
                    .foregroundStyle(riga.cambiato ? Binario.avviso : Color.primary)
            }
        }
    }
}

struct WidgetPartenze: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "it.miotreno.partenze", provider: FornitorePartenze()) { voce in
            VistaWidgetPartenze(voce: voce)
                .containerBackground(.fill.tertiary, for: .widget)
        }
        .configurationDisplayName(t(.widgetTitolo))
        .description(t(.widgetDescrizione))
        .supportedFamilies([.systemSmall, .systemMedium, .accessoryRectangular, .accessoryInline])
    }
}

@main
struct MioTrenoWidget: WidgetBundle {
    init() {
        impostaLingua()
    }

    var body: some Widget {
        WidgetPartenze()
    }
}
