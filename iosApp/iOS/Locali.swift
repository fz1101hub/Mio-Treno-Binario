import Foundation
import Shared

/// Le impostazioni che restano solo su questo iPhone.
enum Locali {
    /// «Avvisi su questo iPhone»: spento, i treni seguiti si vedono solo nell'app e nella Live Activity.
    static let chiaveAvvisi = "avvisi.qui"
    /// «Ore di silenzio»: dalle 22 alle 7 gli avvisi arrivano senza suono, tranne la sveglia di fermata.
    static let chiaveSilenzio = "avvisi.silenzio"

    static var avvisi: Bool { UserDefaults.standard.object(forKey: chiaveAvvisi) as? Bool ?? true }
    static var silenzio: Bool { UserDefaults.standard.object(forKey: chiaveSilenzio) as? Bool ?? true }

    /// «Cancella tutto»: le impostazioni di questo iPhone tornano come appena installate.
    static func azzera() {
        for chiave in [
            chiaveAvvisi, chiaveSilenzio, "aspetto", "mappe.google", "ferrovie.linea", "ferrovie.svizzera", "ferrovie.versoItalia", "puntualita.binario", "segui.avvisi", "segui.suonati", "segui.attivita",
            "lavori.giorni", "lavori.visti", "registro.preferiti", "sincroUltima", "sempre.scelta", "sempre.detti",
        ] {
            UserDefaults.standard.removeObject(forKey: chiave)
        }
    }

    static func inSilenzio(_ ms: Int64) -> Bool {
        guard silenzio else { return false }
        let ora = OraRoma.shared.daEpoch(epochMs: ms).ora
        return ora >= 22 || ora < 7
    }
}
