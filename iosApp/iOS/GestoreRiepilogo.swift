import Foundation
import Shared
import UserNotifications

/// Funzione «Riepilogo del mattino» su iPhone, senza server:
/// - cinque notifiche che si ripetono ogni settimana, dal lunedì al venerdì alle 7:30, con un testo generico: arrivano
///   anche se non apri l'app per settimane;
/// - verso le 7:15, se iOS lo concede, quella di oggi prende i treni veri. Se non lo concede, resta quella generica.
@MainActor
final class GestoreRiepilogo {
    static let shared = GestoreRiepilogo()

    private let prefisso = "riepilogo-"
    private var firmaProgrammata: String?
    private var compito: Task<Void, Never>?

    /// Da chiamare a ogni cambiamento dei dati: riprogramma solo se è cambiato qualcosa che conta.
    func aggiorna(ambiente: Ambiente) {
        let tratta = ambiente.dati.attiva(funzione: .riepilogo) ? ambiente.dati.tratte().first : nil
        let firma = tratta.map { "\($0.id)-\(Testi.shared.lingua.codice)" } ?? "spento"
        guard firma != firmaProgrammata else { return }
        firmaProgrammata = firma
        compito?.cancel()
        compito = Task { await riscrivi(tratta: tratta) }
        if tratta != nil { programmaInBackground() } else { Sfondo.togli(.riepilogo) }
    }

    /// Le cinque notifiche della settimana, o nessuna.
    private func riscrivi(tratta: Tratta?) async {
        let centro = UNUserNotificationCenter.current()
        let feriali = 2...6 // lunedì…venerdì nel calendario di iOS
        let vecchie = await centro.pendingNotificationRequests().map(\.identifier).filter { $0.hasPrefix(prefisso) }
        guard let tratta else {
            centro.removePendingNotificationRequests(withIdentifiers: vecchie)
            return
        }
        guard (try? await centro.requestAuthorization(options: [.alert, .sound])) == true, !Task.isCancelled else { return }
        let nuove = Set(feriali.map { prefisso + String($0) })
        centro.removePendingNotificationRequests(withIdentifiers: vecchie.filter { !nuove.contains($0) })
        let testo = Riepilogo.shared.generica(tratta: tratta)
        for giorno in feriali {
            var quando = DateComponents()
            quando.weekday = giorno
            quando.hour = Int(Riepilogo.shared.ORA)
            quando.minute = Int(Riepilogo.shared.MINUTO)
            await aggiungi(giorno: giorno, testo: testo, trigger: UNCalendarNotificationTrigger(dateMatching: quando, repeats: true))
        }
    }

    private func aggiungi(giorno: Int, testo: TestoNotifica, trigger: UNNotificationTrigger) async {
        let contenuto = UNMutableNotificationContent()
        contenuto.title = testo.titolo
        contenuto.body = testo.testo
        contenuto.sound = .default
        contenuto.userInfo = [Tocchi.dove: "mattino"]
        try? await UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: prefisso + String(giorno), content: contenuto, trigger: trigger))
    }

    /// Verso le 7:15 del prossimo giorno feriale.
    private func programmaInBackground() {
        Sfondo.chiedi(.riepilogo, quandoMs: Riepilogo.shared.prossimoMs(adessoMs: adesso()) - 15 * 60_000)
    }

    /// In background: scarica i treni e mette i dati veri nella notifica di oggi (stesso identificativo).
    func aggiornaConTreni(ambiente: Ambiente) async {
        guard ambiente.dati.attiva(funzione: .riepilogo), let tratta = ambiente.dati.tratte().first else { return }
        defer { programmaInBackground() }
        // Quella di ieri, se aveva i treni veri, valeva una volta sola: si rimettono tutte.
        await riscrivi(tratta: tratta)
        let istante = Riepilogo.shared.prossimoMs(adessoMs: adesso())
        // Solo se la notifica è vicina (entro un'ora): altrimenti i treni sarebbero già vecchi.
        guard istante - adesso() < 3_600_000 else { return }
        guard let treni = try? await ProssimiTreni.shared.cerca(
            leFrecce: ambiente.leFrecce, viaggiaTreno: ambiente.viaggiaTreno, tratta: tratta, quanti: 3
        ) else { return }
        let tra = Double(istante - adesso()) / 1000
        guard tra > 1 else { return }
        await aggiungi(
            giorno: Calendar.current.component(.weekday, from: Date(timeIntervalSince1970: Double(istante) / 1000)),
            testo: Riepilogo.shared.conTreni(tratta: tratta, treni: treni),
            trigger: UNTimeIntervalNotificationTrigger(timeInterval: tra, repeats: false)
        )
    }
}
