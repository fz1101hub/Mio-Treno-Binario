import ActivityKit
import Shared
import SwiftUI
import WidgetKit

/// Live Activity del treno seguito (tavole iOS-LiveActivity, iOS-Home e iOS-CarPlay): schermata di blocco, Dynamic
/// Island, e in piccolo su Apple Watch e CarPlay. Ritardo prima di tutto.
struct AttivitaTrenoWidget: Widget {
    var body: some WidgetConfiguration {
        ActivityConfiguration(for: AttributiTreno.self) { contesto in
            VistaAttivita(stato: contesto.state, vecchia: contesto.isStale)
                .widgetURL(contesto.state.indirizzo)
                .activityBackgroundTint(Color(esadecimale: 0x06241A).opacity(0.92))
                .activitySystemActionForegroundColor(.white)
        } dynamicIsland: { contesto in
            let s = contesto.state
            return DynamicIsland {
                DynamicIslandExpandedRegion(.leading) {
                    Text("\(s.sigla) · \(s.destinazione)").font(.subheadline.weight(.semibold)).lineLimit(1)
                        .minimumScaleFactor(0.7).padding(.leading, 4)
                }
                DynamicIslandExpandedRegion(.trailing) { PillolaRitardo(stato: s) }
                DynamicIslandExpandedRegion(.bottom) {
                    VStack(alignment: .leading, spacing: 6) {
                        Text(s.titolo).font(.title3.weight(.bold)).lineLimit(1).minimumScaleFactor(0.7)
                        HStack {
                            if contesto.isStale { DatoVecchio(stato: s) }
                            else if let prossima = s.prossima, !s.arrivato { Text(t(.attivitaProssima, prossima, s.orarioProssima ?? "")).lineLimit(1) }
                            Spacer(minLength: 8)
                            Text(arrivo(s))
                        }
                        .font(.footnote).foregroundStyle(chiaro)
                        Avanzamento(stato: s)
                    }
                    .padding(.horizontal, 4)
                }
            } compactLeading: {
                Image(systemName: "tram.fill").foregroundStyle(menta)
            } compactTrailing: {
                Text(numero(s)).fontWeight(.semibold).foregroundStyle(coloreRitardo(s))
            } minimal: {
                Text(numero(s)).font(.caption2.weight(.semibold)).foregroundStyle(coloreRitardo(s))
            }
            .widgetURL(contesto.state.indirizzo)
        }
        .supplementalActivityFamilies([.small])
    }
}

private struct VistaAttivita: View {
    @Environment(\.activityFamily) private var famiglia
    let stato: AttributiTreno.ContentState
    let vecchia: Bool

    var body: some View {
        switch famiglia {
        case .small: piccola
        default: grande
        }
    }

    private var grande: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 10) {
                Image(systemName: "tram.fill").font(.footnote).foregroundStyle(Color(esadecimale: 0x003A28))
                    .frame(width: 28, height: 28).background(menta, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                Text(stato.treno).font(.subheadline.weight(.semibold)).lineLimit(1)
                Spacer(minLength: 8)
                PillolaRitardo(stato: stato)
            }
            HStack(alignment: .lastTextBaseline, spacing: 12) {
                Text(stato.titolo).font(.title2.weight(.bold)).lineLimit(2).minimumScaleFactor(0.8)
                Spacer(minLength: 0)
                Text(stato.arrivo).font(.title2.weight(.bold)).monospacedDigit()
            }
            HStack(alignment: .firstTextBaseline) {
                if let prossima = stato.prossima, !stato.arrivato { Text(t(.attivitaProssima, prossima, stato.orarioProssima ?? "")) }
                Spacer(minLength: 8)
                Text([stato.destinazione, stato.binario.map { t(.binario, $0) }].compactMap { $0 }.joined(separator: " · "))
            }
            .font(.footnote).foregroundStyle(chiaro).lineLimit(1).minimumScaleFactor(0.8)
            Avanzamento(stato: stato).padding(.top, 2)
            if vecchia { DatoVecchio(stato: stato).font(.footnote) }
        }
        .foregroundStyle(.white)
        .padding(16)
        .accessibilityElement(children: vecchia ? .contain : .combine)
    }

    /// Una sola informazione, testo grande: Apple Watch (Smart Stack) e CarPlay.
    private var piccola: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text("\(stato.sigla) · \(stato.destinazione)").font(.caption).foregroundStyle(chiaro).lineLimit(1)
            Text(numero(stato)).font(.title2.weight(.bold)).foregroundStyle(coloreRitardo(stato)).lineLimit(1).minimumScaleFactor(0.6)
            Text(stato.binario.map { t(.binario, $0) + " · " + stato.titolo } ?? stato.titolo).font(.caption).lineLimit(1).minimumScaleFactor(0.7)
        }
        .foregroundStyle(.white)
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(10)
        .accessibilityElement(children: .combine)
    }
}

