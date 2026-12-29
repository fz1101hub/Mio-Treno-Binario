import Shared
import SwiftUI

// «Dal finestrino»: dove sedersi, che cosa si vede e quando arriva la prossima galleria. I conti e i testi vengono dal core
// (SchedaFinestrino), uguali su Android.

/// Una carrozza vista dall'alto, con i posti giusti accesi; nil se un lato vale l'altro. Il treno va verso l'alto.
struct DisegnoPosto: View {
    let destra: Bool?
    var lato: CGFloat = 44

    var body: some View {
        let destra = destra
        Canvas { disegno, misura in
            let u = misura.width / 44
            disegno.fill(Path(roundedRect: CGRect(origin: .zero, size: misura), cornerRadius: 13 * u, style: .continuous), with: .color(Color(light: 0x003A28, dark: 0x0B5A41)))
            for riga in 0 ... 1 {
                for x in [7.0, 15.0, 30.0] {
                    let acceso = destra.map { (x > 20) == $0 } ?? false
                    disegno.fill(
                        Path(roundedRect: CGRect(x: x * u, y: Double(9 + riga * 14) * u, width: 7 * u, height: 11 * u), cornerRadius: 2.5 * u, style: .continuous),
                        with: .color(acceso ? Color(esadecimale: 0x7FDBB5) : .white.opacity(0.28))
                    )
                }
            }
        }
        .frame(width: lato, height: lato)
        .accessibilityHidden(true)
    }
}

/// «Siediti a destra · Il mare per 48 min»: nel dettaglio di una corsa e in ogni treno di un viaggio con cambio.
struct SchedaPosto: View {
    let posto: ConsiglioPosto
    var azione: () -> Void = {}

    var body: some View {
        Button(action: azione) {
            HStack(spacing: 12) {
                DisegnoPosto(destra: posto.destra?.boolValue)
                VStack(alignment: .leading, spacing: 2) {
                    Text(posto.titolo).font(.callout.weight(.semibold)).foregroundStyle(Binario.testo)
                    Text(posto.sotto).font(.footnote).foregroundStyle(Binario.testo2)
                }
                .multilineTextAlignment(.leading)
                .frame(maxWidth: .infinity, alignment: .leading)
                Freccia()
            }
            .padding(.horizontal, 16).padding(.vertical, 12)
            .contentShape(Rectangle())
            .accessibilityElement(children: .combine)
        }
        .buttonStyle(.plain)
        .scheda()
        .accessibilityHint(t(.finestrinoTitolo))
    }
}

/// «Sali in testa · A Firenze ti trovi davanti all'uscita».
struct SchedaUscita: View {
    let consiglio: ConsiglioUscita

    var body: some View { RigaFuori(simbolo: "figure.walk", titolo: consiglio.titolo, sotto: consiglio.sotto) }
}

/// Una scheda con il simbolo in un cerchio, un titolo e una nota.
private struct RigaFuori: View {
    let simbolo: String
    let titolo: String
    var sotto: String?
    var azione: (() -> Void)?

    var body: some View {
        if let azione { Button(action: azione) { riga }.buttonStyle(.plain).scheda() } else { riga.scheda() }
    }

    private var riga: some View {
        HStack(spacing: 12) {
            SimboloFinestrino(nome: simbolo).foregroundStyle(Binario.verdeTesto)
                .inScatola().frame(width: 36, height: 36).background(Binario.tonale, in: Circle()).accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 2) {
                Text(titolo).font(.callout.weight(.semibold)).foregroundStyle(Binario.testo)
                if let sotto { Text(sotto).font(.footnote).foregroundStyle(Binario.testo2) }
            }
            .multilineTextAlignment(.leading)
            .frame(maxWidth: .infinity, alignment: .leading)
            if azione != nil { Freccia() }
        }
        .padding(.horizontal, 16).padding(.vertical, 12)
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }
}

/// In «In viaggio»: quello che si vede fra poco e la prossima galleria.
struct SchedaAdesso: View {
    let a: AdessoFinestrino
    var azione: () -> Void = {}

