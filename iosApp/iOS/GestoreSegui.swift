import ActivityKit
import Foundation
import Shared
import UIKit
import UserNotifications

/// Segue un treno: aggiorna la Live Activity ogni minuto finché l'app è aperta, e appena la si riapre. Gli avvisi che
/// dipendono dall'ora (partenza, quando uscire, sveglia prima di scendere) sono notifiche programmate, che si spostano
/// a ogni aggiornamento del ritardo. Nessun server: con l'app chiusa la Live Activity mostra l'ultimo dato, e lo dice.
@MainActor
final class GestoreSegui {
    static let shared = GestoreSegui()
    private static let chiaveMemoria = "segui.avvisi"
    /// Il treno per cui la Live Activity è già stata creata: se non c'è più l'hai tolta tu, e non si rifà.
    private static let chiaveAttivita = "segui.attivita"
    /// Quando è stato programmato l'ultima volta ogni avviso di questo treno: se quell'ora è passata ha già suonato, e non si rifà anche se il ritardo cresce.
    private static let chiaveSuonati = "segui.suonati"

    private var compito: Task<Void, Never>?
    /// Che cosa si è già detto del treno seguito; si salva, così un avviso non si ripete e non si perde se iOS chiude l'app.
    private var controllo: ControlloAvvisi?
    /// Il treno che questo iPhone sta seguendo: serve a riconoscere quelli che arrivano da un altro dispositivo.
    private var inCorso: String?
    /// L'ultimo dato del treno seguito, per «In viaggio» senza rete.
    private var ultimoDato: (chi: String, dato: Andamento)?

    func ultimo(di treno: TrenoSeguito) -> Andamento? { ultimoDato.flatMap { $0.chi == Self.nome(treno) ? $0.dato : nil } }

    private static func nome(_ x: TrenoSeguito) -> String { "\(x.numero)-\(x.dataPartenzaMs)" }

    /// «Segui» o «Interrompi» toccato sull'Apple Watch o su un altro iPhone: i dati sono già arrivati.
    func seCambiato(ambiente: Ambiente) {
        let nuovo = ambiente.dati.trenoSeguito(adessoMs: adesso()).map(Self.nome)
        guard nuovo != inCorso else { return }
        inCorso = nuovo
        // Smesso da un altro dispositivo: riseguendolo la Live Activity torna.
        if nuovo == nil { UserDefaults.standard.removeObject(forKey: Self.chiaveAttivita) }
        if nuovo != nil { riprendi(ambiente: ambiente) } else { ferma() }
    }

    /// Dal foglio «Segui il treno», con le scelte fatte. Il primo giro finisce anche se il telefono si blocca subito, e se manca la rete vale
    /// [andamento], quello che si stava guardando.
    func segui(_ treno: TrenoSeguito, ambiente: Ambiente, andamento: Andamento? = nil) {
        comincia(treno, ambiente: ambiente)
        if let andamento, ultimo(di: treno) == nil { ultimoDato = (Self.nome(treno), andamento) }
        riprendi(ambiente: ambiente, conTempo: true)
    }

    /// Da Siri e dai Comandi rapidi: tutto il treno, con le scelte di partenza. Aspetta il primo giro, perché quando la
    /// risposta è data iOS può sospendere l'app.
    func seguiSubito(_ andamento: Andamento, ambiente: Ambiente) async {
        comincia(Seguito.shared.daAndamento(a: andamento), ambiente: ambiente)
        compito?.cancel()
        compito = nil
        _ = await aggiornaUnaVolta(ambiente: ambiente)
        riprendi(ambiente: ambiente)
    }

    /// «Segui» dall'Apple Watch: il treno è già nei dati. Vero se la fonte ha risposto e gli avvisi sono programmati.
    func seguiDaOrologio(ambiente: Ambiente) async -> Bool {
        guard let treno = ambiente.dati.trenoSeguito(adessoMs: adesso()) else { return false }
        let prima = ultimoDato
        ultimoDato = nil
        _ = await aggiornaUnaVolta(ambiente: ambiente)
        let letto = ultimoDato?.chi == Self.nome(treno)
        if ultimoDato == nil { ultimoDato = prima }
        return letto
    }

    private func comincia(_ treno: TrenoSeguito, ambiente: Ambiente) {
        // Un altro treno: gli avvisi a orario di quello di prima non valgono più, la Live Activity passa al nuovo.
        if let inCorso, inCorso != Self.nome(treno) { togliAvvisi() }
        if inCorso != Self.nome(treno) { UserDefaults.standard.removeObject(forKey: Self.chiaveAttivita) }
        inCorso = Self.nome(treno)
        ambiente.dati.segui(treno: treno)
    }