/// «Dati delle 19:44» e «Aggiorna»: con l'app chiusa iOS può non aver portato niente di nuovo da un pezzo.
private struct DatoVecchio: View {
    let stato: AttributiTreno.ContentState

    var body: some View {
        HStack(spacing: 8) {
            if let ora = stato.aggiornato {
                let testo = t(.datiDelle, ora)
                Text(testo.prefix(1).uppercased() + testo.dropFirst()).foregroundStyle(chiaro).lineLimit(1)
            }
            if !stato.arrivato && !stato.soppresso {
                Button(intent: AggiornaSeguito()) { Label(t(.aggiorna), systemImage: "arrow.clockwise").fontWeight(.semibold) }
                    .buttonStyle(.plain).foregroundStyle(menta)
            }
        }
    }
}

/// «+6′» in arancio, «0′» e «−2′» in verde, «Soppresso» in rosso.
private struct PillolaRitardo: View {
    let stato: AttributiTreno.ContentState

    var body: some View {
        let colori: (Color, Color) = stato.soppresso || stato.ritardo >= 10
            ? (Color(esadecimale: 0xB3261E), Color(esadecimale: 0xFCE8E6))
            : stato.ritardo > 0 ? (Color(esadecimale: 0x8F4F14), Color(esadecimale: 0xFFF1E2)) : (Color(esadecimale: 0x00513A), Color(esadecimale: 0xD8F4EA))
        Text(numero(stato)).font(.footnote.weight(.bold)).foregroundStyle(colori.0)
            .padding(.horizontal, 10).padding(.vertical, 4).background(colori.1, in: Capsule())
            .accessibilityLabel(stato.soppresso ? t(.soppresso) : TestoRitardo.shared.aParole(minuti: Int32(stato.ritardo)))
    }
}

/// La linea con le fermate: piena fin dove sei, il treno in mezzo, dove scendi in fondo.
private struct Avanzamento: View {
    let stato: AttributiTreno.ContentState

    var body: some View {
        let quota = stato.arrivato ? 1 : stato.totali > 0 ? min(1, max(0, CGFloat(stato.fatte) / CGFloat(stato.totali))) : 0
        GeometryReader { spazio in
            let lungo = spazio.size.width - 24
            ZStack(alignment: .leading) {
                Capsule().fill(.white.opacity(0.28)).frame(height: 5)
                Capsule().fill(menta).frame(width: max(5, 12 + lungo * quota), height: 5)
                RoundedRectangle(cornerRadius: 4).strokeBorder(.white, lineWidth: 3).frame(width: 14, height: 14)
                    .background(Color(esadecimale: 0x06241A), in: RoundedRectangle(cornerRadius: 4)).offset(x: spazio.size.width - 14)
                Image(systemName: "tram.fill").font(.system(size: 10)).foregroundStyle(Color(esadecimale: 0x003A28))
                    .frame(width: 22, height: 22).background(.white, in: Circle()).offset(x: lungo * quota)
            }
            .frame(height: 22)
        }
        .frame(height: 22)
        .accessibilityHidden(true)
    }
}

private let menta = Color(esadecimale: 0x7FDBB5)
private let chiaro = Color(esadecimale: 0xC9F2E1)

private func numero(_ s: AttributiTreno.ContentState) -> String {
    if s.soppresso { return t(.soppresso) }
    return TestoRitardo.shared.numero(minuti: Int32(s.ritardo))
}

private func arrivo(_ s: AttributiTreno.ContentState) -> String {
    t(.attivitaArrivo, s.arrivo) + (s.binario.map { " · " + t(.binario, $0) } ?? "")
}

private func coloreRitardo(_ s: AttributiTreno.ContentState) -> Color {
    if s.soppresso || s.ritardo >= 10 { return Color(esadecimale: 0xFFB4AB) }
    if s.ritardo > 0 { return Color(esadecimale: 0xFFB86B) }
    return Color(esadecimale: 0x7EE2B0)
}
