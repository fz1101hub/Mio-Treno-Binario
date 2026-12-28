import SwiftUI
import Shared

@main
struct MioTrenoWatchApp: App {
    @StateObject private var ambiente = Ambiente()

    init() { DatiWidget.usaSoluzioni() }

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
                        NavigationLink(tratta.nomeBreve) {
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
                Text(riga.soppresso ? s.testo : TestoRitardo.shared.numero(minuti: riga.ritardo))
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

/// I prossimi treni di una tratta nel verso del momento, e «Segui» per gli avvisi (tavola iOS-Orologio).
struct VistaTrattaOrologio: View {
    @EnvironmentObject private var ambiente: Ambiente
    let tratta: Tratta
    @State private var treni: [ProssimoTreno]?
    @State private var errore = false
    @State private var messaggio: String?
    @State private var attesa = false

    var body: some View {
        let verso = tratta.versoDelMomento(adessoMs: adesso(), girare: ambiente.dati.ritornoDalle13)
        List {
            if let treni {
                if treni.isEmpty { Text(Polso.shared.vuoto(tratta: verso)).foregroundStyle(.secondary) }
                ForEach(treni.map { Polso.shared.corsa(p: $0) }, id: \.chiave) { c in RigaCorsa(c: c) }
                if let primo = treni.first(where: { !$0.soppresso }) {
                    Button { Task { await segui(primo, verso) } } label: {
                        Text(t(.polsoSegui)).fontWeight(.bold).frame(maxWidth: .infinity)
                    }
                    .listRowBackground(RoundedRectangle(cornerRadius: 12).fill(Binario.verde))
                    .disabled(attesa)
                }
                if let messaggio { Text(messaggio).font(.footnote).foregroundStyle(.secondary).listRowBackground(Color.clear) }
            } else if errore {
                Text(t(.erroreRete)).foregroundStyle(.secondary)
            } else {
                ProgressView()
            }
        }
        .navigationTitle(verso.nomeBreve)
        .task(id: verso.id) {
            while !Task.isCancelled {
                do {
                    if let dalTelefono = await Collegamento.shared.treni(verso, quanti: 3) {
                        treni = dalTelefono
                    } else {
                        treni = try await Polso.shared.treni(
                            leFrecce: ambiente.leFrecce, viaggiaTreno: ambiente.viaggiaTreno, tratta: verso, quanti: 3, nascosti: []
                        )
                    }
                    errore = false
                } catch {
                    if treni == nil && !Task.isCancelled { errore = true }
                }
                try? await Task.sleep(nanoseconds: 60_000_000_000)
            }
        }
    }

    /// Il treno passa all'iPhone, che lo segue: le sue notifiche arrivano anche qui.
    private func segui(_ p: ProssimoTreno, _ verso: Tratta) async {
        attesa = true
        defer { attesa = false }
        do {
            guard let treno = try await Polso.shared.daSeguire(viaggiaTreno: ambiente.viaggiaTreno, p: p, tratta: verso) else {
                messaggio = t(.polsoNonTrovato)
                return
            }
            ambiente.dati.segui(treno: treno)
            messaggio = t(await Collegamento.shared.seguiSulTelefono() ? .polsoSeguo : .seguiAppenaVicino)
        } catch {
            messaggio = t(.erroreRete)
        }
    }
}

/// «17:40 +5′» e sotto «FR 9518 · bin. 12».
private struct RigaCorsa: View {
    let c: CorsaBreve

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack(alignment: .firstTextBaseline, spacing: 6) {
                Text(c.ora).font(.title3.weight(.bold)).monospacedDigit().strikethrough(c.soppresso)
                Text(c.ritardoTesto).font(.headline).foregroundStyle(c.gravita.chiaro).lineLimit(1).minimumScaleFactor(0.6)
            }
            Text(c.sotto).font(.footnote).foregroundStyle(.secondary).lineLimit(1)
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(c.voce)
    }
}
