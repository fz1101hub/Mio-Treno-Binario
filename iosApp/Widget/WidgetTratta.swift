import Shared
import SwiftUI
import WidgetKit

struct VoceTratta: TimelineEntry {
    let date: Date
    let pagina: PaginaPolso
}

/// I prossimi treni della prima tratta salvata, nel verso giusto per l'ora (dalle 13 il ritorno).
struct FornitoreTratta: TimelineProvider {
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

    func getSnapshot(in context: Context, completion: @escaping (VoceTratta) -> Void) {
        if context.isPreview {
            completion(placeholder(in: context))
            return
        }
        Task { @MainActor in completion(await carica()) }
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<VoceTratta>) -> Void) {
        Task { @MainActor in
            let voce = await carica()
            completion(Timeline(entries: [voce], policy: .after(Date().addingTimeInterval(15 * 60))))
            // Il controllo del Centro di Controllo non ha un orologio suo: si rinfresca con il widget.
            ControlCenter.shared.reloadControls(ofKind: ControlloTreno.tipo)
        }
    }

    @MainActor
    private func carica() async -> VoceTratta {
        impostaLingua()
        let tratta = DatiWidget.tratta()?.versoDelMomento(adessoMs: adesso(), girare: DatiWidget.ritornoDalle13)
        let pagina = try? await Polso.shared.carica(leFrecce: LeFrecce(), viaggiaTreno: ViaggiaTreno(), tratta: tratta, stazione: nil, quanti: 4)
        return VoceTratta(date: Date(), pagina: pagina ?? PaginaPolso(titolo: tratta?.nomeBreve, corse: [], errore: true))
    }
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
                    Text([c.ora, c.ritardoTesto, c.binario.map { t(.binario, $0) } ?? ""].filter { !$0.isEmpty }.joined(separator: " ")).font(.caption).lineLimit(1)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        } else {
            VStack(alignment: .leading, spacing: famiglia == .systemSmall ? 6 : 0) {
                HStack(alignment: .firstTextBaseline) {
                    Text(p.titolo ?? t(.appNome)).font(.subheadline.weight(.bold)).lineLimit(famiglia == .systemSmall ? 2 : 1).minimumScaleFactor(0.8)
                    Spacer(minLength: 4)
                    if famiglia != .systemSmall { Text(voce.date, style: .time).font(.caption2).foregroundStyle(.secondary) }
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
        return voce.pagina.corse.isEmpty ? t(.nessunTreno) : nil
    }

    private func riga(_ c: CorsaBreve) -> some View {
        HStack(spacing: 10) {
            Text(c.ora).font(.callout.weight(.bold)).monospacedDigit().strikethrough(c.soppresso).frame(minWidth: 46, alignment: .leading)
            Text(c.treno).font(.footnote).foregroundStyle(.secondary).lineLimit(1).frame(maxWidth: .infinity, alignment: .leading)
            if let prima = c.binarioPrima { Text(prima).font(.caption2).strikethrough().foregroundStyle(.secondary) }
            if let b = c.binario { binario(b, c) }
            Text(c.ritardoTesto).font(.subheadline.weight(.bold)).foregroundStyle(colore(c)).lineLimit(1).minimumScaleFactor(0.6)
                .frame(minWidth: 38, alignment: .trailing)
        }
        .frame(minHeight: 34)
        .overlay(alignment: .top) { Color.primary.opacity(0.08).frame(height: 1) }
        .accessibilityElement(children: .combine)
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
        .accessibilityElement(children: .combine)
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
        StaticConfiguration(kind: "it.miotreno.tratta", provider: FornitoreTratta()) { voce in
            VistaWidgetTratta(voce: voce)
                .containerBackground(.fill.tertiary, for: .widget)
        }
        .configurationDisplayName(t(.widgetTrattaTitolo))
        .description(t(.widgetTrattaDescrizione))
        .supportedFamilies([.systemSmall, .systemMedium, .accessoryRectangular])
    }
}
