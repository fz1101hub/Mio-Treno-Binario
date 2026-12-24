import ActivityKit
import BackgroundTasks
import Foundation
import Shared
import UserNotifications

/// Segue un treno: aggiorna la Live Activity ogni minuto finché l'app è aperta, e appena la si riapre. Gli avvisi che
/// dipendono dall'ora (partenza, quando uscire, sveglia prima di scendere) sono notifiche programmate, che si spostano
/// a ogni aggiornamento del ritardo. Nessun server: con l'app chiusa la Live Activity mostra l'ultimo dato, e lo dice.
@MainActor
final class GestoreSegui {
    static let shared = GestoreSegui()
    static let idAggiornamento = "it.miotreno.app.segui"

    private var compito: Task<Void, Never>?
    private var controllo = ControlloAvvisi()
    private var controlloDi: String?
    /// Il treno che questo iPhone sta seguendo: serve a riconoscere quelli che arrivano da un altro dispositivo.
    private var inCorso: String?

    private static func nome(_ x: TrenoSeguito) -> String { "\(x.numero)-\(x.dataPartenzaMs)" }

    /// «Segui» toccato sull'Apple Watch o su un altro iPhone: i dati sono già arrivati, qui comincia a seguire.
    func seCambiato(ambiente: Ambiente) {
        let nuovo = ambiente.dati.trenoSeguito(adessoMs: adesso()).map(Self.nome)
        guard nuovo != inCorso else { return }
        inCorso = nuovo
        if nuovo != nil { riprendi(ambiente: ambiente) }
    }

    /// Dal tabellone, da Siri: tutto il treno, con le scelte di partenza.
    func segui(_ andamento: Andamento, ambiente: Ambiente) {
        segui(Seguito.shared.daAndamento(a: andamento), ambiente: ambiente)
    }

    /// Dal foglio «Segui il treno», con le scelte fatte.
    func segui(_ treno: TrenoSeguito, ambiente: Ambiente) {
        if let prima = ambiente.dati.trenoSeguito(adessoMs: adesso()), prima.sigla != treno.sigla { finisci() }
        inCorso = Self.nome(treno)
        ambiente.dati.segui(treno: treno)
        riprendi(ambiente: ambiente)
    }

    func smetti(ambiente: Ambiente) {
        inCorso = nil
        ambiente.dati.smettiDiSeguire()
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
        programmaInBackground()
    }

    /// Un giro di aggiornamento; restituisce false quando non c'è più niente da seguire.
    func aggiornaUnaVolta(ambiente: Ambiente) async -> Bool {
        guard let treno = ambiente.dati.trenoSeguito(adessoMs: adesso()) else { return false }
        do {
            let a = try await ambiente.viaggiaTreno.andamento(
                codiceOrigine: treno.codiceOrigine, numero: treno.numero, dataPartenzaMs: treno.dataPartenzaMs
            )
            // Viaggi con cambio: sceso dal primo treno si passa da soli al seguente.
            if let dopo = Seguito.shared.trenoDopo(treno: treno, a: a),
               let altro = try await ambiente.viaggiaTreno.andamentoDiOggi(numero: dopo.numero) {
                ambiente.diario.registra(andamento: a, sigla: treno.sigla, sali: treno.sali, scendi: treno.scendi)
                await chiudi(treno, a)
                let seguente = Seguito.shared.seguente(treno: treno, prossimo: dopo, a: altro)
                inCorso = Self.nome(seguente)
                ambiente.dati.segui(treno: seguente)
                return await aggiornaUnaVolta(ambiente: ambiente)
            }
            let r = Seguito.shared.riassunto(a: a, sigla: treno.sigla)
            if controlloDi != treno.sigla {
                controllo = ControlloAvvisi()
                controlloDi = treno.sigla
            }
            let subito: [TipoAvvisoSeguito] = [.soppresso, .binario, .ritardo, .coincidenza]
            let avviso = controllo.controllaTutto(r: r, a: a, treno: treno, adessoMs: adesso()).first { subito.contains($0.tipo) }
            await aggiorna(treno: treno, andamento: a, avviso: avviso, ambiente: ambiente)
            await programmaAvvisi(treno: treno, andamento: a)
            if Seguito.shared.statoViaggio(treno: treno, a: a).concluso {
                ambiente.diario.registra(andamento: a, sigla: treno.sigla, sali: treno.sali, scendi: treno.scendi)
                ambiente.dati.smettiDiSeguire()
                return false
            }
        } catch {
            // Rete assente: si riprova al giro dopo.
        }
        return true
    }

