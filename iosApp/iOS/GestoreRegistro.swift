import BackgroundTasks
import Foundation
import Shared

/// «Registra i miei preferiti»: com'è andata ogni giorno la corsa dei treni preferiti, in un file sull'iPhone. Si
/// controlla la sera, quando iOS lo concede, e ogni volta che si apre l'app: il giorno si riscrive, non si duplica.
@MainActor
final class GestoreRegistro {
    static let shared = GestoreRegistro()
    static let idAggiornamento = "it.miotreno.app.registro"
    static let chiaveAcceso = "registro.preferiti"

    private let archivio = ArchivioFile(nome: "registro_preferiti.tsv")
    private var ultimoControllo: Int64 = 0

    var acceso: Bool { UserDefaults.standard.bool(forKey: Self.chiaveAcceso) }

    func leggi() -> [GiornoTreno] { archivio.leggi().map { RegistroPreferiti.shared.leggi(testo: $0) } ?? [] }

    func cancellaTutto() { archivio.scrivi(testo: "") }

    /// Chiede a iOS di svegliare l'app verso le 23:40.
    func programmaInBackground() {
        guard acceso else { return }
        let ora = adesso()
        let d = OraRoma.shared.daEpoch(epochMs: ora)
        var prossimo = OraRoma.shared.aEpoch(anno: d.anno, mese: d.mese, giorno: d.giorno, ora: 23, minuto: 40)
        if prossimo <= ora + 60_000 { prossimo += 86_400_000 }
        let richiesta = BGAppRefreshTaskRequest(identifier: Self.idAggiornamento)
        richiesta.earliestBeginDate = Date(timeIntervalSince1970: Double(prossimo) / 1000)
        try? BGTaskScheduler.shared.submit(richiesta)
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
        var nuovi: [GiornoTreno] = []
        for x in ambiente.dati.treniPreferiti() {
            guard let a = try? await ambiente.viaggiaTreno.andamentoDiOggi(numero: x.numero),
                  OraRoma.shared.stessoGiorno(a: a.dataPartenzaMs, b: ora),
                  let giorno = RegistroPreferiti.shared.daAndamento(a: a, t: x, adessoMs: ora) else { continue }
            nuovi.append(giorno)
        }
        guard !nuovi.isEmpty else { return }
        archivio.scrivi(testo: RegistroPreferiti.shared.scrivi(registro: RegistroPreferiti.shared.aggiungi(registro: leggi(), nuovi: nuovi, adessoMs: ora)))
    }
}
