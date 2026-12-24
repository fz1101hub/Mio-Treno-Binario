import SwiftUI
import Shared

/// Dove si può andare dalla scheda Per te.
enum DestinazionePerTe: Hashable {
    case impostazioni, funzioni, informazioni, siri, treno, abbonamento, orari, mese, anno, lavoro, sveglia
}

/// Scheda "Per te": stazioni preferite e, in alto, le impostazioni.
struct VistaPerTe: View {
    @EnvironmentObject private var ambiente: Ambiente
    @Binding var percorso: [DestinazionePerTe]
    let onApri: (Stazione) -> Void

    var body: some View {
        let preferite = ambiente.dati.stazioniPreferiteDa(stato: ambiente.stato)
        let tratte = ambiente.dati.tratteDa(stato: ambiente.stato)
        NavigationStack(path: $percorso) {
            List {
                Section(t(.leTueTratte)) {
                    if tratte.isEmpty {
                        Text(t(.nessunaTratta)).foregroundStyle(.secondary)
                    }
                    ForEach(tratte, id: \.id) { tratta in
                        SchedaTratta(tratta: tratta)
                    }
                    .onDelete { posizioni in
                        for i in posizioni { ambiente.dati.togliTratta(id: tratte[i].id) }
                    }
                }
                if ambiente.dati.attiva(funzione: .lavori) && !tratte.isEmpty {
                    Section {
                        SchedaLavori(tratte: tratte)
                    } header: {
                        Text(t(.lavoriTitolo))
                    } footer: {
                        Text(t(.lavoriNota))
                    }
                }
                if ambiente.dati.attiva(funzione: .ultimo), let prima = tratte.first,
                   UltimoTreno.shared.daMostrare(adessoMs: adesso()) {
                    Section {
                        SchedaUltimo(tratta: prima)
                    } header: {
                        Text(t(.ultimoTitolo))
                    } footer: {
                        Text(t(.ultimoNota))
                    }
                }
                if ambiente.dati.attiva(funzione: .salaBlu) {
                    Section(t(.salaBluTitolo)) {
                        SchedaSalaBlu()
                    }
                }
                if ambiente.dati.attiva(funzione: .calendario) {
                    Section {
                        SchedaCalendario(casa: tratte.first?.da)
                    } header: {
                        Text(t(.calendarioTitolo))
                    } footer: {
                        Text(t(.calendarioNota))
                    }
                }
                if let cambio = cambioInEvidenza, !tratte.isEmpty {
                    Section {
                        ForEach(tratte, id: \.id) { tratta in
                            SchedaCambio(tratta: tratta, cambioMs: cambio)
                        }
                    } header: {
                        Text(t(.cambioTitolo, CambioOrario.shared.dataScritta(cambioMs: cambio)))
                    } footer: {
                        Text(t(.cambioNota))
                    }
                }
                Section(t(.stazioniPreferite)) {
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
                Section {
                    NavigationLink(value: DestinazionePerTe.abbonamento) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(t(.abbonamentoTitolo))
                            Text(riassuntoAbbonamento)
                                .font(.subheadline).foregroundStyle(.secondary)
                        }
                    }
                    if ambiente.dati.attiva(funzione: .mese) {
                        NavigationLink(t(.meseInTreno, Formati.shared.nomeMese(mese: oggi.mese)), value: DestinazionePerTe.mese)
                    }
                    if ambiente.dati.attiva(funzione: .anno) {
                        NavigationLink(t(.annoInTreno, String(oggi.anno)), value: DestinazionePerTe.anno)
                    }
                    if ambiente.dati.attiva(funzione: .sveglia) {
                        let imp = ambiente.dati.svegliaDa(stato: ambiente.stato)
                        NavigationLink(value: DestinazionePerTe.sveglia) {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(t(.svegliaTitolo))
                                Text(imp.orario + (imp.treno.map { " · \($0)" } ?? ""))
                                    .font(.subheadline).foregroundStyle(.secondary)
                            }
                        }
                    }
                    if ambiente.dati.attiva(funzione: .notaSpese) {
                        NavigationLink(t(.funzioneNotaSpese), value: DestinazionePerTe.lavoro)
                    }
                    NavigationLink(value: DestinazionePerTe.orari) {
                        HStack {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(t(.orariSalvati))
                                if let ultimo = ambiente.orariSalvati.first {
                                    Text(ultimo.nome).font(.subheadline).foregroundStyle(.secondary)
                                }
                            }
                            Spacer()
                            if !ambiente.orariSalvati.isEmpty {
                                Text(String(ambiente.orariSalvati.count)).foregroundStyle(.secondary)
                            }
                        }
                    }
                    NavigationLink(t(.cercaTrenoNumero), value: DestinazionePerTe.treno)
                }
            }
            .navigationTitle(t(.schedaPerTe))
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    NavigationLink(value: DestinazionePerTe.impostazioni) {
                        Image(systemName: "gearshape")
                    }
                    .accessibilityLabel(t(.schedaImpostazioni))
                }
            }
            .navigationDestination(for: DestinazionePerTe.self) { destinazione in
                switch destinazione {
                case .impostazioni: VistaImpostazioni()
                case .funzioni: VistaFunzioni()
                case .informazioni: VistaInformazioni()
                case .siri: VistaSiri()
                case .treno: VistaTreno()
                case .abbonamento: VistaAbbonamento()
                case .orari: VistaOrariSalvati()
                case .mese: VistaRiepilogoViaggi(annuale: false)
                case .anno: VistaRiepilogoViaggi(annuale: true)
                case .lavoro: VistaViaggiLavoro()
                case .sveglia: VistaSveglia()
                }
            }
        }
    }

    private var oggi: DataOra { OraRoma.shared.daEpoch(epochMs: adesso()) }

    /// Funzione «Cambio orario»: la data del cambio, dal mese prima a una settimana dopo.
    private var cambioInEvidenza: Int64? {
        guard ambiente.dati.attiva(funzione: .cambioOrario) else { return nil }
        return CambioOrario.shared.inEvidenza(adessoMs: adesso())?.int64Value
    }

    /// "Roma Ostiense ↔ Roma Tiburtina · Scade tra 6 giorni", o "Nessun abbonamento salvato."
    private var riassuntoAbbonamento: String {
        let tutti = ambiente.dati.abbonamentiDa(stato: ambiente.stato)
        let ora = adesso()
        guard let a = tutti.first(where: { $0.valido(adessoMs: ora) }) ?? tutti.first else {
            return t(.abbonamentoNessuno)
        }
        return "\(a.nome) · \(a.stato(adessoMs: ora))"
    }
}

