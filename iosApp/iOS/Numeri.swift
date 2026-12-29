import Shared
import SwiftUI

extension ColoreNumeri {
    var tinta: Color {
        switch self {
        case .buono: Binario.ok
        case .avviso: Binario.avviso
        case .errore: Binario.errore
        default: Binario.testo
        }
    }
}

/// Le caselle dei numeri, due per riga: «38 · viaggi · 21 giorni feriali».
struct CaselleNumeri: View {
    let caselle: [CasellaNumeri]

    var body: some View {
        Grid(horizontalSpacing: 8, verticalSpacing: 8) {
            ForEach(Array(stride(from: 0, to: caselle.count, by: 2)), id: \.self) { i in
                GridRow {
                    casella(caselle[i])
                    if i + 1 < caselle.count { casella(caselle[i + 1]) } else { Color.clear.frame(height: 1) }
                }
            }
        }
    }

    private func casella(_ c: CasellaNumeri) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(c.valore).font(.title.weight(.bold)).foregroundStyle(c.colore.tinta).lineLimit(1).minimumScaleFactor(0.6)
            Text(c.nome).font(.callout.weight(.medium)).foregroundStyle(Binario.testo)
            if let nota = c.nota { Text(nota).font(.footnote).foregroundStyle(Binario.testo2) }
            Spacer(minLength: 0)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
        .padding(.horizontal, 16).padding(.vertical, 12)
        .scheda()
        .accessibilityElement(children: .combine)
    }
}

/// Le barre dei minuti persi: la più alta in arancio, come nelle tavole.
struct BarreNumeri: View {
    let titolo: String
    let valori: [Int32]
    let etichette: [String]
    var conNumeri = true
    var alto: CGFloat = 80
    var nota: String?

    var body: some View {
        let massimo = max(valori.max() ?? 0, 1)
        VStack(alignment: .leading, spacing: 10) {
            Text(titolo).font(.callout.weight(.semibold)).foregroundStyle(Binario.testo)
            HStack(alignment: .bottom, spacing: conNumeri ? 12 : 6) {
                ForEach(valori.indices, id: \.self) { i in
                    VStack(spacing: 4) {
                        if conNumeri { Text(String(valori[i])).font(.footnote.weight(.bold)).foregroundStyle(Binario.testo) }
                        UnevenRoundedRectangle(topLeadingRadius: 6, bottomLeadingRadius: 2, bottomTrailingRadius: 2, topTrailingRadius: 6)
                            .fill(valori[i] == massimo && valori[i] > 0 ? Binario.barraAvviso : Binario.barraVerde)
                            .frame(height: max(2, alto * CGFloat(valori[i]) / CGFloat(massimo)))
                        Text(i < etichette.count ? etichette[i] : "").font(.caption2).foregroundStyle(Binario.testo2).lineLimit(1).minimumScaleFactor(0.7)
                    }
                    .frame(maxWidth: .infinity)
                }
            }
            if let nota { Text(nota).font(.footnote).foregroundStyle(Binario.testo2) }
        }
        .padding(16)
        .scheda()
        .accessibilityElement()
        .accessibilityLabel(titolo + ": " + zip(etichette, valori).map { "\($0) \($1)" }.joined(separator: ", ") + (nota.map { ". " + $0 } ?? ""))
    }
}

/// «Il più affidabile · Regionale 3216 delle 8:27 · 29 su 30».
struct RigheRecord: View {
    let righe: [RigaRecord]

    var body: some View {
        GruppoRighe {
            ForEach(Array(righe.enumerated()), id: \.offset) { _, r in
                VStack(alignment: .leading, spacing: 2) {
                    Text(r.titolo).font(.footnote).foregroundStyle(Binario.testo2)
                    HStack(alignment: .firstTextBaseline, spacing: 8) {
                        Text(r.nome).font(.callout).foregroundStyle(Binario.testo).frame(maxWidth: .infinity, alignment: .leading)
                        Text(r.valore).font(.subheadline.weight(.semibold)).foregroundStyle(r.colore.tinta).multilineTextAlignment(.trailing)
                    }
                }
                .padding(.horizontal, 16).padding(.vertical, 10)
                .accessibilityElement(children: .combine)
            }
        }
    }
}

/// «Il tuo novembre» come nella tavola iOS-Mese.
struct ContenutoMese: View {
    let p: PaginaMese
    /// Apre il riepilogo del ritardo più lungo.
    var onRitardo: (String) -> Void = { _ in }

