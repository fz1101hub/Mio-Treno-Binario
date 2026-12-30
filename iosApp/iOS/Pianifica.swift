import CoreLocation
import Shared
import SwiftUI

/// La ricerca in corso nella scheda Pianifica.
@MainActor
final class PianoViaggio: ObservableObject {
    @Published var da: Stazione?
    @Published var a: Stazione?
    /// Il giorno scelto, come data: riaprendo l'app dopo mezzanotte «domani» non si sposta avanti. nil = oggi.
    @Published private var data: Date?

    /// Giorni da oggi: 0 = oggi, 1 = domani…
    var giorno: Int32 {
        get { data.map(Self.giorni) ?? 0 }
        set { data = newValue <= 0 ? nil : Self.fra(newValue) }
    }

    private static func fra(_ giorni: Int32) -> Date {
        let oggi = Calendar.italiano.startOfDay(for: Date())
        return Calendar.italiano.date(byAdding: .day, value: Int(giorni), to: oggi) ?? oggi
    }

    private static func giorni(_ data: Date) -> Int32 {
        Int32(max(0, Calendar.italiano.dateComponents([.day], from: Calendar.italiano.startOfDay(for: Date()), to: data).day ?? 0))
    }
    /// nil = adesso.
    @Published var ora: (ora: Int32, minuto: Int32)?
    /// [ora] è quella entro cui arrivare («Arrivo entro»), non quella di partenza.
    @Published var entro = false

    /// L'ora scelta; con [entro] un'ora di oggi già passata è di domani.
    func scegli(ora scelta: (ora: Int32, minuto: Int32)?, entro: Bool) {
        ora = scelta
        self.entro = entro && scelta != nil
        if let scelta, entro { giorno = SchedaPianifica.shared.giornoEntro(giorno: giorno, ora: scelta.ora, minuto: scelta.minuto, adessoMs: adesso()) }
    }
    /// «Andata e ritorno» invece di «Solo andata».
    @Published var andataRitorno = false
    /// «Con una tappa»: dove ci si ferma (nil = ancora da scegliere) e per quanti minuti.
    @Published private var conTappa = false
    @Published var tappa: Stazione?
    @Published var sosta: Int32 = SostaViaggio.companion.PREDEFINITI

    /// La pillola: una sola scelta. Con una tappa si cerca per ora di partenza.
    var tipo: TipoViaggio {
        get { conTappa ? .conTappa : andataRitorno ? .andataRitorno : .soloAndata }
        set {
            andataRitorno = newValue == .andataRitorno
            conTappa = newValue == .conTappa
            if conTappa, entro { scegli(ora: nil, entro: false) }
        }
    }

    /// Si può cercare: ci sono le stazioni che servono.
    var completo: Bool { da != nil && a != nil && (!conTappa || tappa != nil) }

    /// La tappa è una stazione da cui già si parte o si arriva.
    var tappaUguale: Bool {
        guard conTappa, let codice = tappa?.codice else { return false }
        return codice == da?.codice || codice == a?.codice
    }

    /// Nei risultati di un'andata e ritorno si guarda il ritorno.
    @Published var alRitorno = false
    /// Il giorno e l'ora scelti per il ritorno; nil = quelli proposti.
    @Published private var torna: (data: Date, ora: Int32, minuto: Int32)?
    private var tornaScelto: QuandoTorno? {
        get { torna.map { QuandoTorno(giorno: Self.giorni($0.data), ora: $0.ora, minuto: $0.minuto) } }
        set { torna = newValue.map { (Self.fra($0.giorno), $0.ora, $0.minuto) } }
    }

    /// Da dove, per dove e quando: l'andata, o il ritorno.
    struct Verso {
        let da: Stazione?
        let a: Stazione?
        let giorno: Int32
        let ora: (ora: Int32, minuto: Int32)?
        var entro = false
        var via: SostaViaggio?

        fileprivate var h: KotlinInt? { ora.map { KotlinInt(int: $0.ora) } }
        fileprivate var m: KotlinInt? { ora.map { KotlinInt(int: $0.minuto) } }

        func quandoMs() -> Int64 { SchedaPianifica.shared.quandoMs(giorno: giorno, ora: h, minuto: m, adessoMs: adesso()) }
        func sotto(andataRitorno: Bool) -> String {
            if let via { return PassandoPer.shared.sotto(giorno: giorno, ora: h, minuto: m, dove: via.dove, adessoMs: adesso()) }
            return SchedaPianifica.shared.sottoRisultati(giorno: giorno, ora: h, minuto: m, entro: entro, andataRitorno: andataRitorno, adessoMs: adesso())
        }
    }

