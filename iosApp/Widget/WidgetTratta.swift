import AppIntents
import Shared
import SwiftUI
import WidgetKit

/// Una tratta salvata, da scegliere nelle opzioni del widget.
struct TrattaScelta: AppEntity {
    let id: String
    let nome: String

    static let typeDisplayRepresentation: TypeDisplayRepresentation = "Tratta"
    static let defaultQuery = RicercaTratte()

    var displayRepresentation: DisplayRepresentation { DisplayRepresentation(title: "\(nome)") }
}

struct RicercaTratte: EntityQuery {
    private func tutte() -> [TrattaScelta] { DatiWidget.tratte().map { TrattaScelta(id: $0.id, nome: $0.nomeBreve) } }

    func entities(for identifiers: [String]) async throws -> [TrattaScelta] { tutte().filter { identifiers.contains($0.id) } }

    func suggestedEntities() async throws -> [TrattaScelta] { tutte() }
}

/// Le opzioni del widget (tavola M3-Widget): si aprono tenendolo premuto, «Modifica widget».
struct OpzioniTratta: WidgetConfigurationIntent {
    static let title: LocalizedStringResource = "Widget della tratta"
    static let description = IntentDescription("Ora, treno, binario e ritardo dei prossimi treni.")

    @Parameter(title: "Titolo")
    var titolo: String?

    @Parameter(title: "Tratta")
    var tratta: TrattaScelta?

    @Parameter(title: "Colonna del binario", default: true)
    var binario: Bool

    @Parameter(title: "Dalle 13 mostra il ritorno", default: true)
    var ritorno: Bool

    @Parameter(title: "Nascondi i regionali", default: false)
    var senzaRegionali: Bool

    @Parameter(title: "Nascondi i bus", default: false)
    var senzaBus: Bool

    @Parameter(title: "Nascondi Italo", default: false)
    var senzaItalo: Bool

    @Parameter(title: "Nascondi i treni notte", default: false)
    var senzaNotte: Bool

    var scelte: OpzioniWidget {
        var nascosti = Set<TipoPreferenza>()
        if senzaRegionali { nascosti.insert(.regionali) }
        if senzaBus { nascosti.insert(.bus) }
        if senzaItalo { nascosti.insert(.italo) }
        if senzaNotte { nascosti.insert(.notte) }
        // Acceso segue «Dalle 13 mostra il ritorno» dell'app; spento qui vale solo per questo widget.
        return OpzioniWidget(titolo: titolo ?? "", trattaId: tratta?.id, binario: binario, ritorno: ritorno ? nil : KotlinBoolean(bool: false), nascosti: nascosti)
    }
}

struct VoceTratta: TimelineEntry {
    let date: Date
    let pagina: PaginaPolso
    var binario = true
    var trattaId: String?
    /// Quando sono arrivati i dati (la voce può essere quella preparata per dopo).
    var letti: Date?
    /// L'ultimo giro non è riuscito: si mostrano i treni di prima, e si riprova presto.
    var vecchia = false

    func alle(_ ms: Int64) -> VoceTratta {
        VoceTratta(date: Date(timeIntervalSince1970: Double(ms) / 1000), pagina: pagina.alle(ms: ms), binario: binario, trattaId: trattaId, letti: letti ?? date)
    }
}

/// I prossimi treni della tratta scelta (o della prima salvata), nel verso giusto per l'ora.
struct FornitoreTratta: AppIntentTimelineProvider {
    static let esempio = PaginaPolso(
        titolo: "Tiburtina → Ostiense",
        corse: [
            corsa("19:57", "Regionale 3292", "7", 0), corsa("20:12", "Regionale 3294", "5", 2), corsa("20:27", "Regionale 3296", "5", 0),
        ],
        errore: false
    )

    private static func corsa(_ ora: String, _ treno: String, _ binario: String, _ ritardo: Int32) -> CorsaBreve {
        CorsaBreve(
            chiave: ora, ora: ora, treno: treno, sigla: treno, luogo: "Roma Ostiense", binario: binario, binarioPrima: nil, binarioConfermato: true,
            ritardo: KotlinInt(int: ritardo), soppresso: false, quandoMs: 0
        )
    }