struct VistaImpostazioni: View {
    @EnvironmentObject private var ambiente: Ambiente

    var body: some View {
        let attive = ambiente.dati.numeroFunzioniAttive()
        List {
            Section {
                NavigationLink(value: DestinazionePerTe.funzioni) {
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
            SezioneSincronizzazione()
            Section {
                NavigationLink(value: DestinazionePerTe.siri) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(t(.siriTitolo))
                        Text(t(.siriStato)).font(.subheadline).foregroundStyle(.secondary)
                    }
                }
            }
            Section {
                NavigationLink(t(.informazioni), value: DestinazionePerTe.informazioni)
            }
        }
        .navigationTitle(t(.schedaImpostazioni))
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
                            get: { funzione.disponibile && ambiente.dati.attiva(funzione: funzione) },
                            set: { accesa in
                                ambiente.dati.impostaFunzione(funzione: funzione, accesa: accesa)
                                // Il calendario chiede il permesso solo quando si accende la funzione.
                                if accesa && funzione == .calendario && !LettoreCalendario.permesso {
                                    Task { _ = await LettoreCalendario.chiedi() }
                                }
                                // «Arrivo in stazione» chiede la posizione «mentre usi l'app» quando si accende.
                                if accesa && funzione == .stazione {
                                    Task { _ = await PosizioneTelefono.shared.attuale() }
                                }
                            }
                        )) {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(t(funzione.nome))
                                Text(funzione.disponibile ? t(funzione.nota) : t(.inArrivo) + " · " + t(funzione.nota))
                                    .font(.footnote).foregroundStyle(.secondary)
                            }
                        }
                        .disabled(!funzione.disponibile)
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
