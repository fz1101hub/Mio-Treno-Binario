import Shared
import SwiftUI

/// Una voce di «Orari salvati».
struct VoceOrario: Identifiable {
    let id: String
    let nome: String
    let cosa: String
    let quando: String
    let testo: String
}

/// «Orari salvati» come nella tavola iOS-OrariSalvati: fotografie dell'orario, che si aprono anche senza rete.
struct ContenutoOrariSalvati: View {
    let voci: [VoceOrario]
    var onApri: (String) -> Void = { _ in }
    var onRinomina: (String) -> Void = { _ in }
    var onElimina: (String) -> Void = { _ in }

    var body: some View {
        Schermata(spazio: 10) {
            HStack(alignment: .top, spacing: 12) {
                Image(systemName: "exclamationmark.circle").font(.body.weight(.medium)).foregroundStyle(Binario.avviso).accessibilityHidden(true)
                Text(t(.fotografiaOrario)).font(.subheadline).foregroundStyle(Binario.testo)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(16)
            .background(Binario.avvisoSfondo, in: RoundedRectangle(cornerRadius: 24, style: .continuous))
            ForEach(voci) { v in scheda(v) }
            Nota(testo: t(.orariSalvatiVuoto)).padding(.horizontal, 12)
        }
    }

    private func scheda(_ v: VoceOrario) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Button { onApri(v.id) } label: {
                VStack(alignment: .leading, spacing: 4) {
                    HStack(spacing: 8) {
                        Text(v.nome).font(.body.weight(.semibold)).foregroundStyle(Binario.testo).lineLimit(1)
                        Spacer(minLength: 8)
                        Etichetta(testo: t(.nonSiAggiornaFrase), colore: Binario.testo3, sfondo: Binario.riempimento)
                    }
                    Text(v.cosa).font(.callout).foregroundStyle(Binario.testo).multilineTextAlignment(.leading)
                    Text(v.quando).font(.footnote).foregroundStyle(Binario.testo2)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            HStack(spacing: 8) {
                tondo("pencil", t(.rinomina) + " " + v.nome) { onRinomina(v.id) }
                ShareLink(item: v.testo) { icona("square.and.arrow.up", Binario.testo) }
                    .buttonStyle(.plain)
                    .accessibilityLabel(t(.condividi) + " " + v.nome)
                tondo("trash", t(.elimina) + " " + v.nome, colore: Binario.errore) { onElimina(v.id) }
            }
            .padding(.top, 4)
        }
        .padding(16)
        .scheda()
    }

    private func icona(_ nome: String, _ colore: Color) -> some View {
        Image(systemName: nome).font(.callout.weight(.medium)).foregroundStyle(colore)
            .inScatola().frame(width: 44, height: 44).background(Binario.riempimento, in: Circle())
    }

    private func tondo(_ nome: String, _ descrizione: String, colore: Color = Binario.testo, azione: @escaping () -> Void) -> some View {
        Button(action: azione) { icona(nome, colore) }.buttonStyle(.plain).accessibilityLabel(descrizione)
    }
}

struct VistaOrariSalvati: View {
    @EnvironmentObject private var ambiente: Ambiente
    @State private var daRinominare: OrarioSalvato?
    @State private var nome = ""
    @State private var aperto: String?

    var body: some View {
        let ora = adesso()
        ContenutoOrariSalvati(
            voci: ambiente.orariSalvati.map { VoceOrario(id: $0.id, nome: $0.nome, cosa: $0.cosa, quando: $0.quandoCompleto(adessoMs: ora), testo: $0.testo()) },
            onApri: { aperto = $0 },
            onRinomina: { id in
                guard let o = ambiente.orariSalvati.first(where: { $0.id == id }) else { return }
                nome = o.nome
                daRinominare = o
            },
            onElimina: { ambiente.orari.togli(id: $0) }
        )
        .navigationTitle(t(.orariSalvati))
        .navigationBarTitleDisplayMode(.inline)
        .navigationDestination(item: $aperto) { VistaOrarioSalvato(id: $0) }
        .alert(t(.rinomina), isPresented: Binding(get: { daRinominare != nil }, set: { if !$0 { daRinominare = nil } })) {
            TextField(t(.nome), text: $nome)
            Button(t(.annulla), role: .cancel) { daRinominare = nil }
            Button(t(.salva)) {
                if let o = daRinominare { ambiente.orari.rinomina(id: o.id, nome: String(nome.prefix(60))) }
                daRinominare = nil
            }
        }
    }
}

/// Un orario salvato, senza rete: le stesse schede di risultati, tabellone e treno. Un tocco apre la corsa dal vivo.
struct VistaOrarioSalvato: View {
    @EnvironmentObject private var ambiente: Ambiente
    let id: String
    @State private var soluzione: Soluzione?
    @State private var corsa: RigaTabellone?

    var body: some View {
        let orario = ambiente.orariSalvati.first { $0.id == id }
        Schermata(spazio: 10) {
            if let o = orario {
                HStack(spacing: 8) {
                    Etichetta(testo: t(.nonSiAggiornaFrase), colore: Binario.testo3, sfondo: Binario.neutroSfondo)
                    Text(o.cosa).font(.footnote).foregroundStyle(Binario.testo2)
                }
                .padding(.horizontal, 4)
                contenuto(o)
            } else {
                StatoVuoto(caso: .testo(t(.orariSalvatiVuoto)))
            }
        }
        .navigationBarTitleDisplayMode(.inline)
        .toolbar { TitoloBarra(titolo: orario?.nome ?? "", sotto: orario?.quandoCompleto(adessoMs: adesso())) }
        .navigationDestination(item: $soluzione) { s in
            if s.aTratti { VistaViaggio(soluzione: s, da: orario?.da, a: orario?.a) } else { VistaDettaglio(soluzione: s) }
        }
        .navigationDestination(item: $corsa) { r in VistaCorsa(codiceOrigine: r.codiceOrigine, numero: r.numero, dataPartenzaMs: r.dataPartenzaMs) }
    }

    @ViewBuilder
    private func contenuto(_ o: OrarioSalvato) -> some View {
        switch o.tipo {
        case .soluzioni:
            let righe = SchedeRisultatiKt.righeSalvate(soluzioni: o.soluzioni)
            ForEach(righe.indices, id: \.self) { i in
                Button { soluzione = o.soluzioni[i] } label: { SchedaRisultatoVista(r: righe[i]) }.buttonStyle(.plain)
            }
        case .tabellone:
            GruppoRighe {
                ForEach(o.righe, id: \.idCorsa) { r in
                    Button { corsa = r } label: { RigaTabelloneVista(r: SchedaStazioneKt.rigaStazione(r: r, diSolito: nil)) }.buttonStyle(.plain)
                }
            }
        default:
            if let a = o.andamento {
                FermateTreno(fermate: SchedaTrenoKt.datiTreno(a: a, quandoMs: o.salvatoMs, preferito: false, seguito: false).fermate)
            }
        }
    }
}
