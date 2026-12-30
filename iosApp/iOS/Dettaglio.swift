import EventKitUI
import Shared
import SwiftUI

/// La linea delle fermate: ora, pallino (pieno dove sali e scendi), nome e nota.
struct LineaFermate: View {
    let fermate: [TappaDettaglio]

    var body: some View {
        VStack(spacing: 0) {
            ForEach(Array(fermate.enumerated()), id: \.offset) { i, f in
                RigaLinea(
                    ora: f.ora, nome: f.nome, nota: f.nota, coloreNota: f.avviso ? Binario.avviso : Binario.testo2,
                    pieno: f.estremo, prima: i == 0, ultima: i == fermate.count - 1
                )
            }
        }
        .padding(16)
        .scheda()
    }
}

/// Una fermata con il pezzo di linea sotto.
struct RigaLinea: View {
    let ora: String
    let nome: String
    var nota = ""
    var coloreNota: Color = Binario.testo2
    var pieno = false
    var prima = false
    var ultima = false
    var passata = false
    var forte = false
    var coda: AnyView?

    var body: some View {
        let colore = passata ? Color(esadecimale: 0x8E8E93) : Binario.verdeTesto
        HStack(alignment: .top, spacing: 12) {
            Text(ora).font(.subheadline.weight(.semibold)).monospacedDigit()
                .foregroundStyle(passata ? Binario.testo2 : Binario.testo)
                .frame(minWidth: 46, alignment: .leading)
            VStack(spacing: 0) {
                Circle().strokeBorder(colore, lineWidth: pieno || passata ? 6 : 2.5).frame(width: 12, height: 12).padding(.top, 4)
                if !ultima { colore.frame(width: 2.5).frame(minHeight: nota.isEmpty ? 22 : 34) }
            }
            .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 2) {
                Text(nome).font(forte ? .subheadline.weight(.semibold) : .subheadline)
                    .foregroundStyle(passata ? Binario.testo2 : Binario.testo)
                if !nota.isEmpty { Text(nota).font(.footnote).foregroundStyle(coloreNota) }
            }
            .padding(.bottom, ultima ? 0 : 14)
            .frame(maxWidth: .infinity, alignment: .leading)
            if let coda { coda }
        }
        .fixedSize(horizontal: false, vertical: true)
        .accessibilityElement(children: .combine)
    }
}

/// Il dettaglio di una corsa come nella tavola iOS-Dettaglio, senza rete.
struct ContenutoDettaglio: View {
    let d: DatiDettaglio
    let tappa: Tappa
    @Binding var scheda: Int
    /// Un treno di un altro giorno: non si segue ancora, va nei viaggi in programma.
    var futuro = false
    /// «Siediti a destra», se si sa dove passa il treno, e dove salire per l'uscita.
    var posto: ConsiglioPosto?
    var uscita: ConsiglioUscita?
    var onFinestrino: () -> Void = {}
    var onMappe: () -> Void = {}
    var onSegui: () -> Void = {}
    var onSalva: () -> Void = {}

