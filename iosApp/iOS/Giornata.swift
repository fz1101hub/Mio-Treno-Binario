import Shared
import SwiftUI

// «Dove vado in giornata»: le stazioni con un treno diretto da cui si riesce a tornare. I conti e i testi vengono dal core
// (SchedaGite), uguali su Android.

struct ContenutoGite: View {
    let da: String?
    /// «A metà strada»: da dove parte l'altra persona; nil da soli.
    var altra: String?
    let giorni: [SceltaPillola]
    @Binding var giorno: Int32
    @Binding var durata: Int32
    @Binding var entro: Int32
    let pagina: PaginaGite?
    var onDa: () -> Void = {}
    var onMeta: (RigaMeta) -> Void = { _ in }
    var onAltra: () -> Void = {}
    var onTogliAltra: () -> Void = {}
    @State private var aperti: Set<String> = []

    var body: some View {
        Schermata(spazio: 10) {
            Button(action: onDa) {
                HStack(spacing: 8) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(t(.gitaPartoDa)).font(.footnote).foregroundStyle(Binario.testo2)
                        Text(da ?? t(.gitaScegliStazione)).font(.body.weight(.semibold)).foregroundStyle(Binario.testo).multilineTextAlignment(.leading)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    if da != nil { Text(t(.gitaCambia)).font(.subheadline.weight(.semibold)).foregroundStyle(Binario.verdeTesto) } else { Freccia() }
                }
                .padding(.horizontal, 16).padding(.vertical, 12)
                .contentShape(Rectangle())
                .accessibilityElement(children: .combine)
            }
            .buttonStyle(.plain)
            .scheda()
            if let altra {
                HStack(spacing: 8) {
                    Button(action: onAltra) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(t(.metaAltraPersona)).font(.footnote).foregroundStyle(Binario.testo2)
                            Text(altra).font(.body.weight(.semibold)).foregroundStyle(Binario.testo).multilineTextAlignment(.leading)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .contentShape(Rectangle())
                        .accessibilityElement(children: .combine)
                    }
                    .buttonStyle(.plain)
                    Button(action: onTogliAltra) {
                        Image(systemName: "xmark.circle.fill").font(.title3).foregroundStyle(Binario.testo2).frame(width: 44, height: 44).contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(t(.metaTogli))
                }
                .padding(.leading, 16).padding(.trailing, 6).padding(.vertical, 6)
                .scheda()
            } else if da != nil {
                Button(action: onAltra) {
                    Label(t(.metaAggiungi), systemImage: "person.badge.plus").font(.subheadline.weight(.semibold)).foregroundStyle(Binario.verdeTesto)
                        .multilineTextAlignment(.leading).frame(maxWidth: .infinity, minHeight: 44, alignment: .leading).padding(.horizontal, 4).contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
            fila(t(.gitaGiorno), giorni, $giorno)
            fila(t(.gitaInTreno), SchedaGite.shared.durate(), $durata)
            fila(t(.gitaTornoEntro), SchedaGite.shared.rientri(), $entro)
            if let pagina {
                if !pagina.gruppi.isEmpty {
                    HStack {
                        Text(pagina.quante)
                        Spacer(minLength: 8)
                        Text(pagina.colonna)
                    }
                    .font(.footnote).foregroundStyle(Binario.testo2)
                    .padding(.horizontal, 4).padding(.top, 4)
                }
                ForEach(pagina.gruppi, id: \.titolo) { g in gruppo(g) }
                if let messaggio = pagina.messaggio { StatoVuoto(caso: .testo(messaggio)) }
                if let nota = pagina.nota { Nota(testo: nota) }
            } else if da != nil {
                StatoVuoto(caso: .attesa)
            }
        }
    }

    private func fila(_ titolo: String, _ voci: [SceltaPillola], _ scelta: Binding<Int32>) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(titolo).font(.footnote).foregroundStyle(Binario.testo2).padding(.horizontal, 4).accessibilityHidden(true)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 6) {
                    ForEach(voci, id: \.valore) { v in
                        let scelto = v.valore == scelta.wrappedValue
                        Button { scelta.wrappedValue = v.valore } label: {
                            Text(v.nome).font(.subheadline.weight(.semibold)).monospacedDigit().foregroundStyle(scelto ? .white : Binario.testo)
                                .padding(.horizontal, 13).frame(minHeight: 36)
                                .background(scelto ? Binario.verde : Binario.scheda, in: Capsule())
                                .contentShape(Rectangle().inset(by: -4))
                        }
                        .buttonStyle(.plain)
                        .accessibilityAddTraits(scelto ? .isSelected : [])
                    }
                }
            }
            .scrollClipDisabled()
            .accessibilityElement(children: .contain)
            .accessibilityLabel(titolo)
        }
    }

    @ViewBuilder
    private func gruppo(_ g: GruppoMete) -> some View {
        let viste = aperti.contains(g.titolo) ? g.mete : SchedaGite.shared.visibili(g: g)
        let altre = g.mete.count - viste.count
        TitoloSezione(testo: g.titolo).padding(.top, -10)
        GruppoRighe {
            ForEach(viste, id: \.meta.stazione.codice) { m in
                Button { onMeta(m) } label: { RigaGita(riga: m) }.buttonStyle(.plain)
            }
            if altre > 0 {
                Button { withAnimation(.snappy) { _ = aperti.insert(g.titolo) } } label: {
                    Text(t(.gitaAltre, String(altre))).font(.subheadline.weight(.semibold)).foregroundStyle(Binario.verdeTesto)
                        .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading).padding(.horizontal, 16).contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
        }
    }
}

