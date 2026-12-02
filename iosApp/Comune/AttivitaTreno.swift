#if os(iOS)
import ActivityKit
import Foundation

/// La Live Activity del treno seguito: la crea l'app, la disegna l'estensione dei widget.
struct AttributiTreno: ActivityAttributes {
    struct ContentState: Codable, Hashable {
        var ritardo: Int
        var soppresso: Bool
        var arrivato: Bool
        var prossima: String?
        var orarioProssima: String?
        var arrivo: String
        var binario: String?
        var fermateMancanti: Int
    }

    /// Es. "FR 9518".
    var sigla: String
    var destinazione: String
}
#endif
