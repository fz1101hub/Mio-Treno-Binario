import Foundation
import Shared
import UserNotifications

/// Funzione «Lavori e bus sostitutivi» su iPhone: la sera (quando iOS lo concede) scarica gli avvisi RFI
/// e manda una notifica se ce ne sono di nuovi sulle tratte salvate. La prima volta segna come visti
/// quelli che ci sono già, che si vedono in Per te.
@MainActor
final class GestoreLavori {
    static let shared = GestoreLavori()

    /// «Avvisami prima di»: 1, 3 o 7 giorni (di partenza 3).
    static let chiaveGiorni = "lavori.giorni"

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
            Sfondo.togli(.lavori)
            UserDefaults.standard.removeObject(forKey: chiaveVisti)
        }
        acceso = ora
    }

    /// Dalle 18:30 in poi.
    func programmaInBackground() { Sfondo.chiedi(.lavori, quandoMs: Sfondo.prossime(ora: 18, minuto: 30)) }

    func controlla(ambiente: Ambiente) async {
        guard ambiente.dati.attiva(funzione: .lavori) else { return }
        defer { programmaInBackground() }
        let tratte = ambiente.dati.tratte()
        guard !tratte.isEmpty, let tutti = try? await ambiente.avvisiRfi.avvisi() else { return }
        let ora = adesso()
        let perTratte = Lavori.shared.perTratte(avvisi: tutti, tratte: tratte, adessoMs: ora)
        let visti = UserDefaults.standard.stringArray(forKey: chiaveVisti)
        let giorni = UserDefaults.standard.object(forKey: GestoreLavori.chiaveGiorni) as? Int ?? 3
        // La prima volta non si avvisa: quelli di adesso si vedono già nella schermata.
        let nuovi = visti.map { Lavori.shared.daAvvisare(avvisi: perTratte, visti: Set($0), giorniPrima: Int32(giorni), adessoMs: ora) } ?? []
        let segnati = visti == nil ? perTratte.filter { $0.dataMs <= ora + Int64(giorni) * 86_400_000 } : nuovi
        UserDefaults.standard.set(Array(Set(segnati.map(\.link)).union(visti ?? [])), forKey: chiaveVisti)
        guard !nuovi.isEmpty else { return }
        let testo = Lavori.shared.notifica(nuovi: nuovi)
        let contenuto = UNMutableNotificationContent()
        contenuto.title = testo.titolo
        contenuto.body = testo.testo
        contenuto.sound = Locali.inSilenzio(ora) ? nil : .default
        contenuto.userInfo = [Tocchi.dove: "lavori"]
        let richiesta = UNNotificationRequest(identifier: "lavori-\(adesso())", content: contenuto, trigger: nil)
        try? await UNUserNotificationCenter.current().add(richiesta)
    }
}