    private var andata: Verso {
        Verso(da: da, a: a, giorno: giorno, ora: ora, entro: entro, via: conTappa ? tappa.map { SostaViaggio(dove: $0, minuti: sosta) } : nil)
    }

    /// Quando si torna, mai prima dell'andata; nil con «Solo andata».
    var ritorno: QuandoTorno? {
        andataRitorno ? SchedaPianifica.shared.ritorno(scelto: tornaScelto, giorno: giorno, ora: andata.h, minuto: andata.m, adessoMs: adesso()) : nil
    }

    /// Il verso da cercare adesso: l'andata, o il ritorno se nei risultati si guarda quello.
    var verso: Verso {
        guard alRitorno, let r = ritorno else { return andata }
        return Verso(da: a, a: da, giorno: r.giorno, ora: (r.ora, r.minuto))
    }

    func torna(giorno: Int32) {
        if let r = ritorno { tornaScelto = QuandoTorno(giorno: giorno, ora: r.ora, minuto: r.minuto) }
    }

    func torna(ora: Int32, minuto: Int32) {
        if let r = ritorno { tornaScelto = QuandoTorno(giorno: r.giorno, ora: ora, minuto: minuto) }
    }

    func scambia() {
        let x = da
        da = a
        a = x
    }

    /// Una gita da «Dove vado in giornata»: andata e ritorno nello stesso giorno.
    func apri(_ g: ApriGita) {
        da = g.da
        a = g.a
        giorno = g.giorno
        ora = (g.ora, g.minuto)
        entro = false
        tipo = .andataRitorno
        alRitorno = false
        tornaScelto = g.ritorno
    }

    func subito() {
        giorno = 0
        ora = nil
        entro = false
        tipo = .soloAndata
        alRitorno = false
    }

    var testoGiorno: String { SchedaPianifica.shared.testoGiorno(giorno: giorno, adessoMs: adesso()) }
    var testoOra: String {
        SchedaPianifica.shared.campoOra(ora: ora.map { KotlinInt(int: $0.ora) }, minuto: ora.map { KotlinInt(int: $0.minuto) }, entro: entro)
    }
}

/// Dove si va da Pianifica.
enum DestinazionePianifica: Hashable {
    case risultati, treno, stazione, avvisi, preferenze
}

private enum Foglio: String, Identifiable {
    case da, a, tappa, stazione, giorno, ora, giornoRitorno, oraRitorno
    var id: String { rawValue }
}

/// Le righe e le azioni di Pianifica, senza rete: così le schermate si possono fotografare con dati fissi.
struct ContenutoPianifica: View {
    let da: String?
    let a: String?
    let giorno: String
    let ora: String
    let tratte: [RigaTrattaBreve]
    /// Il giorno e l'ora del ritorno; nil = «Solo andata».
    var ritorno: (giorno: String, ora: String)?
    /// «Con una tappa»: la stazione (nil = da scegliere) e i minuti; nil = senza.
    var tappa: (nome: String?, minuti: Int32)?
    var onDa: () -> Void = {}
    var onA: () -> Void = {}
    var onScambia: () -> Void = {}
    var onGiorno: () -> Void = {}
    var onOra: () -> Void = {}
    var onTipo: (TipoViaggio) -> Void = { _ in }
    var onTappa: () -> Void = {}
    var onSosta: (Int32) -> Void = { _ in }
    var onGiornoRitorno: () -> Void = {}
    var onOraRitorno: () -> Void = {}
    var onPreferenze: () -> Void = {}
    var onDetta: () -> Void = {}
    var onCerca: () -> Void = {}
    var onTratta: (String) -> Void = { _ in }
    @Environment(\.dynamicTypeSize) private var caratteri

