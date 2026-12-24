import Shared
import SwiftUI

/// «Treni preferiti» come nella tavola iOS-Preferiti, senza rete.
struct ContenutoPreferiti: View {
    let aggiornato: String
    let treni: [SchedaPreferito]
    var onTreno: (Int32) -> Void = { _ in }
    var onTogli: (Int32) -> Void = { _ in }

    var body: some View {
        Schermata(spazio: 10) {
            Nota(testo: aggiornato).padding(.horizontal, 12)
            if treni.isEmpty {
                StatoVuoto(caso: .testo(t(.nessunTrenoPreferito)))
            } else {
                GruppoRighe {
                    ForEach(treni, id: \.numero) { s in
                        Button { onTreno(s.numero) } label: { riga(s) }
                            .buttonStyle(.plain)
                            .contextMenu { Button(role: .destructive) { onTogli(s.numero) } label: { Label(t(.togliPreferiti), systemImage: "heart.slash") } }
                    }
                }
            }
            Nota(testo: t(.puoiSalvarne)).padding(.horizontal, 12)
        }
    }

    private func riga(_ s: SchedaPreferito) -> some View {
        HStack(alignment: .center, spacing: 12) {
            VStack(alignment: .leading, spacing: 2) {
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    Text(s.ora).font(.title3.weight(.bold)).monospacedDigit().foregroundStyle(Binario.testo).strikethrough(s.stato == .soppresso)
                    Text(s.treno).font(.subheadline).foregroundStyle(Binario.testo2)
                }
                if !s.tratta.isEmpty { Text(s.tratta).font(.subheadline).foregroundStyle(Binario.testo) }
                if let b = s.binario {
                    if let prima = s.binarioPrima {
                        Text(t(.binarioCambiatoEra, b, prima)).font(.footnote).foregroundStyle(Binario.avviso)
                    } else {
                        Text(s.statoBinario == .confermato ? "\(t(.binarioParola)) \(b)" : t(.binarioPrevistoFrase, b))
                            .font(.footnote).foregroundStyle(Binario.testo2)
                    }
                }
                if let nota = s.nota { Text(nota).font(.footnote).foregroundStyle(s.stato == .soppresso ? Binario.errore : Binario.testo2) }
            }
            .multilineTextAlignment(.leading)
            .frame(maxWidth: .infinity, alignment: .leading)
            VStack(alignment: .trailing, spacing: 2) {
                stato(s)
                if let sotto = s.sotto { Text(sotto).font(.footnote).foregroundStyle(Binario.testo2) }
            }
        }
        .padding(.horizontal, 16).padding(.vertical, 12)
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }

    @ViewBuilder
    private func stato(_ s: SchedaPreferito) -> some View {
        switch s.stato {
        case .ritardo:
            let tono = Tono.ritardo(s.ritardo)
            Text(s.ritardo > 0 ? "+\(s.ritardo)′" : "0′").font(.title3.weight(.bold)).foregroundStyle(tono.colore)
        case .partito: Text(t(.partitoFrase)).font(.callout.weight(.semibold)).foregroundStyle(Binario.verdeTesto)
        case .soppresso: Text(t(.soppresso)).font(.callout.weight(.semibold)).foregroundStyle(Binario.errore)
        case .nonCircola: Text(t(.nonCircolaFrase)).font(.callout.weight(.semibold)).foregroundStyle(Binario.testo2)
        default: Text("–").font(.callout.weight(.semibold)).foregroundStyle(Binario.testo2)
        }
    }
}

struct VistaPreferiti: View {
    @EnvironmentObject private var ambiente: Ambiente
    let onAggiungi: () -> Void
    @State private var andamenti: [Int32: Andamento?] = [:]
    @State private var quando = adesso()
    @State private var aperto: Int32?

    var body: some View {
        let preferiti = ambiente.dati.treniPreferitiDa(stato: ambiente.stato)
        ContenutoPreferiti(
            aggiornato: t(.treniPreferitiAggiornati, String(preferiti.count), oraMinuti(quando)),
            treni: preferiti.map { x in
                guard let a = andamenti[x.numero] else { return SchedaPreferitiKt.schedaPreferitoInAttesa(t: x) }
                return SchedaPreferitiKt.schedaPreferito(t: x, andamento: a)
            },
            onTreno: { aperto = $0 },
            onTogli: { ambiente.dati.togliTrenoPreferito(numero: $0) }
        )
        .navigationTitle(t(.treniPreferiti))
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button(action: onAggiungi) { Image(systemName: "plus") }.accessibilityLabel(t(.aggiungiTreno))
            }
        }
        .navigationDestination(item: $aperto) { n in VistaTrenoNumero(numero: n) }
        .refreshable { await carica(preferiti.map(\.numero)) }
        .task(id: preferiti.map { String($0.numero) }.joined(separator: ",")) {
            while !Task.isCancelled {
                await carica(preferiti.map(\.numero))
                try? await Task.sleep(nanoseconds: 60_000_000_000)
            }
        }
    }

    private func carica(_ numeri: [Int32]) async {
        for n in numeri {
            guard !Task.isCancelled else { return }
            let a = try? await ambiente.viaggiaTreno.andamentoDiOggi(numero: n)
            // Un andamento di ieri vuol dire che oggi non circola (o non è ancora partito il calcolo di oggi).
            andamenti[n] = .some(a.flatMap { OraRoma.shared.stessoGiorno(a: $0.dataPartenzaMs, b: adesso()) ? $0 : nil })
        }
        quando = adesso()
    }
}