    func placeholder(in context: Context) -> VoceTratta { VoceTratta(date: Date(), pagina: Self.esempio) }

    func snapshot(for configuration: OpzioniTratta, in context: Context) async -> VoceTratta {
        context.isPreview ? placeholder(in: context) : await carica(configuration.scelte)
    }

    func timeline(for configuration: OpzioniTratta, in context: Context) async -> Timeline<VoceTratta> {
        let voce = await carica(configuration.scelte)
        // Il controllo del Centro di Controllo non ha un orologio suo: si rinfresca con il widget.
        ControlCenter.shared.reloadControls(ofKind: ControlloTreno.tipo)
        // Nelle ore dei pendolari ogni quarto d'ora, altrimenti ogni tre quarti.
        var tra = min(SchedaWidget.shared.prossimoAggiornamentoMs(adessoMs: adesso()) - adesso(), 45 * 60_000)
        // Senza rete si riprova presto, non fra tre quarti d'ora.
        if voce.pagina.errore || voce.vecchia { tra = min(tra, 8 * 60_000) }
        // Una voce per ogni partenza: i treni partiti spariscono da soli.
        let dopo = voce.pagina.cambi(dopoMs: adesso()).map { voce.alle($0.int64Value) }
        return Timeline(entries: [voce] + dopo, policy: .after(Date().addingTimeInterval(Double(tra) / 1000)))
    }

    @MainActor
    private func carica(_ o: OpzioniWidget) async -> VoceTratta {
        impostaLingua()
        DatiWidget.usaSoluzioni()
        let tratte = DatiWidget.tratte()
        let pagina = try? await SchedaWidget.shared.pagina(
            leFrecce: LeFrecce(), viaggiaTreno: ViaggiaTreno(), o: o, tratte: tratte, girare: DatiWidget.ritornoDalle13, quanti: 8, adessoMs: adesso()
        )
        let chiave = "\(o.codifica())-\(pagina?.titolo ?? "")"
        if pagina?.errore != false, let ultima = Self.ultime[chiave], Date().timeIntervalSince(ultima.date) < 3 * 3_600 {
            // Restano gli ultimi treni letti che devono ancora partire, con la loro ora.
            var ancora = ultima.alle(adesso())
            ancora.vecchia = true
            if !ancora.pagina.corse.isEmpty { return ancora }
        }
        let nuova = VoceTratta(
            date: Date(), pagina: pagina ?? PaginaPolso(titolo: t(.appNome), corse: [], errore: true), binario: o.binario,
            trattaId: SchedaWidget.shared.tratta(o: o, tratte: tratte)?.id
        )
        if !nuova.pagina.errore { Self.ultime[chiave] = nuova }
        return nuova
    }

    @MainActor private static var ultime: [String: VoceTratta] = [:]
}

/// Il widget della tratta come nella tavola iOS-Home: ora, treno, binario e ritardo.
struct VistaWidgetTratta: View {
    @Environment(\.widgetFamily) private var famiglia
    let voce: VoceTratta

