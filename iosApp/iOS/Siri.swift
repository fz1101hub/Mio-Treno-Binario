import AppIntents
import CoreLocation
import Shared
import SwiftUI

// «Siri» (tavola iOS-Siri): le domande sul treno a voce, in Spotlight, nei Comandi rapidi e sul tasto Azione.
// Le risposte le prepara la parte comune (core/voce), con i dati chiesti dal telefono: nessun server.
// Le frasi tradotte sono in Lingue/<lingua>.lproj/AppShortcuts.strings (generate da iosApp/lingue.tsv).

enum VersoSiri: String, AppEnum {
    case adesso, lavoro, casa

    static let typeDisplayRepresentation: TypeDisplayRepresentation = "Direzione"
    static let caseDisplayRepresentations: [VersoSiri: DisplayRepresentation] = [
        .adesso: "la tratta di adesso",
        .lavoro: "il lavoro",
        .casa: "casa",
    ]

    var verso: Verso {
        switch self {
        case .adesso: .adesso
        case .lavoro: .lavoro
        case .casa: .casa
        }
    }
}

@MainActor
enum RispostaSiri {
    /// La domanda sulla prima tratta salvata, nel verso detto. I minuti a piedi si contano solo se la posizione è
    /// già consentita: a voce non si chiede il permesso.
    static func tratta(
        _ verso: VersoSiri, _ domanda: (Assistente, Tratta, KotlinInt?) async throws -> RispostaVoce
    ) async throws -> RispostaVoce {
        let ambiente = Ambiente.condiviso
        impostaLingua()
        guard let salvata = ambiente.dati.tratte().first else { return FrasiVoce.shared.senzaTratta() }
        let tratta = verso.verso.applica(tratta: salvata, adessoMs: adesso(), girare: ambiente.dati.ritornoDalle13)
        var piedi: KotlinInt?
        let stato = CLLocationManager().authorizationStatus
        if stato == .authorizedAlways || stato == .authorizedWhenInUse {
            // Al massimo tre secondi: serve solo per «quando uscire», la risposta non deve aspettarla.
            let tu = await PosizioneTelefono.shared.attuale(precisa: true, secondi: 3)
            let passo = ambiente.dati.preferenzeViaggio.passo.metriAlMinuto
            piedi = try await ambiente.voce.piedi(tratta: tratta, tu: tu, metriAlMinuto: passo)
        }
        return try await domanda(ambiente.voce, tratta, piedi)
    }
}

struct ProssimoTrenoIntent: AppIntent {
    static let title: LocalizedStringResource = "Prossimo treno"
    static let description = IntentDescription("Il prossimo treno della tua prima tratta, con ritardo e binario.")

    @Parameter(title: "Direzione", default: .adesso)
    var verso: VersoSiri

    @MainActor
    func perform() async throws -> some IntentResult & ProvidesDialog & ShowsSnippetView {
        let r = try await RispostaSiri.tratta(verso) { try await $0.prossimo(tratta: $1, piedi: $2) }
        return .result(dialog: IntentDialog(stringLiteral: r.frase), view: SchedaSiri(risposta: r))
    }
}

struct RitardoTrenoIntent: AppIntent {
    static let title: LocalizedStringResource = "Il mio treno è in ritardo?"
    static let description = IntentDescription("Il ritardo del prossimo treno della tua tratta.")

    @Parameter(title: "Direzione", default: .adesso)
    var verso: VersoSiri

    @MainActor
    func perform() async throws -> some IntentResult & ProvidesDialog & ShowsSnippetView {
        let r = try await RispostaSiri.tratta(verso) { try await $0.ritardo(tratta: $1, piedi: $2) }
        return .result(dialog: IntentDialog(stringLiteral: r.frase), view: SchedaSiri(risposta: r))
    }
}

struct BinarioTrenoIntent: AppIntent {
    static let title: LocalizedStringResource = "Da che binario parte?"
    static let description = IntentDescription("Il binario del prossimo treno della tua tratta, anche se è cambiato.")

    @Parameter(title: "Direzione", default: .adesso)
    var verso: VersoSiri

    @MainActor
    func perform() async throws -> some IntentResult & ProvidesDialog & ShowsSnippetView {
        let r = try await RispostaSiri.tratta(verso) { try await $0.binario(tratta: $1, piedi: $2) }
        return .result(dialog: IntentDialog(stringLiteral: r.frase), view: SchedaSiri(risposta: r))
    }
}

struct QuandoUscireIntent: AppIntent {
    static let title: LocalizedStringResource = "Quando devo uscire?"
    static let description = IntentDescription("L'ora giusta per uscire, contando il ritardo e la strada a piedi.")

    @Parameter(title: "Direzione", default: .adesso)
    var verso: VersoSiri

