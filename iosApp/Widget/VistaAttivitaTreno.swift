import ActivityKit
import SwiftUI
import WidgetKit

/// Live Activity del treno seguito: schermata di blocco e Dynamic Island. Ritardo prima di tutto.
struct AttivitaTrenoWidget: Widget {
    var body: some WidgetConfiguration {
        ActivityConfiguration(for: AttributiTreno.self) { contesto in
            BloccoAttivita(attributi: contesto.attributes, stato: contesto.state)
                .padding(16)
                .activityBackgroundTint(Color.black.opacity(0.55))
                .activitySystemActionForegroundColor(.white)
        } dynamicIsland: { contesto in
            let s = contesto.state
            return DynamicIsland {
                DynamicIslandExpandedRegion(.leading) {
                    Text(contesto.attributes.sigla).font(.headline)
                }
                DynamicIslandExpandedRegion(.trailing) {
                    Text(testoRitardo(s)).font(.headline).foregroundStyle(coloreRitardo(s))
                }
                DynamicIslandExpandedRegion(.bottom) {
                    VStack(alignment: .leading, spacing: 4) {
                        if let p = s.prossima {
                            Text(t(.prossimaFermata, p, s.orarioProssima ?? ""))
                        }
                        Text(t(.arrivoPrevisto, s.arrivo) + (s.binario.map { " · " + t(.binario, $0) } ?? ""))
                            .foregroundStyle(.secondary)
                    }
                    .font(.subheadline)
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
            } compactLeading: {
                Image(systemName: "tram.fill")
            } compactTrailing: {
                Text(testoRitardo(s)).foregroundStyle(coloreRitardo(s))
            } minimal: {
                Text(testoRitardo(s)).font(.caption2).foregroundStyle(coloreRitardo(s))
            }
        }
    }
}

private struct BloccoAttivita: View {
    let attributi: AttributiTreno
    let stato: AttributiTreno.ContentState

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                Text("\(attributi.sigla) → \(attributi.destinazione)")
                    .font(.headline)
                    .lineLimit(1)
                Spacer()
                Text(testoRitardo(stato))
                    .font(.title3.weight(.bold))
                    .foregroundStyle(coloreRitardo(stato))
            }
            if stato.arrivato {
                Text(t(.arrivatoA, attributi.destinazione))
            } else if let p = stato.prossima {
                Text(t(.prossimaFermata, p, stato.orarioProssima ?? ""))
            }
            Text(t(.arrivoPrevisto, stato.arrivo) + (stato.binario.map { " · " + t(.binario, $0) } ?? ""))
                .font(.subheadline)
                .foregroundStyle(.secondary)
        }
        .foregroundStyle(.white)
    }
}

private func testoRitardo(_ s: AttributiTreno.ContentState) -> String {
    if s.soppresso { return t(.soppresso) }
    return s.ritardo > 0 ? t(.ritardoMinuti, String(s.ritardo)) : t(.inOrario)
}

private func coloreRitardo(_ s: AttributiTreno.ContentState) -> Color {
    if s.soppresso || s.ritardo >= 10 { return Color(esadecimale: 0xFFB4AB) }
    if s.ritardo > 0 { return Color(esadecimale: 0xFFB86B) }
    return Color(esadecimale: 0x7EE2B0)
}
