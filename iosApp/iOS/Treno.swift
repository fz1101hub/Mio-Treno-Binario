import SwiftUI
import Shared

/// Cerca un treno per numero, o lo riconosce da dove si è. Si apre da Pianifica e da Per te.
struct VistaTreno: View {
    @EnvironmentObject private var ambiente: Ambiente
    @State private var testo = ""
    @State private var cercato: Int32?
    @State private var cerco = false
    @State private var esito: EsitoSuCheTreno?
    @FocusState private var attivo: Bool

    var body: some View {
        ContenutoCercaTreno(
            testo: $testo, attivo: $attivo, cerco: cerco, esito: esito,
            onCerca: { attivo = false; cercato = Int32(testo) }, onSuCheTreno: { Task { await riconosci() } }, onTreno: { cercato = $0 }
        )
        .navigationTitle(t(.cercaTrenoNumero))
        .navigationBarTitleDisplayMode(.inline)
        .navigationDestination(item: $cercato) { n in VistaTrenoNumero(numero: n) }
        .onAppear { attivo = cercato == nil && esito == nil }
    }

    private func riconosci() async {
        attivo = false
        cerco = true
        defer { cerco = false }
        guard let r = await PosizioneTelefono.shared.rilevamento() else {
            esito = EsitoSuCheTreno(titolo: "", treni: [], messaggio: t(.stimaNoPosizione))
            return
        }
        esito = (try? await SuCheTreno.shared.riconosci(viaggiaTreno: ambiente.viaggiaTreno, r: r)) ?? EsitoSuCheTreno(titolo: "", treni: [], messaggio: t(.erroreRete))
    }
}

/// La ricerca per numero e «Su che treno sono?», senza dati né posizione.
struct ContenutoCercaTreno: View {
    @Binding var testo: String
    var attivo: FocusState<Bool>.Binding
    var cerco = false
    var esito: EsitoSuCheTreno?
    var onCerca: () -> Void = {}
    var onSuCheTreno: () -> Void = {}
    var onTreno: (Int32) -> Void = { _ in }

    var body: some View {
        Schermata(spazio: 12) {
            GruppoRighe {
                HStack(spacing: 10) {
                    Image(systemName: "tram").foregroundStyle(Binario.testo2).accessibilityHidden(true)
                    TextField(t(.cercaTreno), text: $testo)
                        .keyboardType(.numberPad)
                        .focused(attivo)
                        .onChange(of: testo) { _, nuovo in
                            let cifre = String(nuovo.filter(\.isNumber).prefix(6))
                            if cifre != nuovo { testo = cifre }
                        }
                }
                .padding(.horizontal, 16).frame(minHeight: 56)
            }
            PulsantePrimario(testo: t(.cerca), abilitato: Int32(testo) != nil, azione: onCerca)
            GruppoRighe {
                Button(action: onSuCheTreno) {
                    RigaMenu(titolo: t(.suCheTreno), sotto: t(cerco ? .suCheTrenoCerco : .suCheTrenoSotto), icona: ("location.fill", Binario.verde), freccia: esito == nil)
                }
                .buttonStyle(.plain)
                .disabled(cerco)
            }
            .padding(.top, 6)
            if cerco {
                StatoVuoto(caso: .attesa)
            } else if let messaggio = esito?.messaggio {
                Nota(testo: messaggio)
            } else if let esito {
                TitoloSezione(testo: esito.titolo)
                GruppoRighe {
                    ForEach(esito.treni, id: \.numero) { x in
                        Button { onTreno(x.numero) } label: { riga(x) }.buttonStyle(.plain)
                    }
                }
                Nota(testo: t(.suCheTrenoTocca))
            }
        }
    }

    private func riga(_ x: TrenoPossibile) -> some View {
        HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 2) {
                Text(x.nome).font(.body.weight(.semibold)).foregroundStyle(Binario.testo)
                Text(x.verso.prefix(1).uppercased() + x.verso.dropFirst()).font(.subheadline).foregroundStyle(Binario.testo)
                Text(x.dove.prefix(1).uppercased() + x.dove.dropFirst()).font(.footnote).monospacedDigit().foregroundStyle(Binario.testo2)
            }
            .multilineTextAlignment(.leading)
            .frame(maxWidth: .infinity, alignment: .leading)
            if let ritardo = x.ritardo?.int32Value { EtichettaMinuti.ritardo(ritardo) }
            Freccia()
        }
        .padding(.horizontal, 16).padding(.vertical, 10)
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }
}

