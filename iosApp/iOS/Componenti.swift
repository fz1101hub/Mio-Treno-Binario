import SwiftUI
import Shared

// Gli elementi comuni delle tavole iPhone (iOS-*): sfondo raggruppato, schede bianche con raggio 24, testo
// secondario 6C6C70, verde 00703E, pillole, etichette dei minuti, binari, pulsanti pieni e in vetro (Liquid Glass
// da iOS 26, materiale sfocato prima). I testi usano gli stili di sistema, così seguono la dimensione scelta
// nell'iPhone: alla grandezza normale sono quelli delle tavole (34, 20, 17, 15, 13 punti).

extension Binario {
    static let sfondo = Color(light: 0xF2F2F7, dark: 0x000000)
    static let scheda = Color(light: 0xFFFFFF, dark: 0x1C1C1E)
    static let testo = Color(light: 0x111111, dark: 0xFFFFFF)
    static let testo2 = Color(light: 0x6C6C70, dark: 0xAEAEB2)
    static let testo3 = Color(light: 0x3A3A3C, dark: 0xD1D1D6)
    static let separatore = Color(light: 0xE5E5EA, dark: 0x38383A)
    /// Pillole, campi e bottoni rotondi dentro le schede.
    static let riempimento = Color(light: 0xF2F2F7, dark: 0x2C2C2E)
    /// La scheda scelta nella barra in basso e i fondi verdi leggeri.
    static let tonale = Color(red: 0, green: 112 / 255, blue: 62 / 255).opacity(0.12)
    static let verdeTesto = Color(light: 0x00703E, dark: 0x7FDBB5)
    static let neutroSfondo = Color(red: 118 / 255, green: 118 / 255, blue: 128 / 255).opacity(0.12)
}

/// Il tono di un'etichetta o di un riquadro.
enum Tono {
    case ok, avviso, errore, neutro

    var colore: Color {
        switch self {
        case .ok: Binario.ok
        case .avviso: Binario.avviso
        case .errore: Binario.errore
        case .neutro: Binario.testo3
        }
    }

    var sfondo: Color {
        switch self {
        case .ok: Binario.okSfondo
        case .avviso: Binario.avvisoSfondo
        case .errore: Binario.erroreSfondo
        case .neutro: Binario.neutroSfondo
        }
    }

    /// Il tono di un ritardo in minuti: in orario verde, fino a 9 arancio, da 10 rosso.
    static func ritardo(_ minuti: Int32?, soppresso: Bool = false) -> Tono {
        if soppresso { return .errore }
        guard let minuti else { return .neutro }
        return minuti <= 0 ? .ok : (minuti < 10 ? .avviso : .errore)
    }
}

/// Lo sfondo di ogni schermata.
struct SfondoBinario: ViewModifier {
    func body(content: Content) -> some View {
        content.background(Binario.sfondo.ignoresSafeArea())
    }
}

extension View {
    func sfondoBinario() -> some View { modifier(SfondoBinario()) }

    /// Una scheda bianca con gli angoli da 24 punti.
    func scheda(_ raggio: CGFloat = 24) -> some View {
        background(Binario.scheda, in: RoundedRectangle(cornerRadius: raggio, style: .continuous))
    }

    /// Il vetro di iOS 26 (Liquid Glass), o un materiale sfocato sulle versioni prima.
    @ViewBuilder
    func vetro<S: Shape>(in forma: S, interattivo: Bool = true) -> some View {
        if #available(iOS 26.0, *) {
            glassEffect(interattivo ? .regular.interactive() : .regular, in: forma)
        } else {
            background(.ultraThinMaterial, in: forma)
                .overlay(forma.stroke(Color.white.opacity(0.75), lineWidth: 1))
                .shadow(color: .black.opacity(0.10), radius: 9, y: 6)
        }
    }
}

/// Le righe di una scheda, separate da una linea che parte dopo il margine.
struct GruppoRighe<Contenuto: View>: View {
    @ViewBuilder let contenuto: Contenuto

    var body: some View {
        VStack(spacing: 0) {
            Group(subviews: contenuto) { righe in
                ForEach(Array(righe.enumerated()), id: \.offset) { i, riga in
                    if i > 0 { Divisore() }
                    riga
                }
            }
        }
        .scheda()
        .clipShape(RoundedRectangle(cornerRadius: 24, style: .continuous))
    }
}

struct Divisore: View {
    var inizio: CGFloat = 16

    var body: some View {
        Binario.separatore.frame(height: 1).padding(.leading, inizio)
    }
}

/// «Le tue tratte», «Fermate»: il titolo di una sezione (20 punti, grassetto).
struct TitoloSezione: View {
    let testo: String
    var azione: (String, () -> Void)?

    var body: some View {
        HStack(alignment: .firstTextBaseline) {
            Text(testo).font(.title3.weight(.bold)).foregroundStyle(Binario.testo)
                .accessibilityAddTraits(.isHeader)
            Spacer()
            if let azione {
                Button(azione.0, action: azione.1).font(.subheadline.weight(.semibold)).tint(Binario.verdeTesto)
            }
        }
        .padding(.horizontal, 4)
        .padding(.top, 10)
    }
}

/// Una nota piccola sotto o tra le schede (13 punti, grigio).
struct Nota: View {
    let testo: String
    var colore: Color = Binario.testo2

    var body: some View {
        Text(testo).font(.footnote).foregroundStyle(colore).padding(.horizontal, 4)
            .fixedSize(horizontal: false, vertical: true)
    }
}

/// «Oggi», «Adesso», «Preferenze»: le pillole grigie alte 34 punti.
struct Pillola: View {
    let testo: String
    var icona: String?
    var scelta = false
    let azione: () -> Void

