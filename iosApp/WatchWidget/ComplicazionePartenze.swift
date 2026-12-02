import SwiftUI
import WidgetKit
import Shared

/// Complicazioni e Smart Stack di Apple Watch: orario e ritardo del prossimo treno.
struct VistaComplicazione: View {
    @Environment(\.widgetFamily) private var famiglia
    let voce: VoceWidget

    var body: some View {
        let r = voce.righe.first
        switch famiglia {
        case .accessoryCircular:
            ZStack {
                AccessoryWidgetBackground()
                VStack(spacing: 0) {
                    Text(r?.orario ?? "–")
                        .font(.system(size: 13, weight: .bold))
                        .minimumScaleFactor(0.6)
                    Text(r?.ritardoBreve ?? "")
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundStyle(r?.stato.colore ?? Color.secondary)
                        .minimumScaleFactor(0.6)
                }
            }
        case .accessoryCorner:
            Text(r?.orario ?? "–")
                .font(.system(size: 14, weight: .bold))
                .widgetLabel {
                    Text(r.map { "\($0.ritardoBreve) · \($0.luogo)" } ?? t(.appNome))
                }
        case .accessoryInline:
            if let r {
                Text("\(r.orario) \(r.ritardoBreve) · \(r.luogo)")
            } else {
                Text(t(.appNome))
            }
        default:
            VStack(alignment: .leading, spacing: 1) {
                Text(voce.stazione ?? t(.appNome))
                    .font(.caption2.weight(.semibold))
                    .foregroundStyle(Color(esadecimale: 0x7EE2B0))
                    .lineLimit(1)
                if let r {
                    HStack(spacing: 6) {
                        Text(r.orario).font(.title3.weight(.bold))
                        Text(r.ritardoBreve).font(.headline).foregroundStyle(r.stato.colore)
                    }
                    Text([r.luogo, r.binario.map { t(.binario, $0) }].compactMap { $0 }.joined(separator: " · "))
                        .font(.caption2)
                        .lineLimit(1)
                } else {
                    Text(voce.errore ? t(.erroreRete) : t(.apriPreferiti))
                        .font(.caption2)
                        .lineLimit(2)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
    }
}

struct ComplicazionePartenze: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "it.miotreno.complicazione", provider: FornitorePartenze()) { voce in
            VistaComplicazione(voce: voce)
                .containerBackground(for: .widget) { Color.clear }
        }
        .configurationDisplayName(t(.widgetTitolo))
        .description(t(.widgetDescrizione))
        .supportedFamilies([.accessoryCircular, .accessoryCorner, .accessoryRectangular, .accessoryInline])
    }
}

@main
struct MioTrenoComplicazioni: WidgetBundle {
    init() {
        impostaLingua()
    }

    var body: some Widget {
        ComplicazionePartenze()
    }
}
