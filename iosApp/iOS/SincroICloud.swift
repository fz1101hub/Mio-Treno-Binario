import Foundation
import Shared

/// Sincronizzazione tra i dispositivi Apple dell'utente con il suo iCloud (archivio chiave-valore).
/// Spenta finché l'utente non la accende. Nessun server di Mio Treno: i dati restano nel suo iCloud.
@MainActor
final class SincroICloud {
    static let shared = SincroICloud()

    private let negozio = NSUbiquitousKeyValueStore.default
    private let chiave = "registro"
    private let chiaveAttiva = "sincroIcloud"
    private var registro: Registro?

    var attiva: Bool { UserDefaults.standard.bool(forKey: chiaveAttiva) }

    func avvia(registro: Registro) {
        self.registro = registro
        NotificationCenter.default.addObserver(
            forName: NSUbiquitousKeyValueStore.didChangeExternallyNotification,
            object: negozio,
            queue: .main
        ) { _ in
            Task { @MainActor in SincroICloud.shared.ricevi() }
        }
        if attiva {
            sincronizza()
        }
    }

    func imposta(_ accesa: Bool) {
        UserDefaults.standard.set(accesa, forKey: chiaveAttiva)
        if accesa {
            sincronizza()
        }
    }

    /// Quando i dati sono partiti o arrivati l'ultima volta (solo su questo iPhone); nil se non ancora.
    var ultima: Int64? { (UserDefaults.standard.object(forKey: "sincroUltima") as? NSNumber)?.int64Value }

    private func segna() { UserDefaults.standard.set(NSNumber(value: adesso()), forKey: "sincroUltima") }

    /// «Sincronizza ora».
    func sincronizza() {
        negozio.synchronize()
        ricevi()
        invia()
    }

    func invia() {
        guard attiva, let registro else { return }
        negozio.set(registro.esporta(), forKey: chiave)
        segna()
    }

    private func ricevi() {
        guard attiva, let json = negozio.string(forKey: chiave) else { return }
        _ = registro?.unisciDa(json: json)
        segna()
    }
}
