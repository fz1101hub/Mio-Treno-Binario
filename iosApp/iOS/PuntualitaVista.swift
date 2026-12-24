import Shared
import SwiftUI

/// «Puntualità» come nella tavola iOS-Puntualita.
struct ContenutoPuntualita: View {
    let voci: [String]
    @Binding var scelta: Int
    /// Dal registro dei tuoi treni, se c'è, o dalle statistiche di Binario.
    let riassunto: RiassuntoPuntualita?
    var migliore: FasciaPuntuale?
    var peggiore: FasciaPuntuale?
    var treni: [RigaTrenoPuntuale] = []
    var messaggio: String?
    var caricamento = false
    @Binding var registra: Bool
    @Binding var binario: Bool
    var onCancella: (() -> Void)?

    var body: some View {
        Schermata(spazio: 10) {
            if voci.count > 1 {
                if voci.count <= 3 {
                    Selettore(voci: voci.enumerated().map { VoceScelta($0.offset, $0.element) }, scelta: $scelta)
                } else {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) { ForEach(voci.indices, id: \.self) { i in PillolaFiltro(testo: voci[i], scelta: i == scelta) { scelta = i } } }
                    }
                }
            }
            if let riassunto {
                scheda(riassunto)
            } else if caricamento {
                StatoVuoto(caso: .attesa)
            } else if let messaggio {
                StatoVuoto(caso: .testo(messaggio))
            }
            if migliore != nil || peggiore != nil {
                HStack(alignment: .top, spacing: 8) {
                    if let migliore { fascia(migliore, Binario.ok) }
                    if let peggiore { fascia(peggiore, Binario.errore) }
                }
                .fixedSize(horizontal: false, vertical: true)
            }
            if !treni.isEmpty {
                TitoloGruppo(testo: t(.trenoPerTreno))
                GruppoRighe {
                    ForEach(Array(treni.enumerated()), id: \.offset) { _, r in
                        HStack(spacing: 12) {
                            Text(r.ora).font(.callout.weight(.semibold)).monospacedDigit().frame(minWidth: 48, alignment: .leading)
                            Text(r.treno).font(.callout).lineLimit(1).frame(maxWidth: .infinity, alignment: .leading)
                            Text(r.inOrario).font(.subheadline).monospacedDigit().foregroundStyle(Binario.testo2)
                            Text(r.media > 0 ? "+\(r.media)′" : "0′").font(.callout.weight(.bold)).monospacedDigit()
                                .foregroundStyle(Tono.ritardo(r.media).colore).frame(minWidth: 38, alignment: .trailing)
                        }
                        .foregroundStyle(Binario.testo)
                        .padding(.horizontal, 16).frame(minHeight: 48)
                        .accessibilityElement(children: .combine)
                    }
                }
            }
            GruppoRighe {
                RigaInterruttore(titolo: t(.registraPreferiti), sotto: t(.registraPreferitiSotto), acceso: $registra)
                RigaInterruttore(titolo: t(.statisticheBinario), sotto: t(.statisticheBinarioSotto), acceso: $binario)
                if let onCancella {
                    Button(action: onCancella) { RigaMenu(titolo: t(.cancellaRegistro), freccia: false, coloreTitolo: Binario.errore) }.buttonStyle(.plain)
                }
            }
            Nota(testo: t(.puntualitaNota)).padding(.horizontal, 12)
        }
    }

    private func scheda(_ r: RiassuntoPuntualita) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            if let titolo = r.titolo { Text(titolo).font(.subheadline).foregroundStyle(Binario.testo2) }
            HStack(alignment: .firstTextBaseline, spacing: 10) {
                Text("\(r.percentuale)%").font(.system(size: 44, weight: .bold)).monospacedDigit().foregroundStyle(Binario.ok)
                Text(t(.inOrarioMedia, String(r.media))).font(.callout).foregroundStyle(Binario.testo3)
            }
            .accessibilityElement(children: .combine)
            if !r.grafico.isEmpty { giorni(r.grafico) }
            ForEach(Array(r.fasce.enumerated()), id: \.offset) { i, f in
                HStack(spacing: 12) {
                    Text(f.etichetta).font(.subheadline).foregroundStyle(Binario.testo).frame(width: 72, alignment: .leading)
                    GeometryReader { spazio in
                        ZStack(alignment: .leading) {
                            Capsule().fill(Binario.riempimento)
                            if f.quota > 0 { Capsule().fill(Self.colore(i)).frame(width: max(9, spazio.size.width * CGFloat(f.quota))) }
                        }
                    }
                    .frame(height: 9)
                    Text(f.valore).font(.subheadline).monospacedDigit().foregroundStyle(Binario.testo).frame(minWidth: 72, alignment: .trailing)
                }
                .accessibilityElement(children: .combine)
            }
        }
        .padding(16)
        .scheda()
    }

    private static func colore(_ fascia: Int) -> Color {
        switch fascia {
        case 0: Binario.verde
        case 1: Binario.barraVerde
        case 2: Binario.barraAvviso
        default: Color(light: 0xB3261E, dark: 0xFF8A80)
        }
    }

    /// Una barra per giorno, alta come il ritardo: rossa oltre i 15 minuti o se il treno è stato soppresso.
    private func giorni(_ grafico: [GiornoGrafico]) -> some View {
        let massimo = CGFloat(max(15, grafico.map { $0.soppresso ? 30 : $0.ritardo }.max() ?? 0))
        let perPosto = Dictionary(grafico.map { (Int($0.posto), $0) }, uniquingKeysWith: { $1 })
        return HStack(alignment: .bottom, spacing: 3) {
            ForEach(0..<30, id: \.self) { i in
                if let g = perPosto[i] {
                    let r = g.soppresso ? massimo : CGFloat(g.ritardo)
                    RoundedRectangle(cornerRadius: 2)
                        .fill(g.soppresso || r > 15 ? Color(light: 0xB3261E, dark: 0xFF8A80) : r > 5 ? Binario.barraAvviso : Binario.barraVerde)
                        .frame(height: max(5, 44 * r / massimo))
                        .frame(maxWidth: .infinity)
                } else {
                    Color.clear.frame(height: 1).frame(maxWidth: .infinity)
                }
            }
        }
        .frame(height: 44, alignment: .bottom)
        .accessibilityHidden(true)
    }

    private func fascia(_ f: FasciaPuntuale, _ colore: Color) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(f.titolo).font(.footnote).foregroundStyle(Binario.testo2)
            Text(f.ore).font(.title3.weight(.bold)).monospacedDigit().foregroundStyle(colore)
            Text(f.dettaglio).font(.footnote).foregroundStyle(Binario.testo)
            Spacer(minLength: 0)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(14)
        .scheda(20)
        .accessibilityElement(children: .combine)
    }
}

