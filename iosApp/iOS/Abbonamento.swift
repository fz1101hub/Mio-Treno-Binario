import Shared
import SwiftUI

/// Abbonamento come nella tavola iOS-Abbonamento.
struct ContenutoAbbonamento: View {
    let p: PaginaAbbonamento
    @Binding var anticipo: Int32
    @Binding var partiDaTratta: Bool
    @Binding var soloValidi: Bool
    var conto: ContoVista?
    var onConto: (String?, String?, Int32?) -> Void = { _, _, _ in }
    var onBonus: () -> Void = {}
    var onSpese: () -> Void = {}
    var onCerca: () -> Void = {}
    var onRimuovi: () -> Void = {}

    var body: some View {
        Schermata {
            SchedaScura {
                VStack(alignment: .leading, spacing: 6) {
                    HStack(spacing: 8) {
                        Text(p.tipo).font(.footnote.weight(.semibold)).foregroundStyle(Binario.scuroTesto2)
                        Spacer(minLength: 8)
                        EtichettaScadenza(testo: p.stato, giorni: p.giorni)
                    }
                    Text(p.abbonamento.nome).font(.title2.weight(.bold))
                    Text(p.validoFino).font(.subheadline).foregroundStyle(Binario.scuroTesto2)
                }
            }
            .accessibilityElement(children: .combine)
            TitoloGruppo(testo: t(.promemoriaRinnovo))
            Selettore(
                voci: [VoceScelta(Int32(0), t(.promemoriaNessuno))] + [1, 3, 7].map { VoceScelta(Int32($0), $0 == 1 ? t(.unGiorno) : t(.giorniN, String($0))) },
                scelta: $anticipo
            )
            if let nota = p.notaPromemoria { Nota(testo: nota).padding(.horizontal, 12) }
            TitoloGruppo(testo: t(.nelleRicerche))
            GruppoRighe {
                RigaInterruttore(titolo: t(.partiDaTratta), sotto: p.notaTratta, acceso: $partiDaTratta)
                RigaInterruttore(titolo: t(.soloValidi), sotto: t(.soloValidiNota), acceso: $soloValidi)
            }
            if p.statoBonus != nil || p.statoSpese != nil {
                TitoloGruppo(testo: t(.soldi))
                GruppoRighe {
                    if let bonus = p.statoBonus {
                        Button(action: onBonus) { RigaMenu(titolo: t(.funzioneBonus), sotto: bonus, coloreSotto: p.bonusBuono ? Binario.verdeTesto : Binario.testo2) }
                            .buttonStyle(.plain)
                    }
                    if let spese = p.statoSpese {
                        Button(action: onSpese) { RigaMenu(titolo: t(.funzioneSpese), sotto: spese) }.buttonStyle(.plain)
                    }
                }
            }
            if let conto { SchedaConto(conto: conto, onConto: onConto) }
            Nota(testo: t(.abbonamentoRinnovaNota)).padding(.horizontal, 12)
            PulsantePrimario(testo: t(.cercaUnTreno), azione: onCerca).padding(.top, 4)
            Button(t(.abbonamentoTogli), action: onRimuovi)
                .font(.body).tint(Binario.errore).frame(maxWidth: .infinity, minHeight: 44)
        }
    }
}

/// «Ti conviene l'abbonamento?»: i tre numeri, da correggere, e la risposta.
struct SchedaConto: View {
    let conto: ContoVista
    let onConto: (String?, String?, Int32?) -> Void

    var body: some View {
        TitoloGruppo(testo: t(.contoTitolo))
        VStack(alignment: .leading, spacing: 12) {
            Text(conto.tratta).font(.callout.weight(.semibold)).foregroundStyle(Binario.testo)
            HStack(alignment: .top, spacing: 10) {
                CampoPrezzo(etichetta: t(.contoBiglietto), valore: conto.biglietto) { onConto($0, nil, nil) }
                CampoPrezzo(etichetta: t(.contoMese), valore: conto.mese) { onConto(nil, $0, nil) }
            }
            .id(conto.tratta)
            Stepper(value: Binding(get: { conto.viaggi }, set: { onConto(nil, nil, $0) }), in: 1...200) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(t(.contoViaggi) + ": \(conto.viaggi)").font(.callout).monospacedDigit().foregroundStyle(Binario.testo)
                    Text(conto.notaViaggi).font(.footnote).foregroundStyle(Binario.testo2)
                }
            }
            if let titolo = conto.titolo {
                Riquadro(titolo: titolo, testo: [conto.testo, conto.soglia].compactMap { $0 }.joined(separator: "\n"), tono: conto.conviene ? .ok : .neutro)
            }
            Text(t(.contoNota)).font(.footnote).foregroundStyle(Binario.testo2)
        }
        .padding(16)
        .scheda()
    }
}

