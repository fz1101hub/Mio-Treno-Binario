import AppIntents
import Shared
import SwiftUI
import WidgetKit

/// Tavola iOS-Controlli: il prossimo treno della prima tratta nel Centro di Controllo, sulla schermata di blocco o
/// sul tasto Azione. Dopo le 13 passa da solo al ritorno. Un tocco apre l'app.
struct ValoreControllo {
    let tratta: String
    let stato: String
}

struct FornitoreControllo: ControlValueProvider {
    var previewValue: ValoreControllo {
        ValoreControllo(tratta: "\(t(.casa)) → \(t(.lavoro))", stato: "8:15 · \(t(.binario, "7")) · +3′")
    }

    @MainActor
    func currentValue() async throws -> ValoreControllo {
        impostaLingua()
        DatiWidget.usaSoluzioni()
        guard let salvata = DatiWidget.tratta() else {
            return ValoreControllo(tratta: t(.appNome), stato: t(.prossimiTreni))
        }
        let tratta = salvata.versoDelMomento(adessoMs: adesso(), girare: DatiWidget.ritornoDalle13)
        let voce = Assistente(leFrecce: LeFrecce(), viaggiaTreno: ViaggiaTreno(), scioperi: Scioperi())
        let risposta = try await voce.prossimo(tratta: tratta, piedi: nil)
        return ValoreControllo(tratta: tratta.nomeBreve, stato: risposta.titolo == nil ? "–" : risposta.breve)
    }
}

struct ControlloTreno: ControlWidget {
    static let tipo = "it.miotreno.app.controllo.tratta"

    var body: some ControlWidgetConfiguration {
        StaticControlConfiguration(kind: Self.tipo, provider: FornitoreControllo()) { valore in
            ControlWidgetButton(action: ApriMioTreno()) {
                Label {
                    Text(valore.tratta)
                    Text(valore.stato)
                } icon: {
                    Image(systemName: "tram.fill")
                }
            }
            .tint(Binario.verde)
        }
        .displayName("Prossimo treno")
        .description("Il prossimo treno della tua prima tratta, con ritardo e binario.")
    }
}
