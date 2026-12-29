import Foundation
import Shared
import WidgetKit
#if os(iOS)
import UIKit
#endif

/// Gli oggetti condivisi dall'app (iPhone e Apple Watch): dati dell'utente e accesso alle fonti.
@MainActor
final class Ambiente: ObservableObject {
    let registro: Registro
    let dati: DatiUtente
    /// Le copie di sicurezza dei dati, solo su questo dispositivo.
    let copie: CopieSicurezza
    /// Il file di Mio Treno arrivato da un'altra app, in attesa della conferma in «Allinea».
    @Published var fileDaUnire: String?
    /// La conferma del biglietto condivisa da Mail o Messaggi, da leggere in «Viaggi in programma».
    @Published var testoBiglietto: String?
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
    /// Treni proposti per gli appuntamenti partendo da quella stazione (si ricalcolano dopo mezz'ora).
    var ultimeProposte: (quando: Int64, casa: String, proposte: [Proposta])?
    /// La schermata da aprire: arriva dalle notifiche e dalla Live Activity («mattino», «avvisi», «pianoB:…»).
    @Published var daAprire: String?
    /// Da una notifica, «Avvisa chi ti aspetta»: il messaggio da mandare.
    @Published var daMandare: String?
    /// Telefono riavviato e non ancora sbloccato: i dati ci sono ma iOS non li lascia leggere. Non si scrive niente e non si
    /// toccano promemoria e sveglie finché non si leggono davvero.
    @Published private(set) var bloccato = false
    private let archivi: [ArchivioFile]

    /// L'unica istanza dell'app, usata anche dagli aggiornamenti in background.
    static let condiviso = Ambiente()

    /// Cambia a ogni modifica dei dati: le viste lo osservano per aggiornarsi.
    @Published private(set) var stato: StatoSincronizzato

