import SwiftUI
import Shared

@main
struct MioTrenoWatchApp: App {
    @StateObject private var ambiente = Ambiente()

    var body: some Scene {
        WindowGroup {
            NavigationStack {
                VistaStazioniOrologio()
            }
            .environmentObject(ambiente)
            .tint(Color(esadecimale: 0x7EE2B0))
        }
    }
}

/// Le stazioni preferite, arrivate dall'iPhone.
struct VistaStazioniOrologio: View {
    @EnvironmentObject private var ambiente: Ambiente

    var body: some View {
        let preferite = ambiente.dati.stazioniPreferiteDa(stato: ambiente.stato)
        List {
            if preferite.isEmpty {
                Text(t(.apriPreferiti)).foregroundStyle(.secondary)
            }
            ForEach(preferite, id: \.codice) { s in
                NavigationLink(s.nomeBello) {
                    VistaPartenzeOrologio(stazione: s)
                }
            }
        }
        .navigationTitle(t(.schedaPreferiti))
    }
}

struct VistaPartenzeOrologio: View {
    @EnvironmentObject private var ambiente: Ambiente
    let stazione: Stazione
    @State private var righe: [RigaTabellone]?
    @State private var errore = false

    var body: some View {
        List {
            if let righe {
                if righe.isEmpty { Text(t(.nessunTreno)).foregroundStyle(.secondary) }
                ForEach(righe, id: \.idCorsa) { riga in
                    RigaOrologio(riga: riga)
                }
            } else if errore {
                Text(t(.erroreRete)).foregroundStyle(.secondary)
            } else {
                ProgressView()
            }
        }
        .navigationTitle(stazione.nomeBello)
        .task {
            while !Task.isCancelled {
                do {
                    let tutte = try await ambiente.viaggiaTreno.tabelloneConRitardatari(
                        tipo: .partenze, codiceStazione: stazione.codice
                    )
                    righe = Array(tutte.prefix(8))
                    errore = false
                } catch {
                    if righe == nil && !Task.isCancelled { errore = true }
                }
                try? await Task.sleep(nanoseconds: 60_000_000_000)
            }
        }
    }
}

private struct RigaOrologio: View {
    let riga: RigaTabellone

    var body: some View {
        let s = StatoRitardo(ritardo: riga.ritardo, soppresso: riga.soppresso)
        VStack(alignment: .leading, spacing: 2) {
            HStack {
                Text(riga.orario).font(.headline)
                Text(riga.soppresso ? s.testo : (riga.ritardo > 0 ? s.testo : "0′"))
                    .font(.headline)
                    .foregroundStyle(s.colore)
            }
            Text(riga.luogoBello).font(.footnote).lineLimit(1)
            if let b = riga.binario {
                Text(t(.binario, b))
                    .font(.footnote)
                    .foregroundStyle(riga.binarioCambiato ? Binario.avviso : Color.secondary)
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(riga.descrizione(tipo: .partenze))
    }
}
