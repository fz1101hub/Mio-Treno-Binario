import Shared
import SwiftUI

/// Stato di un caricamento dalla rete.
enum Caricamento<T> {
    case inCorso
    case pronto(T, Int64)
    case errore
}

/// «Partenze» come nella tavola iOS-Partenze: la prossima corsa della tratta e le altre, senza rete.
struct ContenutoPartenze: View {
    let da: String?
    let a: String?
    let aggiornato: String?
    let prossima: CorsaPartenza?
    let altre: [CorsaPartenza]
    var caricamento = false
    var errore = false
    /// «Regionale 3214 soppresso»: con «Piano B» acceso, l'invito a vedere le alternative.
    var pianoB: String?
    /// «Treni | Bus e metro», se «Indirizzi e mezzi pubblici» è accesa.
    var bus: Binding<Bool>?
    /// «Adesso sulla linea 4 treni su 7 hanno più di 10 minuti di ritardo».
    var linea: StatoLinea?
    var onPianoB: () -> Void = {}
    var onCorsa: (String) -> Void = { _ in }
    var onPreferito: (String) -> Void = { _ in }
    var onSuccessivi: () -> Void = {}
    var onPrimoUltimo: () -> Void = {}
    var onMattino: () -> Void = {}
    var onRiprova: () -> Void = {}
    var onCercaTratta: () -> Void = {}

    var body: some View {
        Schermata(spazio: 10) {
            if let bus { SceltaPartenze(bus: bus) }
            if let da, let a {
                VStack(alignment: .leading, spacing: 2) {
                    Text("\(da) → \(a)").font(.callout).foregroundStyle(Binario.testo)
                    if let aggiornato { Text(aggiornato).font(.footnote).foregroundStyle(Binario.testo2) }
                }
                .padding(.horizontal, 4)
                if let linea { rigaLinea(linea) }
                if let prossima {
                    schedaProssima(prossima)
                } else if caricamento {
                    StatoVuoto(caso: .attesa)
                } else if errore {
                    StatoVuoto(caso: .errore(onRiprova))
                } else {
                    StatoVuoto(caso: .testo(t(.nessunTreno)))
                }
                if let pianoB { InvitoPianoB(testo: pianoB, azione: onPianoB) }
                if !altre.isEmpty {
                    TitoloSezione(testo: t(.altreCorse))
                    GruppoRighe {
                        ForEach(altre, id: \.chiave) { c in
                            Button { onCorsa(c.chiave) } label: { rigaCorsa(c) }
                                .buttonStyle(.plain)
                                .contextMenu { azionePreferito(c) }
                        }
                    }
                }
                Flusso {
                    if prossima != nil { Pillola(testo: t(.successivi), icona: "chevron.down", scelta: true, azione: onSuccessivi) }
                    Pillola(testo: t(.primoUltimo), icona: "sunrise", scelta: true, azione: onPrimoUltimo)
                    Pillola(testo: t(.ilMioMattino), icona: "sun.max", scelta: true, azione: onMattino)
                }
                .padding(.top, 4)
            } else {
                StatoVuoto(caso: .testo(t(.nessunaTratta)))
                PulsantePrimario(testo: t(.cercaUnaTratta), azione: onCercaTratta)
            }
        }
    }

