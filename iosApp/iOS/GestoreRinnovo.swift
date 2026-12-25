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
    private var promemoriaProgrammati: String?
    private var cambioAcceso: Bool?

    /// «Cambio orario»: un promemoria due settimane prima che cambino gli orari.
    private func aggiornaCambio(ambiente: Ambiente) {
        let acceso = ambiente.dati.attiva(funzione: .cambioOrario)
        guard acceso != cambioAcceso else { return }
        cambioAcceso = acceso
        let p = CambioDeiTuoi.shared.promemoria(adessoMs: adesso())
        Task { await Promemoria.imposta("cambioOrario", acceso: acceso, quandoMs: p.quandoMs, titolo: p.titolo, testo: p.testo, apri: "cambioOrario") }
    }

    /// L'indennizzo e il 730: seguono gli abbonamenti e gli interruttori, anche senza aprire le schermate.
    private func aggiornaIndennizzoE730(ambiente: Ambiente) {
        let tutti = Abbonamenti.shared.promemoria(dati: ambiente.dati, abbonamenti: ambiente.dati.abbonamenti(), adessoMs: adesso())
        let firma = tutti.map { "\($0.nome)=\($0.quandoMs?.int64Value ?? 0)=\($0.testo)" }.joined(separator: "|")
        guard firma != promemoriaProgrammati else { return }
        promemoriaProgrammati = firma
        Task {
            for p in tutti {
                await Promemoria.imposta(p.nome, acceso: p.quandoMs != nil, quandoMs: p.quandoMs?.int64Value, titolo: p.titolo, testo: p.testo, apri: p.apri)
            }
        }
    }

    /// Da chiamare a ogni cambiamento dei dati: riprogramma solo se è cambiato qualcosa che conta.
    func aggiorna(ambiente: Ambiente) {
        aggiornaIndennizzoE730(ambiente: ambiente)
        aggiornaCambio(ambiente: ambiente)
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