/// Un prezzo che si può correggere; quello trovato da solo arriva finché non si scrive.
private struct CampoPrezzo: View {
    let etichetta: String
    let valore: String
    let onScritto: (String) -> Void
    @State private var testo = ""
    @State private var toccato = false

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(etichetta).font(.footnote).foregroundStyle(Binario.testo2)
            HStack(spacing: 4) {
                TextField("–", text: Binding(get: { toccato ? testo : valore }, set: { nuovo in
                    let pulito = String(nuovo.filter { $0.isNumber || $0 == "," || $0 == "." }.prefix(7))
                    guard pulito != (toccato ? testo : valore) else { return }
                    toccato = true
                    testo = pulito
                    onScritto(pulito)
                }))
                .keyboardType(.decimalPad).font(.body.weight(.semibold)).monospacedDigit()
                .accessibilityLabel(etichetta)
                Text("€").font(.body).foregroundStyle(Binario.testo2)
            }
            .padding(.horizontal, 12).frame(minHeight: 44)
            .background(Binario.riempimento, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// «Scade tra 6 giorni»: ambra vicino alla scadenza, rosso se è scaduto, verde chiaro altrimenti.
struct EtichettaScadenza: View {
    let testo: String
    let giorni: Int32

    var body: some View {
        if giorni < 0 {
            Etichetta(testo: testo, colore: Binario.errore, sfondo: Binario.erroreSfondo)
        } else if giorni <= 7 {
            Etichetta(testo: testo, colore: Color(esadecimale: 0x5A3000), sfondo: Binario.ambra)
        } else {
            Etichetta(testo: testo, colore: Binario.scuro, sfondo: Binario.scuroTesto2)
        }
    }
}

struct VistaAbbonamento: View {
    @EnvironmentObject private var ambiente: Ambiente
    @EnvironmentObject private var piano: PianoViaggio
    @Binding var percorso: [DestinazionePerTe]
    let onCerca: () -> Void
    @State private var aggiungi = false
    @State private var conferma = false
    /// Il biglietto di domani su lefrecce.it, per «Ti conviene?».
    @State private var trovato: KotlinInt?

    var body: some View {
        let dati = ambiente.dati
        let conto = Abbonamenti.shared.conto(dati: dati, stato: ambiente.stato, viaggi: ambiente.viaggi, trovato: trovato, adessoMs: adesso())
        let scrivi: (String?, String?, Int32?) -> Void = { biglietto, mese, quanti in
            guard let conto else { return }
            Abbonamenti.shared.scriviConto(dati: dati, c: conto, biglietto: biglietto, mese: mese, viaggi: quanti.map { KotlinInt(int: $0) })
        }
        let pagina = Abbonamenti.shared.pagina(dati: dati, abbonamenti: dati.abbonamentiDa(stato: ambiente.stato), viaggi: ambiente.viaggi, adessoMs: adesso())
        Group {
            if let pagina {
                ContenutoAbbonamento(
                    p: pagina,
                    anticipo: Binding(get: { dati.anticipoRinnovo }, set: { nuovo in
                        dati.anticipoRinnovo = nuovo
                        if nuovo > 0 { Task { await Permessi.notifiche() } }
                    }),
                    partiDaTratta: Binding(get: { dati.partiDaAbbonamento }, set: { dati.partiDaAbbonamento = $0 }),
                    soloValidi: Binding(get: { dati.soloTreniValidi }, set: { dati.soloTreniValidi = $0 }),
                    conto: conto, onConto: scrivi,
                    onBonus: { percorso.append(.bonus) },
                    onSpese: { percorso.append(.spese) },
                    onCerca: {
                        // Pianifica con le stazioni dell'abbonamento, nel verso del momento.
                        let ritorno = dati.ritornoDalle13 && OraRoma.shared.daEpoch(epochMs: adesso()).ora >= Tratta.companion.ORA_RITORNO
                        piano.da = ritorno ? pagina.abbonamento.a : pagina.abbonamento.da
                        piano.a = ritorno ? pagina.abbonamento.da : pagina.abbonamento.a
                        onCerca()
                    },
                    onRimuovi: { conferma = true }
                )
                .confirmationDialog(t(.abbonamentoTogli), isPresented: $conferma, titleVisibility: .visible) {
                    Button(t(.abbonamentoTogli), role: .destructive) { dati.togliAbbonamento(id: pagina.abbonamento.id) }
                    Button(t(.annulla), role: .cancel) {}
                }
            } else {
                Schermata {
                    StatoVuoto(caso: .testo(t(.abbonamentoNessuno)))
                    PulsantePrimario(testo: t(.abbonamentoAggiungi)) { aggiungi = true }
                    if let conto { SchedaConto(conto: conto, onConto: scrivi) }
                }
            }
        }
        .navigationTitle(t(.abbonamentoTitolo))
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            if pagina != nil {
                ToolbarItem(placement: .topBarTrailing) {
                    Button { aggiungi = true } label: { Image(systemName: "plus") }.accessibilityLabel(t(.abbonamentoAggiungi))
                }
            }
        }
        .sheet(isPresented: $aggiungi) { VistaNuovoAbbonamento().environmentObject(ambiente) }
        .task(id: conto?.tratta) {
            guard let conto, conto.biglietto.isEmpty else { return }
            trovato = try? await Conviene.shared.biglietto(leFrecce: ambiente.leFrecce, da: conto.da, a: conto.a, veloce: conto.veloce, adessoMs: adesso())
        }
    }
}

/// «Indennizzo dell'abbonamento» come nella tavola iOS-Bonus.
struct ContenutoBonus: View {
    let p: PaginaBonus
    @Binding var ricorda: Bool
    var onSito: () -> Void = {}

