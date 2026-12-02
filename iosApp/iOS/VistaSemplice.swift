import SwiftUI
import Shared

/// Funzione «Vista semplice»: testo grande e una cosa sola, il prossimo treno della prima tratta salvata
/// (dopo le 13 quello del ritorno). Si torna all'app completa tenendo premuto 3 secondi in fondo.
struct VistaSemplice: View {
    @EnvironmentObject private var ambiente: Ambiente
    let tratta: Tratta
    let onEsci: () -> Void
    @State private var alContrario = Calendar.current.component(.hour, from: Date()) >= 13
    @State private var prossimo: ProssimoTreno?
    @State private var stato = 0 // 0 carica, 1 pronto, 2 errore

    private var mostrata: Tratta { alContrario ? tratta.ritorno() : tratta }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                Text(t(.vsTitolo))
                    .font(.system(size: 34, weight: .bold))
                    .accessibilityAddTraits(.isHeader)
                Text(t(.vsTratta, mostrata.da.nomeBello, mostrata.a.nomeBello))
                    .font(.title2)
                riquadro
                Button {
                    alContrario.toggle()
                } label: {
                    Text(t(.vsAlContrario))
                        .font(.title3.weight(.semibold))
                        .frame(maxWidth: .infinity, minHeight: 56)
                }
                .buttonStyle(.bordered)
                Text(t(.vsEsci))
                    .font(.body)
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 16)
                    .contentShape(Rectangle())
                    .onLongPressGesture(minimumDuration: 3) { onEsci() }
                    .accessibilityAction(named: t(.vsApriApp)) { onEsci() }
            }
            .padding(24)
        }
        .task(id: mostrata.id) {
            prossimo = nil
            stato = 0
            while !Task.isCancelled {
                do {
                    let elenco = try await ProssimiTreni.shared.cerca(
                        leFrecce: ambiente.leFrecce, viaggiaTreno: ambiente.viaggiaTreno, tratta: mostrata, quanti: 1
                    )
                    prossimo = elenco.first
                    stato = 1
                } catch {
                    if prossimo == nil && !Task.isCancelled { stato = 2 }
                }
                try? await Task.sleep(nanoseconds: 60_000_000_000)
            }
        }
    }

    private func aspetto(di p: ProssimoTreno) -> (testo: String, colore: Color, sfondo: Color) {
        if p.soppresso { return (t(.vsSoppresso), Binario.errore, Binario.erroreSfondo) }
        if let ritardo = p.ritardo?.int32Value, ritardo > 0 {
            return (t(.vsRitardo, String(ritardo)), Binario.avviso, Binario.avvisoSfondo)
        }
        return (t(.vsInOrario), Binario.ok, Binario.okSfondo)
    }

    @ViewBuilder
    private var riquadro: some View {
        if stato == 0 {
            ProgressView()
        } else if let p = prossimo {
            let stile = aspetto(di: p)
            VStack(alignment: .leading, spacing: 8) {
                Text(t(.vsParteAlle)).font(.title2)
                Text(p.soluzione.partenza)
                    .font(.system(size: 72, weight: .bold))
                    .minimumScaleFactor(0.5)
                if let b = p.binario {
                    Text(t(.vsBinario, b)).font(.system(size: 32, weight: .bold))
                }
                Text(stile.testo).font(.title2)
            }
            .foregroundStyle(stile.colore)
            .padding(24)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(stile.sfondo, in: RoundedRectangle(cornerRadius: 28))
            .accessibilityElement(children: .combine)
        } else {
            Text(stato == 2 ? t(.erroreRete) : t(.nessunTreno)).font(.title2)
        }
    }
}