    var body: some View {
        Schermata(spazio: 12) {
            VStack(spacing: 0) {
                ZStack(alignment: .trailing) {
                    VStack(spacing: 0) {
                        campo(t(.partenzaDa), da, onDa)
                        Divisore(inizio: 52)
                        campo(t(.arrivoA), a, onA)
                    }
                    Button(action: onScambia) {
                        Image(systemName: "arrow.up.arrow.down").font(.body.weight(.semibold)).foregroundStyle(Binario.verdeTesto)
                            .inScatola().frame(width: 44, height: 44).background(Binario.riempimento, in: Circle())
                    }
                    .buttonStyle(.plain)
                    .padding(.trailing, 12)
                    .accessibilityLabel(t(.scambia))
                }
                Divisore()
                Flusso {
                    Pillola(testo: giorno, azione: onGiorno)
                    Pillola(testo: ora, azione: onOra)
                    PillolaMenu(
                        testo: tipo.nome, scelta: tipo != .soloAndata, titolo: t(.comeViaggi),
                        voci: [TipoViaggio.soloAndata, .andataRitorno, .conTappa].map { ($0, $0.nome) }, valore: tipo, azione: onTipo
                    )
                    if let tappa {
                        Pillola(testo: t(.tappaDove) + ": " + (tappa.nome ?? t(.scegliStazione)), azione: onTappa)
                        PillolaMenu(
                            testo: tappa.minuti == 0 ? quanto(0) : t(.tappaQuanto) + " " + quanto(tappa.minuti), titolo: t(.tappaQuanto),
                            voci: PassandoPer.shared.SOSTE.map { ($0.int32Value, quanto($0.int32Value)) }, valore: tappa.minuti, azione: onSosta
                        )
                    }
                    if let ritorno {
                        Pillola(testo: t(.ritorno) + ": " + ritorno.giorno, azione: onGiornoRitorno)
                        Pillola(testo: ritorno.ora, azione: onOraRitorno).accessibilityLabel(t(.ritornoOra) + ": " + ritorno.ora)
                    }
                    Pillola(testo: t(.preferenze), azione: onPreferenze)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, 16).padding(.vertical, 12)
            }
            .scheda()
            HStack(spacing: 10) {
                BottoneVetro(icona: "mic", descrizione: t(.dettaDescrizione), dimensione: 52, tinta: Binario.verdeTesto, azione: onDetta)
                PulsantePrimario(testo: t(.cercaSoluzioni), abilitato: da != nil && a != nil && (tappa == nil || tappa?.nome != nil), azione: onCerca)
            }
            if da == nil || a == nil { Nota(testo: t(.scegliPartenzaArrivo)) }
            if !tratte.isEmpty {
                TitoloSezione(testo: t(.leTueTratte))
                GruppoRighe {
                    ForEach(tratte, id: \.id) { r in
                        Button { onTratta(r.id) } label: { RigaTrattaVista(riga: r) }.buttonStyle(.plain)
                    }
                }
            }
        }
    }

    private var tipo: TipoViaggio { tappa != nil ? .conTappa : ritorno != nil ? .andataRitorno : .soloAndata }

    private func quanto(_ minuti: Int32) -> String { PassandoPer.shared.testoSosta(minuti: minuti) }

    private func campo(_ etichetta: String, _ nome: String?, _ azione: @escaping () -> Void) -> some View {
        Button(action: azione) {
            HStack(spacing: 0) {
                Text(etichetta).font(.footnote).foregroundStyle(Binario.testo2).fixedSize().frame(minWidth: 38, alignment: .leading)
                    .padding(.trailing, caratteri.isAccessibilitySize ? 8 : 0)
                Text(nome ?? t(.scegliStazione)).font(.body).foregroundStyle(nome == nil ? Binario.testo2 : Binario.testo)
                    .lineLimit(caratteri.isAccessibilitySize ? 3 : 1).multilineTextAlignment(.leading)
                Spacer(minLength: 60)
            }
            .padding(.leading, 16)
            .frame(minHeight: 57)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel("\(etichetta): \(nome ?? t(.scegliStazione))")
    }
}

/// «Roma → Torino», «Prossimo 17:40 · bin. 12», «+5′».
struct RigaTrattaVista: View {
    let riga: RigaTrattaBreve

    var body: some View {
        HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 2) {
                Text(riga.nome).font(.body.weight(.semibold)).foregroundStyle(Binario.testo).lineLimit(1)
                if !riga.sotto.isEmpty { Text(riga.sotto).font(.subheadline).foregroundStyle(Binario.testo2) }
            }
            Spacer(minLength: 8)
            if riga.soppresso || riga.ritardo != nil {
                EtichettaMinuti.ritardo(riga.ritardo?.int32Value, soppresso: riga.soppresso, storico: riga.storico)
            }
            Freccia()
        }
        .padding(.horizontal, 16).padding(.vertical, 10)
        .frame(minHeight: 64)
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }
}