    @MainActor
    func perform() async throws -> some IntentResult & ProvidesDialog & ShowsSnippetView {
        let r = try await RispostaSiri.tratta(verso) { try await $0.quandoUscire(tratta: $1, piedi: $2) }
        return .result(dialog: IntentDialog(stringLiteral: r.frase), view: SchedaSiri(risposta: r))
    }
}

struct PrimoTrenoDomaniIntent: AppIntent {
    static let title: LocalizedStringResource = "Primo treno di domani"
    static let description = IntentDescription("Il primo treno di domani sulla tua prima tratta.")

    @MainActor
    func perform() async throws -> some IntentResult & ProvidesDialog & ShowsSnippetView {
        // Il primo del mattino è sempre l'andata, anche se lo chiedi la sera.
        let r = try await RispostaSiri.tratta(.lavoro) { voce, tratta, _ in try await voce.primoDomani(tratta: tratta) }
        return .result(dialog: IntentDialog(stringLiteral: r.frase), view: SchedaSiri(risposta: r))
    }
}

struct ScioperiIntent: AppIntent {
    static let title: LocalizedStringResource = "Scioperi dei treni"
    static let description = IntentDescription("Gli scioperi ferroviari dei prossimi sette giorni, dal calendario del Ministero.")

    @MainActor
    func perform() async throws -> some IntentResult & ProvidesDialog {
        impostaLingua()
        let r = try await Ambiente.condiviso.voce.scioperi()
        return .result(dialog: IntentDialog(stringLiteral: r.frase))
    }
}

/// LiveActivityIntent: l'attività in tempo reale può partire anche se l'app è chiusa.
struct SeguiTrenoIntent: LiveActivityIntent {
    static let title: LocalizedStringResource = "Segui un treno"
    static let description = IntentDescription("Mostra ritardo, binario e prossima fermata finché il treno non arriva.")

    @Parameter(title: "Numero del treno", requestValueDialog: "Che numero ha il treno?")
    var numero: Int

    @MainActor
    func perform() async throws -> some IntentResult & ProvidesDialog & ShowsSnippetView {
        impostaLingua()
        let ambiente = Ambiente.condiviso
        guard (1...99999).contains(numero) else {
            let r = FrasiVoce.shared.seguo(numero: Int32(clamping: numero), a: nil)
            return .result(dialog: IntentDialog(stringLiteral: r.frase), view: SchedaSiri(risposta: r))
        }
        let r: RispostaVoce
        do {
            let a = try await ambiente.voce.treno(numero: Int32(numero))
            r = FrasiVoce.shared.seguo(numero: Int32(numero), a: a)
            if let a, !a.arrivato, !a.soppresso { await GestoreSegui.shared.seguiSubito(a, ambiente: ambiente) }
        } catch {
            r = FrasiVoce.shared.senzaRete()
        }
        return .result(dialog: IntentDialog(stringLiteral: r.frase), view: SchedaSiri(risposta: r))
    }
}

struct ScorciatoieMioTreno: AppShortcutsProvider {
    static let shortcutTileColor: ShortcutTileColor = .teal

    static var appShortcuts: [AppShortcut] {
        AppShortcut(
            intent: ProssimoTrenoIntent(),
            phrases: [
                "Prossimo treno con \(.applicationName)",
                "Prossimo treno per \(\.$verso) con \(.applicationName)",
                "Quando parte il mio treno con \(.applicationName)",
                "Quando parte il mio treno per \(\.$verso) con \(.applicationName)",
            ],
            shortTitle: "Prossimo treno",
            systemImageName: "tram.fill"
        )
        AppShortcut(
            intent: RitardoTrenoIntent(),
            phrases: [
                "Il mio treno è in ritardo con \(.applicationName)",
                "Il treno per \(\.$verso) è in ritardo con \(.applicationName)",
                "Chiedi a \(.applicationName) se il mio treno è in ritardo",
            ],
            shortTitle: "È in ritardo?",
            systemImageName: "clock.badge.exclamationmark"
        )
        AppShortcut(
            intent: BinarioTrenoIntent(),
            phrases: [
                "Da che binario parte con \(.applicationName)",
                "Chiedi a \(.applicationName) da che binario parte il mio treno",
            ],
            shortTitle: "Da che binario?",
            systemImageName: "signpost.right"
        )
        AppShortcut(
            intent: QuandoUscireIntent(),
            phrases: [
                "Quando devo uscire con \(.applicationName)",
                "Chiedi a \(.applicationName) quando devo uscire",
            ],
            shortTitle: "Quando uscire",
            systemImageName: "figure.walk"
        )
        AppShortcut(
            intent: SeguiTrenoIntent(),
            phrases: [
                "Segui un treno con \(.applicationName)",
                "Segui il mio treno con \(.applicationName)",
            ],
            shortTitle: "Segui un treno",
            systemImageName: "bell"
        )
        AppShortcut(
            intent: ScioperiIntent(),
            phrases: [
                "Ci sono scioperi con \(.applicationName)",
                "Chiedi a \(.applicationName) se ci sono scioperi questa settimana",
            ],
            shortTitle: "Scioperi",
            systemImageName: "exclamationmark.triangle"
        )
        AppShortcut(
            intent: PrimoTrenoDomaniIntent(),
            phrases: [
                "Primo treno di domani con \(.applicationName)",
                "A che ora è il primo treno di domani con \(.applicationName)",
            ],
            shortTitle: "Primo treno di domani",
            systemImageName: "sunrise"
        )
    }
}