    /// Chiede a iOS un aggiornamento in background tra qualche minuto (quando e se lo concede il sistema).
    func programmaInBackground() {
        let richiesta = BGAppRefreshTaskRequest(identifier: GestoreSegui.idAggiornamento)
        richiesta.earliestBeginDate = Date().addingTimeInterval(5 * 60)
        try? BGTaskScheduler.shared.submit(richiesta)
    }

    // MARK: - Notifiche programmate

    private static func idNotifica(_ id: String) -> String { "segui-" + id }

    private func programmaAvvisi(treno: TrenoSeguito, andamento a: Andamento) async {
        let centro = UNUserNotificationCenter.current()
        // «Avvisi su questo iPhone» spento: qui non arriva niente.
        let avvisi = Locali.avvisi ? AvvisiProgrammati.shared.per(a: a, treno: treno, adessoMs: adesso()) : []
        let servono = Set(avvisi.map(\.id))
        centro.removePendingNotificationRequests(
            withIdentifiers: AvvisiProgrammati.shared.TUTTI.filter { !servono.contains($0) }.map(Self.idNotifica)
        )
        let permesso = await centro.notificationSettings().authorizationStatus
        guard permesso == .authorized || permesso == .provisional else { return }
        for avviso in avvisi {
            let contenuto = UNMutableNotificationContent()
            contenuto.title = avviso.titolo
            contenuto.body = avviso.testo
            contenuto.userInfo = [Tocchi.dove: "inViaggio"]
            // Ore di silenzio: l'avviso arriva senza suono, tranne la sveglia di fermata.
            contenuto.sound = avviso.tipo != .sveglia && Locali.inSilenzio(avviso.quandoMs) ? nil : .default
            // La sveglia di fermata e «esci adesso» passano anche con Full Immersion.
            if avviso.tipo == .sveglia || avviso.tipo == .uscire { contenuto.interruptionLevel = .timeSensitive }
            let tra = max(1, Double(avviso.quandoMs - adesso()) / 1000)
            try? await centro.add(UNNotificationRequest(
                identifier: Self.idNotifica(avviso.id), content: contenuto,
                trigger: UNTimeIntervalNotificationTrigger(timeInterval: tra, repeats: false)
            ))
        }
    }

    // MARK: - Live Activity

    private func finisci() {
        UNUserNotificationCenter.current().removePendingNotificationRequests(
            withIdentifiers: AvvisiProgrammati.shared.TUTTI.map(Self.idNotifica)
        )
        controlloDi = nil
        Task {
            for attivita in Activity<AttributiTreno>.activities { await attivita.end(nil, dismissalPolicy: .immediate) }
        }
    }

    private func chiudi(_ treno: TrenoSeguito, _ a: Andamento) async {
        for attivita in Activity<AttributiTreno>.activities where attivita.attributes.sigla == treno.sigla {
            await attivita.end(contenuto(treno, a), dismissalPolicy: .immediate)
        }
    }

