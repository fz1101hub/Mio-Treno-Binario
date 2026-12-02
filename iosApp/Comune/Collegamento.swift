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

    func session(_ session: WCSession, activationDidCompleteWith activationState: WCSessionActivationState, error: Error?) {
        DispatchQueue.main.async { self.invia() }
    }

    func session(_ session: WCSession, didReceiveApplicationContext applicationContext: [String: Any]) {
        guard let json = applicationContext["json"] as? String else { return }
        DispatchQueue.main.async {
            _ = self.registro?.unisciDa(json: json)
        }
    }

    #if os(iOS)
    func sessionDidBecomeInactive(_ session: WCSession) {}

    func sessionDidDeactivate(_ session: WCSession) {
        WCSession.default.activate()
    }
    #endif
}