    var body: some View {
        Schermata {
            Nota(testo: p.sottotitolo).padding(.horizontal, 12)
            if p.vuoto {
                StatoVuoto(caso: .testo(t(.statNessunViaggio)))
            } else {
                CaselleNumeri(caselle: p.caselle)
                BarreNumeri(titolo: t(.statPerSettimana), valori: p.settimane.map(\.int32Value), etichette: p.etichette)
                if !p.treni.isEmpty {
                    TitoloGruppo(testo: t(.statTreni))
                    RigheRecord(righe: p.treni)
                }
                if let lungo = p.ritardoPiuLungo {
                    TitoloGruppo(testo: t(.statRitardoPiuLungo))
                    let puo = p.idPiuLungo != nil
                    Button { if let id = p.idPiuLungo { onRitardo(id) } } label: {
                        HStack(spacing: 10) {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(lungo).font(.callout).foregroundStyle(Binario.testo)
                                if puo { Text(t(.ritardoApri)).font(.footnote).foregroundStyle(Binario.verdeTesto) }
                            }
                            .multilineTextAlignment(.leading)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            Text(p.minutiPiuLungo ?? "").font(.callout.weight(.bold)).foregroundStyle(Binario.errore)
                            if puo { Freccia() }
                        }
                        .padding(16)
                        .scheda()
                        .accessibilityElement(children: .combine)
                    }
                    .buttonStyle(.plain)
                    .disabled(!puo)
                }
            }
            Nota(testo: t(.statNotaMese)).padding(.horizontal, 12)
        }
    }
}

/// «Il tuo 2026» come nella tavola iOS-Anno.
struct ContenutoAnno: View {
    let p: PaginaAnno
    var immagine: Image?
    /// «La tua Italia in treno»; nil se nell'app non ci sono le linee.
    var italia: PaginaItalia?

    var body: some View {
        Schermata {
            if p.vuoto {
                StatoVuoto(caso: .testo(t(.statNessunViaggio)))
            } else {
                VStack(alignment: .leading, spacing: 4) {
                    if let sotto = p.sottotitolo { Text(sotto).font(.footnote.weight(.semibold)).foregroundStyle(Binario.scuroTesto2) }
                    Text(p.viaggi).font(.system(size: 48, weight: .bold)).lineLimit(1).minimumScaleFactor(0.5)
                    Text(p.km).font(.title3.weight(.semibold)).foregroundStyle(Color(esadecimale: 0x7FDBB5))
                    if let paragone = p.paragone { Text(paragone).font(.subheadline).foregroundStyle(Binario.scuroTesto2) }
                }
                .foregroundStyle(.white)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(18)
                .background(
                    LinearGradient(colors: [Color(esadecimale: 0x00583A), Binario.scuro], startPoint: .top, endPoint: .bottom),
                    in: RoundedRectangle(cornerRadius: 24, style: .continuous)
                )
                .accessibilityElement(children: .combine)
                if let italia { SchedaItaliaInTreno(p: italia) }
                CaselleNumeri(caselle: p.caselle)
                BarreNumeri(titolo: t(.statPerMese), valori: p.mesi.map(\.int32Value), etichette: p.iniziali, conNumeri: false, nota: p.notaMesi)
                if !p.record.isEmpty {
                    TitoloGruppo(testo: t(.statRecord))
                    RigheRecord(righe: p.record)
                }
                if let immagine {
                    ShareLink(item: immagine, preview: SharePreview(p.titolo, image: immagine)) {
                        Text(t(.condividiAnno)).font(.body.weight(.semibold)).foregroundStyle(.white)
                            .frame(maxWidth: .infinity, minHeight: 52).background(Binario.verde, in: Capsule())
                    }
                    .buttonStyle(.plain)
                    .padding(.top, 6)
                    Text(t(.condividiAnnoNota)).font(.footnote).foregroundStyle(Binario.testo2).frame(maxWidth: .infinity)
                }
            }
            Nota(testo: p.nota).padding(.horizontal, 12)
        }
    }
}

/// La mappa delle linee d'Italia, con quelle percorse in verde.
struct SchedaItaliaInTreno: View {
    let p: PaginaItalia
    private let spente: Path
    private let accese: Path

