import Shared
import SwiftUI

// MARK: - Ferrovie regionali

/// «Ferrovie regionali» come nella tavola iOS-Regionali.
struct ContenutoRegionali: View {
    let linee: [LineaRegionale]
    var scelta: String?
    let p: PaginaRegionale?
    var caricamento = false
    var onLinea: (String) -> Void = { _ in }
    var onAltri: () -> Void = {}

    var body: some View {
        Schermata(spazio: 10) {
            if linee.count > 1 {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(linee, id: \.id) { l in PillolaFiltro(testo: l.nome, scelta: l.id == scelta) { onLinea(l.id) } }
                    }
                    .padding(.horizontal, 16)
                }
                .padding(.horizontal, -16)
            }
            if let p {
                HStack(alignment: .top, spacing: 12) {
                    Image(systemName: "clock").font(.subheadline.weight(.semibold)).foregroundStyle(Binario.avviso).padding(.top, 2).accessibilityHidden(true)
                    Text(t(.regionaliProgrammati)).font(.subheadline).foregroundStyle(Binario.testo)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, 16).padding(.vertical, 12)
                .background(Binario.avvisoSfondo, in: RoundedRectangle(cornerRadius: 24, style: .continuous))
                if p.corse.isEmpty {
                    StatoVuoto(caso: .testo(t(.regionaliSenzaTreni)))
                } else {
                    GruppoRighe {
                        ForEach(Array(p.corse.enumerated()), id: \.offset) { _, c in
                            HStack(alignment: .firstTextBaseline, spacing: 10) {
                                Text(c.parte).font(.title3.weight(.semibold)).monospacedDigit().foregroundStyle(Binario.testo)
                                (Text(p.arrivaA + " ").foregroundColor(Binario.testo3) + Text(c.arriva).fontWeight(.semibold).foregroundColor(Binario.testo)).font(.subheadline)
                                Spacer(minLength: 0)
                            }
                            .padding(.horizontal, 16).frame(minHeight: 52)
                            .accessibilityElement(children: .combine)
                        }
                    }
                    if p.altre { PulsanteSecondario(testo: t(.successivi), azione: onAltri) }
                }
                if let primoUltimo = p.primoUltimo {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(primoUltimo).font(.callout).foregroundStyle(Binario.testo)
                        Text(p.daDove).font(.footnote).foregroundStyle(Binario.testo2)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(16)
                    .scheda()
                }
                Nota(testo: t(.regionaliPiede)).padding(.horizontal, 12)
            } else {
                StatoVuoto(caso: caricamento ? .attesa : .testo(t(.regionaliNessuna)))
            }
        }
    }
}

struct VistaRegionali: View {
    @AppStorage("ferrovie.linea") private var scelta = ""
    @State private var linee: [LineaRegionale] = []
    @State private var pagina: PaginaRegionale?
    @State private var inversa = false
    @State private var quante: Int32 = 7
    @State private var caricamento = true

    var body: some View {
        let linea = linee.first { $0.id == scelta } ?? linee.first
        ContenutoRegionali(
            linee: linee, scelta: linea?.id, p: pagina, caricamento: caricamento,
            onLinea: { id in
                scelta = id
                inversa = false
                quante = 7
            },
            onAltri: { quante += 14 }
        )
        .navigationTitle(pagina?.nome ?? t(.regionaliTitolo))
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            if let pagina { TitoloBarra(titolo: pagina.nome, sotto: pagina.sotto) }
            ToolbarItem(placement: .topBarTrailing) {
                Button { inversa.toggle() } label: { Image(systemName: "arrow.up.arrow.down") }.accessibilityLabel(t(.cambiaDirezione))
            }
        }
        .task {
            linee = await OrarioSulTelefono.shared.lineeRegionali(prima: scelta)
            if linee.isEmpty { caricamento = false }
        }
        .task(id: "\(linea?.id ?? "")-\(inversa)-\(quante)") {
            guard let linea else { return }
            while !Task.isCancelled {
                pagina = await OrarioSulTelefono.shared.regionale(linea, inversa: inversa, quante: quante)
                caricamento = false
                try? await Task.sleep(nanoseconds: 30_000_000_000)
            }
        }
    }
}

// MARK: - Treni all'estero

/// «Lugano · Svizzera» come nella tavola iOS-Estero; per la Francia non c'è ancora una fonte aperta.
struct ContenutoEstero: View {
    let stazione: String
    let stazioni: [String]
    var fonte: String?
    let righe: [RigaEstero]
    var caricamento = false
    var errore = false
    var onStazione: (String) -> Void = { _ in }
    var onRegionali: () -> Void = {}
    var onRiprova: () -> Void = {}
    @State private var cerca = ""

