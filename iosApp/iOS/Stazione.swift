import Shared
import SwiftUI

/// Il tabellone di una stazione: partenze o arrivi, tipi di treno, binari e ritardi.
struct ContenutoStazione: View {
    let aggiornato: String?
    @Binding var tipo: TipoTabellone
    @Binding var filtro: TipoTreno
    let righe: [RigaStazione]
    var caricamento = false
    var errore = false
    var onRiga: (String) -> Void = { _ in }
    var onDintorni: () -> Void = {}
    var onRiprova: () -> Void = {}

    static var tipi: [VoceScelta<TipoTreno>] {
        [TipoTreno.tutti, .frecce, .intercity, .regionali, .italo].map { VoceScelta($0, t($0.nome)) }
    }

    var body: some View {
        let mostrate = filtro == .tutti ? righe : righe.filter { $0.tipo == filtro }
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 10) {
                Selettore(voci: [VoceScelta(.partenze, t(.schedaPartenze)), VoceScelta(.arrivi, t(.schedaArrivi))], scelta: $tipo)
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(Self.tipi) { v in PillolaFiltro(testo: v.nome, scelta: v.id == filtro) { filtro = v.id } }
                    }
                }
                .scrollClipDisabled()
                if let aggiornato { Nota(testo: aggiornato) }
                if caricamento && righe.isEmpty {
                    StatoVuoto(caso: .attesa)
                } else if errore && righe.isEmpty {
                    StatoVuoto(caso: .errore(onRiprova))
                } else if mostrate.isEmpty {
                    StatoVuoto(caso: .testo(t(filtro == .tutti ? .nessunTreno : .nessunTrenoTipo)))
                } else {
                    VStack(spacing: 0) {
                        ForEach(Array(mostrate.enumerated()), id: \.element.chiave) { i, r in
                            if i > 0 { Divisore() }
                            Button { onRiga(r.chiave) } label: { RigaTabelloneVista(r: r) }.buttonStyle(.plain)
                        }
                    }
                    .scheda()
                }
                GruppoRighe {
                    Button(action: onDintorni) { RigaMenu(titolo: t(.dintorniStazione), icona: ("map", Binario.verde), esterno: true) }.buttonStyle(.plain)
                }
            }
            .padding(.horizontal, 16)
            .padding(.bottom, 24)
        }
        .sfondoBinario()
    }
}

/// Una pillola di filtro: piena e verde se scelta (tavola iOS-Regionali).
struct PillolaFiltro: View {
    let testo: String
    let scelta: Bool
    let azione: () -> Void

    var body: some View {
        Button(action: azione) {
            Text(testo).font(.subheadline.weight(.medium)).foregroundStyle(scelta ? Color.white : Binario.testo)
                .padding(.horizontal, 14).frame(minHeight: 36)
                .background(scelta ? Binario.verde : Binario.scheda, in: Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(scelta ? .isSelected : [])
    }
}

struct RigaTabelloneVista: View {
    let r: RigaStazione

    var body: some View {
        HStack(spacing: 14) {
            Text(r.ora).font(.title3.weight(.semibold)).monospacedDigit().strikethrough(r.soppresso).foregroundStyle(Binario.testo)
                .frame(minWidth: 54, alignment: .leading)
            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 8) {
                    Text(r.luogo).font(.callout.weight(.medium)).foregroundStyle(Binario.testo).lineLimit(1)
                    if let binario = r.binario { ChipBinario(numero: binario, prima: r.binarioPrima, confermato: r.statoBinario == .confermato) }
                }
                Text(r.treno).font(.footnote).foregroundStyle(Binario.testo2).lineLimit(1)
                if let nota = r.nota { Text(nota).font(.footnote).foregroundStyle(r.soppresso ? Binario.errore : Binario.avviso) }
            }
            Spacer(minLength: 8)
            if r.soppresso || r.ritardo != nil {
                EtichettaMinuti.ritardo(r.ritardo?.int32Value, soppresso: r.soppresso, storico: r.storico)
            }
        }
        .padding(.horizontal, 16).padding(.vertical, 10)
        .frame(minHeight: 62)
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }
}

struct VistaTabellone: View {
    @EnvironmentObject private var ambiente: Ambiente
    let stazione: Stazione
    @State private var caricato: TipoTabellone?
    @State private var tipo: TipoTabellone = .partenze
    @State private var filtro: TipoTreno = .tutti
    @State private var righe: [RigaTabellone] = []
    @State private var diSolito: [Int32: PuntualitaFermata] = [:]
    @State private var quando: Int64?
    @State private var errore = false
    @State private var giro = 0
    @State private var aperta: RigaTabellone?
    @State private var monitor: RigaTabellone?
    @State private var messaggio: String?

