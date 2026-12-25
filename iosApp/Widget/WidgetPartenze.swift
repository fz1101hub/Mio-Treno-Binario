import SwiftUI
import WidgetKit
import Shared

/// Widget per iPhone: schermata Home (piccolo e medio), schermata di blocco e CarPlay (piccolo).
struct VistaWidgetPartenze: View {
    @Environment(\.widgetFamily) private var famiglia
    let voce: VoceWidget

    var body: some View {
        switch famiglia {
        case .accessoryInline:
            if let r = voce.righe.first {
                Text("\(r.orario) \(r.ritardoBreve) · \(r.luogo)")
            } else {
                Text(t(.appNome))
            }
        case .accessoryRectangular:
            VStack(alignment: .leading, spacing: 1) {
                Text(voce.stazione ?? t(.appNome)).font(.caption2.weight(.semibold)).lineLimit(1)
                ForEach(voce.righe.prefix(2)) { r in
                    Text("\(r.orario) \(r.ritardoBreve) \(r.binario.map { t(.binario, $0) } ?? "")")
                        .font(.caption)
                        .lineLimit(1)
                        .accessibilityLabel(r.voce)
                }
            }
        default:
            VStack(alignment: .leading, spacing: 4) {
                HStack {
                    Text(voce.stazione ?? t(.appNome))
                        .font(.caption.weight(.bold))
                        .lineLimit(1)
                    Spacer(minLength: 4)
                    Text(voce.letti ?? voce.date, style: .time)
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
}

private struct RigaVistaWidget: View {
    let riga: RigaWidget
    let compatta: Bool

    var body: some View {
        HStack(spacing: 6) {
            Text(riga.orario).font(.subheadline.weight(.bold)).monospacedDigit()
            Text(riga.ritardoBreve)
                .font(.caption.weight(.bold))
                .foregroundStyle(riga.stato.colore)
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
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(riga.voce)
    }
}

struct WidgetPartenze: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "it.miotreno.partenze", provider: FornitorePartenze()) { voce in
            VistaWidgetPartenze(voce: voce)
                .containerBackground(.fill.tertiary, for: .widget)
                .widgetURL(voce.indirizzo)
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
        WidgetTratta()
        WidgetSeguito()
        AttivitaTrenoWidget()
        ControlloTreno()
    }
}
