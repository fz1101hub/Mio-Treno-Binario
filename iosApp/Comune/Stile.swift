import SwiftUI
import Shared

/// Colori del tema "Binario", come nel progetto grafico.
enum Binario {
    static let verde = Color(red: 0x00 / 255, green: 0x70 / 255, blue: 0x3E / 255)
    static let ok = Color(light: 0x00513A, dark: 0x7EE2B0)
    static let okSfondo = Color(light: 0xD8F4EA, dark: 0x0F3B2B)
    static let avviso = Color(light: 0x8F4F14, dark: 0xFFB86B)
    static let avvisoSfondo = Color(light: 0xFFF1E2, dark: 0x4A2A0A)
    static let errore = Color(light: 0xB3261E, dark: 0xFFB4AB)
    static let erroreSfondo = Color(light: 0xFCE8E6, dark: 0x601410)
}

extension Color {
    init(esadecimale: UInt32) {
        self.init(
            red: Double((esadecimale >> 16) & 0xFF) / 255,
            green: Double((esadecimale >> 8) & 0xFF) / 255,
            blue: Double(esadecimale & 0xFF) / 255
        )
    }

    /// Un colore diverso per tema chiaro e scuro.
    init(light: UInt32, dark: UInt32) {
        #if os(watchOS)
        self.init(esadecimale: dark)
        #else
        self.init(uiColor: UIColor { tratti in
            let valore = tratti.userInterfaceStyle == .dark ? dark : light
            return UIColor(
                red: CGFloat((valore >> 16) & 0xFF) / 255,
                green: CGFloat((valore >> 8) & 0xFF) / 255,
                blue: CGFloat(valore & 0xFF) / 255,
                alpha: 1
            )
        })
        #endif
    }
}

/// Testo e colori dell'etichetta del ritardo.
struct StatoRitardo {
    let testo: String
    let colore: Color
    let sfondo: Color

    init(ritardo: Int32, soppresso: Bool) {
        if soppresso {
            testo = t(.soppresso); colore = Binario.errore; sfondo = Binario.erroreSfondo
        } else if ritardo <= 0 {
            testo = t(.inOrario); colore = Binario.ok; sfondo = Binario.okSfondo
        } else if ritardo < 10 {
            testo = t(.ritardoMinuti, String(ritardo)); colore = Binario.avviso; sfondo = Binario.avvisoSfondo
        } else {
            testo = t(.ritardoMinuti, String(ritardo)); colore = Binario.errore; sfondo = Binario.erroreSfondo
        }
    }
}

struct EtichettaRitardo: View {
    let ritardo: Int32
    let soppresso: Bool

    var body: some View {
        let s = StatoRitardo(ritardo: ritardo, soppresso: soppresso)
        Text(s.testo)
            .font(.caption.weight(.bold))
            .foregroundStyle(s.colore)
            .padding(.horizontal, 8)
            .padding(.vertical, 2)
            .background(s.sfondo, in: Capsule())
    }
}

extension RigaTabellone {
    /// Identificativo stabile per le liste.
    var idCorsa: String { "\(codiceOrigine)/\(numero)/\(dataPartenzaMs)" }

    /// Tutta la riga in una frase, per VoiceOver.
    func descrizione(tipo: TipoTabellone) -> String {
        var parti = [orario, sigla, t(tipo == .partenze ? .perLuogo : .daLuogo, luogoBello)]
        if let b = binario { parti.append(t(.binario, b)) }
        if soppresso {
            parti.append(t(.soppresso))
        } else if ritardo > 0 {
            parti.append(t(.ritardoLungo, String(ritardo)))
        } else {
            parti.append(t(.inOrario))
        }
        return parti.joined(separator: ", ")
    }
}
