import Shared
import SwiftUI

/// «Viaggi di lavoro» come nella tavola iOS-NotaSpese.
struct ContenutoLavoro: View {
    let p: PaginaLavoro
    var file: [URL] = []
    var onPrezzo: (String) -> Void = { _ in }

    var body: some View {
        Schermata {
            SchedaScura {
                VStack(alignment: .leading, spacing: 6) {
                    Text(p.etichetta).font(.footnote.weight(.semibold)).foregroundStyle(Binario.scuroTesto2)
                    Text(p.totale).font(.largeTitle.weight(.bold))
                    if let stato = p.stato {
                        Etichetta(
                            testo: stato, colore: p.daCompletare > 0 ? Binario.avviso : Binario.ok, sfondo: p.daCompletare > 0 ? Binario.avvisoSfondo : Binario.okSfondo
                        )
                    }
                }
            }
            .accessibilityElement(children: .combine)
            if !p.voci.isEmpty { elenco(p.voci).padding(.top, 8) }
            Nota(testo: t(.notaSegnaLavoro)).padding(.horizontal, 12)
            if !file.isEmpty {
                ShareLink(items: file) {
                    Text(t(.esportaFoglioPdf)).font(.body.weight(.semibold)).foregroundStyle(.white)
                        .frame(maxWidth: .infinity, minHeight: 52).background(Binario.verde, in: Capsule())
                }
                .buttonStyle(.plain)
                .padding(.top, 6)
                Nota(testo: t(.fileSuIphone)).padding(.horizontal, 12)
            }
            if !p.altri.isEmpty {
                TitoloGruppo(testo: t(.altriViaggiMese))
                elenco(p.altri)
            }
        }
    }

    private func elenco(_ voci: [VoceLavoro]) -> some View {
        GruppoRighe {
            ForEach(voci, id: \.id) { v in
                Button { onPrezzo(v.id) } label: {
                    HStack(spacing: 10) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(v.data).font(.footnote).foregroundStyle(Binario.testo2)
                            Text(v.tratta).font(.callout.weight(.medium)).foregroundStyle(Binario.testo)
                            Text(v.treno).font(.footnote).foregroundStyle(Binario.testo2)
                        }
                        .multilineTextAlignment(.leading)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        if let prezzo = v.prezzo {
                            VStack(alignment: .trailing, spacing: 2) {
                                Text(prezzo).font(.callout.weight(.semibold)).monospacedDigit().foregroundStyle(Binario.testo)
                                Text(t(.scrittoDaTe)).font(.caption).foregroundStyle(Binario.testo2)
                            }
                        } else {
                            Text(t(.aggiungiPrezzo)).font(.subheadline.weight(.semibold)).foregroundStyle(Binario.verdeTesto)
                                .padding(.horizontal, 12).frame(minHeight: 34).background(Binario.tonale, in: Capsule())
                        }
                    }
                    .padding(.horizontal, 16).padding(.vertical, 12).contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
        }
    }
}

struct VistaViaggiLavoro: View {
    @EnvironmentObject private var ambiente: Ambiente
    @State private var periodo: Int32
    @State private var daPrezzare: Viaggio?
    @State private var prezzo = ""
    @State private var file: [URL] = []

    init() {
        let oggi = OraRoma.shared.daEpoch(epochMs: adesso())
        _periodo = State(initialValue: oggi.anno * 12 + oggi.mese - 1)
    }