    var body: some View {
        Button(action: azione) {
            HStack(spacing: 6) {
                if let icona { Image(systemName: icona).font(.subheadline) }
                Text(testo).font(.subheadline).lineLimit(1)
            }
            .foregroundStyle(scelta ? Binario.verdeTesto : Binario.testo)
            .padding(.horizontal, 12)
            .frame(minHeight: 34)
            .background(scelta ? Binario.tonale : Binario.riempimento, in: Capsule())
        }
        .buttonStyle(.plain)
    }
}

/// «+5′», «0′», «di solito +2′»: l'etichetta alta 26 punti dei minuti.
struct EtichettaMinuti: View {
    let testo: String
    let tono: Tono

    var body: some View {
        Text(testo)
            .font(.footnote.weight(.bold))
            .foregroundStyle(tono.colore)
            .padding(.horizontal, 10)
            .frame(minHeight: 26)
            .background(tono.sfondo, in: Capsule())
    }

    /// «+5′» per un ritardo, «0′» in orario, «soppresso».
    static func ritardo(_ minuti: Int32?, soppresso: Bool = false, storico: Bool = false) -> EtichettaMinuti {
        if soppresso { return EtichettaMinuti(testo: t(.soppresso), tono: .errore) }
        guard let minuti else { return EtichettaMinuti(testo: "–", tono: .neutro) }
        let numero = minuti > 0 ? "+\(minuti)′" : "0′"
        if storico { return EtichettaMinuti(testo: t(.diSolito, numero), tono: .neutro) }
        return EtichettaMinuti(testo: numero, tono: Tono.ritardo(minuti))
    }
}

/// Il binario: verde se confermato, bordato se non ancora confermato, arancio se è cambiato (col vecchio barrato).
struct ChipBinario: View {
    let numero: String
    var prima: String?
    var confermato = true

    var body: some View {
        HStack(spacing: 6) {
            if let prima, prima != numero {
                Text(prima).font(.subheadline).strikethrough().foregroundStyle(Binario.testo2)
            }
            let cambiato = prima != nil && prima != numero
            Text(numero)
                .font(.footnote.weight(.bold))
                .foregroundStyle(cambiato ? Binario.avviso : (confermato ? Binario.ok : Binario.testo3))
                .padding(.horizontal, 6)
                .frame(minWidth: 28, minHeight: 24)
                .background(
                    RoundedRectangle(cornerRadius: 7, style: .continuous)
                        .fill(cambiato ? Binario.avvisoSfondo : (confermato ? Binario.okSfondo : Color.clear))
                )
                .overlay(
                    RoundedRectangle(cornerRadius: 7, style: .continuous)
                        .strokeBorder(cambiato ? Color(light: 0xE2B48A, dark: 0x8A5A2B) : (confermato ? Color.clear : Color(esadecimale: 0x8E8E93)), lineWidth: 1)
                )
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(t(.binario, numero))
    }
}

/// Il pulsante pieno verde a tutta larghezza («Cerca soluzioni», «Segui questo viaggio»).
struct PulsantePrimario: View {
    let testo: String
    var abilitato = true
    let azione: () -> Void

    var body: some View {
        Button(action: azione) {
            Text(testo)
                .font(.body.weight(.semibold))
                .foregroundStyle(.white)
                .frame(maxWidth: .infinity, minHeight: 52)
                .background(Binario.verde.opacity(abilitato ? 1 : 0.4), in: Capsule())
                .shadow(color: Binario.verde.opacity(abilitato ? 0.22 : 0), radius: 10, y: 6)
        }
        .buttonStyle(.plain)
        .disabled(!abilitato)
    }
}

/// Il pulsante bianco con il testo verde («Salva orario»).
struct PulsanteSecondario: View {
    let testo: String
    let azione: () -> Void

    var body: some View {
        Button(action: azione) {
            Text(testo)
                .font(.body.weight(.semibold))
                .foregroundStyle(Binario.verdeTesto)
                .frame(maxWidth: .infinity, minHeight: 50)
                .background(Binario.scheda, in: Capsule())
        }
        .buttonStyle(.plain)
    }
}

/// Il bottone rotondo in vetro (microfono, indietro, aggiorna).
struct BottoneVetro: View {
    let icona: String
    let descrizione: String
    var dimensione: CGFloat = 44
    var tinta: Color = Binario.testo
    let azione: () -> Void

    var body: some View {
        Button(action: azione) {
            Image(systemName: icona)
                .font(.system(size: dimensione * 0.42, weight: .semibold))
                .foregroundStyle(tinta)
                .frame(width: dimensione, height: dimensione)
                .contentShape(Circle())
        }
        .buttonStyle(.plain)
        .vetro(in: Circle())
        .accessibilityLabel(descrizione)
    }
}

/// Un riquadro colorato dentro una scheda («Coincidenza a rischio a Milano Centrale»).
struct Riquadro: View {
    let titolo: String
    var testo: String?
    var tono: Tono = .neutro

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(titolo).font(.subheadline.weight(.semibold))
            if let testo { Text(testo).font(.footnote) }
        }
        .foregroundStyle(tono == .neutro ? Binario.testo3 : tono.colore)
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .background(tono == .neutro ? Binario.riempimento : tono.sfondo, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .accessibilityElement(children: .combine)
    }
}

/// Un riquadro piccolo con etichetta e valore («Durata 4h 25m», «Binario 12»).
struct Casella: View {
    let etichetta: String
    let valore: String
    var colore: Color = Binario.testo

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(etichetta).font(.caption).foregroundStyle(Binario.testo2)
            Text(valore).font(.body.weight(.semibold)).foregroundStyle(colore).lineLimit(1).minimumScaleFactor(0.7)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, 10)
        .padding(.vertical, 8)
        .background(Binario.riempimento, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .accessibilityElement(children: .combine)
    }
}
