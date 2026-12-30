import Foundation
import Network
import Shared
import WidgetKit

/// L'orario ufficiale sull'iPhone, come su Android: il più nuovo fra quello dentro l'app (costruito in CI dalle fonti
/// ufficiali) e quello scaricato con l'aggiornamento settimanale; il calcolo dei viaggi (Italo, ferrovie regionali,
/// cambi a piedi) e la ricerca delle stazioni che ViaggiaTreno non conosce. Il calcolo gira su una coda sua.
final class OrarioSulTelefono: @unchecked Sendable {
    static let shared = OrarioSulTelefono()

    private let coda = DispatchQueue(label: "it.miotreno.orario", qos: .userInitiated)
    private var orario: Orario?
    private var pianificatore: Pianificatore?
    private var caricato = false

    /// Il file scaricato: in Application Support, fuori dal backup (si riscarica).
    private var fileScaricato: URL {
        let cartella = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("orario", isDirectory: true)
        try? FileManager.default.createDirectory(at: cartella, withIntermediateDirectories: true)
        var valori = URLResourceValues()
        valori.isExcludedFromBackup = true
        var copia = cartella
        try? copia.setResourceValues(valori)
        return cartella.appendingPathComponent("orario.bin")
    }

    /// Da chiamare sulla coda.
    private func carica() {
        guard !caricato else { return }
        caricato = true
        let percorso = fileScaricato.path
        let scaricato = FileManager.default.fileExists(atPath: percorso) ? FileOrario.shared.leggi(percorso: percorso) : nil
        let incluso = Bundle.main.path(forResource: "orario", ofType: "bin").flatMap { FileOrario.shared.leggi(percorso: $0) }
        // A parità di giorno vince quello dentro l'app: può avere fonti in più.
        orario = [incluso, scaricato].compactMap { $0 }.max { $0.primoGiorno < $1.primoGiorno }
    }

    private func esegui<T>(_ lavoro: @escaping () -> T) async -> T {
        await withCheckedContinuation { continuazione in
            coda.async { continuazione.resume(returning: lavoro()) }
        }
    }

    /// Le soluzioni calcolate sul telefono (vuota senza orario o se una stazione non c'è).
    func soluzioni(da: String, a: String, partenzaMs: Int64) async -> [Soluzione] {
        await esegui { self.calcola(da: da, a: a, partenzaMs: partenzaMs) }
    }

    /// Lo stesso calcolo per il core, che lo chiede da un suo thread e aspetta il risultato.
    func soluzioniAspettando(da: String, a: String, partenzaMs: Int64) -> [Soluzione] {
        coda.sync { self.calcola(da: da, a: a, partenzaMs: partenzaMs) }
    }

    /// «Porta a porta»: i treni da più stazioni a più stazioni, per il core.
    func soluzioniPortaAspettando(da: [AccessoStazione], a: [AccessoStazione], partenzaMs: Int64, quante: Int32) -> [SoluzionePorta] {
        coda.sync {
            carica()
            guard let orario else { return [] }
            if pianificatore == nil { pianificatore = Pianificatore(orario: orario) }
            return pianificatore?.soluzioniPorta(da: da, a: a, partenzaMs: partenzaMs, quante: quante) ?? []
        }
    }

    /// Gli orari di metro, tram e bus: nell'app c'è l'elenco delle città, il resto si scarica quando serve, fuori dal backup.
    private static let cartellaCitta: URL = {
        var cartella = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("citta", isDirectory: true)
        try? FileManager.default.createDirectory(at: cartella, withIntermediateDirectories: true)
        var valori = URLResourceValues()
        valori.isExcludedFromBackup = true
        try? cartella.setResourceValues(valori)
        return cartella
    }()

    let reti = RetiUrbane(archivio: CittaSuFile(cartella: OrarioSulTelefono.cartellaCitta.path))

