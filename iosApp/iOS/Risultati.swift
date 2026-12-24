import Shared
import SwiftUI

/// Una soluzione come nella tavola iOS-Risultati: orari grandi, treni, binario, ritardo e l'avviso della coincidenza.
struct SchedaRisultatoVista: View {
    let r: RigaRisultato

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(alignment: .center, spacing: 8) {
                Text("\(r.parte) → \(r.arriva)").font(.title2.weight(.semibold)).monospacedDigit().foregroundStyle(Binario.testo)
                    .strikethrough(r.soppresso)
                if r.preferita {
                    Image(systemName: "heart.fill").font(.footnote).foregroundStyle(Binario.verdeTesto).accessibilityLabel(t(.schedaPreferiti))
                }
                Spacer(minLength: 4)
                if r.soppresso || r.ritardo != nil {
                    EtichettaMinuti.ritardo(r.ritardo?.int32Value, soppresso: r.soppresso, storico: r.storico)
                }
            }
            HStack(spacing: 8) {
                Text(r.treni).font(.subheadline).foregroundStyle(Binario.testo).lineLimit(1)
                Spacer(minLength: 4)
                if let binario = r.binario {
                    ChipBinario(numero: binario, prima: r.binarioPrima, confermato: r.statoBinario == .confermato)
                }
            }
            sotto.font(.footnote).foregroundStyle(Binario.testo2)
            if let avviso = r.avviso {
                Riquadro(
                    titolo: avviso.titolo,
                    testo: [avviso.sotto, avviso.storico ?? ""].filter { !$0.isEmpty }.joined(separator: ". "),
                    tono: avviso.stato == .persa ? .errore : .avviso
                )
                .padding(.top, 2)
            }
        }
        .padding(16)
        .scheda()
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }

    /// «5h 08m · 1 cambio a rischio · parte 18:02 · da 29 €».
    private var sotto: Text {
        let forte = r.statoCambi == .rischio || r.statoCambi == .persa
        let cambi = forte
            ? Text(r.cambi).fontWeight(.semibold).foregroundColor(r.statoCambi == .persa ? Binario.errore : Binario.avviso)
            : Text(r.cambi)
        var testo = Text(r.durata + " · ") + cambi
        for pezzo in [r.nota, r.prezzo].compactMap({ $0 }) { testo = testo + Text(" · " + pezzo) }
        return testo
    }
}

struct ContenutoRisultati: View {
    let aggiornato: String?
    @Binding var filtro: FiltroSoluzioni
    let righe: [RigaRisultato]
    var avviso: String?
    var caricamento = false
    var errore = false
    var finite = true
    var onRiga: (String) -> Void = { _ in }
    var onPreferita: (String) -> Void = { _ in }
    var onAltre: () -> Void = {}
    var onRiprova: () -> Void = {}

    /// Nel controllo segmentato di iPhone ci stanno quattro filtri, come nella tavola; «Più affidabili» è nel menu.
    static var filtri: [VoceScelta<FiltroSoluzioni>] {
        [
            VoceScelta(.tutti, t(.filtroTutti)), VoceScelta(.diretti, t(.filtroDiretti)),
            VoceScelta(.piuVeloci, t(.filtroVeloci)), VoceScelta(.menoCambi, t(.filtroCambi)),
        ]
    }

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 10) {
                Selettore(voci: Self.filtri, scelta: $filtro)
                if let aggiornato { Nota(testo: aggiornato) }
                if let avviso { Riquadro(titolo: avviso, tono: .avviso) }
                if caricamento && righe.isEmpty {
                    StatoVuoto(caso: .attesa)
                } else if errore && righe.isEmpty {
                    StatoVuoto(caso: .errore(onRiprova))
                } else if righe.isEmpty {
                    StatoVuoto(caso: .testo(t(.nessunaSoluzione)))
                }
                ForEach(righe, id: \.chiave) { r in
                    Button { onRiga(r.chiave) } label: { SchedaRisultatoVista(r: r) }
                        .buttonStyle(.plain)
                        .contextMenu {
                            Button { onPreferita(r.chiave) } label: {
                                Label(t(r.preferita ? .togliPreferiti : .aggiungiPreferiti), systemImage: r.preferita ? "heart.slash" : "heart")
                            }
                        }
                        .accessibilityAction(named: t(r.preferita ? .togliPreferiti : .aggiungiPreferiti)) { onPreferita(r.chiave) }
                }
                if !righe.isEmpty {
                    if !finite {
                        ProgressView().frame(maxWidth: .infinity).padding(.vertical, 12).onAppear(perform: onAltre)
                    }
                    Nota(testo: t(.fonteLeFrecce))
                }
            }
            .padding(.horizontal, 16)
            .padding(.bottom, 24)
            .colonnaLeggibile()
        }
        .sfondoBinario()
    }
}

/// I risultati collegati ai dati: lefrecce.it e l'orario sul telefono, con ritardi e statistiche.
struct VistaRisultati: View {
    @EnvironmentObject private var ambiente: Ambiente
    @ObservedObject var piano: PianoViaggio
    @State private var ricerca: RicercaSoluzioni?
    @State private var soluzioni: [SoluzioneViva] = []
    @State private var quando: Int64?
    @State private var filtro: FiltroSoluzioni = .tutti
    @State private var caricamento = true
    @State private var errore = false
    @State private var finite = false
    @State private var giro = 0
    @State private var cercata: String?
    @State private var aperta: Soluzione?
    @State private var messaggio: String?

