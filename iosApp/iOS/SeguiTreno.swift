import CoreLocation
import Shared
import SwiftUI
import UserNotifications

/// Il foglio «Segui il treno» (tavola iOS-Segui), senza rete.
struct ContenutoSegui: View {
    let titolo: String
    let sottotitolo: String
    let opzioni: [OpzioneVista]
    @Binding var anticipo: Int32
    var onCambia: (Int, Bool) -> Void = { _, _ in }
    var onAnteprima: () -> Void = {}
    var onFatto: () -> Void = {}

    var body: some View {
        VStack(spacing: 0) {
            HStack(alignment: .center) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(titolo).font(.title3.weight(.bold)).foregroundStyle(Binario.testo).accessibilityAddTraits(.isHeader)
                    Text(sottotitolo).font(.footnote).foregroundStyle(Binario.testo2)
                }
                Spacer(minLength: 12)
                Button(action: onFatto) {
                    Image(systemName: "checkmark").font(.body.weight(.bold)).foregroundStyle(.white)
                        .inScatola().frame(width: 44, height: 44).background(Binario.verde, in: Circle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(t(.fatto))
            }
            .padding(.horizontal, 16).padding(.top, 22).padding(.bottom, 12)
            Schermata(spazio: 10) {
                GruppoRighe {
                    ForEach(Array(opzioni.enumerated()), id: \.offset) { i, o in
                        VStack(spacing: 0) {
                            RigaInterruttore(titolo: o.titolo, sotto: o.sotto, acceso: Binding(get: { o.acceso }, set: { onCambia(i, $0) }))
                            // «Quando sta arrivando a»: quanto prima.
                            if i == 1, o.acceso {
                                Selettore(
                                    voci: [5, 10, 15].map { VoceScelta(Int32($0), t(.minutiPrima, String($0))) }, scelta: $anticipo
                                )
                                .padding(.horizontal, 16).padding(.bottom, 12)
                                .accessibilityLabel(t(.quantoPrima))
                            }
                        }
                    }
                }
                Nota(testo: t(.seguiNotaIphone))
                PulsanteSecondario(testo: t(.anteprimaViaggio), azione: onAnteprima)
            }
        }
        .sfondoBinario()
    }
}

struct FoglioSegui: View {
    @EnvironmentObject private var ambiente: Ambiente
    @Environment(\.dismiss) private var chiudi
    let richiesta: RichiestaSegui
    @State private var opzioni: OpzioniSegui
    @State private var anticipo: Int32 = 10
    @State private var piedi: Int32?
    @State private var anteprima = false

    init(richiesta: RichiestaSegui) {
        self.richiesta = richiesta
        _opzioni = State(initialValue: richiesta.opzioniIniziali())
    }

    private static let scelte: [Opzione] = [.partenza, .arrivo, .uscire, .binario, .ritardo, .coincidenza, .sveglia, .evidenza]

    var body: some View {
        let minuti = piedi.map { KotlinInt(int: $0) }
        ContenutoSegui(
            titolo: richiesta.titolo, sottotitolo: richiesta.sottotitolo,
            opzioni: SchedaSeguiKt.opzioniVista(r: richiesta, o: opzioni, minutiAPiedi: minuti, iphone: true), anticipo: $anticipo,
            onCambia: { i, acceso in
                opzioni = opzioni.con(quale: Self.scelte[i], acceso: acceso)
                if Self.scelte[i] == .uscire, acceso, piedi == nil { Task { await contaPiedi(chiedi: true) } }
            },
            onAnteprima: { anteprima = true },
            onFatto: { Task { await avvia() } }
        )
        .safeAreaInset(edge: .top) { RiquadroNotificheSpente().padding(.horizontal, 16).padding(.top, 20) }
        .presentationDragIndicator(.visible)
        .presentationCornerRadius(28)
        .sheet(isPresented: $anteprima) {
            NavigationStack {
                VistaInViaggio(anteprima: treno)
                    .toolbar { ToolbarItem(placement: .cancellationAction) { Button(t(.chiudi)) { anteprima = false } } }
            }
        }
        .task { await contaPiedi(chiedi: false) }
    }

    private var treno: TrenoSeguito { richiesta.treno(opzioni: opzioni, anticipo: anticipo, piedi: piedi.map { KotlinInt(int: $0) }) }