    var body: some View {
        if let vista = a.vista {
            RigaFuori(simbolo: "photo", titolo: vista, sotto: a.galleria, azione: azione)
        } else if let galleria = a.galleria {
            RigaFuori(simbolo: SimboloFinestrino.galleria, titolo: galleria, sotto: t(.galleriaNota), azione: azione)
        } else {
            RigaFuori(simbolo: "photo", titolo: t(.finestrinoTitolo), sotto: t(.finestrinoApri), azione: azione)
        }
    }
}

/// Arrivati: «Dov'era l'uscita a Firenze?», una volta per stazione.
struct DomandaUscita: View {
    let stazione: String
    let segnata: Uscita?
    var onScegli: (Uscita) -> Void = { _ in }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            VStack(alignment: .leading, spacing: 2) {
                Text(t(.uscitaDomanda, stazione)).font(.callout.weight(.semibold)).foregroundStyle(Binario.testo)
                Text(t(segnata == nil ? .uscitaDomandaSotto : .uscitaGrazie)).font(.footnote).foregroundStyle(Binario.testo2)
            }
            .accessibilityElement(children: .combine)
            Flusso {
                scelta(.testa, t(.uscitaTesta))
                scelta(.centro, t(.uscitaCentro))
                scelta(.coda, t(.uscitaCoda))
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
        .scheda()
    }

    private func scelta(_ dove: Uscita, _ nome: String) -> some View { PillolaScelta(nome: nome, scelta: dove == segnata) { onScegli(dove) } }
}

/// Una pillola da scegliere: verde piena se è quella scelta.
struct PillolaScelta: View {
    let nome: String
    let scelta: Bool
    let azione: () -> Void

    var body: some View {
        Button(action: azione) {
            Text(nome).font(.subheadline.weight(.semibold)).foregroundStyle(scelta ? .white : Binario.testo)
                .padding(.horizontal, 14).frame(minHeight: 36)
                .background(scelta ? Binario.verde : Binario.riempimento, in: Capsule())
                .contentShape(Rectangle().inset(by: -4))
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(scelta ? .isSelected : [])
    }
}

/// «Dal finestrino»: dove sedersi, che cosa si vede e a che ora, le gallerie.
struct ContenutoFinestrino: View {
    let p: PaginaFinestrino