    var body: some View {
        let anno = periodo / 12, mese = periodo % 12 + 1
        let oggi = OraRoma.shared.daEpoch(epochMs: adesso())
        let p = ViaggiLavoro.shared.pagina(viaggi: ambiente.viaggi, anno: anno, mese: mese)
        ContenutoLavoro(p: p, file: file) { id in
            guard let v = ambiente.viaggi.first(where: { $0.id == id }) else { return }
            prezzo = ViaggiLavoro.shared.prezzoDaScrivere(centesimi: v.prezzoCentesimi)
            daPrezzare = v
        }
        .navigationTitle(t(.funzioneNotaSpese))
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItemGroup(placement: .topBarTrailing) {
                Button { periodo -= 1 } label: { Image(systemName: "chevron.left") }.accessibilityLabel(t(.meseScorso))
                Button { periodo += 1 } label: { Image(systemName: "chevron.right") }.accessibilityLabel(t(.meseDopo))
                    .disabled(periodo >= oggi.anno * 12 + oggi.mese - 1)
            }
        }
        .task(id: "\(periodo)-\(p.totale)-\(p.voci.count)-\(p.daCompletare)") { file = scrivi(p, anno, mese) }
        .alert(t(.notaSpeseLavoro), isPresented: Binding(get: { daPrezzare != nil }, set: { if !$0 { daPrezzare = nil } }), presenting: daPrezzare) { v in
            TextField(t(.prezzoBiglietto), text: $prezzo).keyboardType(.decimalPad)
            Button(t(.salva)) { ambiente.diario.segnaLavoro(id: v.id, lavoro: true, prezzoCentesimi: ViaggiLavoro.shared.centesimi(testo: prezzo)) }
            if v.lavoro {
                Button(t(.rimuovi), role: .destructive) { ambiente.diario.segnaLavoro(id: v.id, lavoro: false, prezzoCentesimi: v.prezzoCentesimi) }
            }
            Button(t(.annulla), role: .cancel) {}
        } message: { v in Text("\(v.da) → \(v.a)") }
    }

    /// Il foglio (CSV) e il PDF, in file temporanei da condividere (Mail, File, Numbers…).
    private func scrivi(_ p: PaginaLavoro, _ anno: Int32, _ mese: Int32) -> [URL] {
        guard !p.viaggi.isEmpty else { return [] }
        let nome = NotaSpese.shared.nomeFile(anno: anno, mese: mese)
        let cartella = FileManager.default.temporaryDirectory
        let csv = cartella.appendingPathComponent(nome)
        let pdf = cartella.appendingPathComponent(nome.replacingOccurrences(of: ".csv", with: ".pdf"))
        do {
            try NotaSpese.shared.csv(viaggi: p.viaggi).write(to: csv, atomically: true, encoding: .utf8)
            try Self.pdf(p).write(to: pdf)
            return [csv, pdf]
        } catch {
            return []
        }
    }

    /// Una tabella su pagine A4, con il totale in fondo.
    private static func pdf(_ p: PaginaLavoro) -> Data {
        let pagina = CGRect(x: 0, y: 0, width: 595, height: 842)
        let colonne: [CGFloat] = [40, 140, 360, 500]
        let testo: [NSAttributedString.Key: Any] = [.font: UIFont.systemFont(ofSize: 10)]
        let forte: [NSAttributedString.Key: Any] = [.font: UIFont.boldSystemFont(ofSize: 10)]
        return UIGraphicsPDFRenderer(bounds: pagina).pdfData { contesto in
            var y: CGFloat = 0
            func scrivi(_ s: String, _ x: CGFloat, _ stile: [NSAttributedString.Key: Any]) { (s as NSString).draw(at: CGPoint(x: x, y: y), withAttributes: stile) }
            func intesta() {
                contesto.beginPage()
                y = 48
                scrivi(t(.pdfTitolo, p.mese), 40, [.font: UIFont.boldSystemFont(ofSize: 16)])
                y += 34
                for (x, k) in zip(colonne, [Chiave.pdfData, .pdfTratta, .pdfTreno, .pdfPrezzo]) { scrivi(t(k), x, forte) }
                y += 18
            }
            intesta()
            for v in p.viaggi {
                if y > pagina.height - 70 { intesta() }
                scrivi(OraRoma.shared.data(epochMs: v.partenzaMs), colonne[0], testo)
                scrivi(String("\(v.da) → \(v.a)".prefix(42)), colonne[1], testo)
                scrivi(v.nomeConOrario, colonne[2], testo)
                scrivi(v.prezzoCentesimi.map { Formati.shared.euro(centesimi: $0.int32Value) } ?? "–", colonne[3], testo)
                y += 16
            }
            y += 8
            scrivi(t(.pdfTotale), colonne[2], forte)
            scrivi(p.totale, colonne[3], forte)
        }
    }
}