    func smetti(ambiente: Ambiente) {
        inCorso = nil
        UserDefaults.standard.removeObject(forKey: Self.chiaveAttivita)
        dimenticaMemoria()
        ambiente.dati.smettiDiSeguire()
        ferma()
    }

    /// Riseguendo lo stesso treno gli avvisi ricominciano.
    private func dimenticaMemoria() {
        controllo = nil
        UserDefaults.standard.removeObject(forKey: Self.chiaveMemoria)
        UserDefaults.standard.removeObject(forKey: Self.chiaveSuonati)
    }

    private func ferma() {
        compito?.cancel()
        compito = nil
        finisci()
    }

    /// Da chiamare all'avvio e quando l'app torna in primo piano.
    func riprendi(ambiente: Ambiente, conTempo: Bool = false) {
        compito?.cancel()
        guard ambiente.dati.trenoSeguito(adessoMs: adesso()) != nil else {
            compito = nil
            finisci()
            // Arrivato da ore senza che iOS facesse girare l'app: il viaggio va scritto lo stesso nel diario.
            Task { _ = try? await SeguitoScaduto.shared.registra(viaggiaTreno: ambiente.viaggiaTreno, dati: ambiente.dati, diario: ambiente.diario, adessoMs: adesso()) }
            return
        }
        compito = Task { @MainActor in
            // Il tempo per finire il primo giro, se intanto l'app va in background.
            var tempo = UIBackgroundTaskIdentifier.invalid
            func finito() {
                guard tempo != .invalid else { return }
                UIApplication.shared.endBackgroundTask(tempo)
                tempo = .invalid
            }
            if conTempo { tempo = UIApplication.shared.beginBackgroundTask { finito() } }
            defer { finito() }
            while !Task.isCancelled {
                let ancora = await self.aggiornaUnaVolta(ambiente: ambiente)
                finito()
                guard ancora else { break }
                try? await Task.sleep(nanoseconds: 60_000_000_000)
            }
        }
        Sfondo.chiedi(.segui, quandoMs: adesso() + 5 * 60_000)
    }

    /// Ad app chiusa, quando iOS lo concede.
    func controlla(ambiente: Ambiente) async {
        if await aggiornaUnaVolta(ambiente: ambiente) { Sfondo.chiedi(.segui, quandoMs: adesso() + 5 * 60_000) }
    }

    private func memoria(di treno: TrenoSeguito) -> ControlloAvvisi {
        if let controllo, controllo.diTreno(treno: treno) { return controllo }
        let nuovo = ControlloAvvisi.companion.da(salvato: UserDefaults.standard.string(forKey: Self.chiaveMemoria), treno: treno)
        controllo = nuovo
        return nuovo
    }

