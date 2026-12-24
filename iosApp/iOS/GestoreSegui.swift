import ActivityKit
import Foundation
import Shared
import UserNotifications

/// Segue un treno: aggiorna la Live Activity ogni minuto finché l'app è aperta, e appena la si riapre. Gli avvisi che
/// dipendono dall'ora (partenza, quando uscire, sveglia prima di scendere) sono notifiche programmate, che si spostano
/// a ogni aggiornamento del ritardo. Nessun server: con l'app chiusa la Live Activity mostra l'ultimo dato, e lo dice.
@MainActor
final class GestoreSegui {
    static let shared = GestoreSegui()
    private static let chiaveMemoria = "segui.avvisi"

    private var compito: Task<Void, Never>?
    /// Che cosa si è già detto del treno seguito; si salva, così un avviso non si ripete e non si perde se iOS chiude l'app.
    private var controllo: ControlloAvvisi?
    /// Il treno che questo iPhone sta seguendo: serve a riconoscere quelli che arrivano da un altro dispositivo.
    private var inCorso: String?

    private static func nome(_ x: TrenoSeguito) -> String { "\(x.numero)-\(x.dataPartenzaMs)" }

    /// «Segui» o «Interrompi» toccato sull'Apple Watch o su un altro iPhone: i dati sono già arrivati.
    func seCambiato(ambiente: Ambiente) {
        let nuovo = ambiente.dati.trenoSeguito(adessoMs: adesso()).map(Self.nome)
        guard nuovo != inCorso else { return }
        inCorso = nuovo
        if nuovo != nil { riprendi(ambiente: ambiente) } else { ferma() }
    }

