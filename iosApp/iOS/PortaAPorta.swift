import MapKit
import Shared
import SwiftUI

/// Gli indirizzi per «Porta a porta», cercati con il servizio di Apple: il testo scritto va a lui, il viaggio si calcola qui.
enum Indirizzi {
    /// Gli indirizzi in Italia, San Marino e Vaticano che [testo] indica; nil senza rete.
    static func cerca(_ testo: String, quanti: Int = 5) async -> [Stazione]? {
        let testo = testo.trimmingCharacters(in: .whitespaces)
        guard testo.count >= 4 else { return [] }
        let richiesta = MKLocalSearch.Request()
        richiesta.naturalLanguageQuery = testo
        richiesta.resultTypes = [.address, .pointOfInterest]
        richiesta.region = MKCoordinateRegion(center: CLLocationCoordinate2D(latitude: 41.9, longitude: 12.5), span: MKCoordinateSpan(latitudeDelta: 12, longitudeDelta: 13))
        let risposta: MKLocalSearch.Response
        do {
            risposta = try await MKLocalSearch(request: richiesta).start()
        } catch {
            // Apple risponde con un errore anche quando non trova niente.
            return (error as? MKError)?.code == .placemarkNotFound ? [] : nil
        }
        var visti = Set<String>()
        return Array(risposta.mapItems.compactMap { voce -> Stazione? in
            let p = voce.placemark
            guard p.isoCountryCode.map({ ["IT", "SM", "VA"].contains($0) }) ?? true,
                  let nome = Luogo.shared.nome(nome: voce.name, via: p.thoroughfare, civico: p.subThoroughfare, citta: p.locality),
                  visti.insert(nome).inserted else { return nil }
            return Luogo.shared.stazione(nome: nome, latitudine: p.coordinate.latitude, longitudine: p.coordinate.longitude)
        }.prefix(quanti))
    }
}

/// «Esci alle 7:52 · Metro B», sopra o sotto i treni nelle schede dei risultati.
struct RigaStrada: View {
    let testo: String

    var body: some View {
        Label { Text(testo).lineLimit(2) } icon: { Image(systemName: "figure.walk").foregroundStyle(Binario.testo2) }
            .font(.footnote.weight(.medium))
            .foregroundStyle(Binario.testo)
            .labelStyle(.titleAndIcon)
    }
}

/// La strada in città: ogni mezzo con il colore della sua linea, da dove a dove e gli orari. Toccandola si aprono le mappe.
struct StradaVista: View {
    let righe: [RigaUrbana]

    var body: some View {
        GruppoRighe {
            ForEach(Array(righe.enumerated()), id: \.offset) { _, r in
                Button { Apri.strada(da: r.puntoDa, a: r.puntoA, aPiedi: r.tipo == .piedi) } label: { riga(r) }.buttonStyle(.plain)
            }
        }
    }

    private func riga(_ r: RigaUrbana) -> some View {
        HStack(spacing: 12) {
            Image(systemName: icona(r)).font(.subheadline.weight(.semibold)).foregroundStyle(sopra(r))
                .inScatola().frame(width: 32, height: 32).background(colore(r) ?? Binario.verde, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 2) {
                Text(r.titolo).font(.callout).foregroundStyle(Binario.testo)
                Text(r.sotto).font(.footnote).foregroundStyle(Binario.testo2)
                // «● In diretta · passa fra 10 min»; di un mezzo che non dice dov'è, «Orario previsto».
                if let stato = r.stato { StatoMezzo(testo: stato, tono: r.tono == .orario ? .orario : .vivo) }
            }
            .multilineTextAlignment(.leading)
            .frame(maxWidth: .infinity, alignment: .leading)
            if let parte = r.parte, let arriva = r.arriva {
                VStack(alignment: .trailing, spacing: 2) {
                    Text(parte).font(.subheadline.weight(.semibold)).foregroundStyle(Binario.testo)
                    if let barrata = r.barrata {
                        Text(barrata).font(.footnote).strikethrough().foregroundStyle(Binario.testo2)
                        EtichettaMinuti(testo: r.ritardo ?? "", tono: r.tono == .ritardo ? .avviso : .ok)
                    } else {
                        Text(arriva).font(.footnote).foregroundStyle(Binario.testo2)
                    }
                }
                .monospacedDigit()
            } else {
                Image(systemName: "arrow.up.right").font(.footnote.weight(.semibold)).foregroundStyle(Binario.testo2).accessibilityHidden(true)
            }
        }
        .padding(.horizontal, 16).padding(.vertical, 10)
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }

