import BackgroundTasks
import Foundation
import Shared
import UserNotifications

/// Funzione «Riepilogo del mattino» su iPhone, senza server:
/// - programma in anticipo le notifiche dei prossimi 5 giorni feriali alle 7:30, con un testo generico;
/// - chiede a iOS un aggiornamento in background verso le 7:15: se arriva, sostituisce la notifica
///   di quel giorno con i treni veri. Se non arriva, resta quella generica.
@MainActor
final class GestoreRiepilogo {
    static let shared = GestoreRiepilogo()
    static let idAggiornamento = "it.miotreno.app.riepilogo"

    private let prefisso = "riepilogo-"
    private var firmaProgrammata: String?

    /// Da chiamare a ogni cambiamento dei dati: riprogramma solo se è cambiato qualcosa che conta.
    func aggiorna(ambiente: Ambiente) {
        let tratta = ambiente.dati.tratte().first
        let acceso = ambiente.dati.attiva(funzione: .riepilogo) && tratta != nil
        let firma = acceso ? "\(tratta?.id ?? "")-\(Testi.shared.lingua.codice)" : "spento"
        guard firma != firmaProgrammata else { return }
        firmaProgrammata = firma
        let centro = UNUserNotificationCenter.current()
        let prefisso = self.prefisso
        centro.getPendingNotificationRequests { richieste in
            let vecchie = richieste.map(\.identifier).filter { $0.hasPrefix(prefisso) }
            centro.removePendingNotificationRequests(withIdentifiers: vecchie)
        }
        guard acceso, let tratta else { return }
        centro.requestAuthorization(options: [.alert, .sound]) { concesso, _ in
            guard concesso else { return }
            Task { @MainActor in
                self.programma(tratta: tratta, testo: Riepilogo.shared.generica(tratta: tratta))
                self.programmaInBackground()
            }
        }
    }

    /// Programma le notifiche generiche dei prossimi giorni feriali.
    private func programma(tratta: Tratta, testo: TestoNotifica) {
        for ms in Riepilogo.shared.prossimi(adessoMs: adesso(), quanti: 5) {
            aggiungi(istanteMs: ms.int64Value, testo: testo)
        }
    }

    private func aggiungi(istanteMs: Int64, testo: TestoNotifica) {
        let data = Date(timeIntervalSince1970: Double(istanteMs) / 1000)
        let contenuto = UNMutableNotificationContent()
        contenuto.title = testo.titolo
        contenuto.body = testo.testo
        contenuto.sound = .default
        contenuto.userInfo = [Tocchi.dove: "mattino"]
        let parti = Calendar.current.dateComponents([.year, .month, .day, .hour, .minute], from: data)
        let richiesta = UNNotificationRequest(
            identifier: prefisso + String(istanteMs),
            content: contenuto,
            trigger: UNCalendarNotificationTrigger(dateMatching: parti, repeats: false)
        )
        UNUserNotificationCenter.current().add(richiesta)
    }

    /// Chiede a iOS di svegliare l'app verso le 7:15 del prossimo giorno feriale.
    func programmaInBackground() {
        let prossimo = Double(Riepilogo.shared.prossimoMs(adessoMs: adesso())) / 1000
        let richiesta = BGAppRefreshTaskRequest(identifier: GestoreRiepilogo.idAggiornamento)
        richiesta.earliestBeginDate = Date(timeIntervalSince1970: prossimo - 15 * 60)
        try? BGTaskScheduler.shared.submit(richiesta)
    }

    /// In background: scarica i treni e mette i dati veri nella notifica di oggi (stesso identificativo).
    func aggiornaConTreni(ambiente: Ambiente) async {
        defer { programmaInBackground() }
        guard ambiente.dati.attiva(funzione: .riepilogo), let tratta = ambiente.dati.tratte().first else { return }
        let istante = Riepilogo.shared.prossimoMs(adessoMs: adesso())
        // Solo se la notifica è vicina (entro un'ora): altrimenti i treni sarebbero già vecchi.
        guard istante - adesso() < 3_600_000 else { return }
        guard let treni = try? await ProssimiTreni.shared.cerca(
            leFrecce: ambiente.leFrecce, viaggiaTreno: ambiente.viaggiaTreno, tratta: tratta, quanti: 3
        ) else { return }
        aggiungi(istanteMs: istante, testo: Riepilogo.shared.conTreni(tratta: tratta, treni: treni))
    }
}