struct VistaPuntualita: View {
    @EnvironmentObject private var ambiente: Ambiente
    @AppStorage(GestoreRegistro.chiaveAcceso) private var registra = false
    @AppStorage("puntualita.binario") private var binario = true
    @State private var scelta = 0
    @State private var esito: EsitoPuntualita?
    @State private var registro: [GiornoTreno] = []

    var body: some View {
        let scelte = SchedaPuntualita.shared.scelte(tratte: ambiente.dati.tratteDa(stato: ambiente.stato))
        let corrente = scelta < scelte.count ? scelte[scelta] : nil
        let mio = corrente.flatMap { SchedaPuntualita.shared.daRegistro(registro: registro, tratta: $0.tratta, adessoMs: adesso()) }
        let dati = binario ? esito?.dati : nil
        ContenutoPuntualita(
            voci: scelte.map(\.nome), scelta: $scelta,
            riassunto: mio ?? dati.map { SchedaPuntualita.shared.daStatistiche(d: $0, tratta: corrente?.tratta.nome) },
            migliore: dati.flatMap { SchedaPuntualita.shared.migliore(d: $0) },
            peggiore: dati.flatMap { SchedaPuntualita.shared.peggiore(d: $0) },
            treni: dati.map { SchedaPuntualita.shared.treni(d: $0) } ?? [],
            messaggio: binario ? esito?.messaggio : t(.registroVuoto),
            caricamento: binario && esito == nil,
            registra: $registra, binario: $binario,
            onCancella: registro.isEmpty ? nil : {
                GestoreRegistro.shared.cancellaTutto()
                registro = []
            }
        )
        .navigationTitle(t(.puntualitaTitolo))
        .navigationBarTitleDisplayMode(.inline)
        .onAppear { registro = GestoreRegistro.shared.leggi() }
        .onChange(of: registra) { _, acceso in
            if acceso { Task { await GestoreRegistro.shared.controlla(ambiente: ambiente); registro = GestoreRegistro.shared.leggi() } }
        }
        .task(id: corrente.map { "\($0.tratta.id)-\($0.ritorno)" }) {
            esito = nil
            esito = try? await SchedaPuntualita.shared.carica(
                leFrecce: ambiente.leFrecce, statistiche: await ArchivioPuntualita.shared.carica(), scelta: corrente
            )
        }
    }
}
