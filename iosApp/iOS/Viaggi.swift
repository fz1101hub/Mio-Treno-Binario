import Shared
import SwiftUI

/// Funzioni «Il tuo mese in treno» e «Il tuo anno in treno»: dai treni seguiti fino all'arrivo.
struct VistaRiepilogoViaggi: View {
    @EnvironmentObject private var ambiente: Ambiente
    let annuale: Bool
    @State private var periodo: Int

    init(annuale: Bool) {
        self.annuale = annuale
        let oggi = OraRoma.shared.daEpoch(epochMs: adesso())
        _periodo = State(initialValue: annuale ? Int(oggi.anno) : Int(oggi.anno) * 12 + Int(oggi.mese) - 1)
    }

    private var anno: Int { annuale ? periodo : periodo / 12 }
    private var mese: Int { periodo % 12 + 1 }
    private var ultimo: Int {
        let oggi = OraRoma.shared.daEpoch(epochMs: adesso())
        return annuale ? Int(oggi.anno) : Int(oggi.anno) * 12 + Int(oggi.mese) - 1
    }

    var body: some View {
        let r = riepilogo
        List {
            if r.viaggi == 0 {
                Section {
                    Text(t(.statNessunViaggio)).foregroundStyle(.secondary)
                } header: {
                    if !annuale { Text(sottotitolo) }
                }
            } else {
                Section {
                    Numeri(r: r)
                        .listRowInsets(EdgeInsets())
                        .listRowBackground(Color.clear)
                } header: {
                    if !annuale { Text(sottotitolo) }
                }
                Section(t(annuale ? .statPerMese : .statPerSettimana)) {
                    Barre(r: r, annuale: annuale)
                }
                Section(t(.statTreni)) {
                    if let tr = r.piuAffidabile {
                        VoceTreno(titolo: t(.statPiuAffidabile), nome: tr.nome, nota: t(.statVolteInOrario, String(tr.inOrario), String(tr.volte)))
                    }
                    if let tr = r.menoAffidabile {
                        VoceTreno(titolo: t(.statMenoAffidabile), nome: tr.nome, nota: t(.statRitardoMedio, String(tr.ritardoMedio)))
                    }
                    if let tr = r.piuPreso {
                        VoceTreno(titolo: t(.statPiuPreso), nome: tr.nome, nota: t(.statVolte, String(tr.volte)))
                    }
                    if let v = r.ritardoPiuLungo {
                        HStack {
                            VoceTreno(titolo: t(.statRitardoPiuLungo), nome: OraRoma.shared.data(epochMs: v.partenzaMs) + " · " + v.sigla, nota: nil)
                            Spacer()
                            EtichettaRitardo(ritardo: v.ritardo, soppresso: false)
                        }
                    }
                }
            }
            Section {
                EmptyView()
            } footer: {
                Text(t(.statNota))
            }
            if !annuale && !delPeriodo.isEmpty {
                Section(t(.statViaggiElenco)) {
                    ForEach(delPeriodo, id: \.id) { v in
                        HStack {
                            VStack(alignment: .leading, spacing: 2) {
                                Text("\(OraRoma.shared.data(epochMs: v.partenzaMs)) · \(v.nomeConOrario)")
                                Text("\(v.da) → \(v.a)").font(.subheadline).foregroundStyle(.secondary)
                            }
                            Spacer()
                            EtichettaRitardo(ritardo: v.ritardo, soppresso: v.soppresso)
                        }
                        .accessibilityElement(children: .combine)
                    }
                    .onDelete { posizioni in
                        let elenco = delPeriodo
                        for i in posizioni { ambiente.diario.togli(id: elenco[i].id) }
                    }
                }
            }
        }
        .navigationTitle(titolo)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItemGroup(placement: .topBarTrailing) {
                Button { periodo -= 1 } label: { Image(systemName: "chevron.left") }
                    .accessibilityLabel(t(.periodoPrecedente))
                Button { periodo += 1 } label: { Image(systemName: "chevron.right") }
                    .accessibilityLabel(t(.periodoSuccessivo))
                    .disabled(periodo >= ultimo)
            }
        }
    }

    private var riepilogo: RiepilogoViaggi {
        annuale
            ? Statistiche.shared.anno(viaggi: ambiente.viaggi, anno: Int32(anno))
            : Statistiche.shared.mese(viaggi: ambiente.viaggi, anno: Int32(anno), mese: Int32(mese))
    }

    private var delPeriodo: [Viaggio] {
        ambiente.viaggi.filter { v in
            let d = OraRoma.shared.daEpoch(epochMs: v.partenzaMs)
            return Int(d.anno) == anno && (annuale || Int(d.mese) == mese)
        }
    }

    private var titolo: String {
        annuale ? t(.annoInTreno, String(anno)) : t(.meseInTreno, Formati.shared.nomeMese(mese: Int32(mese)))
    }

    private var sottotitolo: String {
        Formati.shared.nomeMese(mese: Int32(mese)).capitalized + " \(anno)"
    }
}