    /// «Cancella tutto»: anche quali città hai usato.
    func dimenticaCitta() {
        let file = (try? FileManager.default.contentsOfDirectory(at: Self.cartellaCitta, includingPropertiesForKeys: nil)) ?? []
        for f in file { try? FileManager.default.removeItem(at: f) }
    }

    /// L'orario intero per il core, letto se serve; non cambia più, quindi si può usare da ogni thread.
    func orarioAspettando() -> Orario? {
        coda.sync {
            self.carica()
            return self.orario
        }
    }

    /// Da chiamare sulla coda.
    private func calcola(da: String, a: String, partenzaMs: Int64) -> [Soluzione] {
        carica()
        guard let orario else { return [] }
        if pianificatore == nil { pianificatore = Pianificatore(orario: orario) }
        return pianificatore?.soluzioni(da: da, a: a, partenzaMs: partenzaMs, quante: 8, finestraOre: 12) ?? []
    }

    /// Prepara per i widget e per l'Apple Watch i viaggi dei prossimi tre giorni sulle tratte salvate, nei due versi, e il treno
    /// seguito: il loro orario non lo possono aprire. Al massimo ogni sei ore, o quando cambiano le tratte.
    @MainActor
    func preparaWidget(_ tratte: [Tratta], seguito: TrenoSeguito?) async {
        // Il «2» è il formato: dopo un aggiornamento dell'app quelli vecchi si rifanno subito.
        let firma = "2|" + tratte.prefix(4).map { $0.da.codice + "|" + $0.a.codice }.joined(separator: ",") + "|\(seguito?.numero ?? 0)"
        let archivio = UserDefaults.standard
        let ora = adesso()
        let stessa = archivio.string(forKey: "widget.soluzioni.tratte") == firma
        guard !stessa || ora - Int64(archivio.double(forKey: "widget.soluzioni.alle")) > 6 * 3_600_000 else { return }
        archivio.set(Double(ora), forKey: "widget.soluzioni.alle")
        archivio.set(firma, forKey: "widget.soluzioni.tratte")
        let testo = await esegui { () -> String? in
            self.carica()
            guard let orario = self.orario else { return nil }
            if self.pianificatore == nil { self.pianificatore = Pianificatore(orario: orario) }
            return self.pianificatore.map { CalcoloSalvato.companion.prepara(orario: orario, pianificatore: $0, tratte: tratte, seguito: seguito, adessoMs: ora) }
        }
        guard let testo else {
            archivio.set(0, forKey: "widget.soluzioni.alle")
            return
        }
        DatiWidget.salvaSoluzioni(testo)
        Collegamento.shared.invia()
        if !tratte.isEmpty { Sfondo.chiedi(.viaggi, quandoMs: ora + 20 * 3_600_000) }
        // Una tratta nuova: i widget l'hanno già disegnata senza questi viaggi.
        if !stessa { WidgetCenter.shared.reloadAllTimelines() }
    }

    /// Le stazioni dell'orario che [testo] indica, anche quelle fuori da ViaggiaTreno («Napoli P. Garibaldi»).
    func stazioni(testo: String, quante: Int32) async -> [Stazione] {
        await esegui {
            self.carica()
            return (self.orario?.cercaStazioni(testo: testo, quante: quante) ?? []).map { Stazione(codice: $0.codice, nome: $0.nome) }
        }
    }

    /// Le ferrovie regionali con treni in questa settimana; quella usata per ultima viene per prima.
    func lineeRegionali(prima: String) async -> [LineaRegionale] {
        await esegui {
            self.carica()
            guard let orario = self.orario else { return [] }
            let linee = LineeRegionali.shared.attive(o: orario, adessoMs: adesso())
            return linee.filter { $0.id == prima } + linee.filter { $0.id != prima }
        }
    }

    func regionale(_ linea: LineaRegionale, inversa: Bool, quante: Int32) async -> PaginaRegionale? {
        await esegui {
            self.carica()
            return self.orario.map { SchedaRegionali.shared.pagina(o: $0, linea: linea, inversa: inversa, quante: quante, adessoMs: adesso()) }
        }
    }

