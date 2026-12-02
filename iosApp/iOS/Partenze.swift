import SwiftUI
import Shared

/// Stato di un caricamento dalla rete.
enum Caricamento<T> {
    case inCorso
    case pronto(T, Int64)
    case errore
}

struct VistaPartenze: View {
    @EnvironmentObject private var ambiente: Ambiente
    @Binding var stazione: Stazione?

    var body: some View {
        NavigationStack {
            if let s = stazione {
                VistaTabellone(stazione: s, onCambia: { stazione = nil })
                    .id(s.codice)
            } else {
                RicercaStazione(titolo: t(.schedaPartenze), onScelta: { s in
                    stazione = s
                    ambiente.dati.ultimaStazione = s
                })
            }
        }
    }
}

/// Cerca una stazione per nome; senza testo propone le preferite.
struct RicercaStazione: View {
    @EnvironmentObject private var ambiente: Ambiente
    let titolo: String
    let onScelta: (Stazione) -> Void
    @State private var testo = ""
    @State private var risultati: [Stazione] = []
    @State private var errore = false

    var body: some View {
        let preferite = ambiente.dati.stazioniPreferiteDa(stato: ambiente.stato)
        let corto = testo.trimmingCharacters(in: .whitespaces).count < 2
        List {
            if errore {
                Text(t(.erroreRete)).foregroundStyle(.secondary)
            } else if corto {
                if !preferite.isEmpty {
                    Section(t(.schedaPreferiti)) {
                        ForEach(preferite, id: \.codice) { s in
                            Button(s.nomeBello) { onScelta(s) }
                        }
                    }
                }
            } else if risultati.isEmpty {
                Text(t(.nessunRisultato)).foregroundStyle(.secondary)
            } else {
                ForEach(risultati, id: \.codice) { s in
                    Button(s.nomeBello) { onScelta(s) }
                }
            }
        }
        .foregroundStyle(.primary)
        .navigationTitle(titolo)
        .searchable(text: $testo, placement: .navigationBarDrawer(displayMode: .always), prompt: t(.cercaStazione))
        .task(id: testo) {
            errore = false
            guard testo.trimmingCharacters(in: .whitespaces).count >= 2 else {
                risultati = []
                return
            }
            try? await Task.sleep(nanoseconds: 250_000_000)
            if Task.isCancelled { return }
            do {
                risultati = try await ambiente.viaggiaTreno.cercaStazioni(testo: testo)
            } catch {
                if !Task.isCancelled { errore = true }
            }
        }
    }
}

private struct VistaTabellone: View {
    @EnvironmentObject private var ambiente: Ambiente
    let stazione: Stazione
    let onCambia: () -> Void
    @State private var tipo: TipoTabellone = .partenze
    @State private var caricamento: Caricamento<[RigaTabellone]> = .inCorso
    @State private var giro = 0
    @State private var salvato = false

    var body: some View {
        let preferita = ambiente.dati.preferita(codice: stazione.codice)
        List {
            Picker("", selection: $tipo) {
                Text(t(.schedaPartenze)).tag(TipoTabellone.partenze)
                Text(t(.schedaArrivi)).tag(TipoTabellone.arrivi)
            }
            .pickerStyle(.segmented)
            .listRowBackground(Color.clear)
            .listRowInsets(EdgeInsets())

            switch caricamento {
            case .inCorso:
                HStack { Spacer(); ProgressView(); Spacer() }
                    .listRowBackground(Color.clear)
            case .errore:
                VStack(spacing: 12) {
                    Text(t(.erroreRete)).multilineTextAlignment(.center).foregroundStyle(.secondary)
                    Button(t(.riprova)) { giro += 1 }.buttonStyle(.borderedProminent)
                }
                .frame(maxWidth: .infinity)
                .listRowBackground(Color.clear)
            case .pronto(let righe, let quando):
                Section {
                    if righe.isEmpty {
                        Text(t(.nessunTreno)).foregroundStyle(.secondary)
                    }
                    ForEach(righe, id: \.idCorsa) { riga in
                        NavigationLink {
                            VistaCorsa(codiceOrigine: riga.codiceOrigine, numero: riga.numero, dataPartenzaMs: riga.dataPartenzaMs)
                        } label: {
                            RigaTreno(riga: riga, tipo: tipo)
                        }
                    }
                } footer: {
                    Text(t(.aggiornatoAlle, oraMinuti(quando)))
                }
            }
        }
        .navigationTitle(stazione.nomeBello)
        .navigationBarTitleDisplayMode(.inline)
        .refreshable { await carica() }
        .toolbar {
            ToolbarItemGroup(placement: .topBarTrailing) {
                Button {
                    if preferita {
                        ambiente.dati.togliPreferita(codice: stazione.codice)
                    } else {
                        ambiente.dati.aggiungiPreferita(stazione: stazione)
                    }
                } label: {
                    Image(systemName: preferita ? "heart.fill" : "heart")
                }
                .accessibilityLabel(t(preferita ? .togliPreferiti : .aggiungiPreferiti))
                Button(action: onCambia) {
                    Image(systemName: "magnifyingglass")
                }
                .accessibilityLabel(t(.cercaStazione))
                if let righe = righePronte, !righe.isEmpty {
                    PulsanteSalvaOrario(conferma: $salvato) {
                        _ = ambiente.orari.salvaTabellone(stazione: stazione, tipo: tipo, righe: righe, adessoMs: adesso())
                    }
                }
            }
        }
        .confermaOrarioSalvato($salvato)
        .task(id: "\(tipo.name)-\(giro)") {
            caricamento = .inCorso
            while !Task.isCancelled {
                await carica()
                try? await Task.sleep(nanoseconds: 60_000_000_000)
            }
        }
    }

    private var righePronte: [RigaTabellone]? {
        if case .pronto(let righe, _) = caricamento { return righe }
        return nil
    }

    private func carica() async {
        do {
            let righe = try await ambiente.viaggiaTreno.tabelloneConRitardatari(tipo: tipo, codiceStazione: stazione.codice)
            caricamento = .pronto(righe, adesso())
        } catch {
            if case .pronto = caricamento { return }
            if !Task.isCancelled { caricamento = .errore }
        }
    }
}

struct RigaTreno: View {
    let riga: RigaTabellone
    let tipo: TipoTabellone

    var body: some View {
        HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 4) {
                Text(riga.orario)
                    .font(.title3.weight(.bold))
                    .strikethrough(riga.soppresso)
                EtichettaRitardo(ritardo: riga.ritardo, soppresso: riga.soppresso)
            }
            .frame(width: 84, alignment: .leading)
            VStack(alignment: .leading, spacing: 2) {
                Text(riga.luogoBello).font(.headline).lineLimit(1)
                Text(riga.sigla).font(.subheadline).foregroundStyle(.secondary)
            }
            Spacer(minLength: 8)
            VStack(spacing: 0) {
                Text(t(.binarioBreve)).font(.caption2)
                Text(riga.binario ?? "–").font(.title3.weight(.bold))
            }
            .foregroundStyle(riga.binarioCambiato ? Binario.avviso : Color.primary)
            .frame(minWidth: 44)
            .padding(.vertical, 4)
            .background(
                riga.binarioCambiato ? Binario.avvisoSfondo : Color.secondary.opacity(0.12),
                in: RoundedRectangle(cornerRadius: 10)
            )
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(riga.descrizione(tipo: tipo))
    }
}