    var body: some View {
        let _ = ambiente.stato
        let preferita = ambiente.dati.preferita(codice: stazione.codice)
        ContenutoStazione(
            aggiornato: quando.map { t(.siAggiornaDaSolo, oraMinuti($0)) }, tipo: $tipo, filtro: $filtro,
            righe: righe.map { SchedaStazioneKt.rigaStazione(r: $0, giorni: diSolito[$0.numero]) },
            caricamento: quando == nil && !errore, errore: errore,
            onRiga: { chiave in
                guard let r = righe.first(where: { "\($0.codiceOrigine)/\($0.numero)/\($0.dataPartenzaMs)" == chiave }) else { return }
                if r.codiceOrigine == MonitorRfi.companion.ORIGINE { monitor = r } else { aperta = r }
            },
            onDintorni: { Apri.cerca(stazione.nomeBello + " stazione") },
            onRiprova: { giro += 1 }
        )
        .refreshable { await carica() }
        .navigationTitle(stazione.nomeBello)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItemGroup(placement: .topBarTrailing) {
                Button {
                    if preferita { ambiente.dati.togliPreferita(codice: stazione.codice) } else { ambiente.dati.aggiungiPreferita(stazione: stazione) }
                } label: { Image(systemName: preferita ? "star.fill" : "star") }
                .accessibilityLabel(t(preferita ? .togliStazione : .salvaStazione))
                Button {
                    _ = ambiente.orari.salvaTabellone(stazione: stazione, tipo: tipo, righe: righe, adessoMs: adesso())
                    messaggio = t(.orarioSalvato)
                } label: { Image(systemName: "square.and.arrow.down") }
                .disabled(righe.isEmpty)
                .accessibilityLabel(t(.salvaOrario))
            }
        }
        .navigationDestination(item: $aperta) { r in
            VistaCorsa(codiceOrigine: r.codiceOrigine, numero: r.numero, dataPartenzaMs: r.dataPartenzaMs)
        }
        .sheet(item: $monitor) { r in FoglioCorsaMonitor(r: r, tipo: tipo) }
        .avvisino($messaggio)
        .mentreSiVede("\(tipo.name)-\(giro)", ogni: 60) {
            // Tornando da un treno il tabellone resta dov'era: si svuota solo passando ad arrivi o partenze.
            if caricato != tipo {
                righe = []
                quando = nil
                caricato = tipo
            }
            await carica()
        }
    }

    private func carica() async {
        do {
            let trovate = try await TabelloneCompleto.shared.carica(
                viaggiaTreno: ambiente.viaggiaTreno, monitor: ambiente.monitorRfi, tipo: tipo, stazione: stazione, adessoMs: adesso()
            )
            if Task.isCancelled { return }
            righe = trovate
            quando = adesso()
            errore = false
            if let s = await ArchivioPuntualita.shared.carica() {
                var nuovo: [Int32: PuntualitaFermata] = [:]
                for r in trovate { nuovo[r.numero] = s.fermata(numero: r.numero, stazione: stazione.codice)?.second }
                diSolito = nuovo
            }
        } catch {
            if !Task.isCancelled { errore = true }
        }
    }
}

extension RigaTabellone: @retroactive Identifiable {
    public var id: String { idCorsa }
}

/// Un treno preso dal monitor di RFI (altre imprese): orario, ritardo, binario e fermate viste da questa stazione.
private struct FoglioCorsaMonitor: View {
    let r: RigaTabellone
    let tipo: TipoTabellone
    @Environment(\.dismiss) private var chiudi

    var body: some View {
        NavigationStack {
            Schermata(spazio: 12) {
                Text(riassunto).font(.callout.weight(.medium)).foregroundStyle(Binario.testo).padding(.horizontal, 4)
                let fermate = SchedaStazioneKt.fermateMonitor(testo: r.fermate)
                if !fermate.isEmpty {
                    GruppoRighe {
                        ForEach(Array(fermate.enumerated()), id: \.offset) { _, f in
                            HStack {
                                Text(String(f.first ?? "")).font(.subheadline)
                                Spacer()
                                Text(String(f.second ?? "")).font(.subheadline.weight(.semibold)).monospacedDigit().foregroundStyle(Binario.testo2)
                            }
                            .padding(.horizontal, 16).frame(minHeight: 44)
                            .accessibilityElement(children: .combine)
                        }
                    }
                }
                Nota(testo: t(.corsaMonitorNota))
            }
            .navigationTitle(titolo)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button(t(.chiudi)) { chiudi() } } }
        }
        .presentationDetents([.medium, .large])
    }

    private var titolo: String {
        let treno = "\(NomiTreni.shared.lungo(categoria: r.categoria)) \(r.numero)"
        return [r.impresa.map { SchedaStazioneKt.impresaBella(impresa: $0) }, treno].compactMap { $0 }.joined(separator: " · ")
    }

    private var riassunto: String {
        let dove = t(tipo == .partenze ? .perLuogo : .daLuogo, r.luogoBello)
        let ritardo = r.soppresso ? t(.soppresso) : (r.ritardo != 0 ? TestoRitardo.shared.numero(minuti: r.ritardo) : nil)
        return [dove.prefix(1).uppercased() + dove.dropFirst(), r.orario, r.binario.map { t(.binarioNumero, $0) }, ritardo]
            .compactMap { $0 }.joined(separator: " · ")
    }
}