    init() {
        impostaLingua()
        let archivi = ["dati.json", "copie.json", "orari.json", "viaggi.json"].map { ArchivioFile(nome: $0) }
        self.archivi = archivi
        for archivio in archivi { _ = archivio.leggi() }
        let chiuso = archivi.contains { $0.bloccato }
        // Uno solo che non si legge basta: nessuno scrive finché non si leggono tutti.
        if chiuso { archivi.forEach { $0.blocca() } }
        registro = Registro(archivio: archivi[0], dispositivo: Ambiente.idDispositivo(salva: !chiuso))
        dati = DatiUtente(registro: registro)
        copie = CopieSicurezza(archivio: archivi[1], registro: registro)
        if !chiuso { copie.diOggi(adessoMs: Int64(Date().timeIntervalSince1970 * 1000)) }
        stato = registro.stato
        orari = OrariSalvati(archivio: archivi[2])
        orariSalvati = orari.tutti()
        diario = DiarioViaggi(archivio: archivi[3])
        viaggi = diario.tutti()
        bloccato = chiuso
        Collegamento.shared.avvia(registro: registro)
        #if os(iOS)
        SincroICloud.shared.avvia(registro: registro)
        #endif
        registro.osserva { [weak self] nuovo in
            guard let self else { return }
            self.stato = nuovo
            // Ancora da leggere: i dati sembrano vuoti, e i gestori toglierebbero tutti i promemoria.
            guard !self.bloccato else { return }
            Collegamento.shared.invia()
            #if os(iOS)
            SincroICloud.shared.invia()
            GestoreSegui.shared.seCambiato(ambiente: self)
            GestoreRiepilogo.shared.aggiorna(ambiente: self)
            GestoreRinnovo.shared.aggiorna(ambiente: self)
            GestoreLavori.shared.aggiorna(ambiente: self)
            GestoreSveglia.shared.aggiorna(ambiente: self)
            GestoreSempre.shared.aggiorna(ambiente: self)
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
        #if os(iOS)
        if chiuso {
            NotificationCenter.default.addObserver(forName: UIApplication.protectedDataDidBecomeAvailableNotification, object: nil, queue: .main) { _ in
                Task { @MainActor in Ambiente.condiviso.sbloccaSeServe() }
            }
        }
        #endif
    }

    /// Il telefono è stato sbloccato: i dati si rileggono, e solo adesso partono promemoria, widget e sincronizzazione.
    func sbloccaSeServe() {
        guard bloccato, archivi.allSatisfy({ $0.siLegge }) else { return }
        archivi.forEach { $0.sblocca() }
        bloccato = false
        copie.ricarica()
        orari.ricarica()
        diario.ricarica()
        // Per ultimo: avvisa tutti, che trovano il resto già pronto.
        registro.ricarica()
        copie.diOggi(adessoMs: Int64(Date().timeIntervalSince1970 * 1000))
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
        if ora - scioperiAlle > 6 * 3_600_000, let nuovi = try? await calendarioScioperi.tuoi(dati: dati) {
            scioperi = nuovi
            scioperiAlle = ora
        }
        return scioperiAlle > 0
    }

    /// Unisce un file di Mio Treno: i dati condivisi e, se è quello di «Esporta tutti i dati», anche viaggi e orari salvati.
    func unisciFile(_ testo: String) -> EsitoUnione {
        let esito = copie.unisciFile(testo: testo, adessoMs: Int64(Date().timeIntervalSince1970 * 1000))
        guard esito != .nonValido else { return esito }
        let nuoviViaggi = diario.unisciFile(testo: testo)
        let nuoviOrari = orari.unisciFile(testo: testo)
        #if os(iOS)
        let nuoviGiorni = GestoreRegistro.shared.unisciFile(testo)
        #else
        let nuoviGiorni = false
        #endif
        return nuoviViaggi || nuoviOrari || nuoviGiorni ? .uniti : esito
    }

    /// Widget e complicazioni mostrano la stazione aperta per ultima, o la prima preferita.
    private func aggiornaWidget() {
        let stazione = dati.ultimaStazione ?? dati.stazioniPreferite().first
        let stazioneCambiata = DatiWidget.salva(stazione)
        let trattaCambiata = DatiWidget.salvaTratte(dati.tratte(), girare: dati.ritornoDalle13)
        let seguitoCambiato = DatiWidget.salvaSeguito(registro.valore(chiave: DatiUtente.companion.SEGUITO))
        if stazioneCambiata || trattaCambiata || seguitoCambiato {
            WidgetCenter.shared.reloadAllTimelines()
            #if os(iOS)
            // Il controllo del Centro di Controllo si rinfresca solo se lo chiede l'app.
            ControlCenter.shared.reloadAllControls()
            #endif
        }
    }

    /// Un identificativo casuale di questo dispositivo, solo per la sincronizzazione.
    private static func idDispositivo(salva: Bool) -> String {
        let chiave = "idDispositivo"
        if let id = UserDefaults.standard.string(forKey: chiave) { return id }
        #if os(watchOS)
        let prefisso = "watch-"
        #else
        let prefisso = "ios-"
        #endif
        let nuovo = prefisso + String(UUID().uuidString.prefix(8)).lowercased()
        // Prima dello sblocco anche le impostazioni sembrano vuote: questo vale solo finché dura l'app.
        if salva { UserDefaults.standard.set(nuovo, forKey: chiave) }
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

    /// Il file c'è ma iOS non lo lascia leggere (telefono riavviato e non ancora sbloccato).
    private(set) var bloccato = false

    var siLegge: Bool {
        do {
            _ = try Data(contentsOf: url)
            return true
        } catch {
            return !Self.negato(error)
        }
    }

    func blocca() { bloccato = true }
    func sblocca() { bloccato = false }

    func leggi() -> String? {
        do {
            return try String(contentsOf: url, encoding: .utf8)
        } catch {
            if Self.negato(error) { bloccato = true }
            return nil
        }
    }

    func scrivi(testo: String) {
        // Sopra dati che non si sono potuti leggere non si scrive mai.
        guard !bloccato else { return }
        try? testo.write(to: url, atomically: true, encoding: .utf8)
    }

    private static func negato(_ errore: Error) -> Bool { (errore as? CocoaError)?.code == .fileReadNoPermission }
}