    var body: some View {
        Schermata {
            SchedaScura {
                VStack(alignment: .leading, spacing: 6) {
                    Text(p.etichetta).font(.footnote.weight(.semibold)).foregroundStyle(Binario.scuroTesto2)
                    Text(p.titolo).font(.title.weight(.bold))
                    ForEach(Array(p.righe.enumerated()), id: \.offset) { _, r in Text(r).font(.subheadline).foregroundStyle(Binario.scuroTesto2) }
                }
            }
            .accessibilityElement(children: .combine)
            if p.conDati {
                VStack(alignment: .leading, spacing: 8) {
                    HStack {
                        Text(t(.bonusOltre15)).font(.callout.weight(.semibold)).foregroundStyle(Binario.testo)
                        Spacer(minLength: 8)
                        Text(p.percentuale).font(.title2.weight(.bold)).foregroundStyle(p.spetta ? Binario.avviso : Binario.ok)
                    }
                    Text(p.suViaggi).font(.footnote).foregroundStyle(Binario.testo2)
                    grafico
                }
                .padding(16)
                .scheda()
            }
            TitoloGruppo(testo: t(.comeSiChiede))
            GruppoRighe {
                passo("1", t(.bonusPasso1))
                passo("2", t(.bonusPasso2))
                RigaInterruttore(titolo: p.ricorda, sotto: t(.conUnaNotifica), acceso: $ricorda)
            }
            PulsantePrimario(testo: t(.apriSitoTrenitalia), azione: onSito).padding(.top, 6)
            Nota(testo: t(.bonusRegola)).padding(.horizontal, 12)
        }
    }

    private func passo(_ n: String, _ testo: String) -> some View {
        HStack(alignment: .top, spacing: 16) {
            Text(n).font(.callout.weight(.bold)).foregroundStyle(Binario.verdeTesto)
            Text(testo).font(.callout).foregroundStyle(Binario.testo).frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(.horizontal, 16).padding(.vertical, 12)
        .accessibilityElement(children: .combine)
    }

    /// Le barre dei mesi e la soglia del 10%, tratteggiata.
    private var grafico: some View {
        let alto: CGFloat = 120
        let massimo = CGFloat(max(p.massimo, 1))
        return VStack(spacing: 6) {
            ZStack(alignment: .bottom) {
                HStack(alignment: .bottom, spacing: 6) {
                    ForEach(Array(p.mesi.enumerated()), id: \.offset) { _, m in
                        UnevenRoundedRectangle(topLeadingRadius: 6, topTrailingRadius: 6)
                            .fill(m.oltreSoglia ? Binario.barraAvviso : Binario.barraVerde)
                            .frame(maxWidth: .infinity)
                            .frame(height: max(3, alto * CGFloat(m.percentuale) / massimo))
                    }
                }
                Linea().stroke(Binario.testo, style: StrokeStyle(lineWidth: 2, dash: [6, 4])).frame(height: 2)
                    .overlay(alignment: .bottomLeading) {
                        Text(t(.bonusSoglia)).font(.caption2.weight(.bold)).foregroundStyle(Binario.testo)
                            .padding(.horizontal, 4).background(Binario.scheda).offset(y: -5)
                    }
                    .offset(y: -alto * 10 / massimo)
            }
            .frame(height: alto, alignment: .bottom)
            HStack(spacing: 6) {
                ForEach(Array(p.mesi.enumerated()), id: \.offset) { _, m in
                    Text(m.iniziale).font(.caption2).foregroundStyle(Binario.testo2).frame(maxWidth: .infinity)
                }
            }
        }
        .accessibilityElement()
        .accessibilityLabel(p.mesi.map { "\($0.nome) \($0.percentuale)%" }.joined(separator: ", "))
    }
}

/// Una linea orizzontale, per i tratteggi.
struct Linea: Shape {
    func path(in rect: CGRect) -> Path {
        Path { p in
            p.move(to: CGPoint(x: rect.minX, y: rect.midY))
            p.addLine(to: CGPoint(x: rect.maxX, y: rect.midY))
        }
    }
}

struct VistaBonus: View {
    @EnvironmentObject private var ambiente: Ambiente