    init(p: PaginaItalia) {
        self.p = p
        var spente = Path(), accese = Path()
        for linea in p.mappa.linee {
            let quanti = linea.punti.size / 2
            guard quanti > 1 else { continue }
            var strada = Path()
            for i in 0 ..< quanti {
                let punto = CGPoint(x: CGFloat(linea.punti.get(index: 2 * i)), y: CGFloat(linea.punti.get(index: 2 * i + 1)))
                if i == 0 { strada.move(to: punto) } else { strada.addLine(to: punto) }
            }
            if linea.fatta { accese.addPath(strada) } else { spente.addPath(strada) }
        }
        self.spente = spente
        self.accese = accese
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            VStack(alignment: .leading, spacing: 2) {
                Text(t(.italiaTitolo)).font(.callout.weight(.semibold)).foregroundStyle(Binario.testo)
                if let percento = p.percento { Text(percento).font(.title2.weight(.bold)).foregroundStyle(Binario.ok) }
                if let km = p.km { Text(km).font(.footnote).foregroundStyle(Binario.testo2) }
            }
            GeometryReader { g in
                let scala = CGAffineTransform(scaleX: g.size.width, y: g.size.width)
                spente.applying(scala).stroke(Color(light: 0xC3CFC9, dark: 0x48504C), style: StrokeStyle(lineWidth: 1, lineCap: .round, lineJoin: .round))
                accese.applying(scala).stroke(Binario.verdeTesto, style: StrokeStyle(lineWidth: 3, lineCap: .round, lineJoin: .round))
            }
            .aspectRatio(1 / CGFloat(p.mappa.alta), contentMode: .fit)
            Text(p.nota).font(.footnote).foregroundStyle(Binario.testo2)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
        .scheda()
        .accessibilityElement()
        .accessibilityLabel(p.voce + ". " + p.nota)
    }
}

/// L'immagine dell'anno, solo numeri: niente stazioni.
private struct ImmagineAnno: View {
    let p: PaginaAnno

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text(t(.annoImmagineTitolo, String(p.anno))).font(.system(size: 21, weight: .bold))
            Text(p.viaggi).font(.system(size: 52, weight: .bold)).padding(.top, 22)
            Text(p.km).font(.system(size: 23, weight: .semibold)).foregroundStyle(Color(esadecimale: 0x7FDBB5))
            VStack(alignment: .leading, spacing: 18) {
                ForEach(Array(p.caselle.enumerated()), id: \.offset) { _, c in
                    HStack(alignment: .firstTextBaseline, spacing: 10) {
                        Text(c.valore).font(.system(size: 30, weight: .bold))
                        Text(c.nome).font(.system(size: 16)).foregroundStyle(Binario.scuroTesto2)
                    }
                }
            }
            .padding(.top, 26)
            Spacer()
            Text(t(.appNome)).font(.system(size: 15)).foregroundStyle(Binario.scuroTesto2)
        }
        .foregroundStyle(.white)
        .padding(32)
        .frame(width: 360, height: 450, alignment: .leading)
        .background(Color(esadecimale: 0x003A28))
    }
}

/// Funzioni «Il tuo mese in treno» e «Il tuo anno in treno», dai treni seguiti fino all'arrivo.
struct VistaRiepilogoViaggi: View {
    @EnvironmentObject private var ambiente: Ambiente
    @Environment(\.displayScale) private var scala
    let annuale: Bool
    @State private var immagine: Image?
    @State private var italia: PaginaItalia?
    @State private var ritardo: String?

    var body: some View {
        let ora = adesso()
        Group {
            if annuale {
                let p = Numeri.shared.anno(viaggi: ambiente.viaggi, adessoMs: ora, kmVeri: italia?.kmAnno)
                ContenutoAnno(p: p, immagine: immagine, italia: italia)
                    .navigationTitle(p.titolo)
                    .task(id: ambiente.viaggi.count) {
                        italia = try? await SchedaItalia.shared.pagina(viaggi: ambiente.viaggi, anno: p.anno)
                        immagine = disegna(Numeri.shared.anno(viaggi: ambiente.viaggi, adessoMs: adesso(), kmVeri: italia?.kmAnno))
                    }
            } else {
                let p = Numeri.shared.mese(viaggi: ambiente.viaggi, tratta: ambiente.dati.tratteDa(stato: ambiente.stato).first, adessoMs: ora)
                ContenutoMese(p: p, onRitardo: { ritardo = $0 }).navigationTitle(p.titolo)
                    .navigationDestination(item: $ritardo) { id in VistaRiepilogoRitardo(viaggio: id) }
            }
        }
        .navigationBarTitleDisplayMode(.inline)
    }

    @MainActor
    private func disegna(_ p: PaginaAnno) -> Image? {
        guard !p.vuoto else { return nil }
        let disegno = ImageRenderer(content: ImmagineAnno(p: p))
        disegno.scale = 3
        return disegno.uiImage.map { Image(uiImage: $0) }
    }
}
