import Foundation
import Shared

/// «Registra i miei preferiti»: com'è andata ogni giorno la corsa dei treni preferiti, in un file sull'iPhone. Si
/// controlla la sera, quando iOS lo concede, e ogni volta che si apre l'app: il giorno si riscrive, non si duplica.
@MainActor
final class GestoreRegistro {
    static let shared = GestoreRegistro()
    static let chiaveAcceso = "registro.preferiti"

    private let archivio = ArchivioFile(nome: "registro_preferiti.tsv")
    private var ultimoControllo: Int64 = 0

    var acceso: Bool { UserDefaults.standard.bool(forKey: Self.chiaveAcceso) }

    func leggi() -> [GiornoTreno] { archivio.leggi().map { RegistroPreferiti.shared.leggi(testo: $0) } ?? [] }

    func cancellaTutto() { archivio.scrivi(testo: "") }

    /// Aggiunge i giorni di un file di «Esporta tutti i dati»; vero se ce n'erano di nuovi.
    func unisciFile(_ testo: String) -> Bool {
        guard let insieme = RegistroPreferiti.shared.unisciFile(testo: testo, qui: leggi(), adessoMs: adesso()) else { return false }
        archivio.scrivi(testo: RegistroPreferiti.shared.scrivi(registro: insieme))
        return true
    }

    /// Verso le 23:40, quando le corse di oggi sono finite.
    func programmaInBackground() {
        if acceso { Sfondo.chiedi(.registro, quandoMs: Sfondo.prossime(ora: 23, minuto: 40)) } else { Sfondo.togli(.registro) }
    }

    /// All'apertura dell'app, al massimo ogni mezz'ora.
    func controllaSeServe(ambiente: Ambiente) async {
        guard acceso, adesso() - ultimoControllo > 30 * 60_000 else { return }
        await controlla(ambiente: ambiente)
    }

    func controlla(ambiente: Ambiente) async {
        defer { programmaInBackground() }
        guard acceso else { return }
        let ora = adesso()
        ultimoControllo = ora
        let nuovi = (try? await RegistroPreferiti.shared.diStasera(viaggiaTreno: ambiente.viaggiaTreno, treni: ambiente.dati.treniPreferiti(), adessoMs: ora)) ?? []
        guard !nuovi.isEmpty else { return }
        archivio.scrivi(testo: RegistroPreferiti.shared.scrivi(registro: RegistroPreferiti.shared.aggiungi(registro: leggi(), nuovi: nuovi, adessoMs: ora)))
    }
}
