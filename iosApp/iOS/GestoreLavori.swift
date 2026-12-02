import BackgroundTasks
import Foundation
import Shared
import UserNotifications

/// Funzione «Lavori e bus sostitutivi» su iPhone: la sera (quando iOS lo concede) scarica gli avvisi RFI
/// e manda una notifica se ce ne sono di nuovi sulle tratte salvate. La prima volta segna come visti
/// quelli che ci sono già, che si vedono in Per te.
@MainActor
final class GestoreLavori {
    static let shared = GestoreLavori()
    static let idAggiornamento = "it.miotreno.app.lavori"

    private let chiaveVisti = "lavori.visti"
    private var acceso: Bool?

    /// Da chiamare a ogni cambiamento dei dati.
    func aggiorna(ambiente: Ambiente) {
        let ora = ambiente.dati.attiva(funzione: .lavori)
        guard ora != acceso else { return }
        if ora {
            programmaInBackground()
            UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) { _, _ in }
        } else if acceso == true {
            BGTaskScheduler.shared.cancel(taskRequestWithIdentifier: GestoreLavori.idAggiornamento)
            UserDefaults.standard.removeObject(forKey: chiaveVisti)
        }
        acceso = ora
    }

    /// Chiede a iOS di svegliare l'app dalle 18:30 in poi.
    func programmaInBackground() {
        let adessoMs = adesso()
        let d = OraRoma.shared.daEpoch(epochMs: adessoMs)
        var prossimo = OraRoma.shared.aEpoch(anno: d.anno, mese: d.mese, giorno: d.giorno, ora: 18, minuto: 30)
        if prossimo <= adessoMs { prossimo += 86_400_000 }
        let richiesta = BGAppRefreshTaskRequest(identifier: GestoreLavori.idAggiornamento)
        richiesta.earliestBeginDate = Date(timeIntervalSince1970: Double(prossimo) / 1000)
        try? BGTaskScheduler.shared.submit(richiesta)
    }

    func controlla(ambiente: Ambiente) async {
        defer { programmaInBackground() }
        guard ambiente.dati.attiva(funzione: .lavori) else { return }
        let tratte = ambiente.dati.tratte()
        guard !tratte.isEmpty, let tutti = try? await ambiente.avvisiRfi.avvisi() else { return }
        let perTratte = Lavori.shared.perTratte(avvisi: tutti, tratte: tratte, adessoMs: adesso())
        let visti = UserDefaults.standard.stringArray(forKey: chiaveVisti)
        UserDefaults.standard.set(Array(Set(perTratte.map(\.link)).union(visti ?? [])), forKey: chiaveVisti)
        guard let visti else { return }
        let nuovi = Lavori.shared.nuovi(avvisi: perTratte, visti: Set(visti))
        guard !nuovi.isEmpty else { return }
        let testo = Lavori.shared.notifica(nuovi: nuovi)
        let contenuto = UNMutableNotificationContent()
        contenuto.title = testo.titolo
        contenuto.body = testo.testo
        contenuto.sound = .default
        let richiesta = UNNotificationRequest(identifier: "lavori-\(adesso())", content: contenuto, trigger: nil)
        try? await UNUserNotificationCenter.current().add(richiesta)
    }
}
