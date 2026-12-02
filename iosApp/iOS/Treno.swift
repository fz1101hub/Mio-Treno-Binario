import SwiftUI
import UserNotifications
import Shared

/// Cerca un treno per numero e ne mostra l'andamento. Si apre da Pianifica e da Per te.
struct VistaTreno: View {
    @EnvironmentObject private var ambiente: Ambiente
    @State private var testo = ""
    @State private var cercato: Int32?
    @State private var giro = 0
    @State private var caricamento: Caricamento<Andamento?>?

    var body: some View {
        List {
            Section {
                HStack {
                    TextField(t(.cercaTreno), text: $testo)
                        .keyboardType(.numberPad)
                        .onSubmit(cerca)
                    Button(t(.cerca), action: cerca)
                        .buttonStyle(.borderedProminent)
                }
            }
            switch caricamento {
            case .none:
                EmptyView()
            case .some(.inCorso):
                HStack { Spacer(); ProgressView(); Spacer() }
                    .listRowBackground(Color.clear)
            case .some(.errore):
                Text(t(.erroreRete)).foregroundStyle(.secondary)
            case .some(.pronto(let andamento, let quando)):
                if let a = andamento {
                    ContenutoAndamento(andamento: a, quando: quando)
                } else {
                    Text(t(.trenoNonTrovato)).foregroundStyle(.secondary)
                }
            }
        }
        .navigationTitle(t(.cercaTrenoNumero))
        .navigationBarTitleDisplayMode(.inline)
        .task(id: "\(cercato ?? 0)-\(giro)") {
            guard let numero = cercato else { return }
            caricamento = .inCorso
            while !Task.isCancelled {
                do {
                    let a = try await ambiente.viaggiaTreno.andamentoDiOggi(numero: numero)
                    caricamento = .pronto(a, adesso())
                } catch {
                    if case .some(.pronto) = caricamento {} else if !Task.isCancelled { caricamento = .errore }
                }
                try? await Task.sleep(nanoseconds: 60_000_000_000)
            }
        }
    }

    private func cerca() {
        let cifre = testo.filter(\.isNumber)
        guard let numero = Int32(cifre) else { return }
        cercato = numero
        giro += 1
    }
}

/// Una corsa aperta dal tabellone.
struct VistaCorsa: View {
    let codiceOrigine: String
    let numero: Int32
    let dataPartenzaMs: Int64

    var body: some View {
        VistaAndamento(numero: numero) { vt in
            try await vt.andamento(codiceOrigine: codiceOrigine, numero: numero, dataPartenzaMs: dataPartenzaMs)
        }
    }
}

/// Un treno aperto da una soluzione di viaggio: la corsa di oggi con quel numero.
struct VistaTrenoNumero: View {
    let numero: Int32

    var body: some View {
        VistaAndamento(numero: numero) { vt in
            try await vt.andamentoDiOggi(numero: numero)
        }
    }
}

private struct VistaAndamento: View {
    @EnvironmentObject private var ambiente: Ambiente
    let numero: Int32
    let carica: (ViaggiaTreno) async throws -> Andamento?
    @State private var caricamento: Caricamento<Andamento?> = .inCorso
    @State private var giro = 0
    @State private var salvato = false

