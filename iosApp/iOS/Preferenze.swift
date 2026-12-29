import Shared
import SwiftUI

/// «Preferenze di viaggio»: ordine, passo, tipi di treno, sedia a rotelle e bici, senza rete.
struct ContenutoPreferenze: View {
    @Binding var p: PreferenzeViaggio
    var onSalaBlu: () -> Void = {}
    var onApplica: () -> Void = {}

    private static let tipi: [(tipo: TipoPreferenza, nome: Chiave)] = [
        (.frecce, .filtroFrecce), (.intercity, .filtroIntercity), (.regionali, .filtroRegionali),
        (.italo, .filtroItalo), (.bus, .tipoBus), (.notte, .tipoNotte),
    ]

    var body: some View {
        VStack(spacing: 0) {
            Schermata(spazio: 8) {
                TitoloGruppo(testo: t(.mettiPrima))
                Selettore(
                    voci: [VoceScelta(Ordine.veloci, t(.filtroVeloci)), VoceScelta(Ordine.cambi, t(.filtroCambi)), VoceScelta(Ordine.piedi, t(.ordinePiedi))],
                    scelta: Binding(get: { p.ordine }, set: { p = copia(ordine: $0) })
                )
                if p.ordine == .partenza {
                    Nota(testo: t(.ordineNotaIphone)).padding(.horizontal, 12)
                } else {
                    Button(t(.ordinePartenza)) { p = copia(ordine: .partenza) }.font(.subheadline.weight(.semibold)).tint(Binario.verdeTesto).padding(.horizontal, 12)
                }
                TitoloGruppo(testo: t(.passoPiedi))
                Selettore(
                    voci: [VoceScelta(Passo.lento, t(.passoLento)), VoceScelta(Passo.normale, t(.passoNormale)), VoceScelta(Passo.veloce, t(.passoVeloce))],
                    scelta: Binding(get: { p.passo }, set: { p = copia(passo: $0) })
                )
                TitoloGruppo(testo: t(.massimoPiedi))
                Selettore(
                    voci: [5, 10, 15, 20].map { VoceScelta(Int32($0), t(.minutiBrevi, String($0))) },
                    scelta: Binding(get: { p.piedi }, set: { p = copia(piedi: $0) })
                )
                Nota(testo: t(.piediNota, String(p.piedi), String(p.metriAPiedi))).padding(.horizontal, 12)
                TitoloGruppo(testo: t(.cambioTempo))
                Selettore(
                    voci: TempoCambio.shared.SCELTE.map { VoceScelta($0.int32Value, t(.minutiBrevi, String($0.int32Value))) },
                    scelta: Binding(get: { p.cambio }, set: { p = copia(cambio: $0) })
                )
                Nota(testo: t(.cambioTempoNota, String(p.cambio))).padding(.horizontal, 12)
                TitoloGruppo(testo: t(.tipiTreno))
                VStack(alignment: .leading, spacing: 10) {
                    Text(t(.tipiTrenoNota)).font(.footnote).foregroundStyle(Binario.testo2)
                    Flusso { ForEach(Self.tipi.indices, id: \.self) { i in pillola(Self.tipi[i].tipo, t(Self.tipi[i].nome)) } }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(16)
                .scheda()
                GruppoRighe {
                    VStack(alignment: .leading, spacing: 0) {
                        RigaInterruttore(titolo: t(.sediaTitolo), sotto: t(.sediaNota), acceso: Binding(get: { p.sedia }, set: { p = copia(sedia: $0) }))
                        if p.sedia {
                            VStack(alignment: .leading, spacing: 8) {
                                Text(t(.sediaInfo)).font(.footnote).foregroundStyle(Binario.testo2)
                                Button(t(.salaBluLink), action: onSalaBlu).font(.subheadline.weight(.semibold)).tint(Binario.verdeTesto)
                            }
                            .padding(.horizontal, 16).padding(.bottom, 12)
                        }
                    }
                    RigaInterruttore(titolo: t(.biciTitolo), sotto: t(.biciNota), acceso: Binding(get: { p.bici }, set: { p = copia(bici: $0) }))
                }
                .padding(.top, 8)
            }
            PulsantePrimario(testo: t(.applicaRicerca), azione: onApplica).padding(.horizontal, 16).padding(.vertical, 12)
        }
        .sfondoBinario()
    }

    /// Un tocco: indifferente, preferito, evitato, di nuovo indifferente.
    private func pillola(_ tipo: TipoPreferenza, _ nome: String) -> some View {
        let stato = p.stato(tipo: tipo)
        let preferito = stato == 1, evitato = stato == 2
        return Button { p = p.tocca(tipo: tipo) } label: {
            HStack(spacing: 6) {
                if preferito { Image(systemName: "checkmark").font(.caption.weight(.bold)) }
                if evitato { Image(systemName: "xmark").font(.caption.weight(.bold)) }
                Text(nome).font(.subheadline.weight(.medium)).strikethrough(evitato)
            }
            .foregroundStyle(preferito ? Binario.verdeTesto : evitato ? Binario.errore : Binario.testo)
            .padding(.horizontal, 14).frame(minHeight: 36)
            .background(preferito ? Binario.tonale : evitato ? Binario.erroreSfondo : Binario.riempimento, in: Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(t(preferito ? .tipoPreferito : evitato ? .tipoEvitato : .tipoIndifferente, nome))
    }

    private func copia(
        ordine: Ordine? = nil, passo: Passo? = nil, piedi: Int32? = nil, sedia: Bool? = nil, bici: Bool? = nil, cambio: Int32? = nil
    ) -> PreferenzeViaggio {
        p.doCopy(ordine: ordine ?? p.ordine, passo: passo ?? p.passo, piedi: piedi ?? p.piedi, tipi: p.tipi, sedia: sedia ?? p.sedia, bici: bici ?? p.bici, cambio: cambio ?? p.cambio)
    }
}

/// Le preferenze collegate ai dati: si sincronizzano con gli altri dispositivi.
struct VistaPreferenze: View {
    @EnvironmentObject private var ambiente: Ambiente
    let onApplica: () -> Void

    var body: some View {
        let dati = ambiente.dati
        ContenutoPreferenze(
            p: Binding(get: { dati.preferenzeViaggioDa(stato: ambiente.stato) }, set: { dati.preferenzeViaggio = $0 }),
            onSalaBlu: { Apri.link("https://www.rfi.it/it/stazioni/pagine-stazioni/accessibilita.html") },
            onApplica: onApplica
        )
        .navigationTitle(t(.preferenzeViaggio))
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button(t(.ripristina)) { dati.preferenzeViaggio = PreferenzeViaggio.companion.predefinite }
            }
        }
    }
}