struct VistaPianifica: View {
    @EnvironmentObject private var ambiente: Ambiente
    @EnvironmentObject private var piano: PianoViaggio
    @Binding var percorso: [DestinazionePianifica]
    var onTratta: (String) -> Void = { _ in }
    @StateObject private var dettatura = Dettatura()
    @State private var mostraDettatura = false
    @State private var foglio: Foglio?
    @State private var stazione: Stazione?
    @State private var prossimi: [String: ProssimoTreno] = [:]
    @State private var messaggio: String?

    var body: some View {
        NavigationStack(path: $percorso) {
            ContenutoPianifica(
                da: piano.da?.nomeBello, a: piano.a?.nomeBello, giorno: piano.testoGiorno, ora: piano.testoOra, tratte: righe,
                ritorno: ritorno, tappa: piano.tipo == .conTappa ? (piano.tappa?.nomeBello, piano.sosta) : nil,
                onDa: { foglio = .da }, onA: { foglio = .a }, onScambia: { withAnimation(.snappy) { piano.scambia() } },
                onGiorno: { foglio = .giorno }, onOra: { foglio = .ora },
                onTipo: { x in withAnimation(.snappy) { piano.tipo = x } }, onTappa: { foglio = .tappa }, onSosta: { piano.sosta = $0 }, onGiornoRitorno: { foglio = .giornoRitorno }, onOraRitorno: { foglio = .oraRitorno },
                onPreferenze: { percorso.append(.preferenze) },
                onDetta: detta, onCerca: cerca, onTratta: onTratta
            )
            .navigationTitle(t(.schedaPianifica))
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Menu {
                        Button { percorso.append(.avvisi) } label: { Label(t(.avvisiScioperi), systemImage: "exclamationmark.triangle") }
                        Button { percorso.append(.treno) } label: { Label(t(.cercaTrenoNumero), systemImage: "number") }
                        Button { foglio = .stazione } label: { Label(t(.cercaStazione), systemImage: "building.columns") }
                    } label: {
                        // Il pallino rosso: c'è uno sciopero nei prossimi giorni, come sulla campanella di Android.
                        Image(systemName: "ellipsis").overlay(alignment: .topTrailing) {
                            if scioperi > 0 { Circle().fill(Binario.errore).frame(width: 7, height: 7).offset(x: 5, y: -5) }
                        }
                    }
                    .accessibilityLabel(scioperi > 0 ? t(.altro) + ", " + t(.avvisiScioperi) : t(.altro))
                }
            }
            .navigationDestination(for: DestinazionePianifica.self) { d in
                switch d {
                case .risultati: VistaRisultati(piano: piano)
                case .treno: VistaTreno()
                case .stazione: if let stazione { VistaTabellone(stazione: stazione) }
                case .avvisi: VistaAvvisi()
                case .preferenze: VistaPreferenze { percorso.removeAll(); if piano.completo { cerca() } }
                }
            }
        }
        .sheet(item: $foglio) { f in
            switch f {
            case .da, .a, .tappa, .stazione:
                NavigationStack {
                    RicercaStazione(titolo: t(f == .da ? .partenzaDa : f == .a ? .arrivoA : f == .tappa ? .tappaDove : .cercaStazione), ancheOrario: f != .stazione, indirizzi: (f == .da || f == .a) && ambiente.dati.attiva(funzione: .porta)) { s in
                        foglio = nil
                        switch f {
                        case .da: piano.da = s
                        case .a: piano.a = s
                        case .tappa: piano.tappa = s
                        default:
                            stazione = s
                            ambiente.dati.ultimaStazione = s
                            percorso = [.stazione]
                        }
                    }
                    .toolbar { ToolbarItem(placement: .cancellationAction) { Button(t(.annulla)) { foglio = nil } } }
                }
            case .giorno: FoglioGiorno(giorno: $piano.giorno)
            case .ora: FoglioOra(ora: piano.ora, entro: piano.entro, conEntro: piano.tipo != .conTappa) { piano.scegli(ora: $0, entro: $1) }
            case .giornoRitorno:
                FoglioGiorno(giorno: Binding(get: { piano.ritorno?.giorno ?? 0 }, set: { piano.torna(giorno: $0) }), ritornoDal: piano.giorno)
            case .oraRitorno:
                FoglioOra(ora: piano.ritorno.map { ($0.ora, $0.minuto) }, ritorno: true) { o, _ in if let o { piano.torna(ora: o.ora, minuto: o.minuto) } }
            }
        }
        .sheet(isPresented: $mostraDettatura, onDismiss: { dettatura.chiudi(usa: false) }) { FoglioDettatura(dettatura: dettatura) }
        .avvisino($messaggio)
        .task {
            // «Parti dalla tratta dell'abbonamento»: se Pianifica è vuota, propone le sue stazioni.
            if piano.da == nil, piano.a == nil, let coppia = SchedaPianifica.shared.stazioniAbbonamento(dati: ambiente.dati) {
                piano.da = coppia.first
                piano.a = coppia.second
            }
        }
        .task { await ambiente.aggiornaScioperi() }
        .mentreSiVede(tratte.map(\.id).joined(), ogni: 120) { await caricaProssimi() }
    }

    /// «Domani», «18:00»: il ritorno nelle pillole.
    private var ritorno: (giorno: String, ora: String)? {
        guard let r = piano.ritorno else { return nil }
        let p = SchedaPianifica.shared
        return (p.testoGiorno(giorno: r.giorno, adessoMs: adesso()), p.testoOra(ora: KotlinInt(int: r.ora), minuto: KotlinInt(int: r.minuto)))
    }

    private func cerca() {
        guard !piano.tappaUguale else { return messaggio = t(.tappaUguale) }
        piano.alRitorno = false
        percorso.append(.risultati)
    }

    private var scioperi: Int32 { Avvisi.shared.scioperiInArrivo(scioperi: ambiente.scioperi, adessoMs: adesso()) }

    private var tratte: [Tratta] { Array(ambiente.dati.tratteDa(stato: ambiente.stato).prefix(Int(SchedaPianifica.shared.MASSIMO_TRATTE))) }

    private var righe: [RigaTrattaBreve] {
        tratte.enumerated().map { i, tratta in
            SchedaPianifica.shared.riga(tratta: tratta, verso: verso(tratta), prossimo: prossimi[verso(tratta).id].flatMap { $0.soluzione.partenzaMs + Int64($0.ritardo?.int32Value ?? 0) * 60_000 > adesso() - 60_000 ? $0 : nil }, prima: i == 0)
        }
    }

    private func verso(_ tratta: Tratta) -> Tratta { tratta.versoDelMomento(adessoMs: adesso(), girare: ambiente.dati.ritornoDalle13) }

    private func caricaProssimi() async {
        for tratta in tratte {
            let v = verso(tratta)
            // Senza risposta resta quello di prima, finché non è partito; se non ce ne sono più, niente.
            if let trovati = try? await ProssimiTreni.shared.cerca(leFrecce: ambiente.leFrecce, viaggiaTreno: ambiente.viaggiaTreno, tratta: v, quanti: 1) {
                prossimi[v.id] = trovati.first
            }
        }
    }

    private func detta() {
        mostraDettatura = true
        Task {
            await dettatura.comincia { frase in
                mostraDettatura = false
                Task { await usa(frase) }
            }
        }
    }

    private func usa(_ frase: String) async {
        let r = Dettato.shared.interpreta(frase: frase)
        if let g = r.giorno { piano.giorno = g.int32Value }
        if let o = r.ora, let h = o.first, let m = o.second { piano.scegli(ora: (h.int32Value, m.int32Value), entro: r.entro) }
        do {
            // Un viaggio detto per intero, senza tappa, non tiene quella di prima.
            if r.da != nil, r.a != nil, r.via == nil, piano.tipo == .conTappa { piano.tipo = .soloAndata }
            if r.da == nil, r.a == nil, r.giorno == nil, r.ora == nil, r.via == nil { messaggio = t(.dettaNonCapita, frase) }
            if let nome = r.da {
                if let s = try await trova(nome) { piano.da = s } else { messaggio = t(.dettaNonCapita, nome) }
            }
            if let nome = r.a {
                if let s = try await trova(nome) { piano.a = s } else { messaggio = t(.dettaNonCapita, nome) }
            }
            // Ci si ferma in una stazione, non a un indirizzo; e «entro le 9» con una tappa non si sa cercare.
            if let nome = r.via {
                if !r.entro, let s = try await trova(nome), !Luogo.shared.vale(codice: s.codice) {
                    piano.tipo = .conTappa
                    piano.tappa = s
                    piano.sosta = r.sosta
                } else { messaggio = t(.dettaNonCapita, nome) }
            }
        } catch {
            messaggio = t(.erroreRete)
        }
    }

    private func trova(_ nome: String) async throws -> Stazione? {
        if let mio = ambiente.dati.luogoDetto(nome: nome) { return mio }
        if let s = try await ambiente.viaggiaTreno.cercaStazioni(testo: nome).first { return s }
        if let s = await OrarioSulTelefono.shared.stazioni(testo: nome, quante: 1).first { return s }
        // Con «Porta a porta» accesa va bene anche un indirizzo («da via Ostiense 100 a Milano»).
        return ambiente.dati.attiva(funzione: .porta) ? await Indirizzi.cerca(nome, quanti: 1)?.first : nil
    }
}

