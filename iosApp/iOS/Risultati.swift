import Shared
import SwiftUI

/// Una soluzione come nella tavola iOS-Risultati: orari grandi, treni, binario, ritardo e l'avviso della coincidenza.
struct SchedaRisultatoVista: View {
    let r: RigaRisultato

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            if let e = r.entro { RigaEntro(e: e) }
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
            if let prima = r.prima { RigaStrada(testo: prima) }
            HStack(spacing: 8) {
                Text(r.treni).font(.subheadline).foregroundStyle(Binario.testo).lineLimit(1)
                Spacer(minLength: 4)
                if let binario = r.binario {
                    ChipBinario(numero: binario, prima: r.binarioPrima, confermato: r.statoBinario == .confermato)
                }
            }
            if let dopo = r.dopo { RigaStrada(testo: dopo) }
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

/// «L'ultimo comodo · arrivi 12 min prima», in cima alla scheda.
private struct RigaEntro: View {
    let e: EtichettaEntro

    var body: some View {
        let limite = e.comodita == .alLimite
        let colore = limite ? Binario.avviso : e.comodita == .ultimo ? Binario.verdeTesto : Binario.testo2
        HStack(alignment: .firstTextBaseline, spacing: 6) {
            Image(systemName: limite ? "exclamationmark.triangle.fill" : "clock").accessibilityHidden(true)
            (Text(e.titolo).fontWeight(.semibold) + Text(" · " + e.testo))
        }
        .font(.footnote)
        .foregroundStyle(colore)
        .padding(.bottom, 2)
    }
}

struct ContenutoRisultati: View {
    let aggiornato: String?
    @Binding var filtro: FiltroSoluzioni
    /// Con «Andata e ritorno», quale dei due si guarda (true = ritorno); nil = solo andata.
    var ritorno: Binding<Bool>?
    let righe: [RigaRisultato]
    var avviso: String?
    var caricamento = false
    var errore = false
    var finite = true
    /// Quante soluzioni sono arrivate, anche quelle che il filtro non mostra: chieste le altre, la rotellina riparte.
    var arrivate = 0
    /// «5 treni nascosti: l'abbonamento non vale…».
    var nascosti: String?
    var nota = t(.fonteLeFrecce)
    /// Che cosa dire se non c'è niente: con «Arrivo entro», che nessun treno arriva in tempo.
    var nessuna = t(.nessunaSoluzione)
    var onMostraTutti: () -> Void = {}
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
                if let ritorno { Selettore(voci: [VoceScelta(false, t(.andata)), VoceScelta(true, t(.ritorno))], scelta: ritorno) }
                Selettore(voci: Self.filtri, scelta: $filtro)
                if let aggiornato { Nota(testo: aggiornato) }
                if let avviso { Riquadro(titolo: avviso, tono: .avviso) }
                if let nascosti {
                    HStack(spacing: 8) {
                        Text(nascosti).font(.footnote).foregroundStyle(Binario.ok).frame(maxWidth: .infinity, alignment: .leading)
                        Button(t(.mostraTutti), action: onMostraTutti).font(.footnote.weight(.semibold)).tint(Binario.verdeTesto)
                    }
                    .padding(12)
                    .background(Binario.okSfondo, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                }
                if caricamento && righe.isEmpty {
                    StatoVuoto(caso: .attesa)
                } else if errore && righe.isEmpty {
                    StatoVuoto(caso: .errore(onRiprova))
                } else if righe.isEmpty, arrivate > 0, !finite {
                    // Il filtro non mostra niente, ma i treni dopo possono andare bene: si continua a cercare.
                    StatoVuoto(caso: .attesa).task(id: arrivate) { onAltre() }
                } else if righe.isEmpty {
                    StatoVuoto(caso: .testo(nessuna))
                }
                ForEach(righe, id: \.chiave) { r in
                    Button { onRiga(r.chiave) } label: { SchedaRisultatoVista(r: r) }
                        .buttonStyle(.plain)
                        // Un viaggio solo di metro e bus non ha un treno da mettere fra i preferiti.
                        .contextMenu {
                            if r.conTreno { Button { onPreferita(r.chiave) } label: {
                                Label(t(r.preferita ? .togliPreferiti : .aggiungiPreferiti), systemImage: r.preferita ? "heart.slash" : "heart")
                            } }
                        }
                        .accessibilityActions {
                            if r.conTreno { Button(t(r.preferita ? .togliPreferiti : .aggiungiPreferiti)) { onPreferita(r.chiave) } }
                        }
                }
                if !righe.isEmpty {
                    if !finite {
                        ProgressView().frame(maxWidth: .infinity).padding(.vertical, 12).task(id: arrivate) { onAltre() }
                    }
                    Nota(testo: nota)
                }
            }
            .padding(.horizontal, 16)
            .padding(.bottom, 24)
            .colonnaLeggibile()
        }
        .sfondoBinario()
    }
}

