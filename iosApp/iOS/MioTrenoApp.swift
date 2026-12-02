import SwiftUI
import Shared

@main
struct MioTrenoApp: App {
    @StateObject private var ambiente = Ambiente()

    var body: some Scene {
        WindowGroup {
            Radice()
                .environmentObject(ambiente)
                .tint(Binario.verde)
        }
    }
}

/// Primo avvio oppure le quattro schede. Su iOS 26 la barra delle schede è già in Liquid Glass.
struct Radice: View {
    @EnvironmentObject private var ambiente: Ambiente
    @State private var scheda = 0
    @State private var stazione: Stazione?
    @State private var mostraFunzioni = false

    var body: some View {
        if !ambiente.dati.primoAvvioFatto {
            VistaPrimoAvvio(
                onInizia: { ambiente.dati.segnaPrimoAvvioFatto() },
                onScegli: {
                    ambiente.dati.segnaPrimoAvvioFatto()
                    scheda = 3
                    mostraFunzioni = true
                }
            )
        } else {
            TabView(selection: $scheda) {
                VistaPartenze(stazione: $stazione)
                    .tabItem { Label(t(.schedaPartenze), systemImage: "tram.fill") }
                    .tag(0)
                VistaTreno()
                    .tabItem { Label(t(.schedaTreno), systemImage: "magnifyingglass") }
                    .tag(1)
                VistaPreferiti(onApri: { s in
                    stazione = s
                    ambiente.dati.ultimaStazione = s
                    scheda = 0
                })
                .tabItem { Label(t(.schedaPreferiti), systemImage: "heart.fill") }
                .tag(2)
                VistaImpostazioni(mostraFunzioni: $mostraFunzioni)
                    .tabItem { Label(t(.schedaImpostazioni), systemImage: "gearshape.fill") }
                    .tag(3)
            }
            .onAppear {
                if stazione == nil { stazione = ambiente.dati.ultimaStazione }
            }
        }
    }
}
