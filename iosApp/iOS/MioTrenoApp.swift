import CoreLocation
import SwiftUI
import Shared
import WidgetKit

@main
struct MioTrenoApp: App {
    @UIApplicationDelegateAdaptor(Delegato.self) private var delegato
    @StateObject private var ambiente = Ambiente.condiviso
    /// «Aspetto» in Impostazioni: come il telefono, chiaro o scuro.
    @AppStorage("aspetto") private var aspetto = "sistema"

    init() {
        // Anche aperta in background, senza schermo: i dati, l'orologio e i controlli partono comunque.
        _ = Ambiente.condiviso
        Tocchi.shared.avvia()
        ProssimiTreni.shared.calcolo = CalcoloIphone()
        PortaAPorta.shared.reti = OrarioSulTelefono.shared.reti
        PortaAPorta.shared.preferenze = { Ambiente.condiviso.dati.preferenzeViaggio }
        // «Aggiorna» nella Live Activity gira nell'app, anche chiusa.
        AzioniSegui.aggiorna = { _ = await GestoreSegui.shared.aggiornaUnaVolta(ambiente: .condiviso) }
    }

    var body: some Scene {
        WindowGroup {
            Radice()
                .environmentObject(ambiente)
                .tint(Binario.verdeTesto)
                .preferredColorScheme(aspetto == "chiaro" ? .light : aspetto == "scuro" ? .dark : nil)
                .task { OrarioSulTelefono.shared.aggiornaSeServe() }
        }
        // Ad app chiusa, quando iOS lo concede: treno seguito, treno di sempre, sveglia, riepilogo, scioperi, lavori, registro.
        .backgroundTask(.appRefresh(Sfondo.id)) { await Sfondo.esegui() }
    }
}

/// Le tre schede del progetto grafico: Pianifica, Partenze, Per te.
/// Su iOS 26 la barra delle schede è già in Liquid Glass.
enum Scheda: Hashable {
    case pianifica, partenze, perTe
}

struct Radice: View {
    @EnvironmentObject private var ambiente: Ambiente
    @StateObject private var piano = PianoViaggio()
    @State private var scheda: Scheda = .pianifica
    @State private var stazione: Stazione?
    @State private var tratta: String?
    @State private var percorsoPianifica: [DestinazionePianifica] = []
    @State private var percorsoPartenze: [DestinazionePartenze] = []
    @State private var percorsoPerTe: [DestinazionePerTe] = []
    @State private var girata = false
    @State private var corsaAperta: Soluzione?
    @State private var messaggio: String?
    @Environment(\.scenePhase) private var fase
    @State private var completa = false
    @State private var ultimoControllo: Int64 = 0
    @State private var stazioneTrovata = false
    /// Quando si è lasciata l'app: dopo un po' si torna alla «Vista semplice».
    @State private var lasciata: Int64 = 0

    var body: some View {
        contenuto
            // Un tocco sulla Live Activity o su un widget.
            .onOpenURL { url in
                // Il file di Mio Treno mandato dall'altro telefono: si unisce solo dopo la conferma.
                if url.isFileURL {
                    ambiente.fileDaUnire = VistaAllinea.leggi(url)
                    if ambiente.fileDaUnire != nil { ambiente.daAprire = "allinea" } else { messaggio = t(.fileNonLetto) }
                    return
                }
                guard url.scheme == "miotreno" else { return }
                if url.host() == "viaggio" { ambiente.daAprire = "inViaggio" }
                let dove = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems?.first { $0.name == "dove" }?.value
                if url.host() == "pianob", let dove { ambiente.daAprire = "pianoB:" + dove }
                if url.host() == "partenze", let dove { ambiente.daAprire = "partenze:" + dove }
                if url.host() == "stazione", let dove { ambiente.daAprire = "stazione:" + dove }
            }
            .avvisino($messaggio)
            .sheet(isPresented: Binding(get: { ambiente.daMandare != nil }, set: { if !$0 { ambiente.daMandare = nil } })) {
                FoglioCondividi(testo: ambiente.daMandare ?? "").presentationDetents([.medium, .large])
            }
            // Anche con la «Vista semplice» o al primo avvio: treno seguito, promemoria e copie non dipendono da cosa si vede.
            .onChange(of: fase, initial: true) { _, nuova in cambiata(nuova) }
    }

