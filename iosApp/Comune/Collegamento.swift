import Foundation
import Shared
import WatchConnectivity

/// Scambia i dati tra iPhone e Apple Watch con WatchConnectivity.
/// Ognuno manda il proprio registro; chi riceve lo unisce (vince la modifica più recente).
final class Collegamento: NSObject, WCSessionDelegate {
    static let shared = Collegamento()

    private var registro: Registro?

    func avvia(registro: Registro) {
        self.registro = registro
        guard WCSession.isSupported() else { return }
        WCSession.default.delegate = self
        WCSession.default.activate()
    }

    func invia() {
        guard WCSession.isSupported(), let registro else { return }
        let sessione = WCSession.default
        guard sessione.activationState == .activated else { return }
        #if os(iOS)
        guard sessione.isPaired, sessione.isWatchAppInstalled else { return }
        #endif
        try? sessione.updateApplicationContext(["json": registro.esporta()])
    }

    /// «Segui» dall'orologio: con un messaggio l'iPhone si sveglia subito; se non è raggiungibile, i dati arrivano appena può.
    func inviaSubito() {
        guard WCSession.isSupported(), let registro else { return }
        let sessione = WCSession.default
        let dati = ["json": registro.esporta()]
        if sessione.isReachable {
            sessione.sendMessage(dati, replyHandler: nil) { _ in try? sessione.updateApplicationContext(dati) }
        } else {
            sessione.transferUserInfo(dati)
        }
    }

    func session(_ session: WCSession, activationDidCompleteWith activationState: WCSessionActivationState, error: Error?) {
        DispatchQueue.main.async { self.invia() }
    }

    func session(_ session: WCSession, didReceiveApplicationContext applicationContext: [String: Any]) { unisci(applicationContext) }

    func session(_ session: WCSession, didReceiveMessage message: [String: Any]) { unisci(message) }

    func session(_ session: WCSession, didReceiveUserInfo userInfo: [String: Any] = [:]) { unisci(userInfo) }

    private func unisci(_ dati: [String: Any]) {
        guard let json = dati["json"] as? String else { return }
        DispatchQueue.main.async {
            guard let registro = self.registro else { return }
            _ = registro.unisciDa(json: json)
            // Se all'altro mancava qualcosa, si risponde: così l'orologio appena installato si riempie subito.
            if registro.haQualcosaPer(json: json) { self.invia() }
        }
    }

    #if os(iOS)
    /// L'app è appena stata installata sull'orologio (o l'orologio abbinato): i dati partono subito.
    func sessionWatchStateDidChange(_ session: WCSession) {
        DispatchQueue.main.async { self.invia() }
    }

    func sessionDidBecomeInactive(_ session: WCSession) {}

    func sessionDidDeactivate(_ session: WCSession) {
        WCSession.default.activate()
    }
    #endif
}