private struct Numeri: View {
    let r: RiepilogoViaggi

    var body: some View {
        let colonne = [GridItem(.flexible(), spacing: 10), GridItem(.flexible(), spacing: 10)]
        LazyVGrid(columns: colonne, spacing: 10) {
            Numero(valore: String(r.viaggi), nome: t(.statViaggi), nota: nil, colore: .primary)
            Numero(
                valore: String(r.inOrario), nome: t(.statInOrario),
                nota: t(.statInOrarioNota, String(r.percentualeInOrario?.int32Value ?? 0)), colore: Binario.ok
            )
            Numero(
                valore: "\(r.minutiPersi)′", nome: t(.statMinutiPersi),
                nota: t(.statMinutiNota, Formati.shared.decimi(valore: r.minutiAViaggioPer10)), colore: Binario.avviso
            )
            Numero(valore: String(r.soppressi), nome: t(.statSoppressi), nota: nil, colore: r.soppressi > 0 ? Binario.errore : .primary)
        }
    }
}

private struct Numero: View {
    let valore: String
    let nome: String
    let nota: String?
    let colore: Color

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(valore).font(.title.weight(.bold)).foregroundStyle(colore)
            Text(nome).font(.subheadline)
            if let nota { Text(nota).font(.caption).foregroundStyle(.secondary) }
        }
        .padding(14)
        .frame(maxWidth: .infinity, minHeight: 96, alignment: .topLeading)
        .background(.background.secondary, in: RoundedRectangle(cornerRadius: 16))
        .accessibilityElement(children: .combine)
    }
}

/// Minuti persi per settimana o per mese, come barre; la peggiore in arancione.
private struct Barre: View {
    let r: RiepilogoViaggi
    let annuale: Bool

    var body: some View {
        let valori = r.perPeriodo.map { Int(truncating: $0) }
        let massimo = max(valori.max() ?? 0, 1)
        let peggiore = r.periodoPeggiore?.intValue
        VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .bottom, spacing: 6) {
                ForEach(Array(valori.enumerated()), id: \.offset) { i, minuti in
                    VStack(spacing: 2) {
                        if !annuale { Text(String(minuti)).font(.caption2) }
                        RoundedRectangle(cornerRadius: 4)
                            .fill(i == peggiore ? Binario.avviso : Binario.verde)
                            .frame(height: max(CGFloat(70 * minuti / massimo), 2))
                        Text(etichetta(i)).font(.caption2).lineLimit(1).minimumScaleFactor(0.7)
                    }
                    .frame(maxWidth: .infinity)
                }
            }
            .frame(height: 110, alignment: .bottom)
            .accessibilityHidden(true)
            if let i = peggiore {
                Text(frase(i, minuti: valori[i]))
            }
        }
        .padding(.vertical, 4)
    }

    private func etichetta(_ i: Int) -> String {
        if annuale { return String(Formati.shared.nomeMese(mese: Int32(i + 1)).prefix(1)).uppercased() }
        return r.etichette[i]
    }

    private func frase(_ i: Int, minuti: Int) -> String {
        annuale
            ? t(.statMesePeggiore, Formati.shared.nomeMese(mese: Int32(i + 1)), String(minuti))
            : t(.statSettimanaPeggiore, r.etichette[i], String(minuti))
    }
}

private struct VoceTreno: View {
    let titolo: String
    let nome: String
    let nota: String?

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(titolo).font(.caption).foregroundStyle(.secondary)
            Text(nome).font(.headline)
            if let nota { Text(nota).font(.subheadline) }
        }
        .accessibilityElement(children: .combine)
    }
}

/// Funzione «Viaggi di lavoro»: si segnano i viaggi del mese e si esportano in un file CSV.
struct VistaViaggiLavoro: View {
    @EnvironmentObject private var ambiente: Ambiente
    @State private var periodo: Int
    @State private var daPrezzare: Viaggio?
    @State private var prezzo = ""

    init() {
        let oggi = OraRoma.shared.daEpoch(epochMs: adesso())
        _periodo = State(initialValue: Int(oggi.anno) * 12 + Int(oggi.mese) - 1)
    }

