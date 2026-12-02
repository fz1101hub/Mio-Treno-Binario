import SwiftUI
import Shared

/// Una tratta salvata con i prossimi tre treni (orari da lefrecce.it, ritardo da ViaggiaTreno).
struct SchedaTratta: View {
    @EnvironmentObject private var ambiente: Ambiente
    let tratta: Tratta
    @State private var ritorno = false
    @State private var treni: [ProssimoTreno]?
    @State private var errore = false

    private var mostrata: Tratta { ritorno ? tratta.ritorno() : tratta }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                NavigationLink {
                    VistaRisultati(da: mostrata.da, a: mostrata.a, quandoMs: adesso())
                } label: {
                    Text(mostrata.nome).font(.headline).lineLimit(2)
                }
                Spacer()
                Button(t(.ritorno)) { ritorno.toggle() }
                    .buttonStyle(.bordered)
                    .controlSize(.small)
            }
            if let treni {
                if treni.isEmpty {
                    Text(t(.nessunTreno)).font(.subheadline).foregroundStyle(.secondary)
                }
                ForEach(Array(treni.enumerated()), id: \.offset) { _, p in
                    RigaProssimo(prossimo: p)
                }
                // Funzione «Piano B»: se il primo treno salta o ha molto ritardo, quale prendere.
                if ambiente.dati.attiva(funzione: .pianoB), let piano = PianoB.companion.cerca(treni: treni) {
                    Text(piano.messaggio)
                        .font(.subheadline)
                        .foregroundStyle(Binario.avviso)
                        .padding(10)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(Binario.avvisoSfondo, in: RoundedRectangle(cornerRadius: 12))
                }
            } else if errore {
                Text(t(.erroreRete)).font(.subheadline).foregroundStyle(.secondary)
            } else {
                ProgressView()
            }
        }
        .padding(.vertical, 4)
        .task(id: mostrata.id) {
            treni = nil
            errore = false
            while !Task.isCancelled {
                do {
                    treni = try await ProssimiTreni.shared.cerca(
                        leFrecce: ambiente.leFrecce, viaggiaTreno: ambiente.viaggiaTreno, tratta: mostrata, quanti: 3
                    )
                    errore = false
                } catch {
                    if treni == nil && !Task.isCancelled { errore = true }
                }
                try? await Task.sleep(nanoseconds: 120_000_000_000)
            }
        }
    }
}

private struct RigaProssimo: View {
    let prossimo: ProssimoTreno

    var body: some View {
        let s = prossimo.soluzione
        HStack(spacing: 8) {
            Text("\(s.partenza) → \(s.arrivo)").font(.subheadline.weight(.bold)).monospacedDigit()
            if prossimo.soppresso || prossimo.ritardo != nil {
                EtichettaRitardo(ritardo: prossimo.ritardo?.int32Value ?? 0, soppresso: prossimo.soppresso)
            }
            Text(s.tratte.map { $0.nomeTreno }.joined(separator: " · "))
                .font(.caption)
                .foregroundStyle(.secondary)
                .lineLimit(1)
            Spacer(minLength: 4)
            if let b = prossimo.binario {
                Text(t(.binario, b)).font(.caption)
            }
        }
        .accessibilityElement(children: .combine)
    }
}
