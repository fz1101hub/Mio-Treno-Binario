import Foundation
import Shared
import UserNotifications

/// Funzione «Riepilogo del mattino» su iPhone, senza server:
/// - le notifiche delle 7:30 dei prossimi venti giorni feriali (feste escluse), con un testo generico: arrivano anche se non
///   apri l'app per quattro settimane;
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

    /// Quante mattine si preparano: iOS tiene al massimo 64 notifiche in attesa per app.
    private static let quante: Int32 = 20

    /// Le notifiche delle prossime mattine, o nessuna.
    private func riscrivi(tratta: Tratta?) async {
        let centro = UNUserNotificationCenter.current()
        let vecchie = await centro.pendingNotificationRequests().map(\.identifier).filter { $0.hasPrefix(prefisso) }
        guard let tratta else {
            centro.removePendingNotificationRequests(withIdentifiers: vecchie)
            return
        }
        guard (try? await centro.requestAuthorization(options: [.alert, .sound])) == true, !Task.isCancelled else { return }
        let mattine = Riepilogo.shared.prossimi(adessoMs: adesso(), quanti: Self.quante).map(\.int64Value)
        let nuove = Set(mattine.map { prefisso + String($0) })
        centro.removePendingNotificationRequests(withIdentifiers: vecchie.filter { !nuove.contains($0) })
        let testo = Riepilogo.shared.generica(tratta: tratta)
        for quando in mattine {
            let parti = Calendar.current.dateComponents([.year, .month, .day, .hour, .minute], from: Date(timeIntervalSince1970: Double(quando) / 1000))
            await aggiungi(quando, testo: testo, trigger: UNCalendarNotificationTrigger(dateMatching: parti, repeats: false))
        }
    }

    private func aggiungi(_ quando: Int64, testo: TestoNotifica, trigger: UNNotificationTrigger) async {
        let contenuto = UNMutableNotificationContent()
        contenuto.title = testo.titolo
        contenuto.body = testo.testo
        contenuto.sound = .default
        contenuto.userInfo = [Tocchi.dove: "mattino"]
        try? await UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: prefisso + String(quando), content: contenuto, trigger: trigger))
    }

    /// Verso le 7:15 del prossimo giorno feriale.
    private func programmaInBackground() {
        Sfondo.chiedi(.riepilogo, quandoMs: Riepilogo.shared.prossimoMs(adessoMs: adesso()) - 15 * 60_000)
    }

    /// In background: scarica i treni e mette i dati veri nella notifica di oggi (stesso identificativo).
    func aggiornaConTreni(ambiente: Ambiente) async {
        guard ambiente.dati.attiva(funzione: .riepilogo), let tratta = ambiente.dati.tratte().first else { return }
        defer { programmaInBackground() }
        // Si allunga l'elenco delle mattine pronte.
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
            istante,
            testo: Riepilogo.shared.conTreni(tratta: tratta, treni: treni),
            trigger: UNTimeIntervalNotificationTrigger(timeInterval: tra, repeats: false)
        )
    }
}