    private var anno: Int { periodo / 12 }
    private var mese: Int { periodo % 12 + 1 }
    private var ultimo: Int {
        let oggi = OraRoma.shared.daEpoch(epochMs: adesso())
        return Int(oggi.anno) * 12 + Int(oggi.mese) - 1
    }

    var body: some View {
        let lavoro = NotaSpese.shared.delMese(viaggi: ambiente.viaggi, anno: Int32(anno), mese: Int32(mese))
        List {
            Section {
                Text(t(.notaSpeseRiassunto, String(lavoro.count), Formati.shared.euro(centesimi: NotaSpese.shared.totale(viaggi: lavoro))))
                    .font(.headline)
                if !lavoro.isEmpty, let file = fileCsv(lavoro) {
                    ShareLink(item: file) {
                        Label(t(.notaSpeseEsporta), systemImage: "square.and.arrow.up")
                    }
                }
            } header: {
                Text(Formati.shared.nomeMese(mese: Int32(mese)).capitalized + " \(anno)")
            } footer: {
                Text(t(.notaSpeseNota))
            }
            Section {
                if delMese.isEmpty {
                    Text(t(.statNessunViaggio)).foregroundStyle(.secondary)
                }
                ForEach(delMese, id: \.id) { v in
                    Button {
                        if v.lavoro {
                            ambiente.diario.segnaLavoro(id: v.id, lavoro: false, prezzoCentesimi: v.prezzoCentesimi)
                        } else {
                            prezzo = ""
                            daPrezzare = v
                        }
                    } label: {
                        HStack {
                            VStack(alignment: .leading, spacing: 2) {
                                Text("\(OraRoma.shared.data(epochMs: v.partenzaMs)) · \(v.nomeConOrario)")
                                    .foregroundStyle(.primary)
                                Text("\(v.da) → \(v.a)" + (v.prezzoCentesimi.map { " · " + Formati.shared.euro(centesimi: $0.int32Value) } ?? ""))
                                    .font(.subheadline).foregroundStyle(.secondary)
                            }
                            Spacer()
                            Image(systemName: v.lavoro ? "briefcase.fill" : "briefcase")
                                .foregroundStyle(v.lavoro ? Binario.verde : Color.secondary)
                        }
                    }
                    .accessibilityAddTraits(v.lavoro ? .isSelected : [])
                    .accessibilityHint(t(.notaSpeseLavoro))
                }
            }
        }
        .navigationTitle(t(.funzioneNotaSpese))
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItemGroup(placement: .topBarTrailing) {
                Button { periodo -= 1 } label: { Image(systemName: "chevron.left") }
                    .accessibilityLabel(t(.periodoPrecedente))
                Button { periodo += 1 } label: { Image(systemName: "chevron.right") }
                    .accessibilityLabel(t(.periodoSuccessivo))
                    .disabled(periodo >= ultimo)
            }
        }
        .alert(t(.notaSpeseLavoro), isPresented: prezzoAperto) {
            TextField(t(.prezzoBiglietto), text: $prezzo)
                .keyboardType(.decimalPad)
            Button(t(.annulla), role: .cancel) { daPrezzare = nil }
            Button(t(.salva)) {
                if let v = daPrezzare {
                    ambiente.diario.segnaLavoro(id: v.id, lavoro: true, prezzoCentesimi: centesimi(prezzo))
                }
                daPrezzare = nil
            }
        }
    }

    private var delMese: [Viaggio] {
        ambiente.viaggi.filter { v in
            let d = OraRoma.shared.daEpoch(epochMs: v.partenzaMs)
            return Int(d.anno) == anno && Int(d.mese) == mese
        }
    }

    private var prezzoAperto: Binding<Bool> {
        Binding(get: { daPrezzare != nil }, set: { if !$0 { daPrezzare = nil } })
    }

    /// Scrive il CSV in un file temporaneo da condividere (Mail, File, Excel…).
    private func fileCsv(_ viaggi: [Viaggio]) -> URL? {
        let url = FileManager.default.temporaryDirectory
            .appendingPathComponent(NotaSpese.shared.nomeFile(anno: Int32(anno), mese: Int32(mese)))
        do {
            try NotaSpese.shared.csv(viaggi: viaggi).write(to: url, atomically: true, encoding: .utf8)
            return url
        } catch {
            return nil
        }
    }

    private func centesimi(_ testo: String) -> KotlinInt? {
        let pulito = testo.trimmingCharacters(in: .whitespaces).replacingOccurrences(of: ",", with: ".")
        guard let valore = Double(pulito), valore > 0 else { return nil }
        return KotlinInt(int: Int32((valore * 100).rounded()))
    }
}