    var body: some View {
        let p = voce.pagina
        if famiglia == .accessoryRectangular {
            VStack(alignment: .leading, spacing: 1) {
                Text(p.titolo ?? t(.appNome)).font(.caption2.weight(.semibold)).lineLimit(1)
                if let messaggio { Text(messaggio).font(.caption2).lineLimit(2) }
                ForEach(p.corse.prefix(2), id: \.chiave) { c in
                    Text([c.ora, c.ritardoTesto, c.binario.map { t(.binario, $0) } ?? ""].filter { !$0.isEmpty }.joined(separator: " ")).font(.caption).lineLimit(1).accessibilityLabel(c.voce)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        } else {
            VStack(alignment: .leading, spacing: famiglia == .systemSmall ? 6 : 0) {
                HStack(alignment: .firstTextBaseline) {
                    Text(p.titolo ?? t(.appNome)).font(.subheadline.weight(.bold)).lineLimit(famiglia == .systemSmall ? 2 : 1).minimumScaleFactor(0.8)
                    Spacer(minLength: 4)
                    if famiglia != .systemSmall { Text(voce.letti ?? voce.date, style: .time).font(.caption2).foregroundStyle(.secondary) }
                }
                if let messaggio { Text(messaggio).font(.caption).foregroundStyle(.secondary).padding(.top, 4) }
                ForEach(p.corse.prefix(famiglia == .systemLarge ? 4 : famiglia == .systemSmall ? 2 : 3), id: \.chiave) { c in
                    if famiglia == .systemSmall { piccola(c) } else { riga(c) }
                }
                Spacer(minLength: 0)
            }
        }
    }

    private var messaggio: String? {
        if voce.pagina.titolo == nil { return t(.nessunaTratta) }
        if voce.pagina.errore { return t(.erroreRete) }
        return voce.pagina.corse.isEmpty ? voce.pagina.vuoto : nil
    }

    private func riga(_ c: CorsaBreve) -> some View {
        HStack(spacing: 10) {
            Text(c.ora).font(.callout.weight(.bold)).monospacedDigit().strikethrough(c.soppresso).frame(minWidth: 46, alignment: .leading)
            Text(c.treno).font(.footnote).foregroundStyle(.secondary).lineLimit(1).frame(maxWidth: .infinity, alignment: .leading)
            if voce.binario, let prima = c.binarioPrima { Text(prima).font(.caption2).strikethrough().foregroundStyle(.secondary) }
            if voce.binario, let b = c.binario { binario(b, c) }
            Text(c.ritardoTesto).font(.subheadline.weight(.bold)).foregroundStyle(colore(c)).lineLimit(1).minimumScaleFactor(0.6)
                .frame(minWidth: 38, alignment: .trailing)
        }
        .frame(minHeight: 34)
        .overlay(alignment: .top) { Color.primary.opacity(0.08).frame(height: 1) }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(c.voce)
    }

    /// Una sola informazione per riga: in CarPlay questo widget si legge guidando.
    private func piccola(_ c: CorsaBreve) -> some View {
        VStack(alignment: .leading, spacing: 1) {
            HStack(alignment: .firstTextBaseline, spacing: 6) {
                Text(c.ora).font(.title3.weight(.bold)).monospacedDigit().strikethrough(c.soppresso)
                Text(c.ritardoTesto).font(.subheadline.weight(.bold)).foregroundStyle(colore(c)).lineLimit(1).minimumScaleFactor(0.6)
            }
            Text(c.sotto).font(.caption2).foregroundStyle(.secondary).lineLimit(1)
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(c.voce)
    }

    private func binario(_ numero: String, _ c: CorsaBreve) -> some View {
        let cambiato = c.binarioPrima != nil
        return Text(numero).font(.caption.weight(.bold))
            .foregroundStyle(cambiato ? Binario.avviso : c.binarioConfermato ? Binario.ok : Color.secondary)
            .padding(.horizontal, 5).frame(minWidth: 24, minHeight: 20)
            .background(cambiato ? Binario.avvisoSfondo : c.binarioConfermato ? Binario.okSfondo : Color.clear, in: RoundedRectangle(cornerRadius: 6))
            .overlay { if !cambiato, !c.binarioConfermato { RoundedRectangle(cornerRadius: 6).strokeBorder(Color.secondary.opacity(0.6)) } }
    }

    private func colore(_ c: CorsaBreve) -> Color {
        switch c.gravita {
        case .molto: Binario.errore
        case .poco: Binario.avviso
        default: Binario.ok
        }
    }
}

struct WidgetTratta: Widget {
    var body: some WidgetConfiguration {
        AppIntentConfiguration(kind: "it.miotreno.tratta", intent: OpzioniTratta.self, provider: FornitoreTratta()) { voce in
            VistaWidgetTratta(voce: voce)
                .containerBackground(.fill.tertiary, for: .widget)
                .widgetURL(voce.trattaId.flatMap { $0.addingPercentEncoding(withAllowedCharacters: .alphanumerics) }.flatMap { URL(string: "miotreno://partenze?dove=\($0)") })
        }
        .configurationDisplayName(t(.widgetTrattaTitolo))
        .description(t(.widgetTrattaDescrizione))
        .supportedFamilies([.systemSmall, .systemMedium, .accessoryRectangular])
    }
}