    var body: some View {
        Schermata(spazio: 10) {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(stazioni, id: \.self) { s in PillolaFiltro(testo: s, scelta: s == stazione) { onStazione(s) } }
                }
                .padding(.horizontal, 16)
            }
            .padding(.horizontal, -16)
            if let fonte {
                HStack(spacing: 8) {
                    Circle().fill(Binario.verde).frame(width: 8, height: 8).accessibilityHidden(true)
                    Text(fonte).font(.footnote).foregroundStyle(Binario.testo3)
                }
                .padding(.horizontal, 12).frame(minHeight: 28).background(Binario.neutroSfondo, in: Capsule())
                .frame(maxWidth: .infinity)
            }
            if righe.isEmpty {
                StatoVuoto(caso: errore ? .errore(onRiprova) : caricamento ? .attesa : .testo(t(.nessunTreno)))
            } else {
                GruppoRighe {
                    ForEach(righe, id: \.chiave) { r in riga(r) }
                }
            }
            HStack(spacing: 10) {
                Image(systemName: "magnifyingglass").foregroundStyle(Binario.testo2).accessibilityHidden(true)
                TextField(t(.esteroCerca), text: $cerca).submitLabel(.search).autocorrectionDisabled()
                    .onSubmit {
                        let nome = cerca.trimmingCharacters(in: .whitespaces)
                        if !nome.isEmpty { onStazione(nome) }
                        cerca = ""
                    }
            }
            .padding(.horizontal, 16).frame(minHeight: 52).scheda()
            Nota(testo: t(.esteroNota)).padding(.horizontal, 12)
            GruppoRighe {
                Button(action: onRegionali) { RigaMenu(titolo: t(.regionaliTitolo), sotto: t(.regionaliNota)) }.buttonStyle(.plain)
            }
        }
    }

    private func riga(_ r: RigaEstero) -> some View {
        HStack(spacing: 14) {
            Text(r.ora).font(.title3.weight(.semibold)).monospacedDigit().foregroundStyle(Binario.testo).frame(minWidth: 54, alignment: .leading)
            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 8) {
                    Text(r.luogo).font(.callout.weight(.medium)).foregroundStyle(Binario.testo).lineLimit(1)
                    if let binario = r.binario { ChipBinario(numero: binario, prima: r.binarioPrima, confermato: true) }
                }
                Text(r.treno).font(.footnote).foregroundStyle(Binario.testo2).lineLimit(1)
            }
            Spacer(minLength: 8)
            Text(r.ritardo > 0 ? "+\(r.ritardo)′" : "0′").font(.callout.weight(.bold)).foregroundStyle(Tono.ritardo(r.ritardo).colore)
        }
        .padding(.horizontal, 16).padding(.vertical, 10)
        .frame(minHeight: 62)
        .accessibilityElement(children: .combine)
    }
}

struct VistaEstero: View {
    var onRegionali: () -> Void = {}
    @AppStorage("ferrovie.svizzera") private var stazione = "Lugano"
    @State private var tabellone: TabelloneSvizzero?
    @State private var quando: Int64?
    @State private var errore = false
    @State private var giro = 0
    private let fonte = Svizzera()

    var body: some View {
        let note = SchedaEstero.shared.STAZIONI
        let nome = note.contains(stazione) ? stazione : (tabellone?.stazione ?? stazione)
        ContenutoEstero(
            stazione: nome, stazioni: note, fonte: quando.map { SchedaEstero.shared.fonte(quandoMs: $0) },
            righe: tabellone.map { SchedaEstero.shared.righe(t: $0, adessoMs: adesso()) } ?? [], caricamento: quando == nil, errore: errore,
            onStazione: { s in
                guard s != stazione else { return }
                stazione = s
                tabellone = nil
                quando = nil
            },
            onRegionali: onRegionali, onRiprova: { giro += 1 }
        )
        .refreshable { await carica() }
        .navigationTitle(nome)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar { TitoloBarra(titolo: nome, sotto: t(.esteroSvizzera)) }
        .task(id: "\(stazione)-\(giro)") {
            while !Task.isCancelled {
                await carica()
                try? await Task.sleep(nanoseconds: 60_000_000_000)
            }
        }
    }

    private func carica() async {
        let chiesta = stazione
        do {
            let nuovo = try await fonte.partenze(stazione: chiesta, quante: 15)
            guard chiesta == stazione else { return }
            tabellone = nuovo
            quando = adesso()
            errore = false
        } catch {
            if !Task.isCancelled { errore = true }
        }
    }
}
