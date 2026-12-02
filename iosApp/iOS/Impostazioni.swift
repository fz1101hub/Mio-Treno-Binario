import SwiftUI
import Shared

struct VistaPreferiti: View {
    @EnvironmentObject private var ambiente: Ambiente
    let onApri: (Stazione) -> Void

    var body: some View {
        let preferite = ambiente.dati.stazioniPreferiteDa(stato: ambiente.stato)
        NavigationStack {
            List {
                if preferite.isEmpty {
                    Text(t(.nessunaPreferita)).foregroundStyle(.secondary)
                }
                ForEach(preferite, id: \.codice) { s in
                    Button(s.nomeBello) { onApri(s) }
                        .foregroundStyle(.primary)
                }
                .onDelete { posizioni in
                    for i in posizioni { ambiente.dati.togliPreferita(codice: preferite[i].codice) }
                }
            }
            .navigationTitle(t(.schedaPreferiti))
        }
    }
}

struct VistaImpostazioni: View {
    @EnvironmentObject private var ambiente: Ambiente
    @Binding var mostraFunzioni: Bool

    var body: some View {
        let attive = ambiente.dati.numeroFunzioniAttive()
        NavigationStack {
            List {
                Section {
                    NavigationLink {
                        VistaFunzioni()
                    } label: {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(t(.funzioniTitolo))
                            Text(t(.funzioniAttive, String(attive), String(Funzione.companion.quante)))
                                .font(.subheadline).foregroundStyle(.secondary)
                        }
                    }
                    VStack(alignment: .leading, spacing: 2) {
                        Text(t(.tema))
                        Text(t(.temaBinario) + " · " + t(.temiInArrivo)).font(.subheadline).foregroundStyle(.secondary)
                    }
                    VStack(alignment: .leading, spacing: 2) {
                        Text(t(.lingua))
                        Text(t(.linguaSistema)).font(.subheadline).foregroundStyle(.secondary)
                    }
                }
                Section {
                    NavigationLink(t(.informazioni)) { VistaInformazioni() }
                }
            }
            .navigationTitle(t(.schedaImpostazioni))
            .navigationDestination(isPresented: $mostraFunzioni) { VistaFunzioni() }
        }
    }
}

struct VistaFunzioni: View {
    @EnvironmentObject private var ambiente: Ambiente

    var body: some View {
        List {
            Section {
                Text(t(.funzioniSpiegazione)).font(.subheadline).foregroundStyle(.secondary)
            }
            ForEach(GruppoFunzioni.companion.tutti, id: \.name) { gruppo in
                Section(t(gruppo.titolo)) {
                    ForEach(Funzione.companion.perGruppo(gruppo: gruppo), id: \.chiave) { funzione in
                        Toggle(isOn: Binding(
                            get: { ambiente.dati.attiva(funzione: funzione) },
                            set: { ambiente.dati.impostaFunzione(funzione: funzione, accesa: $0) }
                        )) {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(t(funzione.nome))
                                Text(t(funzione.nota)).font(.footnote).foregroundStyle(.secondary)
                            }
                        }
                    }
                }
            }
        }
        .navigationTitle(t(.funzioniTitolo))
        .navigationBarTitleDisplayMode(.inline)
    }
}

struct VistaInformazioni: View {
    private var versione: String {
        Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "?"
    }

    var body: some View {
        List {
            Section {
                VStack(alignment: .leading, spacing: 6) {
                    Text(t(.appNome)).font(.title.weight(.bold))
                    Text(t(.versione, versione)).foregroundStyle(.secondary)
                }
                Text(t(.licenza))
                Text(t(.fonteDati))
            }
            Section {
                if let url = URL(string: "https://github.com/fz1101hub/Mio-Treno-Binario") {
                    Link(t(.codiceSorgente), destination: url)
                }
            }
        }
        .navigationTitle(t(.informazioni))
        .navigationBarTitleDisplayMode(.inline)
    }
}

struct VistaPrimoAvvio: View {
    let onInizia: () -> Void
    let onScegli: () -> Void

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                Spacer(minLength: 60)
                Image(systemName: "tram.fill")
                    .font(.system(size: 56))
                    .foregroundStyle(Binario.verde)
                    .accessibilityHidden(true)
                Text(t(.primoAvvioTitolo)).font(.largeTitle.weight(.bold))
                Text(t(.primoAvvioTesto)).font(.body)
                Text(t(.primoAvvioFunzioni)).font(.body)
                Spacer(minLength: 24)
                Button(action: onInizia) {
                    Text(t(.primoAvvioInizia)).frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderedProminent)
                .controlSize(.large)
                Button(action: onScegli) {
                    Text(t(.primoAvvioScegli)).frame(maxWidth: .infinity)
                }
                .buttonStyle(.bordered)
                .controlSize(.large)
            }
            .padding(24)
        }
    }
}
