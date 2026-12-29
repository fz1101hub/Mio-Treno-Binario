import BackgroundTasks
import Foundation
import Shared
import WidgetKit

/// I controlli ad app chiusa. iOS accetta una sola richiesta di aggiornamento in attesa per app: qui si tiene l'ora di
/// ogni controllo e a iOS si chiede sempre la più vicina. Quando apre l'app si fanno tutti quelli arrivati a scadenza.
@MainActor
enum Sfondo {
    static let id = "it.miotreno.app.controlli"
    private static let chiave = "sfondo.scadenze"

    /// In ordine di importanza: il tempo che iOS concede è poco.
    enum Controllo: String, CaseIterable {
        case segui, sempre, sveglia, riepilogo, scioperi, lavori, registro, viaggi
    }

    private static var scadenze: [String: Double] {
        get { UserDefaults.standard.dictionary(forKey: chiave) as? [String: Double] ?? [:] }
        set { UserDefaults.standard.set(newValue, forKey: chiave) }
    }

    /// Uno già scaduto e mai concesso resta scaduto: si fa appena si può, non la volta dopo.
    static func chiedi(_ controllo: Controllo, quandoMs: Int64) {
        if let prima = scadenze[controllo.rawValue], prima <= Date().timeIntervalSince1970 { return }
        scadenze[controllo.rawValue] = Double(quandoMs) / 1000
        chiediAIos()
    }

    static func togli(_ controllo: Controllo) {
        guard scadenze[controllo.rawValue] != nil else { return }
        scadenze[controllo.rawValue] = nil
        chiediAIos()
    }

    private static func chiediAIos() {
        BGTaskScheduler.shared.cancelAllTaskRequests()
        guard let prima = scadenze.values.min() else { return }
        let richiesta = BGAppRefreshTaskRequest(identifier: id)
        richiesta.earliestBeginDate = Date(timeIntervalSince1970: prima)
        try? BGTaskScheduler.shared.submit(richiesta)
    }

    /// I controlli scaduti, uno dopo l'altro. Anche aprendo l'app: iOS può non averli mai concessi.
    static func esegui() async {
        let ambiente = Ambiente.condiviso
        guard !ambiente.bloccato else { return }
        let limite = Date().timeIntervalSince1970 + 120
        let scaduti = Controllo.allCases.filter { (scadenze[$0.rawValue] ?? .infinity) <= limite }
        guard !scaduti.isEmpty else { return }
        for c in scaduti {
            // Tempo finito: gli altri si richiedono fra un quarto d'ora.
            guard !Task.isCancelled else {
                scadenze[c.rawValue] = Date().timeIntervalSince1970 + 15 * 60
                continue
            }
            scadenze[c.rawValue] = nil
            switch c {
            case .segui: await GestoreSegui.shared.controlla(ambiente: ambiente)
            case .sempre: await GestoreSempre.shared.controlla(ambiente: ambiente)
            case .sveglia: await GestoreSveglia.shared.controlla(ambiente: ambiente)
            case .riepilogo: await GestoreRiepilogo.shared.aggiornaConTreni(ambiente: ambiente)
            case .scioperi: await GestoreScioperi.shared.controlla(ambiente: ambiente)
            case .lavori: await GestoreLavori.shared.controlla(ambiente: ambiente)
            case .registro: await GestoreRegistro.shared.controlla(ambiente: ambiente)
            case .viaggi: await OrarioSulTelefono.shared.preparaWidget(ambiente.dati.tratte(), seguito: ambiente.dati.trenoSeguito(adessoMs: adesso()))
            }
        }
        ControlCenter.shared.reloadAllControls()
        chiediAIos()
    }

    /// Le prossime [ora]:[minuto], oggi o domani.
    static func prossime(ora: Int32, minuto: Int32) -> Int64 {
        let adessoMs = adesso()
        let oggi = OraRoma.shared.daEpoch(epochMs: adessoMs)
        let ms = OraRoma.shared.aEpoch(anno: oggi.anno, mese: oggi.mese, giorno: oggi.giorno, ora: ora, minuto: minuto)
        guard ms <= adessoMs + 60_000 else { return ms }
        let domani = OraRoma.shared.daEpoch(epochMs: ms + 25 * 3_600_000)
        return OraRoma.shared.aEpoch(anno: domani.anno, mese: domani.mese, giorno: domani.giorno, ora: ora, minuto: minuto)
    }
}
