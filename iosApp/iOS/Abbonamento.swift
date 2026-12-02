import Shared
import SwiftUI

/// Abbonamento: quello attuale, il promemoria per il rinnovo, le spese per il 730 e l'aggiunta di uno nuovo.
struct VistaAbbonamento: View {
    @EnvironmentObject private var ambiente: Ambiente
    @State private var aggiungi = false

    var body: some View {
        let abbonamenti = ambiente.dati.abbonamentiDa(stato: ambiente.stato)
        let ora = adesso()
        let attuale = abbonamenti.first { $0.valido(adessoMs: ora) } ?? abbonamenti.first
        List {
            if let attuale {
                Section {
                    SchedaAbbonamento(abbonamento: attuale, ora: ora)
                        .listRowInsets(EdgeInsets())
                        .listRowBackground(Color.clear)
                }
                Section {
                    Picker(t(.promemoriaRinnovo), selection: anticipo) {
                        ForEach([0, 1, 3, 7], id: \.self) { giorni in
                            Text(testoAnticipo(giorni)).tag(giorni)
                        }
                    }
                }
                Section {
                    Button(t(.abbonamentoTogli), role: .destructive) {
                        ambiente.dati.togliAbbonamento(id: attuale.id)
                    }
                }
            } else {
                Section {
                    Text(t(.abbonamentoNessuno)).foregroundStyle(.secondary)
                }
            }
            if ambiente.dati.attiva(funzione: .bonus) {
                Section {
                    ForEach(mesiBonus(ora), id: \.self) { coppia in
                        let esito = BonusAbbonamento.shared.mese(
                            viaggi: ambiente.viaggi, abbonamento: attuale, anno: Int32(coppia[0]), mese: Int32(coppia[1])
                        )
                        VStack(alignment: .leading, spacing: 4) {
                            Text(BonusAbbonamento.shared.descrizione(e: esito))
                            Text(BonusAbbonamento.shared.verdetto(e: esito))
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(esito.spetta ? Binario.ok : Color.secondary)
                        }
                    }
                } header: {
                    Text(t(.funzioneBonus))
                } footer: {
                    Text(t(.bonusNota))
                }
            }
            if ambiente.dati.attiva(funzione: .spese) && !abbonamenti.isEmpty {
                Section {
                    let anni = Array(Set(abbonamenti.map { $0.annoAcquisto })).sorted(by: >).prefix(2)
                    ForEach(Array(anni), id: \.self) { anno in
                        VStack(alignment: .leading, spacing: 4) {
                            Text(Spese730.shared.riassunto(abbonamenti: abbonamenti, anno: anno))
                            let senza = Spese730.shared.senzaPrezzo(abbonamenti: abbonamenti, anno: anno)
                            if senza > 0 {
                                Text(t(.spese730SenzaPrezzo, String(senza)))
                                    .font(.footnote)
                                    .foregroundStyle(Binario.avviso)
                            }
                        }
                    }
                } header: {
                    Text(t(.funzioneSpese))
                } footer: {
                    Text(t(.spese730Nota))
                }
            }
            Section {
                Button(t(.abbonamentoAggiungi)) { aggiungi = true }
            }
        }
        .navigationTitle(t(.abbonamentoTitolo))
        .sheet(isPresented: $aggiungi) {
            VistaNuovoAbbonamento().environmentObject(ambiente)
        }
    }

    /// Questo mese e quello prima, come [anno, mese].
    private func mesiBonus(_ ora: Int64) -> [[Int]] {
        let oggi = OraRoma.shared.daEpoch(epochMs: ora)
        let anno = Int(oggi.anno)
        let mese = Int(oggi.mese)
        return [[anno, mese], mese == 1 ? [anno - 1, 12] : [anno, mese - 1]]
    }

    private var anticipo: Binding<Int> {
        Binding(
            get: { Int(ambiente.dati.anticipoRinnovo) },
            set: { ambiente.dati.anticipoRinnovo = Int32($0) }
        )
    }
}

func testoAnticipo(_ giorni: Int) -> String {
    switch giorni {
    case 0: return t(.promemoriaNessuno)
    case 1: return t(.unGiornoPrima)
    default: return t(.giorniPrima, String(giorni))
    }
}

/// La tessera verde con tratta, tipo e scadenza.
struct SchedaAbbonamento: View {
    let abbonamento: Abbonamento
    let ora: Int64