    var body: some View {
        Schermata(spazio: 12) {
            VStack(alignment: .leading, spacing: 10) {
                HStack(spacing: 8) {
                    etichetta
                    if let sotto = d.sottoRitardo { Text(sotto).font(.footnote).foregroundStyle(Binario.testo2).lineLimit(1).minimumScaleFactor(0.8) }
                }
                Text("\(NomiStazioni.shared.bello(nome: tappa.origine)) \(tappa.partenza) → \(NomiStazioni.shared.bello(nome: tappa.destinazione)) \(tappa.arrivo)")
                    .font(.title3.weight(.semibold)).foregroundStyle(Binario.testo)
                HStack(spacing: 8) {
                    Casella(etichetta: t(.durataParola), valore: d.durata)
                    Casella(etichetta: t(.binarioParola), valore: d.binario ?? "–")
                    if let ritardo = d.ritardo?.int32Value, ritardo > 0, !d.soppresso {
                        Casella(etichetta: t(.arrivoPrevistoParola), valore: oraMinuti(tappa.arrivoMs + Int64(ritardo) * 60_000), colore: Binario.avviso)
                    } else {
                        Casella(etichetta: t(.schedaArrivi), valore: tappa.arrivo)
                    }
                }
            }
            .padding(16)
            .scheda()
            Selettore(
                voci: [VoceScelta(0, t(.tabPanoramica)), VoceScelta(1, t(.fermate)), VoceScelta(2, t(.tabServizi))], scelta: $scheda
            )
            switch scheda {
            case 1: LineaFermate(fermate: d.fermate)
            case 2: servizi
            default: LineaFermate(fermate: d.panoramica)
            }
            if let posto { SchedaPosto(posto: posto, azione: onFinestrino) }
            if let uscita { SchedaUscita(consiglio: uscita) }
            GruppoRighe {
                Button(action: onMappe) {
                    RigaMenu(
                        titolo: t(.comeArrivo, d.stazionePartenza), sotto: t(Apri.googleMaps ? .comeArrivoSotto : .comeArrivoGoogle),
                        icona: ("mappin.and.ellipse", Binario.verde), esterno: true
                    )
                }
                .buttonStyle(.plain)
            }
            if d.affidabilita != nil || d.co2 != nil || d.binarioSolito != nil {
                Nota(testo: [
                    d.binarioSolito.map { t(.binarioParola) + ": " + $0 }, d.affidabilita.map { t(.affidabilitaEtichetta) + " " + $0 }, d.co2.map { t(.co2Etichetta) + " " + $0 },
                ].compactMap { $0 }.map { $0 + "." }.joined(separator: " "))
            }
            PulsantePrimario(testo: t(d.seguito ? .smettiDiSeguire : futuro ? .agendaMetti : .seguiViaggio), azione: onSegui)
            PulsanteSecondario(testo: t(.salvaOrario), azione: onSalva)
        }
    }

    private var etichetta: some View {
        let ritardo = d.ritardo?.int32Value
        let testo = d.soppresso ? t(.soppresso)
            : ritardo == nil ? t(.ritardoSconosciuto)
            : TestoRitardo.shared.inMinuti(minuti: ritardo ?? 0)
        return EtichettaMinuti(testo: testo, tono: Tono.ritardo(ritardo, soppresso: d.soppresso))
    }

