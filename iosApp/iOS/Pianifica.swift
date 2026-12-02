import SwiftUI
import Shared

/// La ricerca in corso nella scheda Pianifica.
@MainActor
final class PianoViaggio: ObservableObject {
    @Published var da: Stazione?
    @Published var a: Stazione?
    /// 0 = oggi, 1 = domani.
    @Published var giorno = 0
    /// nil = adesso.
    @Published var ora: Date?

    func scambia() {
        let x = da
        da = a
        a = x
    }

    func quandoMs() -> Int64 {
        var base = Date().addingTimeInterval(Double(giorno) * 86_400)
        if let ora {
            let calendario = Calendar.current
            let parti = calendario.dateComponents([.hour, .minute], from: ora)
            base = calendario.date(bySettingHour: parti.hour ?? 0, minute: parti.minute ?? 0, second: 0, of: base) ?? base
        }
        return Int64(base.timeIntervalSince1970 * 1000)
    }
}

private enum Campo: String, Identifiable {
    case da, a
    var id: String { rawValue }
}

struct VistaPianifica: View {
    @StateObject private var piano = PianoViaggio()
    @State private var scelta: Campo?

    var body: some View {
        NavigationStack {
            List {
                Section {
                    Button { scelta = .da } label: {
                        CampoStazione(etichetta: t(.partenzaDa), stazione: piano.da)
                    }
                    Button { scelta = .a } label: {
                        CampoStazione(etichetta: t(.arrivoA), stazione: piano.a)
                    }
                }
                Section {
                    Picker(t(.oggi), selection: $piano.giorno) {
                        Text(t(.oggi)).tag(0)
                        Text(t(.domani)).tag(1)
                    }
                    .pickerStyle(.segmented)
                    Toggle(t(.adesso), isOn: Binding(
                        get: { piano.ora == nil },
                        set: { piano.ora = $0 ? nil : Date() }
                    ))
                    if piano.ora != nil {
                        DatePicker(
                            t(.scegliOra),
                            selection: Binding(get: { piano.ora ?? Date() }, set: { piano.ora = $0 }),
                            displayedComponents: .hourAndMinute
                        )
                    }
                }
                Section {
                    NavigationLink {
                        VistaRisultati(
                            da: piano.da, a: piano.a, quandoMs: piano.quandoMs()
                        )
                    } label: {
                        Text(t(.cercaSoluzioni)).font(.headline)
                    }
                    .disabled(piano.da == nil || piano.a == nil)
                } footer: {
                    if piano.da == nil || piano.a == nil {
                        Text(t(.scegliPartenzaArrivo))
                    }
                }
                Section {
                    NavigationLink(t(.cercaTrenoNumero)) { VistaTreno() }
                }
            }
            .navigationTitle(t(.schedaPianifica))
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button { piano.scambia() } label: {
                        Image(systemName: "arrow.up.arrow.down")
                    }
                    .accessibilityLabel(t(.scambia))
                }
            }
            .sheet(item: $scelta) { campo in
                NavigationStack {
                    RicercaStazione(titolo: t(campo == .da ? .partenzaDa : .arrivoA)) { s in
                        if campo == .da { piano.da = s } else { piano.a = s }
                        scelta = nil
                    }
                    .toolbar {
                        ToolbarItem(placement: .cancellationAction) {
                            Button(t(.annulla)) { scelta = nil }
                        }
                    }
                }
            }
        }
    }
}

private struct CampoStazione: View {
    let etichetta: String
    let stazione: Stazione?

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(etichetta).font(.caption).foregroundStyle(.secondary)
            Text(stazione?.nomeBello ?? t(.scegliStazione))
                .font(.title3.weight(.semibold))
                .foregroundStyle(stazione == nil ? Color.secondary : Color.primary)
        }
        .padding(.vertical, 2)
    }
}

struct VistaRisultati: View {
    @EnvironmentObject private var ambiente: Ambiente
    let da: Stazione?
    let a: Stazione?
    let quandoMs: Int64
    @State private var soluzioni: [Soluzione] = []
    @State private var stato: Caricamento<Void> = .inCorso
    @State private var ids: (Int64, Int64)?
    @State private var carico = false
    @State private var giro = 0
    @State private var salvato = false

