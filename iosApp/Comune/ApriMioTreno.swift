import AppIntents

/// L'azione del controllo (Centro di Controllo, schermata di blocco, tasto Azione): apre l'app.
/// Sta sia nell'app sia nell'estensione, come chiede iOS per le azioni che aprono l'app.
struct ApriMioTreno: AppIntent {
    static let title: LocalizedStringResource = "Apri Mio Treno"
    static let openAppWhenRun = true
    static let isDiscoverable = false

    func perform() async throws -> some IntentResult { .result() }
}
