import CoreLocation
import Shared
import SwiftUI

// «Bus e metro» in Partenze: le fermate vicine con i prossimi mezzi, e la pagina di una fermata. I testi e i ritardi veri
// vengono dal core (SchedaFermate), uguali su Android.

/// «Treni | Bus e metro», in cima a Partenze quando «Indirizzi e mezzi pubblici» è accesa.
struct SceltaPartenze: View {
    @Binding var bus: Bool

    var body: some View {
        Selettore(voci: [VoceScelta(false, t(.scioperoTreni)), VoceScelta(true, t(.segBusMetro))], scelta: $bus)
            .accessibilityLabel(t(.segMostra))
    }
}

/// Perché non si sa dove si è: iOS non l'ha ancora chiesto, o è stato negato.
enum PosizioneManca { case daChiedere, negata }

struct ContenutoFermate: View {
    let pagina: PaginaFermate?
    @Binding var bus: Bool
    /// Si guarda intorno a un luogo cercato, non a dove si è.
    var altrove = false
    var manca: PosizioneManca?
    var onFermata: (FermataSalvata) -> Void = { _ in }
    var onVicinoATe: () -> Void = {}
    var onPosizione: () -> Void = {}
    var onRiprova: () -> Void = {}

    var body: some View {
        Schermata(spazio: 10) {
            SceltaPartenze(bus: $bus)
            switch manca {
            case .negata?: RiquadroImpostazioni(testo: t(.fermatePosizione))
            case .daChiedere?:
                Nota(testo: t(.fermatePosizione))
                PulsantePrimario(testo: t(.usaPosizione), azione: onPosizione)
            case nil: EmptyView()
            }
            if let pagina {
                if manca == nil || altrove {
                    HStack {
                        Nota(testo: pagina.titolo)
                        Spacer(minLength: 8)
                        if altrove {
                            Button(action: onVicinoATe) { Image(systemName: "xmark.circle.fill").font(.title3).foregroundStyle(Binario.testo2) }
                                .buttonStyle(.plain).frame(minWidth: 44, minHeight: 32).accessibilityLabel(t(.fermateVicine))
                        }
                    }
                }
                ForEach(pagina.sezioni, id: \.fermata.chiave) { s in sezione(s) }
                if let messaggio = pagina.messaggio {
                    StatoVuoto(caso: .testo(messaggio))
                    if pagina.riprova { PulsanteSecondario(testo: t(.riprova), azione: onRiprova) }
                }
                if let nota = pagina.nota { Nota(testo: nota) }
            } else if manca == nil {
                StatoVuoto(caso: .attesa)
            }
        }
    }

    private func sezione(_ s: SezioneFermata) -> some View {
        VStack(spacing: 0) {
            Button { onFermata(s.fermata) } label: {
                HStack(spacing: 8) {
                    VStack(alignment: .leading, spacing: 1) {
                        HStack(spacing: 6) {
                            Text(s.nome).font(.body.weight(.semibold)).foregroundStyle(Binario.testo).multilineTextAlignment(.leading)
                            if s.preferita { Image(systemName: "star.fill").font(.caption).foregroundStyle(Binario.verdeTesto).accessibilityLabel(t(.schedaPreferiti)) }
                        }
                        Text(s.sotto).font(.footnote).foregroundStyle(Binario.testo2)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    Freccia()
                }
                .padding(.horizontal, 16).padding(.top, 12).padding(.bottom, 8)
                .contentShape(Rectangle())
                .accessibilityElement(children: .combine)
            }
            .buttonStyle(.plain)
            .accessibilityAddTraits(.isHeader)
            ForEach(Array(s.righe.enumerated()), id: \.offset) { _, r in
                Divisore(inizio: 0)
                // Anche toccando un mezzo si apre la fermata: per chi ascolta basta il titolo.
                RigaMezzo(riga: r, sotto: r.poi).contentShape(Rectangle()).onTapGesture { onFermata(s.fermata) }
            }
            if s.righe.isEmpty {
                Divisore(inizio: 0)
                Text(t(.fermateNessunPassaggio)).font(.footnote).foregroundStyle(Binario.testo2).frame(maxWidth: .infinity, alignment: .leading).padding(16)
            }
        }
        .scheda()
    }
}

/// Un mezzo: la targhetta, dove va e fra quanto passa, con il puntino se dice dov'è.
struct RigaMezzo: View {
    let riga: RigaPassaggio
    let sotto: String?

