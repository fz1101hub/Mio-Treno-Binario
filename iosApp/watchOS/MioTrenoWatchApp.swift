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
        let tratte = ambiente.dati.tratteDa(stato: ambiente.stato)
        List {
            if !tratte.isEmpty {
                Section(t(.leTueTratte)) {
                    ForEach(tratte, id: \.id) { tratta in
                        NavigationLink(tratta.nome) {
                            VistaTrattaOrologio(tratta: tratta)
                        }
                    }
                }
            }
            Section(t(.schedaPreferiti)) {
                if preferite.isEmpty && tratte.isEmpty {
                    Text(t(.apriPreferiti)).foregroundStyle(.secondary)
                }
                ForEach(preferite, id: \.codice) { s in
                    NavigationLink(s.nomeBello) {
                        VistaPartenzeOrologio(stazione: s)
                    }
                }
            }
        }
        .navigationTitle(t(.appNome))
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

/// I prossimi treni di una tratta, nel verso giusto per l'ora (dalle 13 il ritorno).
struct VistaTrattaOrologio: View {
    @EnvironmentObject private var ambiente: Ambiente
    let tratta: Tratta
    @State private var treni: [ProssimoTreno]?
    @State private var errore = false

    var body: some View {
        let verso = tratta.versoDelMomento(adessoMs: adesso())
        List {
            if let treni {
                if treni.isEmpty { Text(t(.nessunTreno)).foregroundStyle(.secondary) }
                ForEach(Array(treni.enumerated()), id: \.offset) { _, p in
                    VStack(alignment: .leading, spacing: 2) {
                        HStack {
                            Text("\(p.soluzione.partenza)–\(p.soluzione.arrivo)").font(.headline)
                            if p.soppresso {
                                Text(t(.soppresso)).font(.footnote.bold()).foregroundStyle(Binario.errore)
                            } else if let r = p.ritardo {
                                Text(r.int32Value > 0 ? t(.ritardoMinuti, String(r.int32Value)) : "0′")
                                    .font(.headline)
                                    .foregroundStyle(StatoRitardo(ritardo: r.int32Value, soppresso: false).colore)
                            }
                        }
                        Text(p.soluzione.tratte.first?.nomeTreno ?? "").font(.footnote).lineLimit(1)
                        if let b = p.binario {
                            Text(t(.binario, b)).font(.footnote).foregroundStyle(.secondary)
                        }
                    }
                    .accessibilityElement(children: .combine)
                }
            } else if errore {
                Text(t(.erroreRete)).foregroundStyle(.secondary)
            } else {
                ProgressView()
            }
        }
        .navigationTitle(verso.nome)
        .task(id: verso.id) {
            while !Task.isCancelled {
                do {
                    treni = try await ProssimiTreni.shared.cerca(
                        leFrecce: ambiente.leFrecce, viaggiaTreno: ambiente.viaggiaTreno, tratta: verso, quanti: 3
                    )
                    errore = false
                } catch {
                    if treni == nil && !Task.isCancelled { errore = true }
                }
                try? await Task.sleep(nanoseconds: 120_000_000_000)
            }
        }
    }
}