    private var servizi: some View {
        VStack(alignment: .leading, spacing: 10) {
            if d.servizi.isEmpty {
                Text(t(.serviziSconosciuti)).font(.subheadline).foregroundStyle(Binario.testo2)
            }
            ForEach(d.servizi, id: \.self) { s in
                Label { Text(t(s.testo)).font(.subheadline) } icon: { Image(systemName: Self.icona(s)).foregroundStyle(Binario.verdeTesto) }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
        .scheda()
    }

    private static func icona(_ s: Servizio) -> String {
        switch s {
        case .wifi: "wifi"
        case .bar: "cup.and.saucer"
        case .sedia: "figure.roll"
        case .prese: "powerplug"
        default: "bicycle"
        }
    }
}

/// Il dettaglio collegato ai dati: andamento, statistiche, CO₂, Segui, calendario e condivisione.
struct VistaDettaglio: View {
    @EnvironmentObject private var ambiente: Ambiente
    let soluzione: Soluzione
    @State private var dati: DettaglioScaricato?
    @State private var scheda = 0
    @State private var richiesta: RichiestaSegui?
    @State private var messaggio: String?
    @State private var evento = false
    @State private var finestrino: FinestrinoPronto?
    @State private var alFinestrino = false

    var body: some View {
        if let tappa = soluzione.tratte.first {
            let a = dati?.andamento
            let futuro = Agenda.shared.futuro(partenzaMs: tappa.partenzaMs, adessoMs: adesso())
            // Si segue solo la corsa di quel giorno: quella di oggi non è il treno di domani mattina.
            let giusta = dati?.daSeguire
            let seguito = !futuro && Seguiti.questo(giusta, ambiente)
            let vista = finestrino.map { SchedaFinestrino.shared.pagina(f: $0, t: tappa, dati: ambiente.dati) }
            ContenutoDettaglio(
                d: SchedaDettaglioKt.datiDettaglio(
                    tappa: tappa, andamento: a, quandoMs: dati?.quandoMs ?? adesso(), affidabilita: dati?.affidabilita, co2: dati?.co2, seguito: seguito,
                    solito: dati?.binarioSolito
                ),
                tappa: tappa, scheda: $scheda, futuro: futuro, posto: vista?.posto, uscita: vista?.uscita, onFinestrino: { alFinestrino = true },
                onMappe: { Apri.percorso(verso: NomiStazioni.shared.bello(nome: tappa.origine)) },
                onSegui: {
                    if futuro {
                        messaggio = t(Agenda.shared.aggiungi(dati: ambiente.dati, s: soluzione, adessoMs: adesso()) ? .agendaAggiunto : .trenoNonTrovato)
                    } else if seguito {
                        GestoreSegui.shared.smetti(ambiente: ambiente)
                    } else if let giusta {
                        richiesta = RichiestaSegui.companion.perTappa(tappa: tappa, a: giusta)
                    } else {
                        // La notte ViaggiaTreno non ha ancora i treni della mattina: intanto va nei viaggi in programma.
                        let fatto = tappa.partenzaMs > adesso() && Agenda.shared.aggiungi(dati: ambiente.dati, s: soluzione, adessoMs: adesso())
                        messaggio = t(fatto ? .seguiNonAncora : .trenoNonTrovato)
                    }
                },
                onSalva: {
                    if let a {
                        _ = ambiente.orari.salvaCorsa(andamento: a, adessoMs: adesso())
                        messaggio = t(.orarioSalvato)
                    } else {
                        messaggio = t(.trenoNonTrovato)
                    }
                }
            )
            .refreshable { await carica(tappa) }
            .navigationTitle(titolo(tappa))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItemGroup(placement: .topBarTrailing) {
                    ShareLink(item: DettaglioCorsa.shared.testoCondivisione(tappa: tappa, andamento: a)) { Image(systemName: "square.and.arrow.up") }
                        .accessibilityLabel(t(.condividi))
                    Menu {
                        Button { evento = true } label: { Label(t(.aggiungiCalendario), systemImage: "calendar.badge.plus") }
                        if let numero = tappa.numero {
                            NavigationLink { VistaTrenoNumero(numero: numero.int32Value) } label: { Label(t(.statoTreno), systemImage: "tram") }
                        }
                    } label: { Image(systemName: "ellipsis") }
                    .accessibilityLabel(t(.altro))
                }
            }
            .sheet(item: $richiesta) { r in FoglioSegui(richiesta: r) }
            .sheet(isPresented: $evento) { NuovoEvento(tappa: tappa).ignoresSafeArea() }
            .navigationDestination(isPresented: $alFinestrino) { if let vista { VistaFinestrino(p: vista) } }
            .task(id: "\(a?.ritardo ?? 0)-\(a?.fermate.count ?? 0)") {
                if let f = try? await SchedaFinestrino.shared.perTappa(t: tappa, a: a) { finestrino = f }
            }
            .avvisino($messaggio)
            .mentreSiVede(soluzione.partenzaMs, ogni: futuro ? nil : 60) { await carica(tappa) }
        }
    }

    private func titolo(_ tappa: Tappa) -> String {
        let nome = tappa.categoria.isEmpty ? tappa.sigla : tappa.categoria
        return tappa.numero.map { "\(nome) \($0)" } ?? nome
    }

    private func carica(_ tappa: Tappa) async {
        let statistiche = await ArchivioPuntualita.shared.carica()
        // Senza rete resta l'ultimo dato, con la sua ora.
        if let d = try? await DettaglioCorsa.shared.scarica(viaggiaTreno: ambiente.viaggiaTreno, statistiche: statistiche, tappa: tappa),
           d.andamento != nil || dati?.andamento == nil { dati = d }
    }
}

extension RichiestaSegui: @retroactive Identifiable {
    public var id: String { "\(andamento.numero)-\(andamento.dataPartenzaMs)" }
}

/// Il foglio di Calendario già compilato: l'evento lo salvi tu, l'app non legge il calendario.
struct NuovoEvento: UIViewControllerRepresentable {
    let tappa: Tappa
    @Environment(\.dismiss) private var chiudi

