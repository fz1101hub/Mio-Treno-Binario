import Shared
import SwiftUI

/// «Avvisi e scioperi»: gli avvisi di RFI sulle tue linee e gli scioperi del calendario del Ministero, senza rete.
struct ContenutoAvvisi: View {
    let pagina: PaginaAvvisi
    @Binding var filtro: Int
    @Binding var promemoria: Bool
    var onAvviso: (String) -> Void = { _ in }
    var onGarantiti: () -> Void = {}

    var body: some View {
        Schermata(spazio: 10) {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(Array(pagina.filtri.enumerated()), id: \.offset) { i, nome in
                        PillolaFiltro(testo: nome, scelta: i == filtro) { filtro = i }
                    }
                }
            }
            .accessibilityElement(children: .contain)
            .accessibilityLabel(t(.mostra))
            ForEach(Array(pagina.gruppi.enumerated()), id: \.offset) { _, g in
                TitoloSezione(testo: g.titolo)
                if g.avvisi.isEmpty {
                    if let vuoto = g.vuoto { Nota(testo: vuoto) }
                } else {
                    GruppoRighe {
                        ForEach(Array(g.avvisi.enumerated()), id: \.offset) { _, a in riga(a) }
                    }
                }
            }
            GruppoRighe {
                RigaInterruttore(titolo: t(.ricordamiScioperi), sotto: t(.ricordamiScioperiSotto), acceso: $promemoria)
                Button(action: onGarantiti) { RigaMenu(titolo: t(.treniGarantiti), coloreTitolo: Binario.verdeTesto, esterno: true) }
                    .buttonStyle(.plain)
            }
            .padding(.top, 10)
        }
    }

    private func riga(_ a: AvvisoVista) -> some View {
        Button { if let link = a.link { onAvviso(link) } } label: {
            HStack(alignment: .top, spacing: 12) {
                PuntoAvviso(tipo: a.tipo).padding(.top, 5)
                VStack(alignment: .leading, spacing: 2) {
                    Text(a.titolo).font(.callout.weight(.semibold)).foregroundStyle(Binario.testo)
                    if !a.testo.isEmpty { Text(a.testo).font(.footnote).foregroundStyle(Binario.testo3).lineLimit(6) }
                    Text(a.fonte).font(.caption).foregroundStyle(Binario.testo2)
                }
                .multilineTextAlignment(.leading)
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .padding(.horizontal, 16).padding(.vertical, 12)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(a.link == nil)
    }
}

/// Il pallino accanto a un avviso: arancione il guasto, rosso lo sciopero, grigio il resto.
struct PuntoAvviso: View {
    let tipo: TipoAvviso

    var body: some View {
        let colore = tipo == .guasto ? Color(esadecimale: 0xE8A15C) : tipo == .sciopero ? Color(light: 0xB3261E, dark: 0xFF8A80) : Color(esadecimale: 0x8E8E93)
        Circle().fill(colore).frame(width: 10, height: 10).accessibilityHidden(true)
    }
}

struct VistaAvvisi: View {
    @EnvironmentObject private var ambiente: Ambiente
    @State private var avvisi: [AvvisoRfi] = []
    @State private var filtro = 0
    @State private var rfi: StatoFonte = .attesa
    @State private var ministero: StatoFonte = .attesa

    var body: some View {
        let dati = ambiente.dati
        ContenutoAvvisi(
            pagina: Avvisi.shared.pagina(
                avvisi: avvisi, scioperi: ambiente.scioperi, tratte: dati.tratteDa(stato: ambiente.stato),
                stazioni: dati.stazioniPreferiteDa(stato: ambiente.stato), filtro: Int32(filtro), adessoMs: adesso(),
                rfi: rfi, ministero: ministero
            ),
            filtro: $filtro,
            promemoria: Binding(get: { dati.promemoriaScioperiDa(stato: ambiente.stato) }, set: { nuovo in
                dati.promemoriaScioperi = nuovo
                if nuovo { Task { await Permessi.notifiche() } }
            }),
            onAvviso: { Apri.link($0) },
            onGarantiti: { Apri.link(Avvisi.shared.TRENI_GARANTITI) }
        )
        .navigationTitle(t(.avvisiScioperi))
        .navigationBarTitleDisplayMode(.inline)
        .task { await carica() }
        .refreshable {
            ambiente.dimenticaAvvisi()
            await carica()
        }
    }

    private func carica() async {
        ministero = await ambiente.aggiornaScioperi() ? .letta : .errore
        if let letti = await ambiente.avvisiLetti() {
            avvisi = letti
            rfi = .letta
        } else {
            rfi = .errore
        }
    }
}