/// Il calendario per il giorno del viaggio.
private struct FoglioGiorno: View {
    @Binding var giorno: Int32
    /// Per il ritorno: il giorno dell'andata, il primo che si può scegliere.
    var ritornoDal: Int32?
    @Environment(\.dismiss) private var chiudi
    @State private var scelta = Date()

    var body: some View {
        NavigationStack {
            DatePicker("", selection: $scelta, in: dal..., displayedComponents: .date)
                .datePickerStyle(.graphical)
                .labelsHidden()
                // I giorni sono quelli dei treni: con il telefono all'estero «oggi» può essere un altro.
                .environment(\.calendar, .italiano)
                .environment(\.timeZone, Calendar.italiano.timeZone)
                .padding(.horizontal, 16)
                .navigationTitle(t(ritornoDal == nil ? .scegliGiorno : .ritorno))
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        if ritornoDal == nil { Button(t(.oggi)) { giorno = 0; chiudi() } } else { Button(t(.annulla)) { chiudi() } }
                    }
                    ToolbarItem(placement: .confirmationAction) {
                        Button(t(.fatto)) {
                            let c = Calendar.italiano
                            giorno = Int32(max(0, c.dateComponents([.day], from: c.startOfDay(for: Date()), to: c.startOfDay(for: scelta)).day ?? 0))
                            chiudi()
                        }
                    }
                }
        }
        .presentationDetents([.height(460)])
        .onAppear { scelta = Calendar.italiano.date(byAdding: .day, value: Int(giorno), to: Date()) ?? Date() }
    }

    private var dal: Date {
        let oggi = Calendar.italiano.startOfDay(for: Date())
        return Calendar.italiano.date(byAdding: .day, value: Int(ritornoDal ?? 0), to: oggi) ?? oggi
    }
}