    func makeCoordinator() -> Delegato { Delegato { chiudi() } }

    func makeUIViewController(context: Context) -> EKEventEditViewController {
        let archivio = EKEventStore()
        let evento = EKEvent(eventStore: archivio)
        evento.title = DettaglioCorsa.shared.titoloEvento(tappa: tappa)
        evento.startDate = Date(timeIntervalSince1970: Double(tappa.partenzaMs) / 1000)
        evento.endDate = Date(timeIntervalSince1970: Double(tappa.arrivoMs) / 1000)
        evento.location = NomiStazioni.shared.bello(nome: tappa.origine)
        let vista = EKEventEditViewController()
        vista.eventStore = archivio
        vista.event = evento
        vista.editViewDelegate = context.coordinator
        return vista
    }

    func updateUIViewController(_ vista: EKEventEditViewController, context: Context) {}

    final class Delegato: NSObject, EKEventEditViewDelegate {
        private let fine: () -> Void
        init(_ fine: @escaping () -> Void) { self.fine = fine }

        func eventEditViewController(_ controller: EKEventEditViewController, didCompleteWith action: EKEventEditViewAction) { fine() }
    }
}

/// Un viaggio con cambio: ogni treno con i suoi orari, i cambi in mezzo con l'alternativa se la coincidenza non regge.
struct ContenutoViaggio: View {
    let scheda: SchedaViaggio
    var futuro = false
    /// Un mezzo in ritardo fa rischiare il treno: le due strade.
    var rischio: RischioVista?
    var onCambiaStrada: () -> Void = {}
    var onAspetta: () -> Void = {}
    var onSeLaPerdi: (Int) -> Void = { _ in }
    /// Dove sedersi in ogni treno; nil dove non si sa.
    var posti: [ConsiglioPosto?] = []
    var onFinestrino: (Int) -> Void = { _ in }
    var onPoi: () -> Void = {}
    var onSegui: () -> Void = {}
    var onSalva: () -> Void = {}