    var body: some View {
        let giorni = Int(abbonamento.giorniAllaScadenza(adessoMs: ora))
        let colori = aspetto(giorni: giorni)
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                Text(t(abbonamento.tipoAbbonamento.nome))
                    .font(.subheadline)
                    .foregroundStyle(.white.opacity(0.85))
                Spacer()
                Text(abbonamento.stato(adessoMs: ora))
                    .font(.subheadline.bold())
                    .foregroundStyle(colori.0)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 2)
                    .background(colori.1, in: Capsule())
            }
            Text(abbonamento.nome)
                .font(.title3.bold())
                .foregroundStyle(.white)
            Text(abbonamento.validoFino)
                .foregroundStyle(.white.opacity(0.85))
        }
        .padding(18)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Binario.verde, in: RoundedRectangle(cornerRadius: 24))
        .accessibilityElement(children: .combine)
    }

    private func aspetto(giorni: Int) -> (Color, Color) {
        if giorni < 0 { return (Binario.errore, Binario.erroreSfondo) }
        if giorni <= 7 { return (Binario.avviso, Binario.avvisoSfondo) }
        return (Binario.ok, Binario.okSfondo)
    }
}

/// Foglio per aggiungere un abbonamento: tipo, tratta (tra quelle salvate), primo giorno e prezzo.
struct VistaNuovoAbbonamento: View {
    @EnvironmentObject private var ambiente: Ambiente
    @Environment(\.dismiss) private var chiudi
    @State private var tipo: TipoAbbonamento = .mensile
    @State private var idTratta: String?
    @State private var inizio = Date()
    @State private var prezzo = ""

    var body: some View {
        let tratte = ambiente.dati.tratteDa(stato: ambiente.stato)
        let scelta = tratte.first { $0.id == idTratta }
        NavigationStack {
            Form {
                Section(t(.abbonamentoTipo)) {
                    Picker(t(.abbonamentoTipo), selection: $tipo) {
                        ForEach(TipoAbbonamento.companion.tutti, id: \.self) { tipo in
                            Text(t(tipo.nome)).tag(tipo)
                        }
                    }
                    .pickerStyle(.segmented)
                    .labelsHidden()
                }
                Section(t(.abbonamentoScegliTratta)) {
                    if tratte.isEmpty {
                        Text(t(.abbonamentoSenzaTratte)).foregroundStyle(.secondary)
                    } else {
                        Picker(t(.abbonamentoScegliTratta), selection: $idTratta) {
                            ForEach(tratte, id: \.id) { tratta in
                                Text(tratta.nome).tag(Optional(tratta.id))
                            }
                        }
                        .pickerStyle(.inline)
                        .labelsHidden()
                    }
                }
                Section {
                    DatePicker(t(.abbonamentoInizio), selection: $inizio, displayedComponents: .date)
                    TextField(t(.abbonamentoPrezzo), text: $prezzo)
                        .keyboardType(.decimalPad)
                }
            }
            .navigationTitle(t(.abbonamentoAggiungi))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(t(.annulla)) { chiudi() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(t(.salva)) {
                        if let scelta { salva(tratta: scelta) }
                    }
                    .disabled(scelta == nil)
                }
            }
            .onAppear {
                if idTratta == nil { idTratta = tratte.first?.id }
            }
        }
    }

    private func salva(tratta: Tratta) {
        // Il giorno scelto sul calendario del telefono, a mezzogiorno ora italiana: nessun salto di fuso.
        let parti = Calendar.current.dateComponents([.year, .month, .day], from: inizio)
        let inizioMs = OraRoma.shared.aEpoch(
            anno: Int32(parti.year ?? 2026), mese: Int32(parti.month ?? 1), giorno: Int32(parti.day ?? 1),
            ora: 12, minuto: 0
        )
        let abbonamento = Abbonamento.companion.nuovo(
            tipo: tipo, da: tratta.da, a: tratta.a, inizioMs: inizioMs, prezzoCentesimi: centesimi(prezzo)
        )
        ambiente.dati.salvaAbbonamento(abbonamento: abbonamento)
        chiudi()
    }

    /// "35", "35,50", "35.5" → centesimi; vuoto o non valido → nil.
    private func centesimi(_ testo: String) -> KotlinInt? {
        let pulito = testo.trimmingCharacters(in: .whitespaces).replacingOccurrences(of: ",", with: ".")
        guard let valore = Double(pulito), valore > 0 else { return nil }
        return KotlinInt(int: Int32((valore * 100).rounded()))
    }
}