    var body: some View {
        let _ = ambiente.stato
        let mostrate = SceltaSoluzioni.shared.mostrate(soluzioni: soluzioni, dati: ambiente.dati, da: piano.da, a: piano.a, filtro: filtro)
        ContenutoRisultati(
            aggiornato: quando.map { t(.tempoRealeBreve, oraMinuti($0)) },
            filtro: $filtro,
            righe: mostrate.map { SchedeRisultatiKt.rigaDa(v: $0, preferita: SceltaSoluzioni.shared.preferita(s: $0.soluzione, dati: ambiente.dati)) },
            avviso: ambiente.dati.attiva(funzione: .salaBlu) || ambiente.dati.preferenzeViaggio.sedia ? t(.salaBluPromemoria) : nil,
            caricamento: caricamento, errore: errore, finite: finite,
            onRiga: { chiave in aperta = trova(chiave) },
            onPreferita: { chiave in
                guard let s = trova(chiave) else { return }
                if !SceltaSoluzioni.shared.commutaPreferita(s: s, dati: ambiente.dati, da: piano.da, a: piano.a) { messaggio = t(.preferitiPieni) }
            },
            onAltre: { Task { await altre() } },
            onRiprova: { giro += 1 }
        )
        .refreshable { await cerca() }
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            TitoloBarra(titolo: titolo, sotto: piano.testoGiorno + (piano.ora == nil ? "" : " · " + piano.testoOra))
            ToolbarItemGroup(placement: .topBarTrailing) {
                Button { giro += 1 } label: { Image(systemName: "arrow.clockwise") }.accessibilityLabel(t(.aggiorna))
                menu
            }
        }
        .navigationDestination(item: $aperta) { s in
            if s.cambi > 0 { VistaViaggio(soluzione: s, da: piano.da, a: piano.a) } else { VistaDettaglio(soluzione: s) }
        }
        .avvisino($messaggio)
        .task(id: chiave) {
            // Tornando dal dettaglio i risultati di poco fa vanno ancora bene (anche quelli caricati scorrendo).
            if cercata == chiave, let quando, adesso() - quando < 2 * 60_000, !soluzioni.isEmpty { return }
            await cerca()
        }
    }

    private var chiave: String { "\(piano.da?.codice ?? "")-\(piano.a?.codice ?? "")-\(giro)" }

    private var titolo: String {
        guard let da = piano.da, let a = piano.a else { return "" }
        return NomiStazioni.shared.tratta(da: da.nomeBello, a: a.nomeBello)
    }

    private var menu: some View {
        Menu {
            if let da = piano.da, let a = piano.a {
                let salvata = ambiente.dati.haTratta(da: da, a: a)
                Button {
                    if salvata, let tr = ambiente.dati.tratte().first(where: { $0.da.codice == da.codice && $0.a.codice == a.codice }) {
                        ambiente.dati.togliTratta(id: tr.id)
                    } else {
                        _ = ambiente.dati.aggiungiTratta(da: da, a: a)
                    }
                } label: {
                    Label(t(salvata ? .togliTratta : .salvaTratta), systemImage: salvata ? "star.slash" : "star")
                }
                Button {
                    _ = ambiente.orari.salvaSoluzioni(da: da, a: a, soluzioni: soluzioni.map(\.soluzione), adessoMs: adesso())
                    messaggio = t(.orarioSalvato)
                } label: {
                    Label(t(.salvaOrario), systemImage: "square.and.arrow.down")
                }
                .disabled(soluzioni.isEmpty)
            }
            Button { piano.scambia() } label: { Label(t(.scambia), systemImage: "arrow.up.arrow.down") }
            Picker(t(.preferenze), selection: $filtro) {
                ForEach(ContenutoRisultati.filtri) { Text($0.nome).tag($0.id) }
                Text(t(.filtroAffidabili)).tag(FiltroSoluzioni.piuAffidabili)
            }
        } label: {
            Image(systemName: "ellipsis")
        }
        .accessibilityLabel(t(.altro))
    }

    private func trova(_ chiave: String) -> Soluzione? {
        soluzioni.first { SchedeRisultatiKt.chiaveSoluzione(s: $0.soluzione) == chiave }?.soluzione
    }

    private func cerca() async {
        guard let da = piano.da, let a = piano.a else { return }
        let r = ricerca ?? RicercaSoluzioni(leFrecce: ambiente.leFrecce, viaggiaTreno: ambiente.viaggiaTreno)
        ricerca = r
        let questa = chiave
        if cercata?.hasPrefix("\(da.codice)-\(a.codice)-") == false { soluzioni = [] }
        caricamento = true
        errore = false
        let partenza = piano.quandoMs()
        let telefono = await OrarioSulTelefono.shared.soluzioni(da: da.codice, a: a.codice, partenzaMs: partenza)
        let riuscita = try? await r.cerca(da: da, a: a, partenzaMs: partenza, dalTelefono: telefono, statistiche: await ArchivioPuntualita.shared.carica())
        if Task.isCancelled { return }
        errore = riuscita?.boolValue != true
        if !errore {
            soluzioni = r.soluzioni
            quando = r.quandoMs?.int64Value
            finite = r.fine
            cercata = questa
        }
        caricamento = false
    }

    private func altre() async {
        guard let r = ricerca, let da = piano.da, let a = piano.a, let dopo = r.prossimaPartenzaMs, !finite, !caricamento else { return }
        caricamento = true
        defer { caricamento = false }
        let telefono = await OrarioSulTelefono.shared.soluzioni(da: da.codice, a: a.codice, partenzaMs: dopo.int64Value)
        try? await r.altre(dalTelefono: telefono, statistiche: await ArchivioPuntualita.shared.carica())
        soluzioni = r.soluzioni
        finite = r.fine
    }
}
