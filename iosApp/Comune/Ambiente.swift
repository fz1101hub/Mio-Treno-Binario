import Foundation
import Shared
import WidgetKit

/// Gli oggetti condivisi dall'app (iPhone e Apple Watch): dati dell'utente e accesso alle fonti.
@MainActor
final class Ambiente: ObservableObject {
    let registro: Registro
    let dati: DatiUtente
    /// Le copie di sicurezza dei dati, solo su questo dispositivo.
    let copie: CopieSicurezza
    /// Il file di Mio Treno arrivato da un'altra app, in attesa della conferma in «Allinea».
    @Published var fileDaUnire: String?
    let viaggiaTreno = ViaggiaTreno()
    let leFrecce = LeFrecce()
    let monitorRfi = MonitorRfi()
    /// Orari salvati: fotografie che restano solo su questo dispositivo.
    let orari: OrariSalvati
    @Published private(set) var orariSalvati: [OrarioSalvato]
    /// Diario dei viaggi (treni seguiti fino all'arrivo): solo su questo dispositivo.
    let diario: DiarioViaggi
    @Published private(set) var viaggi: [Viaggio]
    let avvisiRfi = AvvisiRfi()
    let accessibilitaRfi = AccessibilitaRfi()
    /// Le risposte di Siri e dei controlli.
    lazy var voce = Assistente(leFrecce: leFrecce, viaggiaTreno: viaggiaTreno, scioperi: calendarioScioperi)
    let calendarioScioperi = Scioperi()
    /// Gli scioperi dei treni dal calendario del Ministero (si riscaricano dopo sei ore).
    @Published private(set) var scioperi: [Sciopero] = []
    private var scioperiAlle: Int64 = 0
    /// Ultimi avvisi RFI scaricati e quando (si riscaricano dopo mezz'ora).
    var ultimiAvvisi: (Int64, [AvvisoRfi])?
    /// Treni proposti per gli appuntamenti e quando (si ricalcolano dopo mezz'ora).
    var ultimeProposte: (Int64, [Proposta])?
    /// La schermata da aprire: arriva dalle notifiche e dalla Live Activity («mattino», «avvisi», «pianoB:…»).
    @Published var daAprire: String?

    /// L'unica istanza dell'app, usata anche dagli aggiornamenti in background.
    static let condiviso = Ambiente()

    /// Cambia a ogni modifica dei dati: le viste lo osservano per aggiornarsi.
    @Published private(set) var stato: StatoSincronizzato

    init() {
        impostaLingua()
        let archivio = ArchivioFile(nome: "dati.json")
        registro = Registro(archivio: archivio, dispositivo: Ambiente.idDispositivo())
        dati = DatiUtente(registro: registro)
        copie = CopieSicurezza(archivio: ArchivioFile(nome: "copie.json"), registro: registro)
        copie.diOggi(adessoMs: Int64(Date().timeIntervalSince1970 * 1000))
        stato = registro.stato
        orari = OrariSalvati(archivio: ArchivioFile(nome: "orari.json"))
        orariSalvati = orari.tutti()
        diario = DiarioViaggi(archivio: ArchivioFile(nome: "viaggi.json"))
        viaggi = diario.tutti()
        Collegamento.shared.avvia(registro: registro)
        #if os(iOS)
        SincroICloud.shared.avvia(registro: registro)
        #endif
        registro.osserva { [weak self] nuovo in
            guard let self else { return }
            self.stato = nuovo
            Collegamento.shared.invia()
            #if os(iOS)
            SincroICloud.shared.invia()
            GestoreSegui.shared.seCambiato(ambiente: self)
            GestoreRiepilogo.shared.aggiorna(ambiente: self)
            GestoreRinnovo.shared.aggiorna(ambiente: self)
            GestoreLavori.shared.aggiorna(ambiente: self)
            GestoreSveglia.shared.aggiorna(ambiente: self)
            GestoreScioperi.shared.aggiorna(ambiente: self)
            GestoreAgenda.shared.aggiorna(ambiente: self)
            Task { await OrarioSulTelefono.shared.preparaWidget(self.dati.tratte(), seguito: self.dati.trenoSeguito(adessoMs: adesso())) }
            #endif
            self.aggiornaWidget()
        }
        orari.osserva { [weak self] elenco in
            self?.orariSalvati = elenco
        }
        diario.osserva { [weak self] elenco in
            self?.viaggi = elenco
        }
    }