    var body: some View {
        HStack(spacing: 12) {
            Targhetta(riga: riga)
            VStack(alignment: .leading, spacing: 2) {
                Text(riga.verso).font(.subheadline).foregroundStyle(Binario.testo).lineLimit(2)
                if let sotto { Text(sotto).font(.footnote).monospacedDigit().strikethrough(riga.soppresso).foregroundStyle(Binario.testo2) }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            if riga.soppresso {
                EtichettaMinuti(testo: riga.stato, tono: .errore)
            } else {
                VStack(alignment: .trailing, spacing: 2) {
                    Text(riga.fra).font(.title3.weight(.bold)).monospacedDigit().foregroundStyle(Binario.testo)
                    StatoMezzo(testo: riga.stato, tono: riga.tono)
                }
            }
        }
        .padding(.horizontal, 16).padding(.vertical, 10)
        .frame(minHeight: 58)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(riga.voce)
    }
}

/// «● In orario», «● +3′» quando il mezzo dice dov'è; «orario» quando no.
struct StatoMezzo: View {
    let testo: String
    let tono: TonoPassaggio

    var body: some View {
        let colore = tono == .ritardo ? Binario.avviso : tono == .vivo ? Binario.verdeTesto : Binario.testo2
        HStack(spacing: 6) {
            if tono != .orario { Circle().fill(colore).frame(width: 8, height: 8) }
            Text(testo).font(.footnote.weight(tono == .orario ? .regular : .semibold)).monospacedDigit().foregroundStyle(colore)
        }
    }
}

private struct Targhetta: View {
    let riga: RigaPassaggio

    var body: some View {
        let fondo = riga.colore.map { ColoreLinea(rgb: $0.intValue) }
        Group {
            if riga.targa.isEmpty { Image(systemName: iconaMezzo(riga.modo)).font(.subheadline.weight(.semibold)) } else { Text(riga.targa).font(.callout.weight(.bold)).lineLimit(1).minimumScaleFactor(0.7) }
        }
        .foregroundStyle(fondo?.sopra ?? .white)
        .padding(.horizontal, 6)
        .frame(minWidth: 46, minHeight: 32)
        .frame(maxWidth: 96)
        .fixedSize(horizontal: true, vertical: false)
        .background(fondo?.colore ?? Binario.verde, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
        .inScatola()
    }
}

/// Il colore di una linea, con il testo bianco su quelle scure e nero su quelle chiare (la M3 gialla).
struct ColoreLinea {
    let rgb: Int

    private var parti: (Double, Double, Double) { (Double(rgb >> 16 & 255) / 255, Double(rgb >> 8 & 255) / 255, Double(rgb & 255) / 255) }
    var colore: Color { Color(red: parti.0, green: parti.1, blue: parti.2) }
    var sopra: Color { 0.299 * parti.0 + 0.587 * parti.1 + 0.114 * parti.2 > 0.62 ? .black : .white }
}

func iconaMezzo(_ modo: ModoUrbano) -> String {
    switch modo {
    case .bus: return "bus.fill"
    case .battello: return "ferry.fill"
    case .funicolare, .ascensore: return "cablecar.fill"
    case .metro: return "tram.fill.tunnel"
    default: return "tram.fill"
    }
}

/// Una fermata: tutti i mezzi delle prossime ore, con il filtro per linea.
struct ContenutoFermata: View {
    let pagina: PaginaFermata?
    @State private var tutte = false
    var linea: String?
    var onLinea: (String?) -> Void = { _ in }
    var onParti: () -> Void = {}
    var onMappe: () -> Void = {}
    var onRiprova: () -> Void = {}