/// Una corsa aperta dal tabellone.
struct VistaCorsa: View {
    let codiceOrigine: String
    let numero: Int32
    let dataPartenzaMs: Int64

    var body: some View {
        VistaAndamento(numero: numero) { vt in
            try await vt.andamento(codiceOrigine: codiceOrigine, numero: numero, dataPartenzaMs: dataPartenzaMs)
        }
    }
}

/// Un treno aperto da una soluzione di viaggio: la corsa di oggi con quel numero.
struct VistaTrenoNumero: View {
    let numero: Int32
    /// Due imprese possono dare lo stesso numero a due treni: si mostra il primo e si offre l'altro.
    @State private var trovati: [Andamento] = []
    @State private var scelto: String?

    var body: some View {
        let chiave = { (a: Andamento) in ViaggiaTreno.companion.chiaveCorsa(a: a) }
        let aperto = scelto ?? trovati.first.map(chiave)
        VistaAndamento(numero: numero, altri: trovati.filter { chiave($0) != aperto }, onAltro: { scelto = chiave($0) }) { vt in
            let tutti = try await vt.andamentiDiOggi(numero: numero)
            trovati = tutti
            return tutti.first { chiave($0) == scelto } ?? tutti.first
        }
        .id(scelto)
    }
}

/// Le fermate di un treno sulla linea, con orari, ritardi e binari.
struct FermateTreno: View {
    let fermate: [FermataTreno]

    var body: some View {
        VStack(spacing: 0) {
            ForEach(Array(fermate.enumerated()), id: \.offset) { i, f in
                RigaLinea(
                    ora: f.ora, nome: f.nome, nota: f.nota,
                    coloreNota: f.soppressa ? Binario.errore : (f.passata ? Binario.testo2 : Binario.avviso),
                    pieno: i == 0 || i == fermate.count - 1, prima: i == 0, ultima: i == fermate.count - 1, passata: f.passata || f.soppressa,
                    coda: f.binario.map { AnyView(ChipBinario(numero: $0, confermato: f.binarioConfermato)) }
                )
            }
        }
        .padding(16)
        .scheda()
    }
}

/// Un treno con tutte le sue fermate, senza rete.
struct ContenutoTreno<Extra: View>: View {
    let d: DatiTreno
    var onSegui: () -> Void = {}
    @ViewBuilder let extra: Extra
    @State private var scelta: String?