    var body: some View {
        let dati = ambiente.dati
        let ora = adesso()
        Group {
            if let a = Abbonamenti.shared.attuale(abbonamenti: dati.abbonamentiDa(stato: ambiente.stato), adessoMs: ora) {
                ContenutoBonus(
                    p: Abbonamenti.shared.bonus(a: a, viaggi: ambiente.viaggi),
                    ricorda: Binding(get: { dati.ricordaIndennizzo }, set: { dati.ricordaIndennizzo = $0 }),
                    onSito: { Apri.link(IndennizzoTreno.shared.TRENITALIA) }
                )
            } else {
                Schermata { StatoVuoto(caso: .testo(t(.abbonamentoNessuno))) }
            }
        }
        .navigationTitle(t(.funzioneBonus))
        .navigationBarTitleDisplayMode(.inline)
    }
}

/// «Spese per il 730» come nella tavola iOS-Spese730.
struct ContenutoSpese: View {
    let anni: [Int32]
    @Binding var anno: Int32
    let p: PaginaSpese
    @Binding var ricorda: Bool
    var onAggiungi: () -> Void = {}

    var body: some View {
        Schermata {
            Selettore(voci: anni.map { VoceScelta($0, String($0)) }, scelta: $anno)
            SchedaScura {
                VStack(alignment: .leading, spacing: 6) {
                    Text(p.etichetta).font(.footnote.weight(.semibold)).foregroundStyle(Binario.scuroTesto2)
                    HStack(alignment: .firstTextBaseline, spacing: 10) {
                        Text(p.detrazione).font(.largeTitle.weight(.bold))
                        Text(t(.diDetrazione)).font(.callout).foregroundStyle(Binario.scuroTesto2)
                    }
                    Text(p.sotto).font(.subheadline)
                }
            }
            .accessibilityElement(children: .combine)
            TitoloGruppo(testo: t(.abbonamentiAnno))
            GruppoRighe {
                ForEach(Array(p.voci.enumerated()), id: \.offset) { _, v in
                    HStack(spacing: 12) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(v.nome).font(.callout).foregroundStyle(Binario.testo)
                            Text(v.nota).font(.footnote).foregroundStyle(v.avviso ? Binario.avviso : Binario.testo2)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        if let prezzo = v.prezzo { Text(prezzo).font(.callout.weight(.semibold)).foregroundStyle(Binario.testo) }
                    }
                    .padding(.horizontal, 16).padding(.vertical, 10).frame(minHeight: 60)
                    .accessibilityElement(children: .combine)
                }
                Button(action: onAggiungi) { RigaMenu(titolo: t(.abbonamentoAggiungi), freccia: false, coloreTitolo: Binario.verdeTesto) }.buttonStyle(.plain)
            }
            GruppoRighe { RigaInterruttore(titolo: t(.ricordamiPrimavera), sotto: t(.ricordamiPrimaveraNota), acceso: $ricorda) }.padding(.top, 8)
            Nota(testo: t(.seManca) + " " + t(.seMancaTesto)).padding(.horizontal, 12)
            Nota(testo: t(.conservaRicevute) + " " + t(.conservaRicevuteTesto)).padding(.horizontal, 12)
            Nota(testo: t(.speseRegola)).padding(.horizontal, 12)
        }
    }
}

struct VistaSpese: View {
    @EnvironmentObject private var ambiente: Ambiente
    @State private var anno = OraRoma.shared.daEpoch(epochMs: adesso()).anno
    @State private var aggiungi = false

