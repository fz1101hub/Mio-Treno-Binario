import Shared
import SwiftUI

/// «Cambio orario» come nella tavola iOS-CambioOrario.
struct ContenutoCambio: View {
    let p: PaginaCambio
    var errore = false
    var fatto = false
    var onAggiorna: () -> Void = {}
    var onRiprova: () -> Void = {}

    var body: some View {
        Schermata(spazio: 10) {
            SchedaScura {
                VStack(alignment: .leading, spacing: 4) {
                    Text(p.da).font(.footnote.weight(.semibold)).foregroundStyle(Binario.scuroTesto2)
                    if let titolo = p.titolo { Text(titolo).font(.title.weight(.bold)) }
                    if let sotto = p.sotto { Text(sotto).font(.subheadline).foregroundStyle(Binario.scuroTesto2) }
                }
            }
            .accessibilityElement(children: .combine)
            if let righe = p.righe {
                if righe.isEmpty {
                    StatoVuoto(caso: .testo(t(.cambioNessunTreno)))
                } else {
                    GruppoRighe { ForEach(Array(righe.enumerated()), id: \.offset) { _, r in riga(r) } }.padding(.top, 8)
                }
            } else {
                StatoVuoto(caso: errore ? .errore(onRiprova) : .attesa)
            }
            if p.pulsante {
                PulsantePrimario(testo: t(.aggiornaSvegliaPreferiti), abilitato: p.notaPulsante == nil && !fatto, azione: onAggiorna).padding(.top, 6)
                Nota(testo: fatto ? t(.cambioAggiornati) : p.notaPulsante ?? t(.cambioAggiornaNota), colore: fatto ? Binario.ok : Binario.testo2).padding(.horizontal, 12)
            }
            Nota(testo: t(.cambioPiede)).padding(.horizontal, 12)
        }
    }

    private func riga(_ r: RigaCambio) -> some View {
        let cambia = r.esito == .cambia || r.esito == .sparito
        let tono: Tono = r.esito == .uguale ? .ok : r.esito == .cambia ? .avviso : r.esito == .sparito ? .errore : .neutro
        return VStack(alignment: .leading, spacing: 4) {
            HStack(spacing: 8) {
                Text(r.etichetta).font(.footnote).foregroundStyle(Binario.testo2).frame(maxWidth: .infinity, alignment: .leading)
                Etichetta(testo: r.esitoTesto, colore: tono.colore, sfondo: tono.sfondo)
            }
            Text(r.treno).font(.callout.weight(.semibold)).foregroundStyle(Binario.testo)
            Text(r.testo).font(.subheadline).foregroundStyle(cambia ? Binario.avviso : Binario.testo2)
        }
        .padding(16)
        .accessibilityElement(children: .combine)
    }
}

struct VistaCambioOrario: View {
    @EnvironmentObject private var ambiente: Ambiente
    @State private var risultato: CambioTuoi?
    @State private var controllato: Int64?
    @State private var errore = false
    @State private var fatto = false
    @State private var giro = 0

    var body: some View {
        let dati = ambiente.dati
        let ora = adesso()
        let cambio = CambioDeiTuoi.shared.cambioMs(adessoMs: ora)
        let imp = dati.svegliaDa(stato: ambiente.stato)
        let treni = CambioDeiTuoi.shared.treni(tratte: dati.tratteDa(stato: ambiente.stato), imp: imp, preferiti: dati.treniPreferitiDa(stato: ambiente.stato))
        ContenutoCambio(
            p: CambioDeiTuoi.shared.pagina(
                r: risultato, treni: treni, sveglia: imp.orario, controllatoMs: controllato.map { KotlinLong(longLong: $0) }, cambioMs: cambio, adessoMs: ora
            ),
            errore: errore, fatto: fatto,
            onAggiorna: {
                guard let risultato else { return }
                CambioDeiTuoi.shared.aggiorna(dati: dati, r: risultato)
                fatto = true
            },
            onRiprova: { giro += 1 }
        )
        .navigationTitle(t(.cambioSchermata))
        .navigationBarTitleDisplayMode(.inline)
        .task(id: giro) {
            guard risultato == nil else { return }
            errore = false
            do {
                risultato = try await CambioDeiTuoi.shared.controlla(leFrecce: ambiente.leFrecce, treni: treni, cambioMs: cambio)
                controllato = adesso()
            } catch {
                if !Task.isCancelled { errore = true }
            }
        }
    }
}
