import Shared
import SwiftUI

/// «Lavori» come nella tavola iOS-Lavori: gli avvisi di RFI sulle regioni delle tue tratte.
struct ContenutoLavori: View {
    let p: PaginaLavori?
    var errore = false
    @Binding var giorni: Int
    var onLink: (String) -> Void = { _ in }
    var onRiprova: () -> Void = {}

    var body: some View {
        Schermata(spazio: 10) {
            if let p {
                if let sotto = p.sotto { Nota(testo: sotto).padding(.horizontal, 12) }
                if p.schede.isEmpty { StatoVuoto(caso: .testo(t(.lavoriNessuno))) }
                ForEach(Array(p.schede.enumerated()), id: \.offset) { _, s in scheda(s) }
            } else {
                StatoVuoto(caso: errore ? .errore(onRiprova) : .attesa)
            }
            TitoloGruppo(testo: t(.avvisamiPrimaDi))
            Selettore(voci: [VoceScelta(1, t(.unGiorno)), VoceScelta(3, t(.treGiorni)), VoceScelta(7, t(.unaSettimana))], scelta: $giorni)
            Nota(testo: t(.lavoriPiede)).padding(.horizontal, 12)
        }
    }

    private func scheda(_ s: AvvisoLavori) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Etichetta(testo: s.etichetta, colore: s.tocca ? Binario.avviso : Binario.testo3, sfondo: s.tocca ? Binario.avvisoSfondo : Binario.riempimento)
            Text(s.titolo).font(.body.weight(.semibold)).foregroundStyle(Binario.testo)
            Text(s.testo).font(.callout).foregroundStyle(Binario.testo).lineLimit(8)
            Text(s.nota).font(.subheadline.weight(s.tocca ? .medium : .regular)).foregroundStyle(s.tocca ? Binario.avviso : Binario.testo2)
            Button { onLink(s.link) } label: { Text(t(.leggiAvvisoRfi)).font(.callout).underline().frame(minHeight: 32) }
                .buttonStyle(.plain).foregroundStyle(Binario.verdeTesto)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
        .scheda()
        .overlay { if s.tocca { RoundedRectangle(cornerRadius: 24, style: .continuous).strokeBorder(Color(light: 0xE8A15C, dark: 0x8A5A2B), lineWidth: 2) } }
    }
}

struct VistaLavori: View {
    @EnvironmentObject private var ambiente: Ambiente
    @AppStorage(GestoreLavori.chiaveGiorni) private var giorni = 3
    @State private var pagina: PaginaLavori?
    @State private var errore = false

    var body: some View {
        let tratte = ambiente.dati.tratteDa(stato: ambiente.stato)
        ContenutoLavori(p: pagina, errore: errore, giorni: $giorni, onLink: { Apri.link($0) }, onRiprova: { Task { await carica(tratte) } })
            .navigationTitle(t(.lavoriSchermata))
            .navigationBarTitleDisplayMode(.inline)
            .task(id: tratte.map(\.id).joined(separator: ",")) { await carica(tratte) }
            .refreshable {
                ambiente.dimenticaAvvisi()
                await carica(tratte)
            }
    }

    private func carica(_ tratte: [Tratta]) async {
        errore = false
        guard let avvisi = await ambiente.avvisiLetti(), let quando = ambiente.ultimiAvvisi?.0, quando > 0 else {
            errore = pagina == nil
            return
        }
        pagina = SchedaLavoriKt.paginaLavori(avvisi: avvisi, tratte: tratte, controllatiMs: quando, adessoMs: adesso())
    }
}