    var body: some View {
        Schermata(spazio: 10) {
            if let pagina {
                if !pagina.sotto.isEmpty { Text(pagina.sotto).font(.footnote).foregroundStyle(Binario.testo2).frame(maxWidth: .infinity) }
                if !pagina.linee.isEmpty {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 6) {
                            scelta(t(.tutteLinee), nil)
                            ForEach(pagina.linee, id: \.self) { l in scelta(l, l) }
                        }
                    }
                    .scrollClipDisabled()
                    .accessibilityLabel(t(.linee))
                }
                let righe = SchedaFermate.shared.visibili(p: pagina, linea: linea, tutte: tutte)
                let altre = SchedaFermate.shared.altre(p: pagina, linea: linea, tutte: tutte)
                if !righe.isEmpty {
                    GruppoRighe {
                        ForEach(Array(righe.enumerated()), id: \.offset) { _, r in RigaMezzo(riga: r, sotto: r.ora) }
                        if altre > 0 {
                            Button { withAnimation(.snappy) { tutte = true } } label: {
                                Text(t(.gitaAltre, String(altre))).font(.subheadline.weight(.semibold)).foregroundStyle(Binario.verdeTesto)
                                    .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading).padding(.horizontal, 16).contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
                if let messaggio = pagina.messaggio {
                    StatoVuoto(caso: .testo(messaggio))
                    if pagina.riprova { PulsanteSecondario(testo: t(.riprova), azione: onRiprova) }
                }
                if let nota = pagina.nota { Nota(testo: nota) }
                HStack(spacing: 10) {
                    PulsantePrimario(testo: t(.partiDaQui), azione: onParti)
                    PulsanteSecondario(testo: t(.apriInMappe), azione: onMappe)
                }
            } else {
                StatoVuoto(caso: .attesa)
            }
        }
    }

    private func scelta(_ nome: String, _ valore: String?) -> some View {
        let scelta = linea == valore
        return Button { onLinea(valore) } label: {
            Text(nome).font(.subheadline.weight(.semibold)).foregroundStyle(scelta ? .white : Binario.testo)
                .padding(.horizontal, 14).frame(minWidth: 50, minHeight: 44)
                .background(scelta ? Binario.verde : Binario.scheda, in: Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(scelta ? .isSelected : [])
    }
}

/// «Bus e metro» collegata ai dati: dove sei (o il [luogo] cercato), le fermate preferite e i ritardi veri, ogni mezzo minuto.
struct VistaFermate: View {
    @EnvironmentObject private var ambiente: Ambiente
    @Binding var bus: Bool
    @Binding var luogo: Stazione?
    let onFermata: (FermataSalvata) -> Void
    @State private var pagina: PaginaFermate?
    @State private var manca: PosizioneManca?
    @State private var giro = 0
    @State private var messaggio: String?

    var body: some View {
        let preferite = ambiente.dati.fermatePreferiteDa(stato: ambiente.stato)
        ContenutoFermate(
            pagina: pagina, bus: $bus, altrove: luogo != nil, manca: luogo == nil ? manca : nil, onFermata: onFermata,
            onVicinoATe: { luogo = nil; pagina = nil },
            onPosizione: {
                Task {
                    _ = await PosizioneTelefono.shared.attuale()
                    giro += 1
                }
            },
            onRiprova: {
                SchedaFermate.shared.riprova()
                giro += 1
            }
        )
        .refreshable { await carica(preferite) }
        .avvisino($messaggio)
        .mentreSiVede("\(luogo?.codice ?? "")-\(preferite.map(\.chiave).joined())-\(giro)", ogni: 30) { await carica(preferite) }
    }

    private func carica(_ preferite: [FermataSalvata]) async {
        var punto: Punto?
        if let luogo {
            punto = SchedaFermate.shared.punto(s: luogo)
        } else {
            let permesso = CLLocationManager().authorizationStatus
            manca = permesso == .notDetermined ? .daChiedere : permesso == .denied || permesso == .restricted ? .negata : nil
            if manca == nil {
                punto = await PosizioneTelefono.shared.attuale().map { Punto(latitudine: $0.lat, longitudine: $0.lon) }
                if punto == nil, pagina == nil { messaggio = t(.stimaNoPosizione) }
            }
        }
        let nome = luogo.map { Luogo.shared.vale(codice: $0.codice) ? String($0.nome.split(separator: ",").first ?? "") : $0.nomeBello }
        if let nuova = try? await SchedaFermate.shared.vicine(punto: punto, luogo: nome, preferite: preferite, adessoMs: adesso()), !Task.isCancelled { pagina = nuova }
    }
}

/// La pagina di una fermata, aggiornata ogni mezzo minuto.
struct VistaFermata: View {
    @EnvironmentObject private var ambiente: Ambiente
    let fermata: FermataSalvata
    let onParti: (Stazione) -> Void
    @State private var pagina: PaginaFermata?
    @State private var linea: String?
    @State private var giro = 0

    var body: some View {
        let _ = ambiente.stato
        let preferita = ambiente.dati.fermataPreferita(f: fermata)
        ContenutoFermata(
            pagina: pagina, linea: linea.flatMap { l in pagina?.linee.contains(l) == false ? nil : l }, onLinea: { linea = $0 },
            onParti: { onParti(Luogo.shared.stazione(nome: fermata.nome, latitudine: fermata.latitudine, longitudine: fermata.longitudine)) },
            onMappe: { Apri.punto(fermata.latitudine, fermata.longitudine, nome: fermata.nome) },
            onRiprova: {
                SchedaFermate.shared.riprova()
                giro += 1
            }
        )
        .refreshable { await carica() }
        .navigationTitle(fermata.nome)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button { ambiente.dati.commutaFermata(f: fermata) } label: { Image(systemName: preferita ? "star.fill" : "star") }
                    .tint(Binario.verdeTesto)
                    .accessibilityLabel(t(preferita ? .togliPreferiti : .aggiungiPreferiti))
            }
        }
        .mentreSiVede("\(fermata.chiave)-\(giro)", ogni: 30) { await carica() }
    }

    private func carica() async {
        let permesso = CLLocationManager().authorizationStatus
        let dove = permesso == .authorizedWhenInUse || permesso == .authorizedAlways ? await PosizioneTelefono.shared.attuale() : nil
        let punto = dove.map { Punto(latitudine: $0.lat, longitudine: $0.lon) }
        if let nuova = try? await SchedaFermate.shared.fermata(f: fermata, punto: punto, adessoMs: adesso()), !Task.isCancelled { pagina = nuova }
    }
}
