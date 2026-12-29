import Shared
import SwiftUI

/// «Piano B» come nella tavola iOS-PianoB. Senza pagina: ancora in arrivo, o il treno è tornato regolare.
struct ContenutoPianoB: View {
    let p: PaginaPianoB?
    var scelta: String?
    var caricamento = false
    var errore = false
    var segui: String?
    var onScegli: (String) -> Void = { _ in }
    var onSegui: () -> Void = {}
    var onMappe: () -> Void = {}
    var onRiepilogo: () -> Void = {}
    var onRiprova: () -> Void = {}

    var body: some View {
        Schermata(spazio: 8) {
            if let p {
                problema(p)
                TitoloGruppo(testo: p.verso)
                if p.opzioni.isEmpty {
                    Text(t(.pianoNessuna)).font(.callout).foregroundStyle(Binario.testo2)
                        .frame(maxWidth: .infinity, alignment: .leading).padding(16).scheda()
                } else {
                    GruppoRighe {
                        ForEach(p.opzioni, id: \.chiave) { o in
                            Button { onScegli(o.chiave) } label: { riga(o, o.chiave == scelta) }.buttonStyle(.plain)
                        }
                    }
                    if let nota = p.nota { Text(nota).font(.subheadline).foregroundStyle(Binario.testo).padding(.horizontal, 12).frame(maxWidth: .infinity, alignment: .leading) }
                    if let segui { PulsantePrimario(testo: segui, azione: onSegui).padding(.top, 8) }
                }
                if !p.diritti.isEmpty { diritti(p.diritti) }
                GruppoRighe {
                    Button(action: onMappe) { RigaMenu(titolo: t(.pianoMappe), sotto: t(.pianoMappeNota), esterno: true) }.buttonStyle(.plain)
                }
                HStack(spacing: 8) {
                    ShareLink(item: p.messaggio) { testoPulsante(t(.pianoAvvisa)) }.buttonStyle(.plain)
                    Button(action: onRiepilogo) { testoPulsante(t(.pianoRiepilogo)) }.buttonStyle(.plain)
                }
                Nota(testo: t(.pianoPiede)).padding(.horizontal, 12).padding(.top, 6)
            } else {
                StatoVuoto(caso: errore ? .errore(onRiprova) : caricamento ? .attesa : .testo(t(.pianoRegolare)))
            }
        }
    }

    /// «I tuoi diritti»: rimborso, un altro treno, indennizzo, e a chi chiedere.
    @ViewBuilder
    private func diritti(_ righe: [String]) -> some View {
        TitoloGruppo(testo: t(.dirittiTitolo))
        VStack(alignment: .leading, spacing: 10) {
            ForEach(Array(righe.enumerated()), id: \.offset) { i, r in
                Label { Text(r).font(.subheadline).foregroundStyle(Binario.testo) } icon: {
                    Image(systemName: i == righe.count - 1 ? "info.circle" : "checkmark.circle.fill").foregroundStyle(Binario.verdeTesto)
                }
            }
            Text(t(.indennizzoRegola)).font(.footnote).foregroundStyle(Binario.testo2)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
        .scheda()
    }

    private func problema(_ p: PaginaPianoB) -> some View {
        HStack(spacing: 12) {
            Image(systemName: p.soppresso ? "xmark" : "clock").font(.callout.weight(.bold)).foregroundStyle(Binario.erroreSfondo)
                .inScatola().frame(width: 36, height: 36).background(Binario.errore, in: Circle()).accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 2) {
                Text(p.titolo).font(.body.weight(.bold)).foregroundStyle(Binario.errore)
                Text(p.sotto).font(.footnote).foregroundStyle(Binario.testo3)
            }
            Spacer(minLength: 0)
        }
        .padding(16)
        .background(Binario.erroreSfondo, in: RoundedRectangle(cornerRadius: 24, style: .continuous))
        .accessibilityElement(children: .combine)
    }

    private func riga(_ o: OpzionePianoB, _ sua: Bool) -> some View {
        HStack(spacing: 10) {
            VStack(alignment: .leading, spacing: 4) {
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    Text(o.orari).font(.title3.weight(.semibold)).monospacedDigit().foregroundStyle(Binario.testo)
                    Text(o.sulPrevisto).font(.footnote).foregroundStyle(Binario.avviso)
                }
                Text(o.mezzo).font(.subheadline).foregroundStyle(Binario.testo)
                if let valido = o.valido {
                    Etichetta(testo: valido, colore: o.vale ? Binario.ok : Binario.avviso, sfondo: o.vale ? Binario.okSfondo : Binario.avvisoSfondo)
                }
            }
            .multilineTextAlignment(.leading)
            .frame(maxWidth: .infinity, alignment: .leading)
            if sua { Image(systemName: "checkmark").font(.body.weight(.semibold)).foregroundStyle(Binario.verdeTesto) }
        }
        .padding(.horizontal, 16).padding(.vertical, 12)
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(sua ? [.isButton, .isSelected] : .isButton)
    }

    private func testoPulsante(_ testo: String) -> some View {
        Text(testo).font(.callout.weight(.semibold)).lineLimit(1).minimumScaleFactor(0.75).foregroundStyle(Binario.verdeTesto)
            .padding(.horizontal, 10)
            .frame(maxWidth: .infinity, minHeight: 50)
            .vetro(in: Capsule())
    }
}