    private func cambiata(_ nuova: ScenePhase) {
        if nuova == .active {
            ambiente.sbloccaSeServe()
            guard !ambiente.bloccato else { return }
            if lasciata > 0, adesso() - lasciata > 5 * 60_000, ambiente.daAprire == nil { completa = false }
            if let testo = DatiWidget.biglietto {
                DatiWidget.biglietto = nil
                ambiente.testoBiglietto = testo
                // Con «Viaggi in programma» già aperta basta tornarci: riaprirla perderebbe il testo.
                if percorsoPerTe.last == .agenda, ambiente.daAprire == nil { completa = true; scheda = .perTe } else { ambiente.daAprire = "agenda" }
            }
            ambiente.copie.diOggi(adessoMs: adesso())
            // Al ritorno in primo piano la Live Activity del treno seguito si aggiorna subito.
            GestoreSegui.shared.riprendi(ambiente: ambiente)
            Task {
                await Sfondo.esegui()
                await OrarioSulTelefono.shared.preparaWidget(ambiente.dati.tratte(), seguito: ambiente.dati.trenoSeguito(adessoMs: adesso()))
            }
            Task { await controllaStazioneVicina() }
            Task { await GestoreRegistro.shared.controllaSeServe(ambiente: ambiente) }
            GestoreScioperi.shared.aggiorna(ambiente: ambiente)
            ControlCenter.shared.reloadAllControls()
        }
        if nuova == .background {
            lasciata = adesso()
            Scorciatoie.aggiorna(ambiente: ambiente)
        }
    }

    @ViewBuilder
    private var contenuto: some View {
        if ambiente.bloccato {
            // Si vede solo se iOS mostra l'app prima che i dati si possano leggere: mai il primo avvio al posto dei propri dati.
            ProgressView()
        } else if let tratta = trattaSemplice, !completa, ambiente.daAprire == nil {
            VistaSemplice(tratta: tratta, onEsci: { completa = true })
        } else if !ambiente.dati.primoAvvioFatto {
            VistaPrimoAvvio()
        } else {
            TabView(selection: $scheda) {
                VistaPianifica(percorso: $percorsoPianifica, onTratta: apriPartenze)
                .tabItem { Label(t(.schedaPianifica), systemImage: "magnifyingglass") }
                .tag(Scheda.pianifica)
                VistaPartenze(tratta: $tratta, percorso: $percorsoPartenze, stazione: $stazione, girata: $girata, aperta: $corsaAperta) {
                    percorsoPianifica = []
                    scheda = .pianifica
                }
                    .tabItem { Label(t(.schedaPartenze), systemImage: "clock") }
                    .tag(Scheda.partenze)
                VistaPerTe(
                    percorso: $percorsoPerTe,
                    onStazione: apri,
                    onTratta: apriPartenze,
                    onCerca: {
                        percorsoPianifica = []
                        scheda = .pianifica
                    }
                )
                .tabItem { Label(t(.schedaPerTe), systemImage: "person") }
                .tag(Scheda.perTe)
            }
            .environmentObject(piano)
            .onAppear { apriRichiesta() }
            .onChange(of: ambiente.daAprire) { _, _ in apriRichiesta() }
        }
    }