    var body: some View {
        let dati = ambiente.dati
        let abbonamenti = dati.abbonamentiDa(stato: ambiente.stato)
        let oggi = OraRoma.shared.daEpoch(epochMs: adesso()).anno
        ContenutoSpese(
            anni: [oggi, oggi - 1], anno: $anno, p: Abbonamenti.shared.spese(abbonamenti: abbonamenti, anno: anno),
            ricorda: Binding(get: { dati.ricorda730 }, set: { dati.ricorda730 = $0 }),
            onAggiungi: { aggiungi = true }
        )
        .navigationTitle(t(.funzioneSpese))
        .navigationBarTitleDisplayMode(.inline)
        .sheet(isPresented: $aggiungi) { VistaNuovoAbbonamento().environmentObject(ambiente) }
    }
}

/// Foglio per aggiungere un abbonamento: tipo, tratta (tra quelle salvate), primo giorno e prezzo.
struct VistaNuovoAbbonamento: View {
    @EnvironmentObject private var ambiente: Ambiente
    @Environment(\.dismiss) private var chiudi
    @State private var tipo: TipoAbbonamento = .mensile
    @State private var veloce = false
    @State private var idTratta: String?
    @State private var inizio = Date()
    @State private var prezzo = ""

    var body: some View {
        let tratte = ambiente.dati.tratteDa(stato: ambiente.stato)
        let scelta = tratte.first { $0.id == idTratta }
        NavigationStack {
            Schermata {
                TitoloGruppo(testo: t(.abbonamentoTipo))
                Selettore(voci: TipoAbbonamento.companion.tutti.map { VoceScelta($0, t($0.nome)) }, scelta: $tipo)
                // Su quali treni vale: i risultati, il piano B e l'indennizzo dipendono da questo.
                TitoloGruppo(testo: t(.valeSu))
                GruppoRighe {
                    rigaScelta(t(.valeSuRegionali), !veloce) { veloce = false }
                    rigaScelta(t(.valeSuVeloci), veloce) { veloce = true }
                }
                TitoloGruppo(testo: t(.abbonamentoScegliTratta))
                if tratte.isEmpty {
                    Nota(testo: t(.abbonamentoSenzaTratte)).padding(.horizontal, 12)
                } else {
                    GruppoRighe {
                        ForEach(tratte, id: \.id) { x in
                            Button { idTratta = x.id } label: {
                                HStack {
                                    Text(x.nome).font(.callout).foregroundStyle(Binario.testo).multilineTextAlignment(.leading)
                                    Spacer(minLength: 8)
                                    if x.id == idTratta { Image(systemName: "checkmark").font(.body.weight(.semibold)).foregroundStyle(Binario.verdeTesto) }
                                }
                                .padding(.horizontal, 16).frame(minHeight: 52).contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                            .accessibilityAddTraits(x.id == idTratta ? .isSelected : [])
                        }
                    }
                }
                GruppoRighe {
                    DatePicker(t(.abbonamentoInizio), selection: $inizio, displayedComponents: .date)
                        .padding(.horizontal, 16).frame(minHeight: 56)
                    TextField(t(.abbonamentoPrezzo), text: $prezzo).keyboardType(.decimalPad)
                        .padding(.horizontal, 16).frame(minHeight: 56)
                }
                .padding(.top, 10)
            }
            .navigationTitle(t(.abbonamentoAggiungi))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(t(.annulla)) { chiudi() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button(t(.salva)) { if let scelta { salva(tratta: scelta) } }.disabled(scelta == nil)
                }
            }
            .onAppear { if idTratta == nil { idTratta = tratte.first?.id } }
        }
    }

    private func rigaScelta(_ nome: String, _ scelto: Bool, _ azione: @escaping () -> Void) -> some View {
        Button(action: azione) {
            HStack {
                Text(nome).font(.callout).foregroundStyle(Binario.testo)
                Spacer(minLength: 8)
                if scelto { Image(systemName: "checkmark").font(.body.weight(.semibold)).foregroundStyle(Binario.verdeTesto) }
            }
            .padding(.horizontal, 16).frame(minHeight: 48).contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(scelto ? .isSelected : [])
    }

    private func salva(tratta: Tratta) {
        // Il giorno scelto sul calendario del telefono, a mezzogiorno ora italiana: nessun salto di fuso.
        let parti = Calendar.current.dateComponents([.year, .month, .day], from: inizio)
        let inizioMs = OraRoma.shared.aEpoch(
            anno: Int32(parti.year ?? 2026), mese: Int32(parti.month ?? 1), giorno: Int32(parti.day ?? 1), ora: 12, minuto: 0
        )
        ambiente.dati.salvaAbbonamento(abbonamento: Abbonamento.companion.nuovo(
            tipo: tipo, da: tratta.da, a: tratta.a, inizioMs: inizioMs, prezzoCentesimi: ViaggiLavoro.shared.centesimi(testo: prezzo), veloce: veloce
        ))
        chiudi()
    }
}