    var body: some View {
        Schermata(spazio: 10) {
            VStack(alignment: .leading, spacing: 4) {
                Text(scheda.titolo).font(.title3.weight(.semibold)).foregroundStyle(Binario.testo)
                Text(scheda.sottotitolo).font(.footnote).foregroundStyle(Binario.testo2)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(16)
            .scheda()
            // Con un'altra strada da scegliere il resto non serve: si rivede dopo la scelta.
            if rischio?.pulsante == nil, let strada = scheda.urbano, !strada.prima.isEmpty { StradaVista(righe: strada.prima) }
            if let rischio { RischioTreno(rischio: rischio, onCambia: onCambiaStrada, onAspetta: onAspetta) { treni } } else { treni }
            if rischio?.pulsante == nil { dopoITreni }
        }
    }

    @ViewBuilder
    private var dopoITreni: some View {
        if let strada = scheda.urbano {
            if !strada.dopo.isEmpty { StradaVista(righe: strada.dopo) }
            if let nota = strada.nota { Nota(testo: nota + ".") }
        }
        // Se la strada dopo il treno c'è già, le mappe non servono; senza treni non c'è niente da seguire.
        if !scheda.tratti.isEmpty {
            if scheda.urbano?.dopo.isEmpty != false {
                GruppoRighe {
                    Button(action: onPoi) {
                        RigaMenu(titolo: t(.poiFinoDestinazione), sotto: t(Apri.googleMaps ? .comeArrivoSotto : .comeArrivoGoogle), icona: ("mappin.and.ellipse", Binario.verde), esterno: true)
                    }
                    .buttonStyle(.plain)
                }
            }
            PulsantePrimario(testo: t(futuro ? .agendaMetti : .seguiViaggio), azione: onSegui)
        }
        PulsanteSecondario(testo: t(.salvaOrario), azione: onSalva)
    }

    private var treni: some View {
        ForEach(Array(scheda.tratti.enumerated()), id: \.offset) { i, tratto in
            if i > 0, i - 1 < scheda.cambi.count { cambio(i - 1, scheda.cambi[i - 1]) }
            TrattoVista(tratto: tratto)
            if i < posti.count, let posto = posti[i] { SchedaPosto(posto: posto) { onFinestrino(i) } }
        }
    }

    private func cambio(_ i: Int, _ c: CambioViaggio) -> some View {
        let tono: Tono = c.fascia.stato == .persa ? .errore : c.fascia.stato == .rischio ? .avviso : .ok
        return VStack(alignment: .leading, spacing: 8) {
            Riquadro(titolo: c.fascia.titolo, testo: [c.fascia.sotto, c.fascia.storico ?? ""].filter { !$0.isEmpty }.joined(separator: ". "), tono: c.fascia.stato == .orario ? .neutro : tono)
            if let alternativa = c.seLaPerdi {
                Button { onSeLaPerdi(i) } label: {
                    HStack {
                        Text(alternativa).font(.subheadline.weight(.semibold)).foregroundStyle(Binario.verdeTesto).multilineTextAlignment(.leading)
                        Spacer(minLength: 8)
                        Freccia()
                    }
                    .padding(.horizontal, 12)
                }
                .buttonStyle(.plain)
            }
        }
    }
}

/// Un treno del viaggio: nome, ritardo, partenza e arrivo con i binari.
struct TrattoVista: View {
    let tratto: TrattoScheda

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text(tratto.treno).font(.body.weight(.semibold)).foregroundStyle(Binario.testo)
                if tratto.bici { Image(systemName: "bicycle").font(.footnote).foregroundStyle(Binario.testo2).accessibilityHidden(true) }
                Spacer(minLength: 8)
                if tratto.soppresso || tratto.ritardo != nil {
                    EtichettaMinuti.ritardo(tratto.ritardo?.int32Value, soppresso: tratto.soppresso, storico: tratto.storico)
                }
            }
            riga(tratto.parte, tratto.da, tratto.binarioDa, tratto.binarioDaPrima, tratto.statoBinarioDa == .confermato)
            riga(tratto.arriva, tratto.a, tratto.binarioA, nil, false)
            if let nota = tratto.nota { Text(nota).font(.footnote).foregroundStyle(Binario.testo2) }
        }
        .padding(16)
        .scheda()
        .accessibilityElement(children: .combine)
    }

    private func riga(_ ora: String, _ nome: String, _ binario: String?, _ prima: String?, _ confermato: Bool) -> some View {
        HStack(spacing: 10) {
            Text(ora).font(.subheadline.weight(.semibold)).monospacedDigit().frame(minWidth: 46, alignment: .leading)
            Text(nome).font(.subheadline).lineLimit(1)
            Spacer(minLength: 8)
            if let binario { ChipBinario(numero: binario, prima: prima, confermato: confermato) }
        }
        .foregroundStyle(Binario.testo)
    }
}

struct VistaViaggio: View {
    @EnvironmentObject private var ambiente: Ambiente
    let soluzione: Soluzione
    let da: Stazione?
    let a: Stazione?
    /// Presa un'altra strada fino alla stazione, il viaggio è quello; un mezzo che si vuole aspettare non si ripropone.
    @State private var cambiata: Soluzione?
    @State private var aspettata: Int32?
    @State private var dati: ViaggioScaricato?
    @State private var richiesta: RichiestaSegui?
    @State private var alternativa: Soluzione?
    @State private var messaggio: String?
    @State private var viste: [PaginaFinestrino?] = []
    @State private var finestrino: Int?

    private var viaggio: Soluzione { cambiata ?? soluzione }