    /// Un giro di aggiornamento; restituisce false quando non c'è più niente da seguire.
    func aggiornaUnaVolta(ambiente: Ambiente) async -> Bool {
        guard let richiesto = ambiente.dati.trenoSeguito(adessoMs: adesso()) else { return false }
        guard let a = try? await Seguito.shared.andamento(viaggiaTreno: ambiente.viaggiaTreno, treno: richiesto) else {
            // Senza rete si riprova al giro dopo; intanto una sveglia accesa o spenta adesso vale subito, sull'ultimo dato avuto.
            if !Task.isCancelled, let treno = ambiente.dati.trenoSeguito(adessoMs: adesso()), Self.nome(treno) == Self.nome(richiesto) {
                if let a = ultimo(di: treno) { await programmaAvvisi(treno: treno, andamento: a, scattati: [], ambiente: ambiente) } else { togliSpenti(treno) }
            }
            return true
        }
        // Mentre si aspettava la risposta si può aver smesso di seguirlo, o cambiato treno.
        guard !Task.isCancelled, let treno = ambiente.dati.trenoSeguito(adessoMs: adesso()), Self.nome(treno) == Self.nome(richiesto)
        else { return ambiente.dati.trenoSeguito(adessoMs: adesso()) != nil }

        ultimoDato = (Self.nome(treno), a)
        let c = memoria(di: treno)
        // Quelli a orario arrivano da soli, dalle notifiche programmate; se il treno ha recuperato e l'ora è già passata, si
        // mandano adesso (programmaAvvisi).
        let aOrario: [TipoAvvisoSeguito] = [.partenza, .uscire, .arrivo, .sveglia, .finestrino]
        let tutti = (try? await c.controllaConCambio(viaggiaTreno: ambiente.viaggiaTreno, a: a, treno: treno, adessoMs: adesso())) ?? []
        // La coincidenza può aver chiesto alla rete: nel frattempo si può aver smesso.
        guard !Task.isCancelled, ambiente.dati.trenoSeguito(adessoMs: adesso()).map(Self.nome) == Self.nome(treno) else {
            // Gli avvisi trovati non sono partiti: si riparte dalla memoria salvata, che non li dà per fatti.
            controllo = nil
            return ambiente.dati.trenoSeguito(adessoMs: adesso()) != nil
        }
        let avvisi = tutti.filter { !aOrario.contains($0.tipo) }
        let scattati = tutti.filter { aOrario.contains($0.tipo) }
        UserDefaults.standard.set(c.salva(), forKey: Self.chiaveMemoria)

        // Viaggi con cambio: sceso dal primo treno si passa da soli al seguente, nella stessa Live Activity.
        if let dopo = Seguito.shared.trenoDopo(treno: treno, a: a),
           let altro = try? await ambiente.viaggiaTreno.andamentoDelTratto(p: dopo) {
            guard !Task.isCancelled, inCorso == nil || inCorso == Self.nome(treno) else { return true }
            for avviso in avvisi { await notifica(avviso, apri: "inViaggio") }
            ambiente.diario.registra(andamento: a, sigla: treno.sigla, sali: treno.sali, scendi: treno.scendi)
            let seguente = Seguito.shared.seguente(treno: treno, prossimo: dopo, a: altro)
            if UserDefaults.standard.string(forKey: Self.chiaveAttivita) == Self.nome(treno) {
                UserDefaults.standard.set(Self.nome(seguente), forKey: Self.chiaveAttivita)
            }
            inCorso = Self.nome(seguente)
            ambiente.dati.segui(treno: seguente)
            return await aggiornaUnaVolta(ambiente: ambiente)
        }

        let finito = Seguito.shared.finito(treno: treno, a: a, adessoMs: adesso())
        await mostra(treno: treno, andamento: a, avvisi: avvisi, finito: finito)
        guard !Task.isCancelled else { return true }
        if finito {
            togliAvvisi()
            ambiente.diario.registra(andamento: a, sigla: treno.sigla, sali: treno.sali, scendi: treno.scendi)
            // Prima di toglierlo dai dati: la Live Activity resta mezz'ora con l'arrivo.
            inCorso = nil
            dimenticaMemoria()
            ambiente.dati.viaggioFinito(treno: treno, adessoMs: adesso())
            return false
        }
        if let piu = Seguito.shared.prolunga(treno: treno, a: a) { ambiente.dati.segui(treno: piu) }
        await programmaAvvisi(treno: treno, andamento: a, scattati: scattati, ambiente: ambiente)
        return true
    }

    // MARK: - Notifiche programmate

    private static func idNotifica(_ id: String) -> String { "segui-" + id }
    /// Prima di iOS 26 la sveglia di fermata è una notifica, ripetuta: una sola non basta a svegliare.
    private static let ripetizioni = ["", "-2", "-3", "-4"]
    private static var tuttiGliId: [String] {
        AvvisiProgrammati.shared.TUTTI.flatMap { id in ripetizioni.map { idNotifica(id) + $0 } }
    }