    /// Il giorno dell'orario in uso («24 dicembre 2026»), per le fonti dei dati.
    func data() async -> String? {
        await esegui {
            self.carica()
            guard let orario = self.orario else { return nil }
            return Formati.shared.giornoMeseAnno(giorni: Int64(orario.primoGiorno) + 1)
        }
    }

    /// «Fonti dei dati», con il giorno dell'orario in uso.
    func fonti() async -> [FonteDati] {
        let giorno = await data()
        return await Task.detached { Fonti.shared.elenco(dataOrario: giorno) }.value
    }

    private static let settimana: TimeInterval = 7 * 24 * 3600

    /// Una volta a settimana (due con una rete a consumo) guarda se su GitHub c'è un orario più nuovo e, se c'è e
    /// passa i controlli, lo salva e lo usa da subito. Si chiama all'avvio, sul main actor.
    @MainActor
    func aggiornaSeServe() {
        let archivio = UserDefaults.standard
        let passati = Date().timeIntervalSince1970 - archivio.double(forKey: "orario.controllo")
        guard passati >= Self.settimana else { return }
        Task { @MainActor in
            let consumo = await Self.reteAConsumo()
            if consumo && passati < 2 * Self.settimana { return }
            // Anche metro e bus, ma solo delle città già usate con «Porta a porta».
            let citta = (try? await reti.aggiorna())?.boolValue ?? false
            let attuale = await esegui { self.carica(); return self.orario }
            let aggiornamento = AggiornamentoSuFile(percorso: fileScaricato.path)
            guard let codice = try? await aggiornamento.controlla(attuale: attuale) else { return }
            if codice.int32Value != 0 {
                // Se le città non hanno risposto si riprova domani, non fra una settimana.
                archivio.set(Date().timeIntervalSince1970 - (citta ? 0 : 6 * Self.settimana / 7), forKey: "orario.controllo")
            }
            if codice.int32Value == 2, let nuovo = aggiornamento.nuovo {
                await esegui {
                    self.orario = nuovo
                    self.pianificatore = nil
                }
            }
        }
    }

    /// La rete attuale costa (dati mobili con risparmio, hotspot)?
    private static func reteAConsumo() async -> Bool {
        await withCheckedContinuation { continuazione in
            let monitor = NWPathMonitor()
            var risposto = false
            let coda = DispatchQueue(label: "it.miotreno.rete")
            monitor.pathUpdateHandler = { percorso in
                guard !risposto else { return }
                risposto = true
                monitor.cancel()
                continuazione.resume(returning: percorso.isExpensive || percorso.isConstrained)
            }
            monitor.start(queue: coda)
            coda.asyncAfter(deadline: .now() + 2) {
                guard !risposto else { return }
                risposto = true
                monitor.cancel()
                continuazione.resume(returning: true)
            }
        }
    }
}

/// I tracciati veri delle linee, con gallerie e panorami: dentro l'app, costruiti in CI. Letti una volta, la prima che servono.
private let lineeVere: Linee? = Bundle.main.path(forResource: "linee", ofType: "bin").flatMap { FileLinee.shared.leggi(percorso: $0) }

/// Dà ai «prossimi treni» del core i viaggi che lefrecce.it non vende (Italo, ferrovie regionali), come su Android.
final class CalcoloIphone: NSObject, CalcoloSulTelefono {
    var orario: Orario? { OrarioSulTelefono.shared.orarioAspettando() }
    var linee: Linee? { lineeVere }

    func soluzioni(da: String, a: String, partenzaMs: Int64) -> [Soluzione] {
        OrarioSulTelefono.shared.soluzioniAspettando(da: da, a: a, partenzaMs: partenzaMs)
    }

    func soluzioniPorta(da: [AccessoStazione], a: [AccessoStazione], partenzaMs: Int64, quante: Int32) -> [SoluzionePorta] {
        OrarioSulTelefono.shared.soluzioniPortaAspettando(da: da, a: a, partenzaMs: partenzaMs, quante: quante)
    }
}
