#if os(iOS)
import ActivityKit
import Foundation

/// La Live Activity del treno seguito: la crea l'app, la disegna l'estensione dei widget.
struct AttributiTreno: ActivityAttributes {
    struct ContentState: Codable, Hashable {
        var ritardo: Int
        var soppresso: Bool
        var arrivato: Bool
        /// «Scendi tra 4 fermate», «Parte alle 17:45», «Arrivato a Torino Porta Nuova».
        var titolo: String
        var prossima: String?
        var orarioProssima: String?
        /// Ora di arrivo prevista dove scendi.
        var arrivo: String
        var binario: String?
        /// Fermate fatte e in tutto, da dove sali a dove scendi.
        var fatte: Int
        var totali: Int
        /// Prima della partenza: il binario e l'ora da cui parte.
        var partito: Bool
    }

    /// Es. "Frecciarossa 9518".
    var treno: String
    /// Es. "FR 9518".
    var sigla: String
    /// Dove scendi, in breve: "Torino P. Nuova".
    var destinazione: String
}
#endif