    var body: some View {
        List {
            switch caricamento {
            case .inCorso:
                HStack { Spacer(); ProgressView(); Spacer() }
                    .listRowBackground(Color.clear)
            case .errore:
                VStack(spacing: 12) {
                    Text(t(.erroreRete)).foregroundStyle(.secondary)
                    Button(t(.riprova)) { giro += 1 }.buttonStyle(.borderedProminent)
                }
                .frame(maxWidth: .infinity)
            case .pronto(let andamento, let quando):
                if let a = andamento {
                    // Funzione «Stima»: solo se il treno è tra due fermate.
                    if ambiente.dati.attiva(funzione: .stima) && Stima.shared.tratto(a: a) != nil {
                        RigaStima(andamento: a)
                    }
                    ContenutoAndamento(andamento: a, quando: quando)
                } else {
                    Text(t(.trenoNonTrovato)).foregroundStyle(.secondary)
                }
            }
        }
        .navigationTitle(titolo)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            if let a = caricato, !a.soppresso, !a.arrivato {
                ToolbarItem(placement: .topBarTrailing) {
                    let seguito = ambiente.dati.trenoSeguito(adessoMs: adesso())
                    let questo = seguito != nil && seguito?.numero == a.numero && seguito?.dataPartenzaMs == a.dataPartenzaMs
                    Button {
                        if questo {
                            GestoreSegui.shared.smetti(ambiente: ambiente)
                        } else {
                            GestoreSegui.shared.segui(a, ambiente: ambiente)
                        }
                    } label: {
                        Image(systemName: questo ? "bell.fill" : "bell")
                    }
                    .accessibilityLabel(t(questo ? .smettiDiSeguire : .segui))
                }
            }
            if let a = caricato {
                ToolbarItem(placement: .topBarTrailing) {
                    PulsanteSalvaOrario(conferma: $salvato) {
                        _ = ambiente.orari.salvaCorsa(andamento: a, adessoMs: adesso())
                    }
                }
            }
        }
        .confermaOrarioSalvato($salvato)
        .task(id: giro) {
            while !Task.isCancelled {
                do {
                    let a = try await carica(ambiente.viaggiaTreno)
                    caricamento = .pronto(a, adesso())
                } catch {
                    if case .pronto = caricamento {} else if !Task.isCancelled { caricamento = .errore }
                }
                try? await Task.sleep(nanoseconds: 60_000_000_000)
            }
        }
    }

    private var titolo: String {
        if let a = caricato { return "\(a.categoria) \(numero)" }
        return String(numero)
    }

    private var caricato: Andamento? {
        if case .pronto(let a, _) = caricamento { return a }
        return nil
    }
}

/// Riepilogo e fermate di un treno, da mettere dentro una List.
struct ContenutoAndamento: View {
    let andamento: Andamento
    let quando: Int64

    var body: some View {
        Section {
            VStack(alignment: .leading, spacing: 6) {
                Text("\(andamento.categoria) \(andamento.numero)").font(.subheadline).foregroundStyle(.secondary)
                Text("\(andamento.origineBella) → \(andamento.destinazioneBella)").font(.title3.weight(.bold))
                HStack {
                    EtichettaRitardo(ritardo: andamento.ritardo, soppresso: andamento.soppresso)
                    if andamento.arrivato {
                        Text(t(.arrivato)).foregroundStyle(.secondary)
                    } else if andamento.nonPartito {
                        Text(t(.nonPartito)).foregroundStyle(.secondary)
                    }
                }
                if let luogo = andamento.ultimoRilevamentoLuogo, let ora = andamento.ultimoRilevamentoMs, ora.int64Value > 0 {
                    Text(t(.ultimoRilevamento, NomiStazioni.shared.bello(nome: luogo), oraMinuti(ora.int64Value)))
                        .font(.subheadline)
                }
                Text(t(.aggiornatoAlle, oraMinuti(quando))).font(.caption).foregroundStyle(.secondary)
            }
            .padding(.vertical, 4)
        }
        // Treno arrivato in ritardo: che cosa spetta con un biglietto singolo.
        if let e = IndennizzoTreno.shared.esito(a: andamento) {
            SchedaIndennizzo(esito: e, andamento: andamento)
        }
        Section(t(.fermate)) {
            ForEach(Array(andamento.fermate.enumerated()), id: \.offset) { _, fermata in
                RigaFermata(fermata: fermata)
            }
        }
    }
}

private struct RigaFermata: View {
    let fermata: Fermata

    var body: some View {
        let orario = fermata.orarioProgrammatoMs.map { oraMinuti($0.int64Value) } ?? "–"
        let attenuata = fermata.passata || fermata.soppressa
        HStack(alignment: .firstTextBaseline, spacing: 12) {
            Text(orario).font(.headline).frame(width: 52, alignment: .leading)
            VStack(alignment: .leading, spacing: 2) {
                Text(fermata.nomeBello).strikethrough(fermata.soppressa)
                if fermata.soppressa {
                    Text(t(.fermataSoppressa)).font(.caption).foregroundStyle(Binario.errore)
                } else if fermata.ritardo > 0 {
                    Text(t(.ritardoMinuti, String(fermata.ritardo))).font(.caption).foregroundStyle(Binario.avviso)
                }
            }
            Spacer()
            if let b = fermata.binario {
                Text(t(.binario, b)).font(.subheadline)
            }
        }
        .foregroundStyle(attenuata ? .secondary : .primary)
        .accessibilityElement(children: .combine)
    }
}

