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
        ) { avviso in
            let motivo = avviso.userInfo?[NSUbiquitousKeyValueStoreChangeReasonKey] as? Int
            Task { @MainActor in
                SincroICloud.shared.piena = motivo == NSUbiquitousKeyValueStoreQuotaViolationChange
                SincroICloud.shared.ricevi()
            }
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

    /// Quando iCloud ha risposto l'ultima volta (solo su questo iPhone); nil se non ancora.
    var ultima: Int64? { (UserDefaults.standard.object(forKey: "sincroUltima") as? NSNumber)?.int64Value }

    private func segna() { UserDefaults.standard.set(NSNumber(value: adesso()), forKey: "sincroUltima") }

    /// Senza l'accesso a iCloud i dati restano solo qui, anche se la sincronizzazione è accesa.
    var senzaAccesso: Bool { FileManager.default.ubiquityIdentityToken == nil }

    /// Che cosa dire dopo «Sincronizza ora»: iOS manda i dati quando può, e non dice quando sono arrivati.
    func esito() -> String { t(senzaAccesso ? .icloudSenzaAccesso : piena ? .icloudPiena : .icloudInviato) }

    /// iCloud ha rifiutato i dati: più di 1 MB.
    private var piena = false

    /// «Sincronizza ora».
    func sincronizza() {
        negozio.synchronize()
        ricevi()
        invia()
    }

    func invia() {
        guard attiva, let registro else { return }
        // Qui si scrive solo nella copia dell'iPhone: quando parte lo decide iOS. «Allineato» si dice quando iCloud risponde.
        negozio.set(registro.esporta(), forKey: chiave)
    }

    private func ricevi() {
        guard attiva, let registro, let json = negozio.string(forKey: chiave) else { return }
        _ = registro.unisciDa(json: json)
        segna()
        // Se su iCloud mancava qualcosa di questo iPhone (due modifiche insieme), si rimanda.
        if registro.haQualcosaPer(json: json) { invia() }
    }

    /// «Cancella tutto»: con la sincronizzazione accesa gli altri dispositivi ricevono le cancellazioni; spenta, i dati di
    /// quando era accesa si tolgono da iCloud.
    func svuota() {
        if attiva { invia() } else { negozio.removeObject(forKey: chiave) }
        negozio.synchronize()
        // «Come appena installata»: si riaccende solo se la si sceglie di nuovo.
        UserDefaults.standard.set(false, forKey: chiaveAttiva)
    }
}