    /// Com'è la linea adesso: un pallino del colore giusto e una frase.
    private func rigaLinea(_ l: StatoLinea) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 8) {
            Circle().fill(l.livello == .regolare ? Binario.ok : l.livello == .rallentata ? Binario.avviso : Binario.errore).frame(width: 8, height: 8).accessibilityHidden(true)
            Text(l.testo).font(.footnote).foregroundStyle(Binario.testo)
        }
        .padding(.horizontal, 4)
    }

    private func azionePreferito(_ c: CorsaPartenza) -> some View {
        Button { onPreferito(c.chiave) } label: {
            Label(t(c.preferito ? .togliPreferiti : .aggiungiPreferiti), systemImage: c.preferito ? "heart.slash" : "heart")
        }
    }

    private func schedaProssima(_ c: CorsaPartenza) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(t(.prossimaCorsa)).font(.footnote.weight(.semibold)).foregroundStyle(Binario.testo2)
            HStack(alignment: .bottom, spacing: 10) {
                VStack(alignment: .leading, spacing: 1) {
                    Text(c.ora).font(.system(size: 44, weight: .bold)).monospacedDigit().strikethrough(c.soppresso)
                        .foregroundStyle(Binario.testo).minimumScaleFactor(0.7).lineLimit(1)
                    Text(c.treno).font(.subheadline).foregroundStyle(Binario.testo)
                    Text(t(.perLuogo, c.destinazione)).font(.footnote).foregroundStyle(Binario.testo2)
                    // Non è confermato: in piccolo, con quante volte su quante.
                    if let solito = c.binarioSolito {
                        Text(solito.breve.prefix(1).uppercased() + solito.breve.dropFirst() + ", " + solito.conteggio).font(.footnote).foregroundStyle(Binario.testo2)
                    }
                }
                Spacer(minLength: 4)
                if let binario = c.binario {
                    quadro(t(.binarioParola), binario, .white, Binario.scuro, sotto: c.binarioPrima)
                }
                if c.soppresso || c.ritardo != nil {
                    let tono = Tono.ritardo(c.ritardo?.int32Value, soppresso: c.soppresso)
                    let minuti = c.ritardo?.int32Value ?? 0
                    quadro(
                        t(c.storico ? .voceDiSolito : .voceRitardo), c.soppresso ? "×" : TestoRitardo.shared.numero(minuti: minuti),
                        c.storico ? Binario.testo3 : tono.colore, c.storico ? Binario.riempimento : tono.sfondo
                    )
                }
            }
            if c.soppresso {
                Text(t(.soppresso)).font(.subheadline.weight(.semibold)).foregroundStyle(Binario.errore)
            } else if let parte = c.parteAlle {
                Text(parte.prefix(1).uppercased() + parte.dropFirst()).font(.subheadline.weight(.semibold)).foregroundStyle(Binario.avviso)
            }
            PulsantePrimario(testo: t(.dettagli)) { onCorsa(c.chiave) }
        }
        .padding(16)
        .scheda()
        .contextMenu { azionePreferito(c) }
    }

    /// «BINARIO 12», «RITARDO +5′»: il valore in un riquadro con la voce sopra.
    private func quadro(_ voce: String, _ valore: String, _ colore: Color, _ sfondo: Color, sotto: String? = nil) -> some View {
        VStack(spacing: 5) {
            Text(voce.uppercased()).font(.caption2.weight(.semibold)).foregroundStyle(Binario.testo2)
            VStack(spacing: 0) {
                Text(valore).font(.title2.weight(.bold)).lineLimit(1).minimumScaleFactor(0.6)
                if let sotto { Text(sotto).font(.caption2).strikethrough() }
            }
            .foregroundStyle(colore)
            .frame(minWidth: 56, minHeight: 54)
            .padding(.horizontal, 4)
            .background(sfondo, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        }
        .accessibilityElement(children: .combine)
    }

    private func rigaCorsa(_ c: CorsaPartenza) -> some View {
        HStack(spacing: 14) {
            Text(c.ora).font(.title3.weight(.semibold)).monospacedDigit().strikethrough(c.soppresso).foregroundStyle(Binario.testo)
                .frame(minWidth: 54, alignment: .leading)
            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 6) {
                    Text(c.treno).font(.subheadline).foregroundStyle(Binario.testo).lineLimit(1)
                    if c.preferito { Image(systemName: "heart.fill").font(.caption2).foregroundStyle(Binario.verdeTesto).accessibilityLabel(t(.schedaPreferiti)) }
                }
                if let binario = c.binario {
                    if let prima = c.binarioPrima {
                        Text(t(.binarioEra, binario, prima)).font(.footnote.weight(.semibold)).foregroundStyle(Binario.avviso)
                    } else {
                        Text(t(.binario, binario)).font(.footnote).foregroundStyle(Binario.testo2)
                    }
                } else if let solito = c.binarioSolito {
                    Text(solito.breve.prefix(1).uppercased() + solito.breve.dropFirst()).font(.footnote).foregroundStyle(Binario.testo2)
                }
                if c.ultimo { Text(t(.ultimoDiOggi).prefix(1) + t(.ultimoDiOggi).dropFirst().lowercased()).font(.footnote.weight(.semibold)).foregroundStyle(Binario.testo2) }
            }
            Spacer(minLength: 8)
            if c.soppresso || c.ritardo != nil {
                EtichettaMinuti.ritardo(c.ritardo?.int32Value, soppresso: c.soppresso, storico: c.storico)
            }
        }
        .padding(.horizontal, 16).padding(.vertical, 10)
        .frame(minHeight: 66)
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }
}