private struct FoglioOra: View {
    let ora: (ora: Int32, minuto: Int32)?
    /// Il ritorno ha sempre un'ora, di partenza: «Adesso» e «Arrivo entro» sono solo per l'andata.
    var ritorno = false
    /// Con una tappa si cerca solo per ora di partenza.
    var conEntro = true
    let onScelta: ((ora: Int32, minuto: Int32)?, Bool) -> Void
    @Environment(\.dismiss) private var chiudi
    @State private var scelta = Date()
    @State private var entro: Bool

    init(ora: (ora: Int32, minuto: Int32)?, entro: Bool = false, ritorno: Bool = false, conEntro: Bool = true, onScelta: @escaping ((ora: Int32, minuto: Int32)?, Bool) -> Void) {
        self.ora = ora
        self.ritorno = ritorno
        self.conEntro = conEntro && !ritorno
        self.onScelta = onScelta
        _entro = State(initialValue: entro)
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 8) {
                if conEntro { SceltaEntro(entro: $entro).padding(.horizontal, 16) }
                DatePicker("", selection: $scelta, displayedComponents: .hourAndMinute)
                    .datePickerStyle(.wheel)
                    .labelsHidden()
                    .environment(\.locale, Locale(identifier: "it_IT"))
            }
                .navigationTitle(t(ritorno ? .ritornoOra : .scegliOra))
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        if ritorno { Button(t(.annulla)) { chiudi() } } else { Button(t(.adesso)) { onScelta(nil, false); chiudi() } }
                    }
                    ToolbarItem(placement: .confirmationAction) {
                        Button(t(.fatto)) {
                            let p = Calendar.current.dateComponents([.hour, .minute], from: scelta)
                            onScelta((Int32(p.hour ?? 0), Int32(p.minute ?? 0)), entro)
                            chiudi()
                        }
                    }
                }
        }
        .presentationDetents([.height(conEntro ? 370 : 320)])
        .onAppear {
            if let ora { scelta = Calendar.current.date(bySettingHour: Int(ora.ora), minute: Int(ora.minuto), second: 0, of: Date()) ?? Date() }
        }
    }
}