/// I risultati di un verso: l'andata e il ritorno tengono ciascuno i suoi.
@MainActor
final class RicercaVerso: ObservableObject {
    @Published var soluzioni: [SoluzioneViva] = []
    @Published var quando: Int64?
    @Published var caricamento = true
    @Published var errore = false
    @Published var finite = false
    /// Aumenta quando si chiede di aggiornare.
    @Published var giro = 0
    var cercata: String?
    var ricerca: RicercaSoluzioni?
}

/// I risultati collegati ai dati: lefrecce.it e l'orario sul telefono, con ritardi e statistiche.
struct VistaRisultati: View {
    @EnvironmentObject private var ambiente: Ambiente
    @ObservedObject var piano: PianoViaggio
    @StateObject private var andata = RicercaVerso()
    @StateObject private var ritorno = RicercaVerso()
    @State private var filtro: FiltroSoluzioni = .tutti
    @State private var tutti = false
    @State private var aperta: Soluzione?
    @State private var messaggio: String?

    var body: some View {
        let _ = ambiente.stato
        let verso = piano.verso
        let r = questa
        let mostrate = SceltaSoluzioni.shared.mostrate(soluzioni: r.soluzioni, dati: ambiente.dati, da: verso.da, a: verso.a, filtro: filtro, tutti: tutti, entro: verso.entro)
        let entroMs = verso.entro ? r.ricerca?.entroMs?.int64Value : nil
        let etichette = entroMs.map { ArrivoEntro.shared.etichette(soluzioni: mostrate, entroMs: $0) } ?? [:]
        ContenutoRisultati(
            aggiornato: r.quando == nil ? nil : r.ricerca?.aggiornati,
            filtro: $filtro,
            ritorno: piano.andataRitorno ? $piano.alRitorno : nil,
            righe: mostrate.map { v in
                let riga = SchedeRisultatiKt.rigaDa(v: v, preferita: SceltaSoluzioni.shared.preferita(s: v.soluzione, dati: ambiente.dati))
                riga.entro = etichette[riga.chiave]
                return riga
            },
            avviso: ambiente.dati.attiva(funzione: .salaBlu) || ambiente.dati.preferenzeViaggio.sedia ? t(.salaBluPromemoria) : nil,
            caricamento: r.caricamento, errore: r.errore, finite: r.finite, arrivate: r.soluzioni.count,
            nascosti: tutti ? nil : SceltaSoluzioni.shared.nascoste(soluzioni: r.soluzioni, dati: ambiente.dati, da: verso.da, a: verso.a),
            nota: SceltaSoluzioni.shared.nota(soluzioni: r.soluzioni, ricerca: r.ricerca),
            nessuna: entroMs.map { ArrivoEntro.shared.nessuna(entroMs: $0) } ?? t(.nessunaSoluzione), onMostraTutti: { tutti = true },
            onRiga: { chiave in aperta = trova(chiave) },
            onPreferita: { chiave in
                guard let s = trova(chiave) else { return }
                if !SceltaSoluzioni.shared.commutaPreferita(s: s, dati: ambiente.dati, da: verso.da, a: verso.a) { messaggio = t(.preferitiPieni) }
            },
            onAltre: { Task { await altre() } },
            onRiprova: { r.giro += 1 }
        )
        .refreshable { await cerca() }
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            TitoloBarra(titolo: titolo, sotto: verso.sotto(andataRitorno: piano.andataRitorno))
            ToolbarItemGroup(placement: .topBarTrailing) {
                stella
                menu
            }
        }
        .navigationDestination(item: $aperta) { s in
            if s.aTratti { VistaViaggio(soluzione: s, da: verso.da, a: verso.a) } else { VistaDettaglio(soluzione: s) }
        }
        .avvisino($messaggio)
        .task(id: chiave) {
            // Tornando dal dettaglio o dall'altro verso i risultati di poco fa vanno ancora bene (anche quelli caricati scorrendo).
            let r = questa
            if r.cercata == chiave, let quando = r.quando, adesso() - quando < 2 * 60_000, !r.soluzioni.isEmpty { return }
            await cerca()
        }
    }

    /// La ricerca del verso che si guarda.
    private var questa: RicercaVerso { piano.andataRitorno && piano.alRitorno ? ritorno : andata }

    private var chiave: String {
        let v = piano.verso
        let quando = "\(v.giorno) \(v.ora.map { "\($0.ora):\($0.minuto)" } ?? "")\(v.entro ? " entro" : "")"
        let via = v.via.map { " via \($0.dove.codice) \($0.minuti)" } ?? ""
        return "\(v.da?.codice ?? "")-\(v.a?.codice ?? "")-\(quando)\(via)-\(questa.giro)-\(piano.andataRitorno && piano.alRitorno)"
    }

    private var titolo: String {
        guard let da = piano.verso.da, let a = piano.verso.a else { return "" }
        return Luogo.shared.titolo(da: da, a: a)
    }

    /// La stella che salva la tratta, dove la nominano i testi. Una tratta è fra due stazioni: un indirizzo non si salva.
    @ViewBuilder
    private var stella: some View {
        if let da = piano.verso.da, let a = piano.verso.a, !Luogo.shared.vale(codice: da.codice), !Luogo.shared.vale(codice: a.codice) {
            let salvata = ambiente.dati.haTratta(da: da, a: a)
            Button {
                if salvata, let tr = ambiente.dati.tratte().first(where: { $0.da.codice == da.codice && $0.a.codice == a.codice }) {
                    ambiente.dati.togliTratta(id: tr.id)
                    messaggio = t(.trattaTolta)
                } else {
                    _ = ambiente.dati.aggiungiTratta(da: da, a: a)
                    messaggio = t(.trattaNeiTuoi)
                }
            } label: { Image(systemName: salvata ? "star.fill" : "star") }
            .accessibilityLabel(t(salvata ? .togliTratta : .salvaTratta))
        }
    }

    private var menu: some View {
        Menu {
            let soluzioni = questa.soluzioni
            Button { questa.giro += 1 } label: { Label(t(.aggiorna), systemImage: "arrow.clockwise") }
            if let da = piano.verso.da, let a = piano.verso.a {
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
        questa.soluzioni.first { SchedeRisultatiKt.chiaveSoluzione(s: $0.soluzione) == chiave }?.soluzione
    }

    private func cerca() async {
        let verso = piano.verso
        guard let da = verso.da, let a = verso.a else { return }
        let q = questa
        let r = q.ricerca ?? RicercaSoluzioni(leFrecce: ambiente.leFrecce, viaggiaTreno: ambiente.viaggiaTreno)
        q.ricerca = r
        let chiesta = chiave
        if q.cercata?.hasPrefix("\(da.codice)-\(a.codice)-") == false { q.soluzioni = [] }
        q.caricamento = true
        q.errore = false
        let partenza = verso.quandoMs()
        let riuscita: KotlinBoolean?
        if let via = verso.via {
            riuscita = try? await r.cercaVia(da: da, sosta: via, a: a, partenzaMs: partenza, statistiche: await ArchivioPuntualita.shared.carica())
        } else if verso.entro {
            riuscita = try? await r.cercaEntro(da: da, a: a, entroMs: partenza, statistiche: await ArchivioPuntualita.shared.carica())
        } else {
            let telefono = await OrarioSulTelefono.shared.soluzioni(da: da.codice, a: a.codice, partenzaMs: partenza)
            riuscita = try? await r.cerca(da: da, a: a, partenzaMs: partenza, dalTelefono: telefono, statistiche: await ArchivioPuntualita.shared.carica())
        }
        if Task.isCancelled { return }
        q.errore = riuscita?.boolValue != true
        if !q.errore {
            q.soluzioni = r.soluzioni
            q.quando = r.quandoMs?.int64Value
            q.finite = r.fine
            q.cercata = chiesta
        }
        q.caricamento = false
    }

    private func altre() async {
        let verso = piano.verso
        let q = questa
        guard let r = q.ricerca, let da = verso.da, let a = verso.a, let dopo = r.prossimaPartenzaMs, !q.finite, !q.caricamento else { return }
        q.caricamento = true
        defer { q.caricamento = false }
        let telefono = verso.via != nil ? [] : await OrarioSulTelefono.shared.soluzioni(da: da.codice, a: a.codice, partenzaMs: dopo.int64Value)
        try? await r.altre(dalTelefono: telefono, statistiche: await ArchivioPuntualita.shared.carica())
        q.soluzioni = r.soluzioni
        q.finite = r.fine
    }
}
