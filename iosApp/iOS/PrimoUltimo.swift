import Shared
import SwiftUI

/// «Primo e ultimo treno» di una tratta, senza rete.
struct ContenutoPrimoUltimo: View {
    @Binding var verso: Int
    let tratta: String
    let giorni: [String]
    @Binding var giorno: Int
    let schede: [SchedaEstremo]
    var caricamento = false
    var errore: String?

    var body: some View {
        Schermata(spazio: 12) {
            Selettore(voci: [VoceScelta(0, frase(.andataMinuscolo)), VoceScelta(1, frase(.ritornoMinuscolo))], scelta: $verso)
                .accessibilityLabel(t(.trattaParola))
            Text(tratta).font(.callout).foregroundStyle(Binario.testo).padding(.horizontal, 4)
            Flusso {
                ForEach(Array(giorni.enumerated()), id: \.offset) { i, g in PillolaFiltro(testo: g, scelta: i == giorno) { giorno = i } }
            }
            if caricamento, schede.isEmpty {
                StatoVuoto(caso: .attesa)
            } else if let errore, schede.isEmpty {
                StatoVuoto(caso: .testo(errore))
            } else {
                ForEach(schede, id: \.titolo) { s in scheda(s) }
            }
            Nota(testo: t(.infoPrimoUltimo))
        }
    }

    private func frase(_ k: Chiave) -> String {
        let s = t(k)
        return s.prefix(1).uppercased() + s.dropFirst()
    }

    private func scheda(_ s: SchedaEstremo) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(s.titolo).font(.footnote.weight(.semibold)).foregroundStyle(Binario.testo2)
            HStack(alignment: .center, spacing: 10) {
                VStack(alignment: .leading, spacing: 1) {
                    Text(s.ora).font(.system(size: 44, weight: .bold)).monospacedDigit().foregroundStyle(Binario.testo).minimumScaleFactor(0.7).lineLimit(1)
                    Text(s.treno).font(.subheadline).foregroundStyle(Binario.testo)
                }
                Spacer(minLength: 4)
                VStack(alignment: .trailing, spacing: 4) {
                    colonna(s)
                    if let nota = s.nota { Text(nota).font(.footnote).foregroundStyle(Binario.testo2) }
                }
            }
            if s.binario != nil || s.altro != nil {
                Divisore(inizio: 0)
                HStack(spacing: 8) {
                    if let b = s.binario {
                        Text(t(.binarioParola)).font(.subheadline).foregroundStyle(Binario.testo2)
                        ChipBinario(numero: b, confermato: false)
                    }
                    Spacer(minLength: 0)
                    if let altro = s.altro { Text(altro).font(.footnote).foregroundStyle(Binario.testo2) }
                }
            }
        }
        .padding(16)
        .scheda()
        .accessibilityElement(children: .combine)
    }

    @ViewBuilder
    private func colonna(_ s: SchedaEstremo) -> some View {
        switch s.colonna {
        case .partito: EtichettaMinuti(testo: t(.partitoFrase), tono: .neutro)
        case .adesso: EtichettaMinuti.ritardo(s.ritardo?.int32Value)
        case .soppresso: EtichettaMinuti.ritardo(nil, soppresso: true)
        case .diSolito: EtichettaMinuti.ritardo(s.ritardo?.int32Value, storico: true)
        default: EmptyView()
        }
    }
}

struct VistaPrimoUltimo: View {
    @EnvironmentObject private var ambiente: Ambiente
    let trattaId: String?
    @State private var verso = 1
    @State private var giorno = 0
    @State private var schede: [SchedaEstremo] = []
    @State private var caricamento = true
    @State private var errore: String?
    @State private var aperta = adesso()

    var body: some View {
        let tratte = ambiente.dati.tratteDa(stato: ambiente.stato)
        let offset = SchedePrimoUltimo.shared.giorni(adesso: aperta).map(\.int32Value)
        Group {
            if let base = tratte.first(where: { $0.id == trattaId.map { Tratta.companion.idSalvata(id: $0) } }) ?? tratte.first {
                let da = verso == 0 ? base.da : base.a
                let a = verso == 0 ? base.a : base.da
                ContenutoPrimoUltimo(
                    verso: $verso, tratta: "\(da.nomeBello) → \(a.nomeBello)",
                    giorni: offset.map { SchedePrimoUltimo.shared.nomeGiorno(offset: $0, adesso: aperta) },
                    giorno: $giorno, schede: schede, caricamento: caricamento, errore: errore
                )
                .task(id: "\(base.id)-\(verso)-\(giorno)") { await carica(da, a, offset.indices.contains(giorno) ? offset[giorno] : 0) }
            } else {
                Schermata { StatoVuoto(caso: .testo(t(.nessunaTratta))) }
            }
        }
        .navigationTitle(t(.primoUltimoTitolo))
        .navigationBarTitleDisplayMode(.inline)
    }

    private func carica(_ da: Stazione, _ a: Stazione, _ tra: Int32) async {
        caricamento = true
        errore = nil
        schede = []
        do {
            let trovate = try await SchedePrimoUltimo.shared.carica(
                leFrecce: ambiente.leFrecce, viaggiaTreno: ambiente.viaggiaTreno, statistiche: await ArchivioPuntualita.shared.carica(),
                da: da, a: a, tra: tra, adessoMs: adesso()
            )
            guard !Task.isCancelled else { return }
            schede = trovate
            if trovate.isEmpty { errore = t(.nessunTrenoGiorno) }
        } catch {
            guard !Task.isCancelled else { return }
            errore = t(.erroreRete)
        }
        caricamento = false
    }
}