/// «Parto alle | Arrivo entro», sopra l'orologio.
struct SceltaEntro: View {
    @Binding var entro: Bool

    var body: some View {
        Selettore(voci: [VoceScelta(false, t(.partoAlle)), VoceScelta(true, t(.arrivoEntro))], scelta: $entro)
    }
}

/// Cerca una stazione per nome; senza testo propone le preferite, quelle delle tratte e la più vicina.
struct RicercaStazione: View {
    @EnvironmentObject private var ambiente: Ambiente
    let titolo: String
    /// Anche le stazioni delle ferrovie regionali, dall'orario sul telefono.
    var ancheOrario = false
    /// «Porta a porta»: anche gli indirizzi e la tua posizione.
    var indirizzi = false
    /// «Bus e metro»: prima le fermate che si chiamano così; gli altri luoghi per vedere quelle lì vicino.
    var onFermata: ((FermataSalvata) -> Void)?
    let onScelta: (Stazione) -> Void
    @State private var fermate: [FermataTrovata] = []
    @State private var luoghi: [Stazione] = []
    @State private var testo = ""
    @State private var risultati: [Stazione] = []
    @State private var errore = false
    @State private var cercoStazioni = false
    @State private var cercoVie = false
    @State private var vieNonLette = false
    @State private var cercoVicina = false
    @State private var messaggio: String?

    var body: some View {
        let corto = testo.trimmingCharacters(in: .whitespaces).count < 2
        Schermata {
            if corto {
                GruppoRighe {
                    Button { Task { await vicina() } } label: {
                        RigaMenu(titolo: t(.usaStazioneVicina), icona: ("location.fill", Binario.verde), freccia: false)
                    }
                    .buttonStyle(.plain)
                    .disabled(cercoVicina)
                    if indirizzi {
                        Button { Task { await daQui() } } label: {
                            RigaMenu(titolo: t(.tuaPosizione), icona: ("mappin", Binario.verde), freccia: false)
                        }
                        .buttonStyle(.plain)
                        .disabled(cercoVicina)
                    }
                }
                let preferite = onFermata == nil ? [] : ambiente.dati.fermatePreferite()
                if let onFermata, !preferite.isEmpty {
                    TitoloGruppo(testo: t(.fermateTrovate))
                    GruppoRighe {
                        ForEach(preferite, id: \.chiave) { f in
                            Button { onFermata(f) } label: { RigaMenu(titolo: f.nome, icona: ("star.fill", Binario.verde), freccia: false) }.buttonStyle(.plain)
                        }
                    }
                }
                // Il tabellone c'è solo per le stazioni di ViaggiaTreno.
                let suggerite = SchedaPianifica.shared.stazioniSuggerite(dati: ambiente.dati).filter { ancheOrario || ViaggiaTreno.companion.conosce(codice: $0.codice) }
                if !suggerite.isEmpty {
                    TitoloGruppo(testo: t(.mieStazioni))
                    elenco(suggerite)
                }
                let recenti = indirizzi ? ambiente.dati.luoghiRecenti() : []
                if !recenti.isEmpty {
                    TitoloGruppo(testo: t(.indirizziRecenti))
                    elenco(recenti)
                    Button(t(.cancellaRecenti)) { ambiente.dati.dimenticaLuoghi() }.font(.subheadline.weight(.semibold)).tint(Binario.verdeTesto).padding(.horizontal, 16)
                }
            } else {
                if let onFermata, !fermate.isEmpty {
                    let soloFermate = risultati.isEmpty && luoghi.isEmpty
                    TitoloGruppo(testo: t(.fermateTrovate))
                    GruppoRighe {
                        ForEach(fermate.prefix(soloFermate ? 20 : 8), id: \.fermata.chiave) { f in
                            Button { onFermata(f.fermata) } label: { RigaMenu(titolo: f.nome, sotto: f.sotto, icona: ("bus.fill", Binario.verde), freccia: false) }.buttonStyle(.plain)
                        }
                    }
                    if !soloFermate { TitoloGruppo(testo: t(.fermateLuoghi)) }
                }
                if risultati.isEmpty && luoghi.isEmpty && fermate.isEmpty {
                    // «Nessun risultato» si dice solo quando la risposta è arrivata.
                    let dico: Chiave = cercoStazioni ? .cercoStazione : cercoVie ? .cercoIndirizzo : errore || vieNonLette ? .erroreRete : .nessunRisultato
                    StatoVuoto(caso: .testo(t(dico)))
                } else if cercoVie {
                    Nota(testo: t(.cercoIndirizzo)).padding(.horizontal, 12)
                }
                if !risultati.isEmpty { elenco(risultati) }
                if !luoghi.isEmpty {
                    TitoloGruppo(testo: t(.indirizzi))
                    elenco(luoghi)
                }
            }
        }
        .navigationTitle(titolo)
        .navigationBarTitleDisplayMode(.inline)
        .searchable(text: $testo, placement: .navigationBarDrawer(displayMode: .always), prompt: t(onFermata != nil ? .cercaFermata : indirizzi ? .cercaIndirizzo : .cercaStazione))
        .autocorrectionDisabled()
        .avvisino($messaggio)
        .task(id: testo) { await cerca() }
        .task(id: testo) {
            guard onFermata != nil else { return }
            try? await Task.sleep(nanoseconds: 200_000_000)
            if Task.isCancelled { return }
            let permesso = CLLocationManager().authorizationStatus
            let dove = permesso == .authorizedWhenInUse || permesso == .authorizedAlways ? await PosizioneTelefono.shared.attuale(secondi: 3) : nil
            let trovate = (try? await SchedaFermate.shared.cerca(testo: testo, punto: dove.map { Punto(latitudine: $0.lat, longitudine: $0.lon) })) ?? []
            if !Task.isCancelled { fermate = trovate }
        }
        .task(id: testo) {
            vieNonLette = false
            guard indirizzi, testo.trimmingCharacters(in: .whitespaces).count >= 4 else {
                luoghi = []
                cercoVie = false
                return
            }
            cercoVie = true
            // Più lento delle stazioni: si aspetta che si smetta di scrivere.
            try? await Task.sleep(nanoseconds: 600_000_000)
            if Task.isCancelled { return }
            let trovati = await Indirizzi.cerca(testo)
            if Task.isCancelled { return }
            luoghi = trovati ?? []
            vieNonLette = trovati == nil
            cercoVie = false
        }
    }

