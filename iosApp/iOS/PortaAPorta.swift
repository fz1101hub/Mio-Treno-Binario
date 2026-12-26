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
            }
            .multilineTextAlignment(.leading)
            .frame(maxWidth: .infinity, alignment: .leading)
            if let parte = r.parte, let arriva = r.arriva {
                VStack(alignment: .trailing, spacing: 2) {
                    Text(parte).font(.subheadline.weight(.semibold)).foregroundStyle(Binario.testo)
                    Text(arriva).font(.footnote).foregroundStyle(Binario.testo2)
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
        switch r.modo {
        case .bus: return "bus.fill"
        case .battello: return "ferry.fill"
        case .funicolare, .ascensore: return "cablecar.fill"
        case .metro: return "tram.fill.tunnel"
        default: return "tram.fill"
        }
    }

    private func rgb(_ r: RigaUrbana) -> (Double, Double, Double)? {
        guard let c = r.colore?.intValue else { return nil }
        return (Double(c >> 16 & 255) / 255, Double(c >> 8 & 255) / 255, Double(c & 255) / 255)
    }

    private func colore(_ r: RigaUrbana) -> Color? { rgb(r).map { Color(red: $0.0, green: $0.1, blue: $0.2) } }

    /// Bianco sulle linee scure, nero su quelle chiare (la M3 gialla).
    private func sopra(_ r: RigaUrbana) -> Color {
        guard let (rosso, verde, blu) = rgb(r) else { return .white }
        return 0.299 * rosso + 0.587 * verde + 0.114 * blu > 0.62 ? .black : .white
    }
}