    /// I minuti a piedi fino a dove sali; il permesso si chiede solo quando accendi «Quando devo uscire».
    private func contaPiedi(chiedi: Bool) async {
        let stato = CLLocationManager().authorizationStatus
        guard chiedi || stato == .authorizedWhenInUse || stato == .authorizedAlways else { return }
        guard let tu = await PosizioneTelefono.shared.attuale(precisa: true),
              let codice = richiesta.sali ?? richiesta.andamento.fermate.first?.codice,
              let stazione = try? await ambiente.viaggiaTreno.posizioneStazione(codice: codice)
        else { return }
        // Da un'altra città i minuti a piedi non dicono niente.
        piedi = Assistente.companion.minutiUtili(tu: tu, stazione: stazione, metriAlMinuto: ambiente.dati.preferenzeViaggio.passo.metriAlMinuto)?.int32Value
    }

    private func avvia() async {
        _ = try? await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound, .badge, .timeSensitive])
        if opzioni.sveglia { await SvegliaFermata.chiediPermesso() }
        GestoreSegui.shared.segui(treno, ambiente: ambiente)
        chiudi()
    }
}

/// «In viaggio» come nella tavola: quante fermate mancano, ritardo, stima, sveglia e le prossime fermate.
struct ContenutoInViaggio: View {
    let v: StatoViaggio
    let stima: TestoStima
    @Binding var stimaAccesa: Bool
    @Binding var sveglia: Bool
    /// «Regionale 3214 soppresso»: con «Piano B» acceso, l'invito a vedere le alternative.
    var pianoB: String?
    var onPianoB: () -> Void = {}
    /// Il treno è in ritardo: il messaggio già pronto per chi aspetta.
    var messaggio: String?