    /// La schermata chiesta da una notifica, dalla Live Activity o da un widget.
    private func apriRichiesta() {
        guard let richiesta = ambiente.daAprire else { return }
        // Dalla «Vista semplice» si passa all'app completa, che ha la schermata chiesta.
        completa = true
        ambiente.daAprire = nil
        if richiesta.hasPrefix("partenze:") {
            apriPartenze(String(richiesta.dropFirst(9)))
            return
        }
        // Dall'icona dell'app: la tratta in un verso preciso, o il tabellone di una stazione.
        for ritorno in [false, true] {
            let inizio = ritorno ? "ritorno:" : "andata:"
            guard richiesta.hasPrefix(inizio) else { continue }
            let id = String(richiesta.dropFirst(inizio.count))
            apriPartenze(id)
            if let salvata = ambiente.dati.tratte().first(where: { $0.id == id }) {
                let versoRitorno = salvata.versoDelMomento(adessoMs: adesso(), girare: ambiente.dati.ritornoDalle13).id != salvata.id
                girata = versoRitorno != ritorno
            }
            return
        }
        if richiesta.hasPrefix("stazione:") {
            let parti = richiesta.dropFirst(9).split(separator: "|", maxSplits: 1).map(String.init)
            if parti.count == 2 { apri(Stazione(codice: parti[0], nome: parti[1])) }
            return
        }
        let semplici: [String: DestinazionePerTe] = [
            "inViaggio": .inViaggio, "mattino": .mattino, "avvisi": .avvisi, "lavori": .lavori, "abbonamento": .abbonamento, "bonus": .bonus,
            "spese730": .spese, "indennizzo": .indennizzo, "sveglia": .sveglia, "allinea": .allinea, "agenda": .agenda,
            "cambioOrario": .cambio,
        ]
        let dove: DestinazionePerTe?
        if richiesta.hasPrefix("pianoB:") {
            dove = .pianoB(String(richiesta.dropFirst(7)))
        } else if richiesta.hasPrefix("treno:") {
            dove = Int32(richiesta.dropFirst(6)).map { .trenoNumero($0) }
        } else {
            dove = semplici[richiesta]
        }
        guard let dove else { return }
        scheda = .perTe
        // La stessa schermata di ieri, rimasta aperta: si toglie e si riapre, con i dati di oggi.
        if percorsoPerTe == [dove] {
            percorsoPerTe = []
            Task { percorsoPerTe = [dove] }
        } else {
            percorsoPerTe = [dove]
        }
    }

    /// Apre Partenze sulla tratta [id], nel verso del momento.
    private func apriPartenze(_ id: String) {
        tratta = id
        girata = false
        corsaAperta = nil
        percorsoPartenze = []
        scheda = .partenze
    }

    /// Apre il tabellone di una stazione nella scheda Partenze.
    private func apri(_ s: Stazione) {
        stazione = s
        ambiente.dati.ultimaStazione = s
        corsaAperta = nil
        percorsoPartenze = [.stazione]
        scheda = .partenze
    }

    /// Funzione «Arrivo in stazione»: tornando nell'app vicino a una tua stazione, Partenze si apre su quella.
    private func controllaStazioneVicina() async {
        guard ambiente.dati.primoAvvioFatto, ambiente.dati.attiva(funzione: .stazione) else { return }
        let ora = adesso()
        guard ArrivoInStazione.shared.daControllare(adessoMs: ora, ultimaMs: ultimoControllo, aperta: stazioneTrovata) else { return }
        ultimoControllo = ora
        stazioneTrovata = false
        guard CLLocationManager().authorizationStatus == .authorizedWhenInUse
            || CLLocationManager().authorizationStatus == .authorizedAlways else { return }
        guard let tu = await PosizioneTelefono.shared.attuale() else { return }
        let stazioni = ArrivoInStazione.shared.stazioni(
            preferite: ambiente.dati.stazioniPreferite(), tratte: ambiente.dati.tratte()
        )
        guard let vicina = try? await ArrivoInStazione.shared.cerca(
            viaggiaTreno: ambiente.viaggiaTreno, stazioni: stazioni, tu: tu
        ) else { return }
        // Solo dalle schede principali: non si interrompe una ricerca o una corsa aperta.
        guard percorsoPerTe.isEmpty, percorsoPianifica.isEmpty, percorsoPartenze.isEmpty, corsaAperta == nil else { return }
        stazioneTrovata = true
        apri(vicina)
        AccessibilityNotification.Announcement(ArrivoInStazione.shared.messaggio(stazione: vicina)).post()
    }

    /// Funzione «Vista semplice»: al posto delle schede, il prossimo treno della prima tratta.
    private var trattaSemplice: Tratta? {
        guard ambiente.dati.primoAvvioFatto, ambiente.dati.attiva(funzione: .vistaSemplice) else { return nil }
        return ambiente.dati.tratteDa(stato: ambiente.stato).first
    }
}