    private func icona(_ r: RigaUrbana) -> String {
        if r.tipo == .piedi { return "figure.walk" }
        if r.tipo == .mappe { return "mappin" }
        return iconaMezzo(r.modo)
    }

    private func colore(_ r: RigaUrbana) -> Color? { r.colore.map { ColoreLinea(rgb: $0.intValue).colore } }

    private func sopra(_ r: RigaUrbana) -> Color { r.colore.map { ColoreLinea(rgb: $0.intValue).sopra } ?? .white }
}

/// Un mezzo in ritardo fa rischiare il treno: l'avviso e le strade che si possono fare, la migliore già scelta.
struct RischioTreno<Treno: View>: View {
    let rischio: RischioVista
    let onCambia: () -> Void
    let onAspetta: () -> Void
    @ViewBuilder let treno: Treno
    @State private var scelta = 0

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            Image(systemName: "exclamationmark.triangle").font(.callout.weight(.semibold)).foregroundStyle(.white)
                .frame(width: 34, height: 34).background(Color(esadecimale: 0x8F4F14), in: Circle()).accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 3) {
                Text(rischio.titolo).font(.body.weight(.semibold)).foregroundStyle(Binario.avviso)
                Text(rischio.testo).font(.subheadline).foregroundStyle(Binario.testo).fixedSize(horizontal: false, vertical: true)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(16)
        .background(Binario.avvisoSfondo, in: RoundedRectangle(cornerRadius: 24, style: .continuous))
        .accessibilityElement(children: .combine)
        if !rischio.scelte.isEmpty {
            TitoloSezione(testo: rischio.sezione)
            ForEach(Array(rischio.scelte.enumerated()), id: \.offset) { i, s in
                Button { scelta = i } label: { strada(s, scelta: rischio.pulsante != nil && scelta == i) }
                    .buttonStyle(.plain).disabled(rischio.pulsante == nil)
                    .accessibilityAddTraits(rischio.pulsante != nil && scelta == i ? .isSelected : [])
            }
        }
        treno
        if let pulsante = rischio.pulsante {
            PulsantePrimario(testo: scelta == 0 ? pulsante : rischio.scelte[scelta].titolo) { if scelta == 0 { onCambia() } else { onAspetta() } }
        }
        if !rischio.scelte.isEmpty { Nota(testo: rischio.nota) }
    }

    private func strada(_ s: SceltaStrada, scelta: Bool) -> some View {
        VStack(alignment: .leading, spacing: 5) {
            Text(s.titolo).font(.body.weight(.semibold)).foregroundStyle(Binario.testo)
            Text(s.sotto).font(.subheadline).foregroundStyle(Binario.testo2)
            HStack {
                Text(s.arrivo).font(.subheadline).foregroundStyle(Binario.testo)
                Spacer(minLength: 8)
                EtichettaMinuti(testo: s.margine, tono: s.buona ? .ok : .avviso)
            }
        }
        .multilineTextAlignment(.leading)
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
        .scheda(20)
        .overlay(RoundedRectangle(cornerRadius: 20, style: .continuous).strokeBorder(scelta ? Binario.verde : Binario.separatore, lineWidth: scelta ? 2 : 1))
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }
}
