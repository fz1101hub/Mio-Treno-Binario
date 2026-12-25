#if os(iOS)
import ActivityKit
import Foundation

/// La Live Activity del treno seguito: la crea l'app, la disegna l'estensione dei widget. Anche il nome del treno sta
/// nello stato: nei viaggi con cambio la stessa attività passa al treno dopo (in background non se ne può aprire una nuova).
struct AttributiTreno: ActivityAttributes {
    struct ContentState: Codable, Hashable {
        /// Es. "Frecciarossa 9518".
        var treno: String
        /// Es. "FR 9518".
        var sigla: String
        /// Dove scendi, in breve: "Torino P. Nuova".
        var destinazione: String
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
        /// Con «Piano B» acceso e il treno soppresso o molto in ritardo: da dove a dove, per aprire le alternative.
        var pianoB: String?
        /// L'ora del dato: ad app chiusa iOS può non aggiornarlo per un pezzo, e allora si dice di quando è.
        var aggiornato: String?

        /// Che cosa apre un tocco: le alternative se servono, altrimenti «In viaggio».
        var indirizzo: URL? {
            guard let pianoB else { return URL(string: "miotreno://viaggio") }
            var c = URLComponents()
            c.scheme = "miotreno"
            c.host = "pianob"
            c.queryItems = [URLQueryItem(name: "dove", value: pianoB)]
            return c.url
        }
    }
}
#endif
