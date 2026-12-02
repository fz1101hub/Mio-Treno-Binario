import ActivityKit
import BackgroundTasks
import Foundation
import Shared

/// Segue un treno: aggiorna la Live Activity ogni minuto finché l'app è aperta, e appena la si riapre.
/// Nessun server: senza notifiche push, con l'app chiusa la Live Activity mostra l'ultimo dato (e lo segnala come vecchio).
@MainActor
final class GestoreSegui {
    static let shared = GestoreSegui()

    private var compito: Task<Void, Never>?

    func segui(_ andamento: Andamento, ambiente: Ambiente) {
        ambiente.dati.segui(treno: Seguito.shared.daAndamento(a: andamento))
        riprendi(ambiente: ambiente)
    }

    func smetti(ambiente: Ambiente) {
        ambiente.dati.smettiDiSeguire()
        compito?.cancel()
        compito = nil
        Task {
            for attivita in Activity<AttributiTreno>.activities {
                await attivita.end(nil, dismissalPolicy: .immediate)
            }
        }
    }

    /// Da chiamare all'avvio e quando l'app torna in primo piano.
    func riprendi(ambiente: Ambiente) {
        guard ambiente.dati.trenoSeguito(adessoMs: adesso()) != nil else { return }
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
            let r = Seguito.shared.riassunto(a: a, sigla: treno.sigla)
            if controlloDi != treno.sigla {
                controllo = ControlloAvvisi()
                controlloDi = treno.sigla
            }
            let avviso = controllo.controlla(r: r).first
            await aggiorna(treno: treno, riassunto: r, avviso: avviso)
            if r.concluso {
                ambiente.diario.registra(andamento: a, sigla: treno.sigla)
                ambiente.dati.smettiDiSeguire()
                return false
            }
        } catch {
            // rete assente: si riprova al giro dopo
        }
        return true
    }

    /// Chiede a iOS un aggiornamento in background tra qualche minuto (quando e se lo concede il sistema).
    func programmaInBackground() {
        let richiesta = BGAppRefreshTaskRequest(identifier: GestoreSegui.idAggiornamento)
        richiesta.earliestBeginDate = Date().addingTimeInterval(5 * 60)
        try? BGTaskScheduler.shared.submit(richiesta)
    }

    static let idAggiornamento = "it.miotreno.app.segui"

    private var controllo = ControlloAvvisi()
    private var controlloDi: String?

    private func aggiorna(treno: TrenoSeguito, riassunto r: Riassunto, avviso: AvvisoSeguito?) async {
        let stato = AttributiTreno.ContentState(
            ritardo: Int(r.ritardo),
            soppresso: r.soppresso,
            arrivato: r.arrivato,
            prossima: r.prossima,
            orarioProssima: r.orarioProssima,
            arrivo: r.arrivo,
            binario: r.binarioArrivo,
            fermateMancanti: Int(r.fermateMancanti)
        )
        let contenuto = ActivityContent(state: stato, staleDate: Date().addingTimeInterval(5 * 60))
        if let attivita = Activity<AttributiTreno>.activities.first(where: { $0.attributes.sigla == treno.sigla }) {
            if r.concluso {
                await attivita.end(contenuto, dismissalPolicy: .after(Date().addingTimeInterval(15 * 60)))
            } else if let avviso {
                // Cambio di binario, ritardo che cresce: l'attività si illumina e suona una volta.
                await attivita.update(contenuto, alertConfiguration: AlertConfiguration(
                    title: LocalizedStringResource(stringLiteral: avviso.titolo),
                    body: LocalizedStringResource(stringLiteral: avviso.testo),
                    sound: .default
                ))
            } else {
                await attivita.update(contenuto)
            }
        } else if !r.concluso, ActivityAuthorizationInfo().areActivitiesEnabled {
            _ = try? Activity.request(
                attributes: AttributiTreno(sigla: treno.sigla, destinazione: treno.destinazione),
                content: contenuto,
                pushType: nil
            )
        }
    }
}
