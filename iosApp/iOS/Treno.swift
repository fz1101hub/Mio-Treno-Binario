import SwiftUI
import UserNotifications
import Shared

/// Cerca un treno per numero. Si apre da Pianifica e da Per te.
struct VistaTreno: View {
    @State private var testo = ""
    @State private var cercato: Int32?
    @FocusState private var attivo: Bool

    var body: some View {
        Schermata(spazio: 12) {
            GruppoRighe {
                HStack(spacing: 10) {
                    Image(systemName: "tram").foregroundStyle(Binario.testo2).accessibilityHidden(true)
                    TextField(t(.cercaTreno), text: $testo)
                        .keyboardType(.numberPad)
                        .focused($attivo)
                        .onChange(of: testo) { _, nuovo in
                            let cifre = String(nuovo.filter(\.isNumber).prefix(6))
                            if cifre != nuovo { testo = cifre }
                        }
                }
                .padding(.horizontal, 16).frame(minHeight: 56)
            }
            PulsantePrimario(testo: t(.cerca), abilitato: Int32(testo) != nil) {
                attivo = false
                cercato = Int32(testo)
            }
        }
        .navigationTitle(t(.cercaTrenoNumero))
        .navigationBarTitleDisplayMode(.inline)
        .navigationDestination(item: $cercato) { n in VistaTrenoNumero(numero: n) }
        .onAppear { attivo = cercato == nil }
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
        VistaAndamento(numero: numero) { vt in try await vt.andamentoDiOggi(numero: numero) }
    }
}

/// Le fermate di un treno sulla linea, con orari, ritardi e binari.
struct FermateTreno: View {
    let fermate: [FermataTreno]

    var body: some View {
        VStack(spacing: 0) {
            ForEach(Array(fermate.enumerated()), id: \.offset) { i, f in
                RigaLinea(
                    ora: f.ora, nome: f.nome, nota: f.nota,
                    coloreNota: f.soppressa ? Binario.errore : (f.passata ? Binario.testo2 : Binario.avviso),
                    pieno: i == 0 || i == fermate.count - 1, prima: i == 0, ultima: i == fermate.count - 1, passata: f.passata || f.soppressa,
                    coda: f.binario.map { AnyView(ChipBinario(numero: $0, confermato: f.binarioConfermato)) }
                )
            }
        }
        .padding(16)
        .scheda()
    }
}

/// Un treno con tutte le sue fermate, senza rete.
struct ContenutoTreno<Extra: View>: View {
    let d: DatiTreno
    var onSegui: () -> Void = {}
    @ViewBuilder let extra: Extra
    @State private var scelta: String?