    private func elenco(_ stazioni: [Stazione]) -> some View {
        GruppoRighe {
            ForEach(stazioni, id: \.codice) { s in
                Button {
                    ambiente.dati.usaLuogo(luogo: s)
                    onScelta(s)
                } label: {
                    Text(ambiente.dati.nomeConLuogo(s: s)).font(.body).foregroundStyle(Binario.testo)
                        .frame(maxWidth: .infinity, minHeight: 50, alignment: .leading)
                        .padding(.horizontal, 16)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
        }
    }

    private func cerca() async {
        errore = false
        guard testo.trimmingCharacters(in: .whitespaces).count >= 2 else {
            risultati = []
            cercoStazioni = false
            return
        }
        cercoStazioni = true
        try? await Task.sleep(nanoseconds: 250_000_000)
        if Task.isCancelled { return }
        let dalTelefono = ancheOrario ? await OrarioSulTelefono.shared.stazioni(testo: testo, quante: 12) : []
        do {
            let trovate = try await ambiente.viaggiaTreno.cercaStazioni(testo: testo)
            if Task.isCancelled { return }
            risultati = SchedaPianifica.shared.stazioniTrovate(daViaggiaTreno: trovate, dalTelefono: dalTelefono)
        } catch {
            if Task.isCancelled { return }
            // Senza rete restano le stazioni dell'orario sul telefono.
            risultati = dalTelefono
            errore = dalTelefono.isEmpty
        }
        cercoStazioni = false
    }

    /// Non finisce fra gli indirizzi recenti: domani «La tua posizione» è un'altra.
    private func daQui() async {
        cercoVicina = true
        defer { cercoVicina = false }
        guard let tu = await PosizioneTelefono.shared.attuale() else {
            messaggio = t(.stimaNoPosizione)
            return
        }
        onScelta(Luogo.shared.stazione(nome: t(.tuaPosizione), latitudine: tu.lat, longitudine: tu.lon))
    }

    private func vicina() async {
        cercoVicina = true
        defer { cercoVicina = false }
        guard let tu = await PosizioneTelefono.shared.attuale() else {
            messaggio = t(.stimaNoPosizione)
            return
        }
        do {
            if let s = try await ambiente.viaggiaTreno.stazionePiuVicina(tu: tu) { onScelta(s) } else { messaggio = t(.nessunRisultato) }
        } catch {
            messaggio = t(.erroreRete)
        }
    }
}