    var body: some View {
        Schermata(spazio: 12) {
            SchedaScura {
                HStack(alignment: .top, spacing: 12) {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(v.treno).font(.footnote).foregroundStyle(Binario.scuroTesto2)
                        Text(v.titolo).font(.title2.weight(.bold))
                        if let arrivo = v.arrivo { Text(arrivo).font(.subheadline).foregroundStyle(Binario.scuroTesto2) }
                        if let prossima = v.prossima {
                            Text(t(.prossimaFermataTitolo)).font(.footnote).foregroundStyle(Binario.scuroTesto2).padding(.top, 6)
                            testoProssima(prossima).font(.callout.weight(.semibold))
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    pillola
                }
            }
            if let pianoB { InvitoPianoB(testo: pianoB, azione: onPianoB) }
            if let messaggio {
                ShareLink(item: messaggio) {
                    Label(t(.avvisaChiAspetta), systemImage: "paperplane").font(.body.weight(.semibold)).foregroundStyle(Binario.verdeTesto)
                        .frame(maxWidth: .infinity, minHeight: 50).background(Binario.scheda, in: Capsule())
                }
                .buttonStyle(.plain)
            }
            if !v.concluso {
                GruppoRighe {
                    RigaInterruttore(titolo: stima.titolo, sotto: stima.sotto, acceso: $stimaAccesa)
                    RigaInterruttore(titolo: t(.svegliaPrimaDi, v.scendi), sotto: t(.svegliaPrimaSotto), acceso: $sveglia)
                }
            }
            if !v.fermate.isEmpty {
                VStack(spacing: 0) {
                    ForEach(Array(v.fermate.enumerated()), id: \.offset) { i, f in
                        RigaLinea(
                            ora: f.ora, nome: f.nome, pieno: f.tipo == .prossima || f.tipo == .tua, prima: i == 0, ultima: i == v.fermate.count - 1,
                            passata: f.tipo == .passata, forte: f.tipo == .prossima || f.tipo == .tua, coda: coda(f.tipo)
                        )
                    }
                }
                .padding(16)
                .scheda()
            }
            VStack(alignment: .leading, spacing: 2) {
                Text(t(.liveActivity)).font(.callout.weight(.semibold)).foregroundStyle(Binario.testo)
                Text(t(.liveActivityNota)).font(.footnote).foregroundStyle(Binario.testo2)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(16)
            .scheda()
        }
    }

    private func testoProssima(_ nome: String) -> Text {
        let programmata = v.prossimaProgrammata ?? ""
        guard let prevista = v.prossimaPrevista, prevista != programmata else { return Text(t(.luogoAlle, nome, programmata)) }
        return Text(t(.luogoAlle, nome, prevista) + " ") + Text(programmata).strikethrough().fontWeight(.regular).foregroundColor(Binario.scuroTesto2)
    }

    private var pillola: some View {
        let tono = Tono.ritardo(v.ritardo, soppresso: v.soppresso)
        let testo = v.soppresso ? t(.soppresso) : (v.ritardo > 0 ? "+\(v.ritardo)′" : "0′")
        return VStack(spacing: 2) {
            if !v.soppresso { Text(t(.voceRitardo)).font(.caption2.weight(.bold)) }
            Text(testo).font(v.soppresso ? .footnote.weight(.bold) : .title2.weight(.bold)).lineLimit(1).minimumScaleFactor(0.6)
            if !v.soppresso { Text(t(.ufficiale)).font(.caption2) }
        }
        .foregroundStyle(tono.colore)
        .frame(width: 84)
        .frame(maxHeight: .infinity)
        .padding(.vertical, 8)
        .background(tono.sfondo, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .accessibilityElement(children: .combine)
    }

    private func coda(_ tipo: TipoFermataViaggio) -> AnyView? {
        switch tipo {
        case .prossima: AnyView(Text(t(.etichettaProssima)).font(.footnote.weight(.bold)).foregroundStyle(Binario.avviso))
        case .tua: AnyView(Text(t(.scendiQui)).font(.footnote.weight(.bold)).foregroundStyle(Binario.ok))
        default: nil
        }
    }
}

struct VistaInViaggio: View {
    @EnvironmentObject private var ambiente: Ambiente
    @Environment(\.dismiss) private var chiudi
    /// «Anteprima del viaggio»: il treno che si sta per seguire; nil = quello seguito.
    var anteprima: TrenoSeguito?
    @State private var locale: TrenoSeguito?
    @State private var andamento: Andamento?
    @State private var errore = false
    @State private var minuti: Int32?
    @State private var alternative: String?

    private var treno: TrenoSeguito? { locale ?? anteprima ?? ambiente.dati.trenoSeguito(adessoMs: adesso()) }

    var body: some View {
        let _ = ambiente.stato
        Group {
            if let treno, let a = andamento {
                ContenutoInViaggio(
                    v: Seguito.shared.statoViaggio(treno: treno, a: a),
                    stima: SchedaSeguiKt.testoStima(treno: treno, a: a, minuti: minuti.map { KotlinInt(int: $0) }),
                    stimaAccesa: Binding(get: { treno.opzioni.stima }, set: { cambia(treno.opzioni.conStima(accesa: $0), treno) }),
                    sveglia: Binding(get: { treno.opzioni.sveglia }, set: { cambia(treno.opzioni.con(quale: .sveglia, acceso: $0), treno) }),
                    pianoB: ambiente.dati.attiva(funzione: .pianoB) ? SchedaPianoB.shared.invito(treno: treno, a: a) : nil,
                    onPianoB: { alternative = SchedaPianoB.shared.indirizzo(treno: treno, a: a) },
                    messaggio: Seguito.shared.messaggio(treno: treno, a: a)
                )
            } else {
                StatoVuoto(caso: treno == nil ? .testo(t(.nessunTrenoSeguito)) : errore ? .errore { Task { await carica() } } : .attesa)
                    .frame(maxHeight: .infinity)
                    .sfondoBinario()
            }
        }
        .navigationTitle(t(.inViaggio))
        .navigationBarTitleDisplayMode(.inline)
        .navigationDestination(item: $alternative) { dove in
            if let p = SchedaPianoB.shared.daIndirizzo(testo: dove) { VistaPianoB(tratta: p.tratta, numero: p.numero?.int32Value) }
        }
        .toolbar {
            if anteprima == nil, treno != nil {
                ToolbarItem(placement: .topBarTrailing) {
                    Button(t(.interrompi)) {
                        GestoreSegui.shared.smetti(ambiente: ambiente)
                        chiudi()
                    }
                    .tint(Binario.errore)
                }
            }
        }
        .refreshable { await carica() }
        .mentreSiVede(treno?.sigla, ogni: 60) { await carica() }
        .task(id: "\(treno?.opzioni.stima ?? false)-\(andamento?.ultimoRilevamentoMs?.int64Value ?? 0)") { await stima() }
    }

    private func cambia(_ opzioni: OpzioniSegui, _ treno: TrenoSeguito) {
        let nuovo = treno.conOpzioni(opzioni: opzioni)
        if anteprima != nil { locale = nuovo } else { GestoreSegui.shared.segui(nuovo, ambiente: ambiente) }
    }

    private func carica() async {
        guard let treno else { return }
        // In galleria: l'ultimo dato avuto da chi segue il treno.
        if andamento == nil { andamento = GestoreSegui.shared.ultimo(di: treno) }
        do {
            andamento = try await ambiente.viaggiaTreno.andamento(codiceOrigine: treno.codiceOrigine, numero: treno.numero, dataPartenzaMs: treno.dataPartenzaMs)
            errore = false
        } catch {
            if !Task.isCancelled { errore = true }
        }
    }

    private func stima() async {
        minuti = nil
        guard let a = andamento, treno?.opzioni.stima == true, let tu = await PosizioneTelefono.shared.attuale(precisa: true) else { return }
        minuti = (try? await Stima.shared.stima(viaggiaTreno: ambiente.viaggiaTreno, a: a, tu: tu, adessoMs: adesso()))?.int32Value
    }
}
