import CoreLocation
import SwiftUI
import Shared

@main
struct MioTrenoApp: App {
    @StateObject private var ambiente = Ambiente.condiviso

    var body: some Scene {
        WindowGroup {
            Radice()
                .environmentObject(ambiente)
                .tint(Binario.verde)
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
    @State private var scheda: Scheda = .pianifica
    @State private var stazione: Stazione?
    @State private var percorsoPerTe: [DestinazionePerTe] = []

    var body: some View {
        if let tratta = trattaSemplice, !completa {
            VistaSemplice(tratta: tratta, onEsci: { completa = true })
        } else if !ambiente.dati.primoAvvioFatto {
            VistaPrimoAvvio(
                onInizia: { ambiente.dati.segnaPrimoAvvioFatto() },
                onScegli: {
                    ambiente.dati.segnaPrimoAvvioFatto()
                    scheda = .perTe
                    percorsoPerTe = [.impostazioni, .funzioni]
                }
            )
        } else {
            TabView(selection: $scheda) {
                VistaPianifica()
                    .tabItem { Label(t(.schedaPianifica), systemImage: "magnifyingglass") }
                    .tag(Scheda.pianifica)
                VistaPartenze(stazione: $stazione)
                    .tabItem { Label(t(.schedaPartenze), systemImage: "tram.fill") }
                    .tag(Scheda.partenze)
                VistaPerTe(percorso: $percorsoPerTe, onApri: { s in
                    stazione = s
                    ambiente.dati.ultimaStazione = s
                    scheda = .partenze
                })
                .tabItem { Label(t(.schedaPerTe), systemImage: "person.crop.circle") }
                .tag(Scheda.perTe)
            }
            .onAppear {
                if stazione == nil { stazione = ambiente.dati.ultimaStazione }
            }
            .onChange(of: fase) { _, nuova in
                // Al ritorno in primo piano la Live Activity del treno seguito si aggiorna subito.
                if nuova == .active {
                    GestoreSegui.shared.riprendi(ambiente: ambiente)
                    Task { await controllaStazioneVicina() }
                }
            }
            .task { await controllaStazioneVicina() }
        }
    }

    @Environment(\.scenePhase) private var fase
    @State private var completa = false
    @State private var ultimoControllo: Int64 = 0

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
        guard percorsoPerTe.isEmpty else { return }
        stazione = vicina
        ambiente.dati.ultimaStazione = vicina
        scheda = .partenze
        AccessibilityNotification.Announcement(ArrivoInStazione.shared.messaggio(stazione: vicina)).post()
    }

    /// Funzione «Vista semplice»: al posto delle schede, il prossimo treno della prima tratta.
    private var trattaSemplice: Tratta? {
        guard ambiente.dati.primoAvvioFatto, ambiente.dati.attiva(funzione: .vistaSemplice) else { return nil }
        return ambiente.dati.tratteDa(stato: ambiente.stato).first
    }
}