    var body: some View {
        let viva = dati?.viva ?? ViaggioConCambio.shared.soloOrario(s: viaggio)
        let futuro = Agenda.shared.futuro(partenzaMs: viaggio.partenzaMs, adessoMs: adesso())
        ContenutoViaggio(
            scheda: ViaggioConCambio.shared.scheda(
                v: viva, alternative: dati?.alternative ?? [:], co2: dati?.co2, bici: ambiente.dati.preferenzeViaggio.bici, adessoMs: adesso()
            ),
            futuro: futuro,
            rischio: dati?.rischio.flatMap { r in r.mezzo.corsa?.partenza == aspettata ? nil : SchedaUrbana.shared.rischio(r: r) },
            onCambiaStrada: {
                guard let altra = dati?.rischio?.altra else { return }
                cambiata = ViaggioConCambio.shared.conStrada(s: viaggio, altra: altra)
                dati = nil
            },
            onAspetta: { aspettata = dati?.rischio?.mezzo.corsa?.partenza },
            onSeLaPerdi: { i in alternativa = dati?.alternative[KotlinInt(int: Int32(i))] },
            posti: viste.map { $0?.posto }, onFinestrino: { finestrino = $0 },
            onPoi: { Apri.percorso(verso: NomiStazioni.shared.bello(nome: viaggio.destinazione), partendo: true) },
            onSegui: {
                if futuro {
                    messaggio = t(Agenda.shared.aggiungi(dati: ambiente.dati, s: viaggio, adessoMs: adesso()) ? .agendaAggiunto : .trenoNonTrovato)
                } else if let primo = dati?.andamenti.first as? Andamento {
                    richiesta = ViaggioConCambio.shared.richiesta(v: viva, primo: primo)
                } else {
                    messaggio = t(.trenoNonTrovato)
                }
            },
            onSalva: {
                _ = ambiente.orari.salvaViaggio(v: viva, adessoMs: adesso())
                messaggio = t(.orarioSalvato)
            }
        )
        .refreshable { await carica() }
        .navigationTitle(t(viaggio.prima.isEmpty && viaggio.dopo.isEmpty ? .viaggioConCambio : .viaggioPorta))
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                ShareLink(item: ViaggioConCambio.shared.testoCondivisione(s: viaggio)) { Image(systemName: "square.and.arrow.up") }
                    .accessibilityLabel(t(.condividi))
            }
        }
        .navigationDestination(item: $alternativa) { s in
            if s.aTratti { VistaViaggio(soluzione: s, da: da, a: a) } else { VistaDettaglio(soluzione: s) }
        }
        .navigationDestination(item: $finestrino) { i in if i < viste.count, let p = viste[i] { VistaFinestrino(p: p) } }
        .task(id: "\(viaggio.partenzaMs)-\(dati?.andamenti.map { ($0 as? Andamento)?.ritardo ?? -99 } ?? [])") { await guardaFuori() }
        .sheet(item: $richiesta) { r in FoglioSegui(richiesta: r) }
        .avvisino($messaggio)
        .mentreSiVede("\(viaggio.partenzaMs)-\(cambiata != nil)", ogni: futuro ? nil : 60) { await carica() }
    }

    /// Dove sedersi in ogni treno, con i ritardi di adesso.
    private func guardaFuori() async {
        let treni = viaggio.tratte
        let andamenti = dati?.andamenti.map { $0 as? Andamento } ?? []
        var nuove: [PaginaFinestrino?] = []
        for (i, tappa) in treni.enumerated() {
            let f = try? await SchedaFinestrino.shared.perTappa(t: tappa, a: i < andamenti.count ? andamenti[i] : nil)
            nuove.append(f.map { SchedaFinestrino.shared.pagina(f: $0, t: tappa, dati: ambiente.dati) })
        }
        if !Task.isCancelled { viste = nuove }
    }

    private func carica() async {
        let statistiche = await ArchivioPuntualita.shared.carica()
        if let d = try? await ViaggioConCambio.shared.scarica(
            leFrecce: ambiente.leFrecce, viaggiaTreno: ambiente.viaggiaTreno, statistiche: statistiche, s: viaggio
        ) { dati = d }
    }
}