/// Una meta: quanto ci si mette e il primo treno, e a destra l'ultimo per tornare.
private struct RigaGita: View {
    let riga: RigaMeta

    var body: some View {
        HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 2) {
                Text(riga.nome).font(.body).foregroundStyle(Binario.testo).multilineTextAlignment(.leading)
                Text(riga.sotto).font(.footnote).monospacedDigit().foregroundStyle(Binario.testo2)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            VStack(alignment: .trailing, spacing: 2) {
                Text(riga.ritorno).font(.body.weight(.bold)).monospacedDigit().foregroundStyle(Binario.testo)
                Text(riga.arrivo).font(.footnote).monospacedDigit().foregroundStyle(Binario.testo2)
            }
            Freccia()
        }
        .padding(.horizontal, 16).padding(.vertical, 10)
        .contentShape(Rectangle())
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(riga.voce)
    }
}

/// La pagina collegata all'orario sul telefono.
struct VistaGite: View {
    @EnvironmentObject private var ambiente: Ambiente
    let onApri: (ApriGita) -> Void
    @State private var scelta: Stazione?
    @State private var giorno = SchedaGite.shared.giornoProposto(adessoMs: adesso())
    @State private var durata = SchedaGite.shared.DURATA
    @State private var entro = SchedaGite.shared.ENTRO
    @State private var pagina: PaginaGite?
    @State private var cerca = false
    @State private var altra: Stazione?
    @State private var cercaAltra = false

    var body: some View {
        let _ = ambiente.stato
        let da = scelta ?? SchedaGite.shared.partenza(dati: ambiente.dati)
        let giorni = SchedaGite.shared.giorni(adessoMs: adesso())
        let scelto = max(giorno, giorni.first?.valore ?? 0)
        ContenutoGite(
            da: da?.nomeBello, altra: altra?.nomeBello, giorni: giorni, giorno: Binding(get: { scelto }, set: { giorno = $0 }), durata: $durata, entro: $entro, pagina: pagina,
            onDa: { cerca = true }, onMeta: { m in if let da { onApri(SchedaGite.shared.apri(da: da, giorno: scelto, m: m.meta)) } },
            onAltra: { cercaAltra = true }, onTogliAltra: { withAnimation(.snappy) { altra = nil; pagina = nil } }
        )
        .navigationTitle(t(.gitaTitolo))
        .navigationBarTitleDisplayMode(.inline)
        .sheet(isPresented: $cerca) {
            NavigationStack {
                RicercaStazione(titolo: t(.gitaPartoDa), ancheOrario: true) { s in
                    if s.codice != da?.codice { pagina = nil }
                    scelta = s
                    cerca = false
                }
                .toolbar { ToolbarItem(placement: .cancellationAction) { Button(t(.annulla)) { cerca = false } } }
            }
        }
        .sheet(isPresented: $cercaAltra) {
            NavigationStack {
                RicercaStazione(titolo: t(.metaAltraPersona), ancheOrario: true) { s in
                    pagina = nil
                    altra = s
                    // In due si guarda più lontano: 90 minuti da Roma e da Milano non si toccano.
                    durata = max(durata, SchedaGite.shared.DURATA_INSIEME)
                    cercaAltra = false
                }
                .toolbar { ToolbarItem(placement: .cancellationAction) { Button(t(.annulla)) { cercaAltra = false } } }
            }
        }
        .task(id: "\(da?.codice ?? "")-\(altra?.codice ?? "")-\(scelto)-\(durata)-\(entro)") {
            guard let da else { return }
            while !Task.isCancelled {
                guard let nuova = try? await SchedaGite.shared.pagina(
                    da: da, altra: altra, giorno: scelto, durata: durata, entro: entro, preferenze: ambiente.dati.preferenzeViaggio, adessoMs: adesso()
                ), !Task.isCancelled else { return }
                pagina = nuova
                if !nuova.riprova { return }
                try? await Task.sleep(for: .seconds(2))
            }
        }
    }
}
