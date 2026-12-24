import CoreLocation
import Shared
import SwiftUI

/// «Vista semplice» come nella tavola iOS-VistaSemplice: testo grande e una cosa sola.
struct ContenutoSemplice: View {
    let v: VistaSempliceDati
    /// 0 carica, 1 pronto, 2 errore.
    var stato = 1
    var onAltro: () -> Void = {}
    var onEsci: () -> Void = {}

    var body: some View {
        GeometryReader { spazio in
            ScrollView {
                VStack(alignment: .leading, spacing: 20) {
                    Text(v.titolo).font(.largeTitle.weight(.bold)).accessibilityAddTraits(.isHeader)
                    Text(v.tratta).font(.title2).foregroundStyle(Binario.testo3)
                    riquadro
                    if let consiglio = v.consiglio { Text(consiglio).font(.title2) }
                    Spacer(minLength: 24)
                    if let messaggio = v.messaggio {
                        ShareLink(item: messaggio) { pulsante(t(.vsAvvisa), .white, Binario.verde) }.buttonStyle(.plain)
                    }
                    Button(action: onAltro) { pulsante(v.altroViaggio, Binario.verdeTesto, Binario.tonale) }.buttonStyle(.plain).padding(.top, -8)
                    Text(t(.vsEsci)).font(.callout).foregroundStyle(Binario.testo2).multilineTextAlignment(.center)
                        .frame(maxWidth: .infinity).padding(.vertical, 8).contentShape(Rectangle())
                        .onLongPressGesture(minimumDuration: 3, perform: onEsci)
                        .accessibilityAction(named: t(.vsApriApp), onEsci)
                }
                .foregroundStyle(Binario.testo)
                .padding(.horizontal, 20).padding(.top, 16).padding(.bottom, 12)
                .frame(minHeight: spazio.size.height, alignment: .top)
            }
        }
        .background(Color(light: 0xFFFFFF, dark: 0x000000).ignoresSafeArea())
    }

    private func pulsante(_ testo: String, _ colore: Color, _ sfondo: Color) -> some View {
        Text(testo).font(.title3.weight(.semibold)).foregroundStyle(colore).multilineTextAlignment(.center)
            .padding(.horizontal, 16).padding(.vertical, 8)
            .frame(maxWidth: .infinity, minHeight: 64)
            .background(sfondo, in: Capsule())
    }

    @ViewBuilder
    private var riquadro: some View {
        let tono: Tono = v.tono == .errore ? .errore : v.tono == .avviso ? .avviso : .ok
        if let ora = v.ora {
            VStack(alignment: .leading, spacing: 6) {
                Text(t(.vsParteAlle)).font(.title3.weight(.medium))
                Text(ora).font(.system(size: 76, weight: .bold)).monospacedDigit().lineLimit(1).minimumScaleFactor(0.5)
                if let binario = v.binario { Text(binario).font(.title2.weight(.bold)) }
                if let stato = v.stato { Text(stato).font(.title3.weight(.medium)).padding(.top, 2) }
            }
            .foregroundStyle(tono.colore)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(22)
            .background(tono.sfondo, in: RoundedRectangle(cornerRadius: 28, style: .continuous))
            .accessibilityElement(children: .combine)
        } else if stato == 0 {
            StatoVuoto(caso: .attesa)
        } else {
            Text(t(stato == 2 ? .erroreRete : .nessunTreno)).font(.title2)
        }
    }
}

/// La vista collegata ai dati: il prossimo treno della prima tratta salvata, dalle 13 quello per tornare a casa.
struct VistaSemplice: View {
    @EnvironmentObject private var ambiente: Ambiente
    let tratta: Tratta
    let onEsci: () -> Void
    @State private var ritorno = OraRoma.shared.daEpoch(epochMs: adesso()).ora >= 13
    @State private var prossimo: ProssimoTreno?
    @State private var piedi: Int32?
    @State private var stato = 0

    var body: some View {
        ContenutoSemplice(
            v: Semplice.shared.vista(tratta: tratta, ritorno: ritorno, treno: prossimo, piedi: piedi.map { KotlinInt(int: $0) }, adessoMs: adesso()),
            stato: stato, onAltro: { ritorno.toggle() }, onEsci: onEsci
        )
        .task(id: ritorno) {
            prossimo = nil
            piedi = nil
            stato = 0
            let mostrata = ritorno ? tratta.ritorno() : tratta
            while !Task.isCancelled {
                do {
                    prossimo = try await ProssimiTreni.shared.cerca(
                        leFrecce: ambiente.leFrecce, viaggiaTreno: ambiente.viaggiaTreno, tratta: mostrata, quanti: 1
                    ).first
                    stato = 1
                } catch {
                    if prossimo == nil && !Task.isCancelled { stato = 2 }
                }
                if piedi == nil { await contaPiedi(mostrata.da) }
                try? await Task.sleep(nanoseconds: 60_000_000_000)
            }
        }
    }

    /// Solo se la posizione è già consentita.
    private func contaPiedi(_ da: Stazione) async {
        let permesso = CLLocationManager().authorizationStatus
        guard permesso == .authorizedWhenInUse || permesso == .authorizedAlways,
              let stazione = try? await ambiente.viaggiaTreno.posizioneStazione(codice: da.codice),
              let tu = await PosizioneTelefono.shared.attuale() else { return }
        piedi = Assistente.companion.minutiAPiedi(tu: tu, stazione: stazione, metriAlMinuto: ambiente.dati.preferenzeViaggio.passo.metriAlMinuto)
    }
}