/// La scheda della risposta: treno, ritardo, binario (col vecchio barrato), ora di partenza e quando uscire.
struct SchedaSiri: View {
    let risposta: RispostaVoce

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 8) {
                RoundedRectangle(cornerRadius: 6, style: .continuous).fill(Binario.verde)
                    .inScatola().frame(width: 24, height: 24)
                    .overlay(Image(systemName: "tram.fill").font(.caption2).foregroundStyle(.white))
                Text(t(.appNome)).font(.footnote.weight(.semibold)).foregroundStyle(Binario.testo2)
                Spacer(minLength: 0)
                if let tratta = risposta.tratta {
                    Text(tratta).font(.footnote).foregroundStyle(Binario.testo2).lineLimit(1)
                }
            }
            if let titolo = risposta.titolo {
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    Text(titolo).font(.headline).foregroundStyle(Binario.testo)
                    Spacer(minLength: 0)
                    if risposta.soppresso || risposta.ritardo != nil {
                        EtichettaMinuti.ritardo(risposta.ritardo?.int32Value, soppresso: risposta.soppresso)
                    }
                }
                if !risposta.soppresso {
                    HStack(spacing: 8) {
                        if let binario = risposta.binario {
                            Text(t(.binarioParola)).font(.subheadline).foregroundStyle(Binario.testo2)
                            ChipBinario(numero: binario, prima: risposta.binarioPrima)
                        }
                        if let parte = risposta.parteAlle {
                            Text(t(.parteAlle, parte)).font(.subheadline).foregroundStyle(Binario.testo2)
                        }
                    }
                }
                if let uscita = risposta.uscita {
                    Text(uscita).font(.subheadline.weight(.semibold)).foregroundStyle(Binario.verdeTesto)
                }
            } else {
                Text(risposta.frase).font(.subheadline).foregroundStyle(Binario.testo)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
        .accessibilityElement(children: .combine)
    }
}

/// «Siri e Comandi rapidi» in Impostazioni: le frasi che funzionano, dette come le vuole iOS (con il nome dell'app).
struct VistaSiri: View {
    private static let frasi = [
        "Prossimo treno per casa", "Il mio treno è in ritardo con ${applicationName}", "Da che binario parte con ${applicationName}",
        "Quando devo uscire con ${applicationName}", "Segui un treno con ${applicationName}",
        "Chiedi a ${applicationName} se ci sono scioperi questa settimana", "Primo treno di domani con ${applicationName}",
    ]

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                TitoloSezione(testo: t(.frasiFunzionano))
                GruppoRighe {
                    ForEach(Self.frasi, id: \.self) { chiave in
                        Text("«" + Self.testo(chiave) + "»")
                            .font(.body)
                            .foregroundStyle(Binario.testo)
                            .frame(maxWidth: .infinity, minHeight: 48, alignment: .leading)
                            .padding(.horizontal, 16)
                    }
                }
                Nota(testo: t(.siriNota))
                ShortcutsLink().frame(maxWidth: .infinity)
            }
            .padding(.horizontal, 16)
            .padding(.bottom, 24)
        }
        .sfondoBinario()
        .navigationTitle(t(.siriTitolo))
        .navigationBarTitleDisplayMode(.inline)
    }

    /// La frase nella lingua dell'app, dalla stessa tabella che legge Siri.
    static func testo(_ chiave: String) -> String {
        if chiave == "Prossimo treno per casa" {
            let casa = Bundle.main.localizedString(forKey: "casa", value: nil, table: nil)
            return Bundle.main.localizedString(
                forKey: "Prossimo treno per ${verso} con ${applicationName}", value: nil, table: "AppShortcuts"
            )
            .replacingOccurrences(of: "${verso}", with: casa)
            .replacingOccurrences(of: "${applicationName}", with: t(.appNome))
        }
        return Bundle.main.localizedString(forKey: chiave, value: nil, table: "AppShortcuts")
            .replacingOccurrences(of: "${applicationName}", with: t(.appNome))
    }
}
