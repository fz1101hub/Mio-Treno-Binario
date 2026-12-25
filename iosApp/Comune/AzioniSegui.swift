#if os(iOS)
import AppIntents

/// «Aggiorna» nella Live Activity: iOS lo esegue nell'app, anche chiusa. L'estensione dei widget deve conoscere l'azione ma
/// non ha chi segue il treno, quindi il lavoro lo mette l'app all'avvio.
enum AzioniSegui {
    @MainActor static var aggiorna: (@MainActor () async -> Void)?
}

struct AggiornaSeguito: LiveActivityIntent {
    static let title: LocalizedStringResource = "Aggiorna il treno seguito"
    static let isDiscoverable = false

    func perform() async throws -> some IntentResult {
        await AzioniSegui.aggiorna?()
        return .result()
    }
}
#endif
