import Foundation
import Shared
import WatchConnectivity
import WidgetKit
#if os(iOS)
import UIKit
#endif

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
        var dati = ["json": registro.esporta()]
        // Pochi KB: i viaggi delle tratte, così l'orologio non deve avere l'orario intero.
        if let viaggi = DatiWidget.soluzioni() { dati["viaggi"] = viaggi }
        try? sessione.updateApplicationContext(dati)
        #else
        try? sessione.updateApplicationContext(["json": registro.esporta()])
        #endif
    }

    /// I prossimi treni cercati dall'iPhone per l'orologio: ha l'orario intero e i ritardi francesi, che pesano 200 KB. Meno di
    /// 2 KB fra andata e ritorno. nil se l'iPhone non è vicino o non risponde: l'orologio fa da solo.
    func treni(_ tratta: Tratta, quanti: Int32) async -> [ProssimoTreno]? {
        guard Polso.shared.serveIlTelefono(tratta: tratta, adessoMs: adesso()), WCSession.isSupported() else { return nil }
        let sessione = WCSession.default
        guard sessione.activationState == .activated, sessione.isReachable else { return nil }
        let domanda = Polso.shared.domanda(tratta: tratta, quanti: quanti)
        let risposta: String? = await withCheckedContinuation { continuazione in
            let una = UnaVolta { continuazione.resume(returning: $0) }
            sessione.sendMessage(["domanda": domanda], replyHandler: { una.chiudi($0["risposta"] as? String) }, errorHandler: { _ in una.chiudi(nil) })
            DispatchQueue.global().asyncAfter(deadline: .now() + 9) { una.chiudi(nil) }
        }
        return Polso.shared.daRisposta(risposta: risposta)
    }

    /// La prima risposta che arriva (o il tempo finito) chiude l'attesa; le altre non contano.
    private final class UnaVolta: @unchecked Sendable {
        private let blocco = NSLock()
        private var fatto: ((String?) -> Void)?

        init(_ fatto: @escaping (String?) -> Void) { self.fatto = fatto }

        func chiudi(_ testo: String?) {
            blocco.lock()
            let f = fatto
            fatto = nil
            blocco.unlock()
            f?(testo)
        }
    }

    /// «Segui» dall'orologio: con un messaggio l'iPhone si sveglia subito e risponde quando ha programmato gli avvisi. Falso
    /// se non è vicino o non risponde: i dati gli arrivano appena può.
    func seguiSulTelefono() async -> Bool {
        guard WCSession.isSupported(), let registro else { return false }
        let sessione = WCSession.default
        let json = registro.esporta()
        guard sessione.activationState == .activated, sessione.isReachable else {
            sessione.transferUserInfo(["json": json])
            return false
        }
        let risposta: String? = await withCheckedContinuation { continuazione in
            let una = UnaVolta { continuazione.resume(returning: $0) }
            sessione.sendMessage(["json": json, "segui": "si"], replyHandler: { una.chiudi($0["risposta"] as? String) }, errorHandler: { _ in una.chiudi(nil) })
            DispatchQueue.global().asyncAfter(deadline: .now() + 12) { una.chiudi(nil) }
        }
        if risposta == nil { sessione.transferUserInfo(["json": json]) }
        return risposta != nil
    }

    func session(_ session: WCSession, activationDidCompleteWith activationState: WCSessionActivationState, error: Error?) {
        DispatchQueue.main.async { self.invia() }
    }

    func session(_ session: WCSession, didReceiveApplicationContext applicationContext: [String: Any]) { unisci(applicationContext) }

    func session(_ session: WCSession, didReceiveMessage message: [String: Any]) { unisci(message) }

    func session(_ session: WCSession, didReceiveUserInfo userInfo: [String: Any] = [:]) { unisci(userInfo) }

    #if os(iOS)
    /// La domanda dell'orologio: iOS sveglia l'app per rispondere.
    func session(_ session: WCSession, didReceiveMessage message: [String: Any], replyHandler: @escaping ([String: Any]) -> Void) {
        if message["segui"] != nil, let json = message["json"] as? String {
            // iOS concede pochi secondi: se ne chiedono altri, il tempo di programmare gli avvisi.
            Task { @MainActor in
                var tempo = UIBackgroundTaskIdentifier.invalid
                func fine() {
                    guard tempo != .invalid else { return }
                    UIApplication.shared.endBackgroundTask(tempo)
                    tempo = .invalid
                }
                tempo = UIApplication.shared.beginBackgroundTask { fine() }
                if let registro = self.registro {
                    _ = registro.unisciDa(json: json)
                    if registro.haQualcosaPer(json: json) { self.invia() }
                }
                // «Sì» solo se il treno si è letto davvero, e quindi gli avvisi sono programmati.
                let fatto = await GestoreSegui.shared.seguiDaOrologio(ambiente: .condiviso)
                replyHandler(fatto ? ["risposta": "si"] : [:])
                fine()
            }
            return
        }
        guard let domanda = message["domanda"] as? String else {
            unisci(message)
            replyHandler([:])
            return
        }
        Task { @MainActor in
            let ambiente = Ambiente.condiviso
            let risposta = try? await Polso.shared.rispondi(leFrecce: ambiente.leFrecce, viaggiaTreno: ambiente.viaggiaTreno, domanda: domanda)
            replyHandler(risposta.map { ["risposta": $0] } ?? [:])
        }
    }
    #endif

    private func unisci(_ dati: [String: Any]) {
        #if os(watchOS)
        if let viaggi = dati["viaggi"] as? String, viaggi != DatiWidget.soluzioni() {
            DatiWidget.salvaSoluzioni(viaggi)
            DatiWidget.usaSoluzioni()
            WidgetCenter.shared.reloadAllTimelines()
        }
        #endif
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