/// Il Piano B collegato ai dati: per una tratta salvata, o per il treno che seguivi (dalla notifica).
struct VistaPianoB: View {
    @EnvironmentObject private var ambiente: Ambiente
    let tratta: Tratta
    var numero: Int32?
    @State private var treni: [ProssimoTreno]?
    /// La stessa tratta con metro e bus, se «Porta a porta» è accesa.
    @State private var inCitta: [Soluzione] = []
    @State private var errore = false
    @State private var giro = 0
    @State private var scelta: String?
    @State private var richiesta: RichiestaSegui?
    @State private var riepilogo: Int32?
    @State private var messaggio: String?

    var body: some View {
        let p = treni.flatMap { SchedaPianoB.shared.pagina(treni: $0, tratta: tratta, dati: ambiente.dati, adessoMs: adesso(), inCitta: inCitta) }
        let chiave = scelta ?? p?.opzioni.first?.chiave
        let alternativa = treni?.first { SchedeRisultatiKt.chiaveSoluzione(s: $0.soluzione) == chiave }
        // Metro e bus non si seguono: il percorso si apre nelle mappe, come nella tavola.
        let conMezzi = p?.opzioni.first { $0.chiave == chiave }?.inCitta == true
        ContenutoPianoB(
            p: p, scelta: chiave, caricamento: treni == nil, errore: errore,
            segui: conMezzi ? t(.pianoMappeNota) : alternativa?.soluzione.tratte.first.map { t(.seguiIlTreno, "\($0.categoria) \($0.numero.map { String($0.intValue) } ?? "")") },
            onScegli: { scelta = $0 },
            onSegui: {
                if conMezzi { Apri.percorso(da: tratta.da.nomeBello, a: tratta.a.nomeBello) } else if let alternativa { Task { await segui(alternativa) } }
            },
            onMappe: { Apri.percorso(da: tratta.da.nomeBello, a: tratta.a.nomeBello) },
            onRiepilogo: { riepilogo = numero ?? treni?.first?.soluzione.tratte.first?.numero?.int32Value },
            onRiprova: { giro += 1 }
        )
        .navigationTitle(t(.pianoTitolo))
        .navigationBarTitleDisplayMode(.inline)
        .navigationDestination(item: $riepilogo) { n in VistaRiepilogoRitardo(numero: n) }
        .sheet(item: $richiesta) { r in FoglioSegui(richiesta: r) }
        .refreshable { await carica() }
        .avvisino($messaggio)
        .task(id: giro) { await carica() }
    }

    private func carica() async {
        errore = false
        do {
            let trovati = try await SchedaPianoB.shared.carica(
                leFrecce: ambiente.leFrecce, viaggiaTreno: ambiente.viaggiaTreno, tratta: tratta, numero: numero.map { KotlinInt(int: $0) }
            )
            treni = trovati
            inCitta = (try? await SchedaPianoB.shared.inCitta(treni: trovati, tratta: tratta, dati: ambiente.dati, adessoMs: adesso())) ?? []
        } catch {
            if !Task.isCancelled { errore = treni == nil }
        }
    }

    private func segui(_ treno: ProssimoTreno) async {
        guard let tappa = treno.soluzione.tratte.first else { return }
        do {
            guard let a = try await ambiente.viaggiaTreno.andamentoDellaTappa(tappa: tappa) else {
                messaggio = t(.trenoOggiNo)
                return
            }
            richiesta = Mattino.shared.richiesta(t: treno, tratta: tratta, a: a)
        } catch {
            messaggio = t(.erroreRete)
        }
    }
}

/// L'invito nelle Partenze e in «In viaggio»: «Regionale 3214 soppresso · Vedi il Piano B».
struct InvitoPianoB: View {
    let testo: String
    let azione: () -> Void

    var body: some View {
        Button(action: azione) {
            HStack(spacing: 12) {
                Image(systemName: "exclamationmark.triangle.fill").font(.body).foregroundStyle(Binario.avviso).accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 2) {
                    Text(testo).font(.callout.weight(.semibold)).foregroundStyle(Binario.avviso)
                    Text(t(.pianoApri)).font(.footnote.weight(.medium)).foregroundStyle(Binario.testo)
                }
                .multilineTextAlignment(.leading)
                .frame(maxWidth: .infinity, alignment: .leading)
                Freccia()
            }
            .padding(16)
            .background(Binario.avvisoSfondo, in: RoundedRectangle(cornerRadius: 24, style: .continuous))
        }
        .buttonStyle(.plain)
    }
}