    /// Avvisi e aggiornamenti di RFI, scaricati al massimo ogni mezz'ora; nil se RFI non risponde e non ce ne sono di già letti.
    func avvisiLetti() async -> [AvvisoRfi]? {
        let ora = Int64(Date().timeIntervalSince1970 * 1000)
        if let memoria = ultimiAvvisi, ora - memoria.0 < 30 * 60_000 { return memoria.1 }
        guard let aggiornamenti = try? await avvisiRfi.aggiornamenti(), let avvisi = try? await avvisiRfi.avvisi() else { return ultimiAvvisi?.1 }
        var visti = Set<String>()
        let tutti = (aggiornamenti + avvisi).filter { visti.insert($0.link).inserted }
        ultimiAvvisi = (ora, tutti)
        return tutti
    }

    func avvisi() async -> [AvvisoRfi] { await avvisiLetti() ?? [] }

    /// Tirando giù la lista: si richiede anche se è recente, ma quella di prima resta finché non arriva la nuova.
    func dimenticaAvvisi() {
        if let memoria = ultimiAvvisi { ultimiAvvisi = (0, memoria.1) }
        scioperiAlle = min(scioperiAlle, 1)
    }

    /// Riscarica il calendario se ha più di sei ore; false se non ce n'è ancora uno buono (prima volta, senza rete).
    @discardableResult
    func aggiornaScioperi() async -> Bool {
        let ora = Int64(Date().timeIntervalSince1970 * 1000)
        if ora - scioperiAlle > 6 * 3_600_000, let nuovi = try? await calendarioScioperi.ferroviari() {
            scioperi = nuovi
            scioperiAlle = ora
        }
        return scioperiAlle > 0
    }

    /// Widget e complicazioni mostrano la stazione aperta per ultima, o la prima preferita.
    private func aggiornaWidget() {
        let stazione = dati.ultimaStazione ?? dati.stazioniPreferite().first
        let stazioneCambiata = DatiWidget.salva(stazione)
        let trattaCambiata = DatiWidget.salvaTratte(dati.tratte(), girare: dati.ritornoDalle13)
        let seguitoCambiato = DatiWidget.salvaSeguito(registro.valore(chiave: DatiUtente.companion.SEGUITO))
        if stazioneCambiata || trattaCambiata || seguitoCambiato {
            WidgetCenter.shared.reloadAllTimelines()
        }
    }

    /// Un identificativo casuale di questo dispositivo, solo per la sincronizzazione.
    private static func idDispositivo() -> String {
        let chiave = "idDispositivo"
        if let id = UserDefaults.standard.string(forKey: chiave) { return id }
        #if os(watchOS)
        let prefisso = "watch-"
        #else
        let prefisso = "ios-"
        #endif
        let nuovo = prefisso + String(UUID().uuidString.prefix(8)).lowercased()
        UserDefaults.standard.set(nuovo, forKey: chiave)
        return nuovo
    }
}

/// Salva i dati in un file nella cartella dell'app, in modo atomico.
final class ArchivioFile: NSObject, Archivio {
    private let url: URL

    init(nome: String) {
        let cartella = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        try? FileManager.default.createDirectory(at: cartella, withIntermediateDirectories: true)
        url = cartella.appendingPathComponent(nome)
    }

    func leggi() -> String? {
        try? String(contentsOf: url, encoding: .utf8)
    }

    func scrivi(testo: String) {
        try? testo.write(to: url, atomically: true, encoding: .utf8)
    }
}