    /// Dal foglio «Segui il treno», con le scelte fatte.
    func segui(_ treno: TrenoSeguito, ambiente: Ambiente) {
        comincia(treno, ambiente: ambiente)
        riprendi(ambiente: ambiente)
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

    private func comincia(_ treno: TrenoSeguito, ambiente: Ambiente) {
        // Un altro treno: gli avvisi a orario di quello di prima non valgono più, la Live Activity passa al nuovo.
        if let inCorso, inCorso != Self.nome(treno) { togliAvvisi() }
        inCorso = Self.nome(treno)
        ambiente.dati.segui(treno: treno)
    }

    func smetti(ambiente: Ambiente) {
        inCorso = nil
        dimenticaMemoria()
        ambiente.dati.smettiDiSeguire()
        ferma()
    }

    /// Riseguendo lo stesso treno gli avvisi ricominciano.
    private func dimenticaMemoria() {
        controllo = nil
        UserDefaults.standard.removeObject(forKey: Self.chiaveMemoria)
    }

    private func ferma() {
        compito?.cancel()
        compito = nil
        finisci()
    }

    /// Da chiamare all'avvio e quando l'app torna in primo piano.
    func riprendi(ambiente: Ambiente) {
        guard ambiente.dati.trenoSeguito(adessoMs: adesso()) != nil else {
            if compito == nil { finisci() }
            return
        }
        compito?.cancel()
        compito = Task { @MainActor in
            while !Task.isCancelled {
                guard await self.aggiornaUnaVolta(ambiente: ambiente) else { break }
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
        guard let a = try? await ambiente.viaggiaTreno.andamento(
            codiceOrigine: richiesto.codiceOrigine, numero: richiesto.numero, dataPartenzaMs: richiesto.dataPartenzaMs
        ) else { return true } // rete assente: si riprova al giro dopo
        // Mentre si aspettava la risposta si può aver smesso di seguirlo, o cambiato treno.
        guard !Task.isCancelled, let treno = ambiente.dati.trenoSeguito(adessoMs: adesso()), Self.nome(treno) == Self.nome(richiesto)
        else { return ambiente.dati.trenoSeguito(adessoMs: adesso()) != nil }

        let c = memoria(di: treno)
        // Quelli a orario arrivano da soli, dalle notifiche programmate.
        let aOrario: [TipoAvvisoSeguito] = [.partenza, .uscire, .arrivo, .sveglia]
        let avvisi = c.controlla(a: a, treno: treno, adessoMs: adesso()).filter { !aOrario.contains($0.tipo) }
        UserDefaults.standard.set(c.salva(), forKey: Self.chiaveMemoria)

        // Viaggi con cambio: sceso dal primo treno si passa da soli al seguente, nella stessa Live Activity.
        if let dopo = Seguito.shared.trenoDopo(treno: treno, a: a),
           let altro = try? await ambiente.viaggiaTreno.andamentoDiOggi(numero: dopo.numero) {
            guard !Task.isCancelled, inCorso == nil || inCorso == Self.nome(treno) else { return true }
            for avviso in avvisi { await notifica(avviso, apri: "inViaggio") }
            ambiente.diario.registra(andamento: a, sigla: treno.sigla, sali: treno.sali, scendi: treno.scendi)
            let seguente = Seguito.shared.seguente(treno: treno, prossimo: dopo, a: altro)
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
            ambiente.dati.smettiDiSeguire()
            return false
        }
        if let piu = Seguito.shared.prolunga(treno: treno, a: a) { ambiente.dati.segui(treno: piu) }
        await programmaAvvisi(treno: treno, andamento: a)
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

    private func programmaAvvisi(treno: TrenoSeguito, andamento a: Andamento) async {
        let centro = UNUserNotificationCenter.current()
        // «Avvisi su questo iPhone» spento: qui non arriva niente.
        let avvisi = Locali.avvisi ? AvvisiProgrammati.shared.per(a: a, treno: treno, adessoMs: adesso()) : []
        // La sveglia di fermata: di sistema se iOS lo permette, altrimenti notifiche ripetute.
        let sveglia = avvisi.first { $0.tipo == .sveglia }
        let chi = "\(Self.nome(treno))-\(Seguito.shared.doveScendi(a: a, codice: treno.scendi)?.codice ?? "")"
        let diSistema = await SvegliaFermata.imposta(chi: chi, quandoMs: sveglia?.quandoMs, titolo: sveglia?.titolo ?? "", accesa: Locali.avvisi && treno.opzioni.sveglia)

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
        centro.removePendingNotificationRequests(withIdentifiers: Self.tuttiGliId.filter { !tenuti.contains($0) })
        let permesso = await centro.notificationSettings().authorizationStatus
        guard permesso == .authorized || permesso == .provisional else { return }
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
    }

    // MARK: - Live Activity

    /// Le Live Activity ancora in corso (non quelle già finite che restano sullo schermo).
    private var attive: [Activity<AttributiTreno>] {
        Activity<AttributiTreno>.activities.filter { $0.activityState == .active || $0.activityState == .stale }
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
            pianoB: Ambiente.condiviso.dati.attiva(funzione: .pianoB) ? SchedaPianoB.shared.indirizzo(treno: treno, a: a) : nil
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
        let parteMs: Int64 = treno.partenzaMs?.int64Value ?? 0
        let presto: Bool = parteMs + Int64(a.ritardo) * 60_000 - adesso() > 30 * 60_000
        guard treno.opzioni.inEvidenza, !presto, ActivityAuthorizationInfo().areActivitiesEnabled else {
            for avviso in avvisi { await notifica(avviso, apri: apri) }
            for attivita in aperte { await attivita.end(nil, dismissalPolicy: .immediate) }
            return
        }
        guard let attivita = aperte.first else {
            // In background iOS può non lasciarla partire: gli avvisi arrivano comunque come notifiche.
            _ = try? Activity.request(attributes: AttributiTreno(), content: contenuto, pushType: nil)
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

    private func notifica(_ avviso: AvvisoSeguito, apri: String) async {
        guard Locali.avvisi else { return }
        let c = UNMutableNotificationContent()
        c.title = avviso.titolo
        c.body = avviso.testo
        c.userInfo = [Tocchi.dove: apri]
        c.sound = Locali.inSilenzio(adesso()) ? nil : .default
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