enum DestinazionePartenze: Hashable {
    case primoUltimo(String), mattino, stazione, avvisi, pianoB, fermata(FermataSalvata)
}

/// La scheda Partenze: i prossimi treni di una tratta salvata, nel verso del momento.
struct VistaPartenze: View {
    @EnvironmentObject private var ambiente: Ambiente
    @EnvironmentObject private var piano: PianoViaggio
    /// «Bus e metro» invece dei treni, il luogo cercato (nil: dove si è) e la ricerca aperta.
    @SceneStorage("partenze.bus") private var bus = false
    @State private var luogoFermate: Stazione?
    @State private var cercoFermata = false
    @Binding var tratta: String?
    @Binding var percorso: [DestinazionePartenze]
    @Binding var stazione: Stazione?
    /// Tenuti fuori: chi apre Partenze da un'altra scheda, da un widget o da una notifica riparte da capo.
    @Binding var girata: Bool
    @Binding var aperta: Soluzione?
    var onCercaTratta: () -> Void = {}
    @State private var quanti = 4
    @State private var giro = 0
    @State private var treni: [ProssimoTreno] = []
    @State private var diSolito: [KotlinInt: PuntualitaFermata] = [:]
    @State private var linea: StatoLinea?
    @State private var quando: Int64?
    @State private var caricamento = true
    @State private var errore = false
    @State private var messaggio: String?
    /// La tratta dei treni che si vedono, e il numero dell'ultimo caricamento: uno vecchio che finisce tardi non conta.
    @State private var caricata: String?
    @State private var caricataLinea: String?
    @State private var turno = 0

    private var tratte: [Tratta] { ambiente.dati.tratteDa(stato: ambiente.stato) }

    private var mostrata: Tratta? {
        guard let base = tratte.first(where: { $0.id == tratta }) ?? tratte.first else { return nil }
        let verso = base.versoDelMomento(adessoMs: adesso(), girare: ambiente.dati.ritornoDalle13)
        return girata ? verso.girata() : verso
    }

    private var conBus: Bool { ambiente.dati.attiva(funzione: .porta) }

    var body: some View {
        NavigationStack(path: $percorso) {
            Group {
                if conBus && bus {
                    VistaFermate(bus: $bus, luogo: $luogoFermate) { percorso.append(.fermata($0)) }
                } else {
                    treniDellaTratta
                }
            }
            .navigationTitle(t(.schedaPartenze))
            .toolbar {
                if conBus && bus {
                    ToolbarItem(placement: .topBarTrailing) {
                        Button { cercoFermata = true } label: { Image(systemName: "magnifyingglass") }.accessibilityLabel(t(.cercaFermata))
                    }
                } else if mostrata != nil {
                    ToolbarItem(placement: .topBarTrailing) { menuTratte }
                }
            }
            .navigationDestination(for: DestinazionePartenze.self) { d in
                switch d {
                case .primoUltimo(let id): VistaPrimoUltimo(trattaId: id)
                case .mattino: VistaMattino(trattaId: tratta)
                case .stazione: if let stazione { VistaTabellone(stazione: stazione) }
                case .avvisi: VistaAvvisi()
                case .pianoB: if let mostrata { VistaPianoB(tratta: mostrata) }
                case .fermata(let f):
                    VistaFermata(fermata: f) { da in
                        piano.da = da
                        onCercaTratta()
                    }
                }
            }
            .navigationDestination(item: $aperta) { s in
                if s.aTratti { VistaViaggio(soluzione: s, da: mostrata?.da, a: mostrata?.a) } else { VistaDettaglio(soluzione: s) }
            }
        }
        .sheet(isPresented: $cercoFermata) {
            NavigationStack {
                RicercaStazione(titolo: t(.cercaFermata), ancheOrario: true, indirizzi: true, onFermata: { f in
                    cercoFermata = false
                    percorso.append(.fermata(f))
                }) { s in
                    cercoFermata = false
                    // «La tua posizione»: le fermate vicine a te.
                    luogoFermate = s.nome == t(.tuaPosizione) ? nil : s
                }
                .toolbar { ToolbarItem(placement: .cancellationAction) { Button(t(.annulla)) { cercoFermata = false } } }
            }
        }
        .avvisino($messaggio)
        .mentreSiVede("\(mostrata?.id ?? "")-\(quanti)-\(giro)-\(conBus && bus)", ogni: 60) { if !(conBus && bus) { await carica() } }
        // La linea cambia più piano del prossimo treno: ogni quattro minuti.
        .mentreSiVede("linea-\(mostrata?.id ?? "")-\(giro)-\(conBus && bus)", ogni: 240) { if !(conBus && bus) { await caricaLinea() } }
    }

