import CoreLocation
import SwiftUI
import Shared

@main
struct MioTrenoApp: App {
    @StateObject private var ambiente = Ambiente.condiviso
    /// «Aspetto» in Impostazioni: come il telefono, chiaro o scuro.
    @AppStorage("aspetto") private var aspetto = "sistema"

    init() {
        Tocchi.shared.avvia()
        ProssimiTreni.shared.calcolo = CalcoloIphone()
    }

    var body: some Scene {
        WindowGroup {
            Radice()
                .environmentObject(ambiente)
                .tint(Binario.verdeTesto)
                .preferredColorScheme(aspetto == "chiaro" ? .light : aspetto == "scuro" ? .dark : nil)
                .task { OrarioSulTelefono.shared.aggiornaSeServe() }
        }
        // Treno seguito: quando iOS lo concede, aggiorna la Live Activity anche ad app chiusa.
        // Riepilogo del mattino: verso le 7:15 mette i treni veri nella notifica delle 7:30.
        .backgroundTask(.appRefresh(GestoreRiepilogo.idAggiornamento)) {
            let ambiente = await Ambiente.condiviso
            await GestoreRiepilogo.shared.aggiornaConTreni(ambiente: ambiente)
        }
        // Sveglia: 75 minuti prima controlla treno e scioperi, e se serve aggiunge una sveglia più presto.
        .backgroundTask(.appRefresh(GestoreSveglia.idAggiornamento)) {
            let ambiente = await Ambiente.condiviso
            await GestoreSveglia.shared.controlla(ambiente: ambiente)
        }
        // Lavori e bus sostitutivi: la sera controlla se ci sono avvisi RFI nuovi sulle tratte.
        .backgroundTask(.appRefresh(GestoreLavori.idAggiornamento)) {
            let ambiente = await Ambiente.condiviso
            await GestoreLavori.shared.controlla(ambiente: ambiente)
        }
        // «Registra i miei preferiti»: la sera scrive com'è andata la corsa di oggi.
        .backgroundTask(.appRefresh(GestoreRegistro.idAggiornamento)) {
            let ambiente = await Ambiente.condiviso
            await GestoreRegistro.shared.controlla(ambiente: ambiente)
        }
        .backgroundTask(.appRefresh(GestoreScioperi.idAggiornamento)) {
            let ambiente = await Ambiente.condiviso
            await GestoreScioperi.shared.controlla(ambiente: ambiente)
        }
        .backgroundTask(.appRefresh(GestoreSegui.idAggiornamento)) {
            let ambiente = await Ambiente.condiviso
            if await GestoreSegui.shared.aggiornaUnaVolta(ambiente: ambiente) {
                await GestoreSegui.shared.programmaInBackground()
            }
        }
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
    @Environment(\.scenePhase) private var fase
    @State private var completa = false
    @State private var ultimoControllo: Int64 = 0

    var body: some View {
        contenuto
            // Un tocco sulla Live Activity o su un widget.
            .onOpenURL { url in
                // Il file di Mio Treno mandato dall'altro telefono: si unisce solo dopo la conferma.
                if url.isFileURL {
                    ambiente.fileDaUnire = VistaAllinea.leggi(url)
                    if ambiente.fileDaUnire != nil { ambiente.daAprire = "allinea" }
                    return
                }
                guard url.scheme == "miotreno" else { return }
                if url.host() == "viaggio" { ambiente.daAprire = "inViaggio" }
                let dove = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems?.first { $0.name == "dove" }?.value
                if url.host() == "pianob", let dove { ambiente.daAprire = "pianoB:" + dove }
                if url.host() == "partenze", let dove { ambiente.daAprire = "partenze:" + dove }
            }
    }

    @ViewBuilder
    private var contenuto: some View {
        if let tratta = trattaSemplice, !completa, ambiente.daAprire == nil {
            VistaSemplice(tratta: tratta, onEsci: { completa = true })
        } else if !ambiente.dati.primoAvvioFatto {
            VistaPrimoAvvio()
        } else {
            TabView(selection: $scheda) {
                VistaPianifica(percorso: $percorsoPianifica) { id in
                    tratta = id
                    percorsoPartenze = []
                    scheda = .partenze
                }
                .tabItem { Label(t(.schedaPianifica), systemImage: "magnifyingglass") }
                .tag(Scheda.pianifica)
                VistaPartenze(tratta: $tratta, percorso: $percorsoPartenze, stazione: $stazione) { scheda = .pianifica }
                    .tabItem { Label(t(.schedaPartenze), systemImage: "clock") }
                    .tag(Scheda.partenze)
                VistaPerTe(
                    percorso: $percorsoPerTe,
                    onStazione: apri,
                    onTratta: { id in
                        tratta = id
                        percorsoPartenze = []
                        scheda = .partenze
                    },
                    onCerca: { scheda = .pianifica }
                )
                .tabItem { Label(t(.schedaPerTe), systemImage: "person") }
                .tag(Scheda.perTe)
            }
            .environmentObject(piano)
            .onChange(of: fase) { _, nuova in
                // Al ritorno in primo piano la Live Activity del treno seguito si aggiorna subito.
                if nuova == .active {
                    ambiente.copie.diOggi(adessoMs: adesso())
                    GestoreSegui.shared.riprendi(ambiente: ambiente)
                    Task { await controllaStazioneVicina() }
                    Task { await GestoreRegistro.shared.controllaSeServe(ambiente: ambiente) }
                    GestoreScioperi.shared.aggiorna(ambiente: ambiente)
                }
            }
            .task { await controllaStazioneVicina() }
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
            tratta = String(richiesta.dropFirst(9))
            percorsoPartenze = []
            scheda = .partenze
            return
        }
        let semplici: [String: DestinazionePerTe] = [
            "inViaggio": .inViaggio, "mattino": .mattino, "avvisi": .avvisi, "lavori": .lavori, "abbonamento": .abbonamento, "bonus": .bonus,
            "spese730": .spese, "indennizzo": .indennizzo, "sveglia": .sveglia, "allinea": .allinea, "agenda": .agenda,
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
        percorsoPerTe = [dove]
    }

    /// Apre il tabellone di una stazione nella scheda Partenze.
    private func apri(_ s: Stazione) {
        stazione = s
        ambiente.dati.ultimaStazione = s
        percorsoPartenze = [.stazione]
        scheda = .partenze
    }

    /// Funzione «Arrivo in stazione»: tornando nell'app vicino a una tua stazione, Partenze si apre su quella.
    private func controllaStazioneVicina() async {
        guard ambiente.dati.primoAvvioFatto, ambiente.dati.attiva(funzione: .stazione) else { return }
        let ora = adesso()
        guard ora - ultimoControllo >= ArrivoInStazione.shared.INTERVALLO_MS else { return }
        ultimoControllo = ora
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
        guard percorsoPerTe.isEmpty, percorsoPianifica.isEmpty, percorsoPartenze.isEmpty else { return }
        apri(vicina)
        AccessibilityNotification.Announcement(ArrivoInStazione.shared.messaggio(stazione: vicina)).post()
    }

    /// Funzione «Vista semplice»: al posto delle schede, il prossimo treno della prima tratta.
    private var trattaSemplice: Tratta? {
        guard ambiente.dati.primoAvvioFatto, ambiente.dati.attiva(funzione: .vistaSemplice) else { return nil }
        return ambiente.dati.tratteDa(stato: ambiente.stato).first
    }
}