    private func togliAvvisi() {
        UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: Self.tuttiGliId)
        SvegliaFermata.togli()
    }

    /// Senza nessun dato del treno (app riaperta senza rete): almeno quello che si è spento non deve suonare.
    private func togliSpenti(_ treno: TrenoSeguito) {
        guard !treno.opzioni.sveglia else { return }
        UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: Self.ripetizioni.map { Self.idNotifica(AvvisiProgrammati.shared.SVEGLIA) + $0 })
        SvegliaFermata.togli()
    }

    /// L'ora in cui è stato programmato ogni avviso di [treno], dall'ultimo giro.
    private func programmati(_ treno: TrenoSeguito) -> [String: Double] {
        let tutti = UserDefaults.standard.dictionary(forKey: Self.chiaveSuonati)
        guard tutti?["treno"] as? String == Self.nome(treno) else { return [:] }
        return tutti?["ore"] as? [String: Double] ?? [:]
    }

    /// Un posto da vedere si riconosce dal nome (il numero cambia man mano che si va avanti), gli altri avvisi dal loro id.
    private static func quale(_ avviso: AvvisoProgrammato) -> String { avviso.tipo == .finestrino ? "vista " + avviso.titolo : avviso.id }

    private func programmaAvvisi(treno: TrenoSeguito, andamento a: Andamento, scattati: [AvvisoSeguito], ambiente: Ambiente) async {
        // Mentre si aspetta iOS si può smettere di seguirlo: allora non si programma più niente.
        func ancora() -> Bool { ambiente.dati.trenoSeguito(adessoMs: adesso()).map(Self.nome) == Self.nome(treno) }
        let centro = UNUserNotificationCenter.current()
        // «Avvisi su questo iPhone» spento: qui non arriva niente, tranne la sveglia di fermata, che è una scelta fatta per
        // questo treno.
        let panorami = treno.opzioni.finestrino ? (try? await SchedaFinestrino.shared.programmati(treno: treno, a: a, adessoMs: adesso())) ?? [] : []
        guard ancora() else { return }
        var ore = programmati(treno)
        let ora = Double(adesso())
        // Spenta e riaccesa, la sveglia vale di nuovo.
        if !treno.opzioni.sveglia { ore[AvvisiProgrammati.shared.SVEGLIA] = nil }
        let tutti = (AvvisiProgrammati.shared.per(a: a, treno: treno, adessoMs: adesso()) + panorami).filter { Locali.avvisi || $0.tipo == .sveglia }
        let sveglia = tutti.first { $0.tipo == .sveglia }
        // Suonato una volta, basta: se il ritardo cresce la sua ora torna nel futuro, ma chi lo doveva sapere lo sa già.
        // Tranne la sveglia di fermata, se era suonata molto prima del tempo perché ad app chiusa il ritardo non si sapeva: chi si riaddormenta va svegliato.
        let avvisi = tutti.filter { a in
            guard let prima = ore[Self.quale(a)], prima <= ora else { return true }
            return a.tipo == .sveglia && Double(a.quandoMs) - prima > Double(SvegliaFermata.moltoPrima)
        }
        // La sveglia di fermata: di sistema se iOS lo permette, altrimenti notifiche ripetute.
        let chi = "\(Self.nome(treno))-\(Seguito.shared.doveScendi(a: a, codice: treno.scendi)?.codice ?? "")"
        let diSistema = await SvegliaFermata.imposta(chi: chi, quandoMs: sveglia?.quandoMs, titolo: sveglia?.titolo ?? scattati.first { $0.tipo == .sveglia }?.titolo ?? "",
            accesa: treno.opzioni.sveglia && !a.soppresso, scattata: scattati.contains { $0.tipo == .sveglia })
        guard ancora() else { return SvegliaFermata.togli() }

        var servono: [(String, AvvisoProgrammato, Int64)] = []
        for avviso in avvisi {
            if avviso.tipo == .sveglia {
                if diSistema { continue }
                for (i, coda) in Self.ripetizioni.enumerated() {
                    servono.append((Self.idNotifica(avviso.id) + coda, avviso, avviso.quandoMs + Int64(i) * 20_000))
                }
            } else {
                servono.append((Self.idNotifica(avviso.id), avviso, avviso.quandoMs))
            }
        }
        let tenuti = Set(servono.map(\.0))
        // Il treno ha recuperato: l'avviso era in attesa per un'ora che non vale più, e la sua è già passata. Suona adesso.
        let inAttesa = Set(await centro.pendingNotificationRequests().map(\.identifier))
        let persi = scattati.filter { s in
            let id = Self.idNotifica(s.tipo.name.lowercased())
            return inAttesa.contains(id) && !tenuti.contains(id) && !(s.tipo == .sveglia && diSistema)
        }
        centro.removePendingNotificationRequests(withIdentifiers: Self.tuttiGliId.filter { !tenuti.contains($0) })
        let permesso = await centro.notificationSettings().authorizationStatus
        guard permesso == .authorized || permesso == .provisional else { return }
        guard ancora() else { return togliAvvisi() }
        for avviso in persi {
            ore[avviso.tipo.name.lowercased()] = ora
            await notifica(avviso, apri: "inViaggio")
        }
        for avviso in avvisi where !(avviso.tipo == .sveglia && diSistema) { ore[Self.quale(avviso)] = Double(avviso.quandoMs) }
        UserDefaults.standard.set(["treno": Self.nome(treno), "ore": ore] as [String: Any], forKey: Self.chiaveSuonati)
        for (id, avviso, quando) in servono {
            let contenuto = UNMutableNotificationContent()
            contenuto.title = avviso.titolo
            contenuto.body = avviso.testo
            contenuto.userInfo = [Tocchi.dove: "inViaggio"]
            // Ore di silenzio: l'avviso arriva senza suono, tranne la sveglia di fermata.
            contenuto.sound = avviso.tipo != .sveglia && Locali.inSilenzio(quando) ? nil : .default
            // La sveglia di fermata e «esci adesso» passano anche con Full Immersion.
            if avviso.tipo == .sveglia || avviso.tipo == .uscire { contenuto.interruptionLevel = .timeSensitive }
            let tra = max(1, Double(quando - adesso()) / 1000)
            try? await centro.add(UNNotificationRequest(
                identifier: id, content: contenuto, trigger: UNTimeIntervalNotificationTrigger(timeInterval: tra, repeats: false)
            ))
        }
        if !ancora() { togliAvvisi() }
    }

    // MARK: - Live Activity

    /// Le Live Activity ancora in corso (non quelle già finite che restano sullo schermo).
    private var attive: [Activity<AttributiTreno>] {
        Activity<AttributiTreno>.activities.filter {
            if #available(iOS 26.0, *), $0.activityState == .pending { return true }
            return $0.activityState == .active || $0.activityState == .stale
        }
    }

    private func finisci() {
        togliAvvisi()
        let aperte = attive
        guard !aperte.isEmpty else { return }
        Task { for attivita in aperte { await attivita.end(nil, dismissalPolicy: .immediate) } }
    }

    private func contenuto(_ treno: TrenoSeguito, _ a: Andamento) -> ActivityContent<AttributiTreno.ContentState> {
        let v = Seguito.shared.statoViaggio(treno: treno, a: a)
        let passi = Seguito.shared.avanzamento(treno: treno, a: a)
        let scendi = Seguito.shared.doveScendi(a: a, codice: treno.scendi)
        let partito = Seguito.shared.salito(a: a, treno: treno)
        let stato = AttributiTreno.ContentState(
            treno: "\(NomiTreni.shared.lungo(categoria: a.categoria)) \(a.numero)", sigla: treno.sigla,
            destinazione: NomiStazioni.shared.corto(nomeBello: scendi?.nomeBello ?? treno.destinazione),
            ritardo: Int(a.ritardo), soppresso: a.soppresso, arrivato: v.concluso && !a.soppresso, titolo: v.titolo,
            prossima: v.prossima.map { NomiStazioni.shared.corto(nomeBello: $0) }, orarioProssima: v.prossimaPrevista,
            arrivo: Seguito.shared.arrivoStimato(a: a, codice: treno.scendi).map { oraMinuti($0.int64Value) } ?? "",
            binario: partito ? scendi?.binario : Seguito.shared.doveSali(a: a, treno: treno)?.binario,
            fatte: passi.first?.intValue ?? 0, totali: max(1, passi.second?.intValue ?? 1), partito: partito,
            pianoB: Ambiente.condiviso.dati.attiva(funzione: .pianoB) ? SchedaPianoB.shared.indirizzo(treno: treno, a: a) : nil,
            aggiornato: oraMinuti(adesso())
        )
        return ActivityContent(state: stato, staleDate: Date().addingTimeInterval(5 * 60))
    }

    /// Porta la Live Activity allo stato di adesso. Gli avvisi suonano lì, o come notifiche se la Live Activity non c'è:
    /// nessuno va perso, nemmeno quando il treno è soppresso e la Live Activity finisce.
    private func mostra(treno: TrenoSeguito, andamento a: Andamento, avvisi: [AvvisoSeguito], finito: Bool) async {
        let contenuto = contenuto(treno, a)
        let apri = contenuto.state.pianoB.map { "pianoB:" + $0 } ?? "inViaggio"
        let aperte = attive
        if finito {
            for avviso in avvisi { await notifica(avviso, apri: apri) }
            for attivita in aperte { await attivita.end(contenuto, dismissalPolicy: .after(Date().addingTimeInterval(30 * 60))) }
            return
        }
        // La Live Activity comincia 30 minuti prima della partenza (o subito, se il treno è già in viaggio).
        let parteMs: Int64 = (treno.partenzaMs?.int64Value ?? 0) + Int64(max(a.ritardo, 0)) * 60_000
        let inizioMs = parteMs - 30 * 60_000
        guard treno.opzioni.inEvidenza, ActivityAuthorizationInfo().areActivitiesEnabled else {
            for avviso in avvisi { await notifica(avviso, apri: apri) }
            for attivita in aperte { await attivita.end(nil, dismissalPolicy: .immediate) }
            return
        }
        guard let attivita = aperte.first else {
            comincia(contenuto, treno: treno, inizioMs: inizioMs, titolo: contenuto.state.titolo)
            for avviso in avvisi { await notifica(avviso, apri: apri) }
            return
        }
        if inizioMs > adesso(), attivita.activityState != .active, attivita.activityState != .stale {
            // Già in programma: parte da sola.
            for avviso in avvisi { await notifica(avviso, apri: apri) }
            return
        }
        for altra in aperte.dropFirst() { await altra.end(nil, dismissalPolicy: .immediate) }
        if let primo = avvisi.first, Locali.avvisi, !Locali.inSilenzio(adesso()) {
            // Cambio di binario, ritardo che cresce: l'attività si illumina e suona una volta.
            await attivita.update(contenuto, alertConfiguration: AlertConfiguration(
                title: LocalizedStringResource(stringLiteral: primo.titolo),
                body: LocalizedStringResource(stringLiteral: primo.testo),
                sound: .default
            ))
            for avviso in avvisi.dropFirst() { await notifica(avviso, apri: apri) }
        } else {
            await attivita.update(contenuto)
            for avviso in avvisi { await notifica(avviso, apri: apri) }
        }
    }

    /// Dal background iOS non la lascia aprire: da iOS 26 la si mette in programma per mezz'ora prima della partenza, prima
    /// si apre subito se il treno parte entro quattro ore (dopo otto iOS la chiude).
    private func comincia(_ contenuto: ActivityContent<AttributiTreno.ContentState>, treno: TrenoSeguito, inizioMs: Int64, titolo: String) {
        // C'era e non c'è più: l'hai tolta dallo schermo.
        guard UserDefaults.standard.string(forKey: Self.chiaveAttivita) != Self.nome(treno) else { return }
        var fatta = false
        if inizioMs > adesso() + 60_000, #available(iOS 26.0, *) {
            let avviso = AlertConfiguration(
                title: LocalizedStringResource(stringLiteral: treno.sigla), body: LocalizedStringResource(stringLiteral: titolo), sound: .default
            )
            fatta = (try? Activity.request(
                attributes: AttributiTreno(), content: contenuto, pushType: nil, style: .standard, alertConfiguration: avviso,
                start: Date(timeIntervalSince1970: Double(inizioMs) / 1000)
            )) != nil
        } else if inizioMs - adesso() < Int64(210 * 60_000) {
            fatta = (try? Activity.request(attributes: AttributiTreno(), content: contenuto, pushType: nil)) != nil
        }
        if fatta { UserDefaults.standard.set(Self.nome(treno), forKey: Self.chiaveAttivita) }
    }

    private func notifica(_ avviso: AvvisoSeguito, apri: String) async {
        guard Locali.avvisi || avviso.tipo == .sveglia else { return }
        let c = UNMutableNotificationContent()
        c.title = avviso.titolo
        c.body = avviso.testo
        c.userInfo = [Tocchi.dove: apri]
        // «Avvisa chi ti aspetta»: il messaggio già scritto, da mandare a chi si sceglie. Da solo non parte niente.
        if let messaggio = avviso.messaggio {
            c.userInfo[Tocchi.messaggio] = messaggio
            c.categoryIdentifier = Tocchi.conMessaggio
        }
        c.sound = avviso.tipo != .sveglia && Locali.inSilenzio(adesso()) ? nil : .default
        if avviso.tipo == .sveglia || avviso.tipo == .uscire { c.interruptionLevel = .timeSensitive }
        try? await UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "segui-avviso-" + avviso.tipo.name, content: c, trigger: nil))
    }
}

/// Il treno mostrato è quello che stai seguendo?
@MainActor
enum Seguiti {
    static func questo(_ a: Andamento?, _ ambiente: Ambiente) -> Bool {
        guard let a, let s = ambiente.dati.trenoSeguito(adessoMs: adesso()) else { return false }
        return s.numero == a.numero && s.dataPartenzaMs == a.dataPartenzaMs
    }
}
