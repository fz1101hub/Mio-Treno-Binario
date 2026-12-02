import ActivityKit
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
                guard let treno = ambiente.dati.trenoSeguito(adessoMs: adesso()) else { break }
                do {
                    let a = try await ambiente.viaggiaTreno.andamento(
                        codiceOrigine: treno.codiceOrigine, numero: treno.numero, dataPartenzaMs: treno.dataPartenzaMs
                    )
                    let r = Seguito.shared.riassunto(a: a, sigla: treno.sigla)
                    await aggiorna(treno: treno, riassunto: r)
                    if r.concluso {
                        ambiente.dati.smettiDiSeguire()
                        break
                    }
                } catch {
                    // rete assente: si riprova al giro dopo
                }
                try? await Task.sleep(nanoseconds: 60_000_000_000)
            }
        }
    }

    private func aggiorna(treno: TrenoSeguito, riassunto r: Riassunto) async {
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
