import Foundation
import Shared
import UserNotifications

/// Promemoria per il rinnovo dell'abbonamento su iPhone: una notifica locale 1, 3 o 7 giorni prima della
/// scadenza, alle 9. Si sposta da sola quando cambia l'abbonamento o l'anticipo scelto.
@MainActor
final class GestoreRinnovo {
    static let shared = GestoreRinnovo()

    private let identificativo = "rinnovo-abbonamento"
    private var firmaProgrammata: String?

    /// Da chiamare a ogni cambiamento dei dati: riprogramma solo se è cambiato qualcosa che conta.
    func aggiorna(ambiente: Ambiente) {
        let quando = ambiente.dati.prossimoPromemoriaRinnovo(adessoMs: adesso())?.int64Value
        let abbonamento = ambiente.dati.ultimoAbbonamento()
        let firma = quando.map { "\($0)-\(abbonamento?.id ?? "")-\(Testi.shared.lingua.codice)" } ?? "spento"
        guard firma != firmaProgrammata else { return }
        firmaProgrammata = firma
        let centro = UNUserNotificationCenter.current()
        centro.removePendingNotificationRequests(withIdentifiers: [identificativo])
        guard let quando, let abbonamento else { return }
        let testo = abbonamento.notificaRinnovo(adessoMs: quando)
        let titolo = testo.titolo
        let corpo = testo.testo
        let id = identificativo
        let parti = Calendar.current.dateComponents(
            [.year, .month, .day, .hour, .minute],
            from: Date(timeIntervalSince1970: Double(quando) / 1000)
        )
        centro.requestAuthorization(options: [.alert, .sound]) { concesso, _ in
            guard concesso else { return }
            let contenuto = UNMutableNotificationContent()
            contenuto.title = titolo
            contenuto.body = corpo
            contenuto.sound = .default
            contenuto.userInfo = [Tocchi.dove: "abbonamento"]
            let richiesta = UNNotificationRequest(
                identifier: id,
                content: contenuto,
                trigger: UNCalendarNotificationTrigger(dateMatching: parti, repeats: false)
            )
            UNUserNotificationCenter.current().add(richiesta)
        }
    }
}
