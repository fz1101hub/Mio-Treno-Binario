import BackgroundTasks
import Foundation
import Shared
import UserNotifications

/// «Ricordami gli scioperi» (Avvisi e scioperi): alle 18 del giorno prima, una notifica già programmata sull'iPhone
/// per ogni sciopero in arrivo che tocca le tue tratte. Il calendario si rilegge quando apri l'app e, se iOS lo
/// concede, ogni pomeriggio.
@MainActor
final class GestoreScioperi {
    static let shared = GestoreScioperi()
    static let idAggiornamento = "it.miotreno.app.scioperi"

    private let prefisso = "sciopero-"
    private var compito: Task<Void, Never>?

    /// Da chiamare a ogni cambiamento dei dati e quando l'app torna in primo piano.
    func aggiorna(ambiente: Ambiente) {
        compito?.cancel()
        compito = Task { await controlla(ambiente: ambiente) }
    }

    func controlla(ambiente: Ambiente) async {
        let acceso = ambiente.dati.promemoriaScioperi
        if acceso {
            programmaInBackground()
            await ambiente.aggiornaScioperi()
        }
        guard !Task.isCancelled else { return }
        let centro = UNUserNotificationCenter.current()
        let inAttesa = await centro.pendingNotificationRequests().map(\.identifier).filter { $0.hasPrefix(prefisso) }
        centro.removePendingNotificationRequests(withIdentifiers: inAttesa)
        guard acceso else { return }
        for p in Avvisi.shared.promemoria(scioperi: ambiente.scioperi, tratte: ambiente.dati.tratte(), adessoMs: adesso()) {
            let contenuto = UNMutableNotificationContent()
            contenuto.title = p.titolo
            contenuto.body = p.testo
            contenuto.sound = .default
            contenuto.userInfo = [Tocchi.dove: "avvisi"]
            let parti = Calendar.current.dateComponents([.year, .month, .day, .hour, .minute], from: Date(timeIntervalSince1970: Double(p.quandoMs) / 1000))
            try? await centro.add(UNNotificationRequest(
                identifier: prefisso + String(p.quandoMs), content: contenuto, trigger: UNCalendarNotificationTrigger(dateMatching: parti, repeats: false)
            ))
        }
    }

    private func programmaInBackground() {
        let ora = adesso()
        let d = OraRoma.shared.daEpoch(epochMs: ora)
        var prossimo = OraRoma.shared.aEpoch(anno: d.anno, mese: d.mese, giorno: d.giorno, ora: 16, minuto: 30)
        if prossimo <= ora + 60_000 { prossimo += 86_400_000 }
        let richiesta = BGAppRefreshTaskRequest(identifier: Self.idAggiornamento)
        richiesta.earliestBeginDate = Date(timeIntervalSince1970: Double(prossimo) / 1000)
        try? BGTaskScheduler.shared.submit(richiesta)
    }
}