/// Funzione «Stima»: alla richiesta, confronta la posizione del telefono con l'orario del tratto.
private struct RigaStima: View {
    @EnvironmentObject private var ambiente: Ambiente
    let andamento: Andamento
    @State private var testo: String?
    @State private var inCorso = false

    var body: some View {
        Section {
            if let testo {
                VStack(alignment: .leading, spacing: 2) {
                    Text(testo).font(.headline)
                    Text(t(.stimaNota)).font(.caption).foregroundStyle(.secondary)
                }
            }
            Button {
                Task { await calcola() }
            } label: {
                Label(t(.stimaCalcola), systemImage: "location")
            }
            .disabled(inCorso)
        }
    }

    private func calcola() async {
        inCorso = true
        defer { inCorso = false }
        guard let posizione = await PosizioneTelefono.shared.attuale() else {
            testo = t(.stimaNoPosizione)
            return
        }
        let minuti = try? await Stima.shared.stima(
            viaggiaTreno: ambiente.viaggiaTreno, a: andamento, tu: posizione, adessoMs: adesso()
        )
        if let m = minuti {
            testo = Stima.shared.testo(minuti: m.int32Value)
        } else {
            testo = t(.stimaLontano)
        }
    }
}

/// Che cosa spetta per un treno arrivato in ritardo, con le tre fasce e dove chiederlo.
private struct SchedaIndennizzo: View {
    let esito: EsitoIndennizzo
    let andamento: Andamento
    @State private var ricordato = false

    var body: some View {
        let minuti = IndennizzoTreno.shared.fasceMinuti()
        let testi = IndennizzoTreno.shared.fasceTesti()
        Section {
            VStack(alignment: .leading, spacing: 4) {
                Text(esito.titolo).font(.title3.weight(.bold)).foregroundStyle(Binario.ok)
                Text(esito.condizione).font(.subheadline)
            }
            ForEach(0..<minuti.count, id: \.self) { i in
                let tuo = i == Int(esito.fascia)
                HStack(alignment: .firstTextBaseline) {
                    Text(minuti[i]).frame(width: 88, alignment: .leading)
                    Text(testi[i] + (tuo ? " · " + t(.indennizzoTuoCaso) : ""))
                        .foregroundStyle(tuo ? Binario.ok : Color.secondary)
                }
                .font(tuo ? .subheadline.weight(.semibold) : .subheadline)
                .accessibilityElement(children: .combine)
            }
            if let url = URL(string: esito.link) {
                Link(t(esito.italo ? .indennizzoVerificaItalo : .indennizzoChiediTrenitalia), destination: url)
            }
            if ricordato {
                Text(t(.indennizzoRicordato)).foregroundStyle(Binario.ok)
            } else {
                Button(t(.indennizzoRicorda)) { ricorda() }
            }
        } header: {
            Text(t(.indennizzoTitolo))
        } footer: {
            Text(t(.indennizzoRegola) + " " + t(.indennizzoNota))
        }
    }

    /// Una notifica alle 20 (o tra un'ora, se le 20 sono passate).
    private func ricorda() {
        let ora = adesso()
        let d = OraRoma.shared.daEpoch(epochMs: ora)
        let stasera = OraRoma.shared.aEpoch(anno: d.anno, mese: d.mese, giorno: d.giorno, ora: 20, minuto: 0)
        let quando = stasera > ora ? stasera : ora + 3_600_000
        let titolo = t(.indennizzoPromemoria, "\(andamento.categoria) \(andamento.numero)")
        let corpo = esito.titolo + " " + esito.condizione
        let id = "indennizzo-\(andamento.numero)-\(andamento.dataPartenzaMs)"
        let parti = Calendar.current.dateComponents(
            [.year, .month, .day, .hour, .minute], from: Date(timeIntervalSince1970: Double(quando) / 1000)
        )
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) { concesso, _ in
            guard concesso else { return }
            let contenuto = UNMutableNotificationContent()
            contenuto.title = titolo
            contenuto.body = corpo
            contenuto.sound = .default
            UNUserNotificationCenter.current().add(UNNotificationRequest(
                identifier: id, content: contenuto, trigger: UNCalendarNotificationTrigger(dateMatching: parti, repeats: false)
            ))
        }
        ricordato = true
    }
}