    var body: some View {
        Schermata(spazio: 12) {
            HStack(alignment: .top, spacing: 12) {
                VStack(alignment: .leading, spacing: 4) {
                    Text(t(.ultimoRilevamentoTitolo)).font(.footnote).foregroundStyle(Binario.testo2)
                    Text(d.ultimo ?? "–").font(.callout.weight(.medium)).foregroundStyle(Binario.testo)
                    if let nome = d.prossimaNome {
                        Text(t(.prossimaFermataTitolo)).font(.footnote).foregroundStyle(Binario.testo2).padding(.top, 6)
                        prossima(nome).font(.callout.weight(.medium)).foregroundStyle(Binario.testo)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                ritardo
            }
            .padding(16)
            .scheda()
            let future = d.fermate.filter { !$0.passata && !$0.soppressa && $0.prevista != nil }
            if !future.isEmpty { aCheOra(future) }
            FermateTreno(fermate: d.fermate)
            PulsantePrimario(testo: t(d.seguito ? .smettiDiSeguire : .avvisami), azione: onSegui)
            extra
        }
    }

    private func prossima(_ nome: String) -> Text {
        let ora = d.prossimaOrario ?? ""
        guard let prevista = d.prossimaPrevista, prevista != ora else { return Text(t(.luogoAlle, nome, ora)) }
        return Text(t(.luogoAlle, nome, "").trimmingCharacters(in: .whitespaces) + " ") + Text(prevista).fontWeight(.bold).foregroundColor(Binario.avviso)
            + Text(" ") + Text(ora).font(.footnote).strikethrough().foregroundColor(Binario.testo2)
    }

    private var ritardo: some View {
        let minuti = d.ritardo?.int32Value
        let tono = Tono.ritardo(minuti, soppresso: d.soppresso)
        return VStack(spacing: 2) {
            if !d.soppresso { Text(t(.voceRitardo)).font(.caption2.weight(.bold)) }
            Text(d.soppresso ? t(.soppresso) : minuti.map { $0 > 0 ? "+\($0)′" : "0′" } ?? "–")
                .font(d.soppresso ? .footnote.weight(.bold) : .title2.weight(.bold)).lineLimit(1).minimumScaleFactor(0.6)
            Text(d.dati).font(.caption2)
        }
        .foregroundStyle(tono.colore)
        .padding(10)
        .frame(minWidth: 88)
        .background(tono.sfondo, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .accessibilityElement(children: .combine)
    }

    /// «A che ora arriva a…»: si sceglie la fermata.
    private func aCheOra(_ future: [FermataTreno]) -> some View {
        let f = future.first { $0.nome == scelta } ?? future[future.count - 1]
        return HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 2) {
                Text(t(.aCheOraArriva)).font(.footnote).foregroundStyle(Binario.testo2)
                Menu {
                    ForEach(future, id: \.nome) { x in Button(x.nome) { scelta = x.nome } }
                } label: {
                    HStack(spacing: 6) {
                        Text(f.nome).font(.callout.weight(.medium)).lineLimit(1)
                        Image(systemName: "chevron.up.chevron.down").font(.caption)
                    }
                    .foregroundStyle(Binario.verdeTesto)
                }
            }
            Spacer(minLength: 8)
            VStack(alignment: .trailing, spacing: 0) {
                let prevista = f.prevista ?? f.ora
                Text(prevista).font(.title2.weight(.bold)).monospacedDigit().foregroundStyle(prevista != f.ora ? Binario.avviso : Binario.testo)
                Text(t(.previstaAlle, f.ora)).font(.caption).foregroundStyle(Binario.testo2)
            }
        }
        .padding(16)
        .scheda()
    }
}

private struct VistaAndamento: View {
    @EnvironmentObject private var ambiente: Ambiente
    let numero: Int32
    let carica: (ViaggiaTreno) async throws -> Andamento?
    @State private var caricamento: Caricamento<Andamento?> = .inCorso
    @State private var giro = 0
    @State private var richiesta: RichiestaSegui?
    @State private var messaggio: String?

    var body: some View {
        let _ = ambiente.stato
        Group {
            switch caricamento {
            case .inCorso: vuoto(.attesa)
            case .errore: vuoto(.errore { giro += 1 })
            case .pronto(nil, _): vuoto(.testo(t(.trenoNonTrovato)))
            case .pronto(let a?, let quando):
                let seguito = Seguiti.questo(a, ambiente)
                ContenutoTreno(
                    d: SchedaTrenoKt.datiTreno(a: a, quandoMs: quando, preferito: ambiente.dati.trenoPreferito(numero: a.numero), seguito: seguito),
                    onSegui: {
                        if seguito { GestoreSegui.shared.smetti(ambiente: ambiente) }
                        else if !a.soppresso, !a.arrivato { richiesta = RichiestaSegui.companion.perTreno(a: a) }
                    }
                ) {
                    // Funzione «Stima»: solo se il treno è tra due fermate.
                    if ambiente.dati.attiva(funzione: .stima), Stima.shared.tratto(a: a) != nil { RigaStima(andamento: a) }
                    // Treno arrivato in ritardo: che cosa spetta con un biglietto singolo.
                    if let e = IndennizzoTreno.shared.esito(a: a) { SchedaIndennizzo(esito: e, andamento: a) }
                }
            }
        }
        .refreshable { await aggiorna() }
        .navigationTitle(titolo)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            if let a = caricato {
                TitoloBarra(titolo: titolo, sotto: "\(a.origineBella) → \(a.destinazioneBella)")
                ToolbarItemGroup(placement: .topBarTrailing) {
                    let preferito = ambiente.dati.trenoPreferito(numero: a.numero)
                    Button {
                        if preferito {
                            ambiente.dati.togliTrenoPreferito(numero: a.numero)
                        } else if !ambiente.dati.aggiungiTrenoPreferito(treno: SchedaTrenoKt.trenoPreferitoDa(a: a)) {
                            messaggio = t(.preferitiPieni)
                        }
                    } label: { Image(systemName: preferito ? "heart.fill" : "heart") }
                    .accessibilityLabel(t(preferito ? .togliPreferiti : .aggiungiPreferiti))
                    Button {
                        _ = ambiente.orari.salvaCorsa(andamento: a, adessoMs: adesso())
                        messaggio = t(.orarioSalvato)
                    } label: { Image(systemName: "square.and.arrow.down") }
                    .accessibilityLabel(t(.salvaOrario))
                }
            }
        }
        .sheet(item: $richiesta) { r in FoglioSegui(richiesta: r) }
        .avvisino($messaggio)
        .task(id: giro) {
            while !Task.isCancelled {
                await aggiorna()
                try? await Task.sleep(nanoseconds: 60_000_000_000)
            }
        }
    }