    private var treniDellaTratta: some View {
        let preferiti = Set(ambiente.dati.treniPreferitiDa(stato: ambiente.stato).map { KotlinInt(int: $0.numero) })
        let visti = Array(treni.prefix(quanti))
        return ContenutoPartenze(
            da: mostrata?.da.nomeBello, a: mostrata?.a.nomeBello,
            aggiornato: quando.map { SaluteFonti.shared.aggiornati(quandoMs: $0, breve: true) },
            prossima: visti.first.map { corsa($0, 0, preferiti) },
            altre: visti.dropFirst().enumerated().map { corsa($1, $0 + 1, preferiti) },
            caricamento: caricamento, errore: errore,
            pianoB: ambiente.dati.attiva(funzione: .pianoB) ? SchedaPianoB.shared.invito(treni: treni) : nil,
            bus: conBus ? $bus : nil,
            linea: caricataLinea == mostrata?.id ? linea : nil,
            onPianoB: { if mostrata != nil { percorso.append(.pianoB) } },
            onCorsa: { c in aperta = visti.first { LeTuePartenze.shared.chiave(t: $0) == c }?.soluzione },
            onPreferito: { c in if let p = visti.first(where: { LeTuePartenze.shared.chiave(t: $0) == c }) { commuta(p) } },
            onSuccessivi: { quanti += 4 },
            onPrimoUltimo: { if let id = mostrata?.id { percorso.append(.primoUltimo(id)) } },
            onMattino: { percorso.append(.mattino) },
            onRiprova: { giro += 1 },
            onCercaTratta: onCercaTratta
        )
        .refreshable { await carica() }
    }

    private var menuTratte: some View {
        Menu {
            Button { girata.toggle() } label: { Label(t(.cambiaDirezione), systemImage: "arrow.left.arrow.right") }
            Section(t(.leTueTratte)) {
                ForEach(tratte, id: \.id) { x in
                    Button { tratta = x.id; girata = false } label: {
                        if x.id == (tratta ?? tratte.first?.id) { Label(x.nomeBreve, systemImage: "checkmark") } else { Text(x.nomeBreve) }
                    }
                }
            }
            Button { percorso.append(.avvisi) } label: { Label(t(.avvisiScioperi), systemImage: "exclamationmark.triangle") }
        } label: {
            Text(t(.cambiaTratta)).font(.subheadline.weight(.semibold))
        }
    }

    private func corsa(_ p: ProssimoTreno, _ i: Int, _ preferiti: Set<KotlinInt>) -> CorsaPartenza {
        LeTuePartenze.shared.corsa(t: p, successivo: i + 1 < treni.count ? treni[i + 1] : nil, diSolito: diSolito, preferiti: preferiti)
    }

    private func commuta(_ p: ProssimoTreno) {
        guard let tr = mostrata else { return }
        if !SceltaSoluzioni.shared.commutaPrimo(s: p.soluzione, dati: ambiente.dati, da: tr.da, a: tr.a) { messaggio = t(.preferitiPieni) }
    }

    private func caricaLinea() async {
        guard let tr = mostrata else { return }
        let nuova = try? await LineaAdesso.shared.stato(viaggiaTreno: ambiente.viaggiaTreno, da: tr.da, a: tr.a, adessoMs: adesso())
        if Task.isCancelled { return }
        linea = nuova
        caricataLinea = tr.id
    }

    private func carica() async {
        guard let tr = mostrata else { return }
        turno += 1
        let mio = turno
        if caricata != tr.id {
            // Un'altra tratta: i treni di quella di prima non si mostrano nemmeno per un attimo.
            treni = []
            diSolito = [:]
            quando = nil
            caricata = tr.id
        }
        caricamento = true
        errore = false
        do {
            let trovati = try await ProssimiTreni.shared.cerca(
                leFrecce: ambiente.leFrecce, viaggiaTreno: ambiente.viaggiaTreno, tratta: tr, quanti: Int32(quanti + 1)
            )
            guard mio == turno else { return }
            treni = trovati
            quando = adesso()
            diSolito = LeTuePartenze.shared.diSolito(treni: trovati, tratta: tr, statistiche: await ArchivioPuntualita.shared.carica())
        } catch {
            if !Task.isCancelled, mio == turno { errore = true }
        }
        if mio == turno { caricamento = false }
    }
}
