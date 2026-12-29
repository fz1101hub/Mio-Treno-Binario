import Foundation
import Shared
import UserNotifications

/// «Il treno di sempre» (in Treni preferiti): prima che parta un treno scelto, nei giorni scelti, si guarda com'è e si
/// scrive solo se c'è un problema. Quando si guarda lo decide iOS: si chiede un po' prima di mezz'ora e di nuovo più tardi.
@MainActor
final class GestoreSempre {
    static let shared = GestoreSempre()
    static let chiaveScelta = "sempre.scelta"
    static let chiaveDetti = "sempre.detti"

    /// iOS concede spesso qualche minuto dopo: si chiede con questo anticipo in più.
    private static let anticipo: Int64 = 5 * 60_000

    /// L'ultimo controllo chiesto: a ogni cambiamento dei dati si richiede solo se è un altro.
    private var chiesto: Int64?

    var scelta: SceltaSempre {
        get { SceltaSempre.companion.da(testo: UserDefaults.standard.string(forKey: Self.chiaveScelta)) }
        set { UserDefaults.standard.set(newValue.testo(), forKey: Self.chiaveScelta) }
    }

    /// Da chiamare quando cambiano i treni preferiti o la scelta.
    func aggiorna(ambiente: Ambiente) {
        let prossimo = TrenoDiSempre.shared.prossimoMs(preferiti: ambiente.dati.treniPreferiti(), scelta: scelta, adessoMs: adesso() + Self.anticipo)
        guard prossimo?.int64Value != chiesto || prossimo == nil else { return }
        chiesto = prossimo?.int64Value
        if let prossimo { Sfondo.chiedi(.sempre, quandoMs: prossimo.int64Value - Self.anticipo) } else { Sfondo.togli(.sempre) }
    }

    /// Quando si accende un treno.
    func chiediNotifiche() {
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) { _, _ in }
    }

    func controlla(ambiente: Ambiente) async {
        chiesto = nil
        defer { aggiorna(ambiente: ambiente) }
        guard scelta.attiva, Locali.avvisi else { return }
        let ora = adesso()
        guard let esito = try? await TrenoDiSempre.shared.controlla(
            viaggiaTreno: ambiente.viaggiaTreno, leFrecce: ambiente.leFrecce, preferiti: ambiente.dati.treniPreferiti(), scelta: scelta,
            seguito: ambiente.dati.trenoSeguito(adessoMs: ora).map { KotlinInt(int: $0.numero) }, detti: UserDefaults.standard.string(forKey: Self.chiaveDetti), adessoMs: ora
        ) else { return }
        UserDefaults.standard.set(esito.detti, forKey: Self.chiaveDetti)
        for a in esito.avvisi {
            let contenuto = UNMutableNotificationContent()
            contenuto.title = a.titolo
            contenuto.body = a.testo
            contenuto.sound = Locali.inSilenzio(ora) ? nil : .default
            contenuto.userInfo = [Tocchi.dove: "treno:\(a.numero)"]
            // Una per treno: la seconda prende il posto della prima.
            try? await UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "sempre-\(a.numero)", content: contenuto, trigger: nil))
        }
    }
}