    private func vuoto(_ caso: StatoVuoto.Caso) -> some View {
        StatoVuoto(caso: caso).frame(maxHeight: .infinity).sfondoBinario()
    }

    private func aggiorna() async {
        do {
            caricamento = .pronto(try await carica(ambiente.viaggiaTreno), adesso())
        } catch {
            if case .pronto = caricamento {} else if !Task.isCancelled { caricamento = .errore }
        }
    }

    private var titolo: String {
        caricato.map { "\(NomiTreni.shared.lungo(categoria: $0.categoria)) \($0.numero)" } ?? String(numero)
    }

    private var caricato: Andamento? {
        if case .pronto(let a, _) = caricamento { return a }
        return nil
    }
}

/// Funzione «Stima»: alla richiesta, confronta la posizione del telefono con l'orario del tratto.
private struct RigaStima: View {
    @EnvironmentObject private var ambiente: Ambiente
    let andamento: Andamento
    @State private var testo: String?
    @State private var inCorso = false

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            if let testo {
                Text(testo).font(.callout.weight(.semibold)).foregroundStyle(Binario.testo)
                Text(t(.stimaNota)).font(.footnote).foregroundStyle(Binario.testo2)
            }
            Button {
                Task { await calcola() }
            } label: {
                Label(t(.stimaCalcola), systemImage: "location").font(.subheadline.weight(.semibold)).foregroundStyle(Binario.verdeTesto)
            }
            .buttonStyle(.plain)
            .disabled(inCorso)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
        .scheda()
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
        VStack(alignment: .leading, spacing: 10) {
            VStack(alignment: .leading, spacing: 3) {
                Text(esito.titolo).font(.title3.weight(.bold))
                Text(esito.condizione).font(.subheadline)
            }
            .foregroundStyle(Binario.ok)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(16)
            .background(Binario.okSfondo, in: RoundedRectangle(cornerRadius: 24, style: .continuous))
            TitoloGruppo(testo: t(.indennizzoTitolo))
            VStack(spacing: 0) {
                ForEach(0..<minuti.count, id: \.self) { i in
                    let tuo = i == Int(esito.fascia)
                    if i > 0 { Divisore() }
                    HStack(alignment: .firstTextBaseline, spacing: 12) {
                        Text(minuti[i]).font(.subheadline.weight(.semibold)).frame(width: 96, alignment: .leading)
                        Text(testi[i] + (tuo ? " · " + t(.indennizzoTuoCaso) : "")).font(tuo ? .subheadline.weight(.semibold) : .subheadline)
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }
                    .foregroundStyle(tuo ? Binario.ok : Binario.testo)
                    .padding(.horizontal, 16).padding(.vertical, 12)
                    .background(tuo ? Binario.tonale : Color.clear)
                    .accessibilityElement(children: .combine)
                }
            }
            .scheda()
            .clipShape(RoundedRectangle(cornerRadius: 24, style: .continuous))
            Nota(testo: t(.indennizzoRegola) + " " + t(.indennizzoNota)).padding(.horizontal, 12)
            PulsantePrimario(testo: t(esito.italo ? .indennizzoVerificaItalo : .indennizzoChiediTrenitalia)) { Apri.link(esito.link) }
            if ricordato {
                Text(t(.indennizzoRicordato)).font(.subheadline).foregroundStyle(Binario.ok).frame(maxWidth: .infinity)
            } else {
                Button(t(.indennizzoRicorda)) { ricorda() }.font(.body.weight(.semibold)).tint(Binario.verdeTesto).frame(maxWidth: .infinity, minHeight: 44)
            }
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