    var body: some View {
        List {
            switch stato {
            case .inCorso:
                HStack { Spacer(); ProgressView(); Spacer() }
                    .listRowBackground(Color.clear)
            case .errore:
                VStack(spacing: 12) {
                    Text(t(.erroreRete)).foregroundStyle(.secondary)
                    Button(t(.riprova)) { giro += 1 }.buttonStyle(.borderedProminent)
                }
                .frame(maxWidth: .infinity)
            case .pronto:
                // Funzione «Accessibilità e Sala Blu»: il promemoria per prenotare l'assistenza.
                if ambiente.dati.attiva(funzione: .salaBlu) {
                    Text(t(.salaBluPromemoria))
                        .font(.subheadline)
                        .foregroundStyle(Binario.avviso)
                        .listRowBackground(Binario.avvisoSfondo)
                }
                if soluzioni.isEmpty {
                    Text(t(.nessunaSoluzione)).foregroundStyle(.secondary)
                }
                ForEach(Array(soluzioni.enumerated()), id: \.offset) { _, s in
                    DisclosureGroup {
                        DettaglioSoluzione(soluzione: s)
                    } label: {
                        RigaSoluzione(soluzione: s)
                    }
                }
                Section {
                    Button(t(.altreSoluzioni)) {
                        Task { await altre() }
                    }
                    .disabled(carico)
                } footer: {
                    Text(t(.fonteLeFrecce))
                }
            }
        }
        .navigationTitle([da?.nomeBello, a?.nomeBello].compactMap { $0 }.joined(separator: " → "))
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            if let da, let a {
                ToolbarItem(placement: .topBarTrailing) {
                    let salvata = ambiente.dati.haTratta(da: da, a: a)
                    Button {
                        if salvata {
                            if let tratta = ambiente.dati.tratte().first(where: { $0.da.codice == da.codice && $0.a.codice == a.codice }) {
                                ambiente.dati.togliTratta(id: tratta.id)
                            }
                        } else {
                            _ = ambiente.dati.aggiungiTratta(da: da, a: a)
                        }
                    } label: {
                        Image(systemName: salvata ? "star.fill" : "star")
                    }
                    .accessibilityLabel(t(salvata ? .togliTratta : .salvaTratta))
                }
                if pronto && !soluzioni.isEmpty {
                    ToolbarItem(placement: .topBarTrailing) {
                        PulsanteSalvaOrario(conferma: $salvato) {
                            _ = ambiente.orari.salvaSoluzioni(da: da, a: a, soluzioni: soluzioni, adessoMs: adesso())
                        }
                    }
                }
            }
        }
        .confermaOrarioSalvato($salvato)
        .task(id: giro) { await cerca() }
    }

    private var pronto: Bool {
        if case .pronto = stato { return true }
        return false
    }

    private func cerca() async {
        guard let da, let a else { return }
        stato = .inCorso
        do {
            let idDa = try await ambiente.leFrecce.idDi(stazione: da)
            let idA = try await ambiente.leFrecce.idDi(stazione: a)
            guard let idDa, let idA else {
                stato = .errore
                return
            }
            ids = (idDa.int64Value, idA.int64Value)
            soluzioni = try await ambiente.leFrecce.soluzioni(idDa: idDa.int64Value, idA: idA.int64Value, quandoMs: quandoMs)
            stato = .pronto((), adesso())
        } catch {
            if !Task.isCancelled { stato = .errore }
        }
    }

    private func altre() async {
        guard let ids, let ultima = soluzioni.last, !carico else { return }
        carico = true
        defer { carico = false }
        do {
            let nuove = try await ambiente.leFrecce.soluzioni(idDa: ids.0, idA: ids.1, quandoMs: ultima.partenzaMs + 60_000)
            let viste = Set(soluzioni.map { "\($0.partenzaMs)-\($0.arrivoMs)" })
            soluzioni.append(contentsOf: nuove.filter { !viste.contains("\($0.partenzaMs)-\($0.arrivoMs)") })
        } catch {
            // le soluzioni già mostrate restano
        }
    }
}

struct RigaSoluzione: View {
    let soluzione: Soluzione

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack {
                Text("\(soluzione.partenza) → \(soluzione.arrivo)").font(.title3.weight(.bold))
                Spacer()
                if let prezzo = soluzione.prezzoCentesimi {
                    Text(t(.prezzoDa, Formati.shared.euro(centesimi: prezzo.int32Value)))
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(Binario.verde)
                }
            }
            Text(Formati.shared.durata(minuti: soluzione.durataMinuti) + " · " + Formati.shared.cambi(numero: soluzione.cambi))
                .font(.subheadline).foregroundStyle(.secondary)
            Text(soluzione.tratte.map { $0.nomeTreno }.joined(separator: " · ")).font(.subheadline)
        }
        .padding(.vertical, 4)
    }
}

struct DettaglioSoluzione: View {
    let soluzione: Soluzione

    var body: some View {
        ForEach(Array(soluzione.tratte.enumerated()), id: \.offset) { i, tratta in
            VStack(alignment: .leading, spacing: 4) {
                if i > 0 {
                    Text(t(.cambioA, tratta.origine)).font(.caption.weight(.semibold)).foregroundStyle(Binario.avviso)
                }
                Text("\(tratta.partenza) \(tratta.origine)")
                Text("\(tratta.arrivo) \(tratta.destinazione)")
                HStack {
                    Text([tratta.categoria, tratta.nomeTreno].filter { !$0.isEmpty }.joined(separator: " · "))
                        .font(.subheadline).foregroundStyle(.secondary)
                    Spacer()
                    if let numero = tratta.numero {
                        NavigationLink(t(.statoTreno)) {
                            VistaTrenoNumero(numero: numero.int32Value)
                        }
                        .font(.subheadline)
                        .fixedSize()
                    }
                }
            }
        }
    }
}