    var body: some View {
        Schermata(spazio: 12) {
            HStack(alignment: .top, spacing: 12) {
                VStack(alignment: .leading, spacing: 4) {
                    Text(t(.ultimoRilevamentoTitolo)).font(.footnote).foregroundStyle(Binario.testo2)
                    Text(d.ultimo ?? "–").font(.callout.weight(.medium)).foregroundStyle(Binario.testo)
                    if let nome = d.prossimaNome {
                        Text(t(.prossimaFermataTitolo)).font(.footnote).foregroundStyle(Binario.testo2).padding(.top, 6)
                        prossima(nome).font(.callout.weight(.medium)).foregroundStyle(Binario.testo)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                ritardo
            }
            .padding(16)
            .scheda()
            let future = d.fermate.filter { !$0.passata && !$0.soppressa && $0.prevista != nil }
            if !future.isEmpty { aCheOra(future) }
            FermateTreno(fermate: d.fermate)
            PulsantePrimario(testo: t(d.seguito ? .smettiDiSeguire : .avvisami), azione: onSegui)
            extra
        }
    }

    private func prossima(_ nome: String) -> Text {
        let ora = d.prossimaOrario ?? ""
        guard let prevista = d.prossimaPrevista, prevista != ora else { return Text(t(.luogoAlle, nome, ora)) }
        return Text(t(.luogoAlle, nome, "").trimmingCharacters(in: .whitespaces) + " ") + Text(prevista).fontWeight(.bold).foregroundColor(Binario.avviso)
            + Text(" ") + Text(ora).font(.footnote).strikethrough().foregroundColor(Binario.testo2)
    }

    private var ritardo: some View {
        let minuti = d.ritardo?.int32Value
        let tono = Tono.ritardo(minuti, soppresso: d.soppresso)
        return VStack(spacing: 2) {
            if !d.soppresso { Text(t(.voceRitardo)).font(.caption2.weight(.bold)) }
            Text(d.soppresso ? t(.soppresso) : minuti.map { TestoRitardo.shared.numero(minuti: $0) } ?? "–")
                .font(d.soppresso ? .footnote.weight(.bold) : .title2.weight(.bold)).lineLimit(1).minimumScaleFactor(0.6)
            Text(d.dati).font(.caption2)
        }
        .foregroundStyle(tono.colore)
        .padding(10)
        .frame(minWidth: 88)
        .background(tono.sfondo, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .accessibilityElement(children: .combine)
    }

    /// «A che ora arriva a…»: si sceglie la fermata.
    private func aCheOra(_ future: [FermataTreno]) -> some View {
        let f = future.first { $0.nome == scelta } ?? future[future.count - 1]
        return HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 2) {
                Text(t(.aCheOraArriva)).font(.footnote).foregroundStyle(Binario.testo2)
                Menu {
                    ForEach(future, id: \.nome) { x in Button(x.nome) { scelta = x.nome } }
                } label: {
                    HStack(spacing: 6) {
                        Text(f.nome).font(.callout.weight(.medium)).lineLimit(1)
                        Image(systemName: "chevron.up.chevron.down").font(.caption)
                    }
                    .foregroundStyle(Binario.verdeTesto)
                }
            }
            Spacer(minLength: 8)
            VStack(alignment: .trailing, spacing: 0) {
                let prevista = f.prevista ?? f.ora
                Text(prevista).font(.title2.weight(.bold)).monospacedDigit().foregroundStyle(prevista != f.ora ? Binario.avviso : Binario.testo)
                Text(t(.previstaAlle, f.ora)).font(.caption).foregroundStyle(Binario.testo2)
            }
        }
        .padding(16)
        .scheda()
    }
}

private struct VistaAndamento: View {
    @EnvironmentObject private var ambiente: Ambiente
    let numero: Int32
    /// Gli altri treni con lo stesso numero, oggi.
    var altri: [Andamento] = []
    var onAltro: (Andamento) -> Void = { _ in }
    let carica: (ViaggiaTreno) async throws -> Andamento?
    @State private var caricamento: Caricamento<Andamento?> = .inCorso
    @State private var giro = 0
    @State private var richiesta: RichiestaSegui?
    @State private var messaggio: String?
    @State private var dopo: DopoArrivo?

    private enum DopoArrivo: Hashable { case indennizzo, riepilogo }