    private func contenuto(_ treno: TrenoSeguito, _ a: Andamento) -> ActivityContent<AttributiTreno.ContentState> {
        let v = Seguito.shared.statoViaggio(treno: treno, a: a)
        let passi = Seguito.shared.avanzamento(treno: treno, a: a)
        let scendi = Seguito.shared.fermata(a: a, codice: treno.scendi) ?? a.fermate.last { !$0.soppressa }
        let sali = Seguito.shared.fermata(a: a, codice: treno.sali) ?? a.fermate.first
        let partito = sali?.passata ?? !a.nonPartito
        let stato = AttributiTreno.ContentState(
            ritardo: Int(a.ritardo), soppresso: a.soppresso, arrivato: v.concluso && !a.soppresso, titolo: v.titolo,
            prossima: v.prossima.map { NomiStazioni.shared.corto(nomeBello: $0) }, orarioProssima: v.prossimaPrevista,
            arrivo: Seguito.shared.arrivoStimato(a: a, codice: treno.scendi).map { oraMinuti($0.int64Value) } ?? "",
            binario: partito ? scendi?.binario : sali?.binario,
            fatte: passi.first?.intValue ?? 0, totali: max(1, passi.second?.intValue ?? 1), partito: partito,
            pianoB: Ambiente.condiviso.dati.attiva(funzione: .pianoB) ? SchedaPianoB.shared.indirizzo(treno: treno, a: a) : nil
        )
        return ActivityContent(state: stato, staleDate: Date().addingTimeInterval(5 * 60))
    }

    private func aggiorna(treno: TrenoSeguito, andamento a: Andamento, avviso: AvvisoSeguito?, ambiente: Ambiente) async {
        let contenuto = contenuto(treno, a)
        let concluso = Seguito.shared.statoViaggio(treno: treno, a: a).concluso
        if let attivita = Activity<AttributiTreno>.activities.first(where: { $0.attributes.sigla == treno.sigla }) {
            if concluso {
                await attivita.end(contenuto, dismissalPolicy: .after(Date().addingTimeInterval(30 * 60)))
            } else if let avviso, Locali.avvisi, !Locali.inSilenzio(adesso()) {
                // Cambio di binario, ritardo che cresce: l'attività si illumina e suona una volta.
                await attivita.update(contenuto, alertConfiguration: AlertConfiguration(
                    title: LocalizedStringResource(stringLiteral: avviso.titolo),
                    body: LocalizedStringResource(stringLiteral: avviso.testo),
                    sound: .default
                ))
            } else {
                await attivita.update(contenuto)
            }
            return
        }
        // La Live Activity comincia 30 minuti prima della partenza (o subito, se il treno è già in viaggio).
        let parteMs: Int64 = treno.partenzaMs?.int64Value ?? 0
        let presto: Bool = parteMs + Int64(a.ritardo) * 60_000 - adesso() > 30 * 60_000
        if !concluso, !presto, treno.opzioni.inEvidenza, ActivityAuthorizationInfo().areActivitiesEnabled {
            let scendi = Seguito.shared.fermata(a: a, codice: treno.scendi)?.nomeBello ?? treno.destinazione
            _ = try? Activity.request(
                attributes: AttributiTreno(
                    treno: "\(NomiTreni.shared.lungo(categoria: a.categoria)) \(a.numero)", sigla: treno.sigla,
                    destinazione: NomiStazioni.shared.corto(nomeBello: scendi)
                ),
                content: contenuto,
                pushType: nil
            )
        } else if let avviso {
            // Senza Live Activity gli avvisi arrivano come notifiche normali.
            await notifica(avviso, apri: contenuto.state.pianoB.map { "pianoB:" + $0 } ?? "inViaggio")
        }
    }

    private func notifica(_ avviso: AvvisoSeguito, apri: String) async {
        guard Locali.avvisi else { return }
        let c = UNMutableNotificationContent()
        c.title = avviso.titolo
        c.body = avviso.testo
        c.userInfo = [Tocchi.dove: apri]
        c.sound = Locali.inSilenzio(adesso()) ? nil : .default
        try? await UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "segui-avviso", content: c, trigger: nil))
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
