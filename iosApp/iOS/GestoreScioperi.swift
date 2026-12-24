import Foundation
import Shared
import UserNotifications

/// «Ricordami gli scioperi» (Avvisi e scioperi): alle 18 del giorno prima, una notifica già programmata sull'iPhone
/// per ogni sciopero in arrivo che tocca le tue tratte. Il calendario si rilegge quando apri l'app e, se iOS lo
/// concede, ogni pomeriggio.
@MainActor
final class GestoreScioperi {
    static let shared = GestoreScioperi()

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
            Sfondo.chiedi(.scioperi, quandoMs: Sfondo.prossime(ora: 16, minuto: 30))
            // Senza un calendario (app appena ripartita e niente rete) i promemoria già programmati restano.
            guard await ambiente.aggiornaScioperi() else { return }
        } else {
            Sfondo.togli(.scioperi)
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
}