    var body: some View {
        Schermata(spazio: 12) {
            Text(p.tratta).font(.subheadline).foregroundStyle(Binario.testo2).padding(.horizontal, 4)
            VStack(alignment: .leading, spacing: 12) {
                HStack(spacing: 14) {
                    DisegnoPosto(destra: p.posto.destra?.boolValue, lato: 64)
                    VStack(alignment: .leading, spacing: 3) {
                        Text(p.posto.titolo).font(.title2.weight(.bold)).foregroundStyle(Binario.testo)
                        Text(p.posto.sotto).font(.subheadline).foregroundStyle(Binario.testo2)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .accessibilityElement(children: .combine)
                if !p.posto.ombra.isEmpty {
                    Divisore(inizio: 0)
                    HStack(spacing: 12) {
                        Image(systemName: "sun.max.fill").font(.title3).foregroundStyle(Binario.avviso).accessibilityHidden(true)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(t(.perOmbra)).font(.footnote).foregroundStyle(Binario.testo2)
                            Text(p.posto.ombra).font(.subheadline.weight(.semibold)).foregroundStyle(Binario.testo)
                        }
                    }
                    .accessibilityElement(children: .combine)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(16)
            .scheda()
            if let uscita = p.uscita { SchedaUscita(consiglio: uscita) }
            if !p.righe.isEmpty {
                VStack(spacing: 0) {
                    ForEach(Array(p.righe.enumerated()), id: \.offset) { i, r in RigaVista(r: r, prima: i == 0, ultima: i == p.righe.count - 1) }
                }
                .padding(16)
                .scheda()
            }
            ForEach(p.note, id: \.self) { Nota(testo: $0) }
        }
    }
}

/// L'ora, il pallino sulla linea, e quello che si vede: i posti più belli in un riquadro.
private struct RigaVista: View {
    let r: RigaFinestrino
    let prima: Bool
    let ultima: Bool

    var body: some View {
        let spenta = r.tipo == .galleria || r.tipo == .inversione
        let y: CGFloat = r.spicca ? 22 : 11
        HStack(alignment: .top, spacing: 12) {
            Text(r.ora).font(.subheadline.weight(.semibold)).monospacedDigit().foregroundStyle(spenta ? Binario.testo2 : Binario.testo)
                .frame(minWidth: 46, alignment: .leading).padding(.top, r.spicca ? 12 : 1)
            Color.clear.frame(width: 12).frame(maxHeight: .infinity)
                .overlay {
                    GeometryReader { g in
                        Path { p in
                            p.move(to: CGPoint(x: 6, y: prima ? y : 0))
                            p.addLine(to: CGPoint(x: 6, y: ultima ? y : g.size.height))
                        }
                        .stroke(Binario.verdeTesto, lineWidth: 2.5)
                        Circle().fill(r.spicca ? Binario.verdeTesto : Binario.scheda).overlay(Circle().strokeBorder(Binario.verdeTesto, lineWidth: 2.5))
                            .frame(width: 12, height: 12).position(x: 6, y: y)
                    }
                }
                .accessibilityHidden(true)
            HStack(spacing: 10) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(r.titolo).font(r.spicca ? .body.weight(.bold) : spenta ? .subheadline : .subheadline.weight(.semibold)).foregroundStyle(spenta ? Binario.testo2 : Binario.testo)
                    Text(r.sotto).font(.footnote).foregroundStyle(r.spicca ? Binario.testo3 : Binario.testo2)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                SimboloFinestrino(nome: simbolo).foregroundStyle(r.spicca ? Binario.verdeTesto : Binario.testo2).inScatola().frame(width: 28, height: 28).accessibilityHidden(true)
            }
            .padding(.horizontal, r.spicca ? 12 : 0).padding(.vertical, r.spicca ? 10 : 0)
            .background(r.spicca ? Binario.tonale : .clear, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            .padding(.bottom, ultima ? 0 : r.spicca ? 10 : 14)
        }
        .fixedSize(horizontal: false, vertical: true)
        .accessibilityElement(children: .combine)
    }

    private var simbolo: String {
        switch r.tipo {
        case .acqua: "water.waves"
        case .monte: "mountain.2.fill"
        case .galleria: SimboloFinestrino.galleria
        case .inversione: "arrow.up.arrow.down"
        default: "building.columns.fill"
        }
    }
}

/// Un simbolo di sistema, o la galleria disegnata: fra quelli di Apple non c'è.
private struct SimboloFinestrino: View {
    static let galleria = "galleria"
    let nome: String

    var body: some View {
        if nome == Self.galleria {
            Galleria().stroke(style: StrokeStyle(lineWidth: 2, lineCap: .round, lineJoin: .round)).frame(width: 19, height: 17)
        } else {
            Image(systemName: nome).font(.callout.weight(.semibold))
        }
    }

    private struct Galleria: Shape {
        func path(in r: CGRect) -> Path {
            var p = Path()
            func arco(_ dentro: CGFloat) {
                let largo = r.width / 2 - dentro
                p.move(to: CGPoint(x: r.minX + dentro, y: r.maxY))
                p.addLine(to: CGPoint(x: r.minX + dentro, y: r.minY + dentro + largo))
                p.addArc(center: CGPoint(x: r.midX, y: r.minY + dentro + largo), radius: largo, startAngle: .degrees(180), endAngle: .degrees(0), clockwise: false)
                p.addLine(to: CGPoint(x: r.maxX - dentro, y: r.maxY))
            }
            arco(1)
            arco(r.width * 0.29)
            p.move(to: CGPoint(x: r.minX - 1, y: r.maxY))
            p.addLine(to: CGPoint(x: r.maxX + 1, y: r.maxY))
            return p
        }
    }
}

/// La pagina, aperta dal dettaglio, da un viaggio con cambio o da «In viaggio».
struct VistaFinestrino: View {
    let p: PaginaFinestrino

    var body: some View {
        ContenutoFinestrino(p: p)
            .navigationTitle(t(.finestrinoTitolo))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { TitoloBarra(titolo: t(.finestrinoTitolo), sotto: p.treno) }
    }
}