    var body: some View {
        let _ = ambiente.stato
        Group {
            switch caricamento {
            case .inCorso: vuoto(.attesa)
            case .errore: vuoto(.errore { giro += 1 })
            case .pronto(nil, _): vuoto(.testo(t(.trenoNonTrovato)))
            case .pronto(let a?, let quando):
                let seguito = Seguiti.questo(a, ambiente)
                ContenutoTreno(
                    d: SchedaTrenoKt.datiTreno(a: a, quandoMs: quando, preferito: ambiente.dati.trenoPreferito(numero: a.numero), seguito: seguito),
                    onSegui: {
                        if seguito { GestoreSegui.shared.smetti(ambiente: ambiente) }
                        else if !a.soppresso, !a.arrivato { richiesta = RichiestaSegui.companion.perTreno(a: a) }
                        else { messaggio = t(a.soppresso ? .trenoNonSiSegue : .trenoGiaArrivato) }
                    }
                ) {
                    if !altri.isEmpty {
                        GruppoRighe {
                            ForEach(altri, id: \.dataPartenzaMs) { x in
                                let parte = x.fermate.first?.partenzaProgrammataMs.map { oraMinuti($0.int64Value) } ?? ""
                                Button { onAltro(x) } label: { RigaMenu(titolo: "\(x.origineBella) → \(x.destinazioneBella)", sotto: t(.stessoNumero, parte)) }.buttonStyle(.plain)
                            }
                        }
                    }
                    // Funzione «Stima»: solo se il treno è tra due fermate.
                    if ambiente.dati.attiva(funzione: .stima), Stima.shared.tratto(a: a) != nil { RigaStima(andamento: a) }
                    // Treno arrivato in ritardo (o soppresso): il riepilogo da mostrare e che cosa spetta con un biglietto singolo.
                    let spetta = IndennizzoTreno.shared.esito(a: a)
                    if spetta != nil || a.soppresso || (a.arrivato && a.ritardo >= 5) {
                        GruppoRighe {
                            if let spetta {
                                Button { dopo = .indennizzo } label: { RigaMenu(titolo: spetta.titolo, sotto: spetta.condizione) }.buttonStyle(.plain)
                            }
                            Button { dopo = .riepilogo } label: { RigaMenu(titolo: t(.ritardoTitolo), sotto: t(.ritardoApri)) }.buttonStyle(.plain)
                        }
                    }
                }
            }
        }
        .refreshable { await aggiorna() }
        .navigationTitle(titolo)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            if let a = caricato {
                TitoloBarra(titolo: titolo, sotto: "\(a.origineBella) → \(a.destinazioneBella)")
                ToolbarItemGroup(placement: .topBarTrailing) {
                    let preferito = ambiente.dati.trenoPreferito(numero: a.numero)
                    Button {
                        if preferito {
                            ambiente.dati.togliTrenoPreferito(numero: a.numero)
                        } else if !ambiente.dati.aggiungiTrenoPreferito(treno: SchedaTrenoKt.trenoPreferitoDa(a: a)) {
                            messaggio = t(.preferitiPieni)
                        }
                    } label: { Image(systemName: preferito ? "heart.fill" : "heart") }
                    .accessibilityLabel(t(preferito ? .togliPreferiti : .aggiungiPreferiti))
                    Button {
                        _ = ambiente.orari.salvaCorsa(andamento: a, adessoMs: adesso())
                        messaggio = t(.orarioSalvato)
                    } label: { Image(systemName: "square.and.arrow.down") }
                    .accessibilityLabel(t(.salvaOrario))
                }
            }
        }
        .navigationDestination(item: $dopo) { d in
            switch d {
            case .indennizzo: VistaIndennizzo(andamento: caricato)
            case .riepilogo: VistaRiepilogoRitardo(numero: numero, andamento: caricato)
            }
        }
        .sheet(item: $richiesta) { r in FoglioSegui(richiesta: r) }
        .avvisino($messaggio)
        .mentreSiVede(giro, ogni: 60) { await aggiorna() }
    }

    private func vuoto(_ caso: StatoVuoto.Caso) -> some View {
        StatoVuoto(caso: caso).frame(maxHeight: .infinity).sfondoBinario()
    }

    private func aggiorna() async {
        do {
            caricamento = .pronto(try await carica(ambiente.viaggiaTreno), adesso())
        } catch {
            if case .pronto = caricamento {} else if !Task.isCancelled { caricamento = .errore }
        }
    }

    private var titolo: String {
        caricato.map { "\(NomiTreni.shared.lungo(categoria: $0.categoria)) \($0.numero)" } ?? String(numero)
    }

    private var caricato: Andamento? {
        if case .pronto(let a, _) = caricamento { return a }
        return nil
    }
}

/// Funzione «Stima»: alla richiesta, confronta la posizione del telefono con l'orario del tratto.
private struct RigaStima: View {
    @EnvironmentObject private var ambiente: Ambiente
    let andamento: Andamento
    @State private var testo: String?
    @State private var inCorso = false

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            if let testo {
                Text(testo).font(.callout.weight(.semibold)).foregroundStyle(Binario.testo)
                Text(t(.stimaNota)).font(.footnote).foregroundStyle(Binario.testo2)
            }
            Button {
                Task { await calcola() }
            } label: {
                Label(t(.stimaCalcola), systemImage: "location").font(.subheadline.weight(.semibold)).foregroundStyle(Binario.verdeTesto)
            }
            .buttonStyle(.plain)
            .disabled(inCorso)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
        .scheda()
    }

    private func calcola() async {
        inCorso = true
        defer { inCorso = false }
        guard let posizione = await PosizioneTelefono.shared.attuale(precisa: true) else {
            testo = t(.stimaNoPosizione)
            return
        }
        let minuti = try? await Stima.shared.stima(
            viaggiaTreno: ambiente.viaggiaTreno, a: andamento, tu: posizione, adessoMs: adesso()
        )
        if let m = minuti {
            testo = Stima.shared.testo(minuti: m.int32Value)
        } else {
            testo = t(.stimaLontano)
        }
    }
}
