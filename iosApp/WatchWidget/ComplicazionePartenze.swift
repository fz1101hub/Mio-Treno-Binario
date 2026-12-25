import SwiftUI
import WidgetKit
import Shared

/// Una voce per l'orologio, con quanto conviene mostrarla (Smart Stack).
struct VocePolso: TimelineEntry {
    let date: Date
    let pagina: PaginaPolso
    var relevance: TimelineEntryRelevance?
}

/// I prossimi treni della prima tratta (o della stazione), scaricati dall'orologio.
struct FornitorePolso: TimelineProvider {
    static let esempio = PaginaPolso(
        titolo: "Roma T. → Torino",
        corse: [
            CorsaBreve(
                chiave: "1", ora: "17:40", treno: "Frecciarossa 9518", sigla: "FR 9518", luogo: "Torino P. Nuova", binario: "12", binarioPrima: nil,
                binarioConfermato: true, ritardo: KotlinInt(int: 5), soppresso: false, quandoMs: adesso() + 9 * 60_000
            ),
        ],
        errore: false
    )

    func placeholder(in context: Context) -> VocePolso { VocePolso(date: Date(), pagina: Self.esempio) }

    func getSnapshot(in context: Context, completion: @escaping (VocePolso) -> Void) {
        if context.isPreview {
            completion(placeholder(in: context))
            return
        }
        Task { @MainActor in completion(VocePolso(date: Date(), pagina: await carica())) }
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<VocePolso>) -> Void) {
        Task { @MainActor in
            let pagina = await carica()
            // Una voce adesso e una dopo ogni partenza: il treno già partito lascia il posto al prossimo.
            var voci: [VocePolso] = []
            for ms in [adesso()] + pagina.cambi(dopoMs: adesso()).map(\.int64Value) {
                let p = pagina.alle(ms: ms)
                let data = Date(timeIntervalSince1970: Double(ms) / 1000)
                guard let quando = p.corse.first?.quandoMs else {
                    voci.append(VocePolso(date: data, pagina: p))
                    continue
                }
                // Nello Smart Stack sale in cima da solo nell'ora prima del treno.
                let mancano = Double(quando - ms) / 1000
                if mancano < 3_600 {
                    voci.append(VocePolso(date: data, pagina: p, relevance: TimelineEntryRelevance(score: 80, duration: max(60, mancano))))
                } else {
                    voci.append(VocePolso(date: data, pagina: p))
                    voci.append(VocePolso(date: Date(timeIntervalSince1970: Double(quando) / 1000 - 3_600), pagina: p, relevance: TimelineEntryRelevance(score: 80, duration: 3_600)))
                }
            }
            completion(Timeline(entries: voci, policy: .after(Date().addingTimeInterval((pagina.errore ? 10 : 20) * 60))))
        }
    }

    @MainActor
    private func carica() async -> PaginaPolso {
        impostaLingua()
        DatiWidget.usaSoluzioni()
        let tratta = DatiWidget.tratta()?.versoDelMomento(adessoMs: adesso(), girare: DatiWidget.ritornoDalle13)
        let pagina = try? await Polso.shared.carica(leFrecce: LeFrecce(), viaggiaTreno: ViaggiaTreno(), tratta: tratta, stazione: DatiWidget.stazione(), quanti: 6)
        return pagina ?? PaginaPolso(titolo: tratta?.nomeBreve, corse: [], errore: true)
    }
}

/// Complicazioni e Smart Stack come nella tavola iOS-Orologio: ritardo prima di tutto, poi il binario.
struct VistaComplicazione: View {
    @Environment(\.widgetFamily) private var famiglia
    let voce: VocePolso

    var body: some View {
        let c = voce.pagina.corse.first
        switch famiglia {
        case .accessoryCircular:
            // L'anello si colora come il ritardo; dentro, i minuti.
            ZStack {
                Circle().stroke((c?.gravita.chiaro ?? .gray).opacity(0.3), lineWidth: 4)
                Circle().trim(from: 0, to: anello(c)).stroke(c?.gravita.chiaro ?? .gray, style: StrokeStyle(lineWidth: 4, lineCap: .round)).rotationEffect(.degrees(-90))
                VStack(spacing: 0) {
                    Text(c.map { $0.ritardoTesto.isEmpty ? "–" : $0.ritardoTesto } ?? "–").font(.system(size: 15, weight: .bold)).minimumScaleFactor(0.4).lineLimit(1)
                    Text(c?.ora ?? "").font(.system(size: 10, weight: .semibold)).foregroundStyle(.secondary).minimumScaleFactor(0.6).lineLimit(1)
                }
                .padding(6)
            }
            .padding(2)
            .widgetAccentable()
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(c?.voce ?? t(.appNome))
        case .accessoryCorner:
            Text(c?.ora ?? "–")
                .font(.system(size: 14, weight: .bold))
                .widgetLabel { Text(c.map { [$0.ritardoTesto, $0.luogo].filter { !$0.isEmpty }.joined(separator: " · ") } ?? t(.appNome)) }
        case .accessoryInline:
            Text(c.map { ["\($0.ora) \($0.luogo)", $0.ritardoTesto, $0.binario.map { t(.binario, $0) } ?? ""].filter { !$0.isEmpty }.joined(separator: " · ") } ?? t(.appNome))
        default:
            VStack(alignment: .leading, spacing: 1) {
                Text(voce.pagina.titolo ?? t(.appNome)).font(.caption2.weight(.semibold)).foregroundStyle(GravitaRitardo.inOrario.chiaro).lineLimit(1)
                if let c {
                    HStack(alignment: .firstTextBaseline, spacing: 6) {
                        Text(c.ora).font(.title3.weight(.bold)).monospacedDigit().strikethrough(c.soppresso)
                        Text(c.ritardoTesto).font(.headline).foregroundStyle(c.gravita.chiaro).lineLimit(1).minimumScaleFactor(0.6)
                    }
                    Text([c.dove, c.tra(adessoMs: Int64(voce.date.timeIntervalSince1970 * 1000))].compactMap { $0 }.joined(separator: " · ")).font(.caption2).lineLimit(1)
                } else {
                    Text(voce.pagina.errore ? t(.erroreRete) : voce.pagina.titolo == nil ? t(.apriPreferiti) : voce.pagina.vuoto).font(.caption2).lineLimit(2)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .accessibilityElement(children: c == nil ? .combine : .ignore)
            .accessibilityLabel(c?.voce ?? voce.pagina.vuoto)
        }
    }

    /// Quanto è pieno l'anello: tutto in orario, meno man mano che il ritardo cresce (mai vuoto).
    private func anello(_ c: CorsaBreve?) -> CGFloat {
        guard let c, !c.soppresso, let r = c.ritardo?.int32Value else { return 1 }
        return max(0.25, 1 - CGFloat(max(0, r)) / 20)
    }
}

struct ComplicazionePartenze: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "it.miotreno.complicazione", provider: FornitorePolso()) { voce in
            VistaComplicazione(voce: voce)
                .containerBackground(Color(esadecimale: 0x0F3B2B).gradient, for: .widget)
        }
        .configurationDisplayName(t(.widgetTitolo))
        .description(t(.widgetDescrizione))
        .supportedFamilies([.accessoryCircular, .accessoryCorner, .accessoryRectangular, .accessoryInline])
    }
}

@main
struct MioTrenoComplicazioni: WidgetBundle {
    init() {
        impostaLingua()
    }

    var body: some Widget {
        ComplicazionePartenze()
    }
}
