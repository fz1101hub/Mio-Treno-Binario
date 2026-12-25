import Photos
import Shared
import SwiftUI

// MARK: - Indennizzo

/// «Indennizzo» come nella tavola iOS-Indennizzo.
struct ContenutoIndennizzo: View {
    let p: PaginaIndennizzo
    /// «Te lo ricordo alle 20:00.»
    var ricordato: String?
    var onChiedi: () -> Void = {}
    var onRicorda: () -> Void = {}

    var body: some View {
        Schermata(spazio: 10) {
            if let treno = p.treno { scheda(treno) }
            if let titolo = p.titolo {
                VStack(alignment: .leading, spacing: 3) {
                    Text(titolo).font(.title3.weight(.bold))
                    if let condizione = p.condizione { Text(condizione).font(.subheadline) }
                }
                .foregroundStyle(Binario.ok)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(16)
                .background(Binario.okSfondo, in: RoundedRectangle(cornerRadius: 24, style: .continuous))
                .accessibilityElement(children: .combine)
            } else {
                Text(t(.indennizzoNessuno)).font(.callout).foregroundStyle(Binario.testo2)
                    .frame(maxWidth: .infinity, alignment: .leading).padding(16).scheda()
            }
            TitoloGruppo(testo: t(.indennizzoQuanto))
            GruppoRighe {
                ForEach(Array(p.fasce.enumerated()), id: \.offset) { _, f in
                    HStack(alignment: .firstTextBaseline, spacing: 12) {
                        Text(f.minuti).font(.subheadline.weight(.semibold)).frame(width: 96, alignment: .leading)
                        Text(f.testo).font(f.tua ? .subheadline.weight(.semibold) : .subheadline).frame(maxWidth: .infinity, alignment: .leading)
                    }
                    .foregroundStyle(f.tua ? Binario.ok : Binario.testo)
                    .padding(.horizontal, 16).padding(.vertical, 12)
                    .background { if f.tua { Rectangle().fill(Binario.tonale) } }
                    .accessibilityElement(children: .combine)
                }
            }
            Nota(testo: t(.indennizzoRegola) + " " + t(.indennizzoNota)).padding(.horizontal, 12)
            Button(action: onChiedi) {
                HStack(spacing: 10) {
                    Text(p.pulsante)
                    Image(systemName: "arrow.up.right").font(.footnote.weight(.bold)).accessibilityHidden(true)
                }
                .font(.body.weight(.semibold)).foregroundStyle(.white)
                .multilineTextAlignment(.center)
                .frame(maxWidth: .infinity, minHeight: 52)
                .background(Binario.verde, in: Capsule())
                .shadow(color: Binario.verde.opacity(0.22), radius: 10, y: 6)
            }
            .buttonStyle(.plain)
            .padding(.top, 6)
            if p.titolo != nil {
                if let ricordato {
                    Text(ricordato).font(.subheadline).foregroundStyle(Binario.ok).frame(maxWidth: .infinity, minHeight: 44)
                } else {
                    Button(action: onRicorda) {
                        Text(t(.indennizzoRicorda)).font(.body.weight(.medium)).foregroundStyle(Binario.verdeTesto).frame(maxWidth: .infinity, minHeight: 44)
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }

    private func scheda(_ x: TrenoInRitardo) -> some View {
        HStack(alignment: .center, spacing: 12) {
            VStack(alignment: .leading, spacing: 2) {
                Text(x.quando).font(.footnote).foregroundStyle(Binario.testo2)
                Text(x.treno).font(.body.weight(.bold)).foregroundStyle(Binario.testo)
                Text(x.tratta).font(.subheadline).foregroundStyle(Binario.testo)
                if let arrivato = x.arrivato {
                    HStack(spacing: 5) {
                        Text(t(.indennizzoArrivatoAlle)).foregroundStyle(Binario.testo2)
                        Text(arrivato).fontWeight(.bold).foregroundStyle(Binario.testo)
                        if let previsto = x.previsto { Text(previsto).strikethrough().foregroundStyle(Binario.testo2) }
                    }
                    .font(.subheadline)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            VStack(spacing: 2) {
                Text(t(.voceRitardo).uppercased()).font(.caption2.weight(.bold))
                Text(x.ritardo).font(.title.weight(.bold)).lineLimit(1).minimumScaleFactor(0.6)
                Text(t(.ritardoAllArrivo)).font(.caption)
            }
            .foregroundStyle(Binario.errore)
            .padding(10)
            .frame(minWidth: 88)
            .background(Binario.erroreSfondo, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        }
        .padding(16)
        .scheda()
        .accessibilityElement(children: .combine)
    }
}

/// L'indennizzo dell'ultimo viaggio in ritardo, o del treno aperto nell'app; senza, la regola.
struct VistaIndennizzo: View {
    @EnvironmentObject private var ambiente: Ambiente
    var andamento: Andamento?
    @State private var ricordato: String?

    var body: some View {
        let ora = adesso()
        let p = andamento.flatMap { Ritardi.shared.indennizzo(a: $0, adessoMs: ora) }
            ?? Ritardi.shared.indennizzo(viaggi: ambiente.viaggi, adessoMs: ora, giorni: 90) ?? Ritardi.shared.regola()
        ContenutoIndennizzo(
            p: p, ricordato: ricordato,
            onChiedi: { Apri.link(p.link) },
            onRicorda: {
                Task { await ricorda(p) }
            }
        )
        .navigationTitle(t(.indennizzoTitolo))
        .navigationBarTitleDisplayMode(.inline)
    }

    /// Una notifica alle 20, o la mattina dopo se le 20 sono passate.
    private func ricorda(_ p: PaginaIndennizzo) async {
        let quando = Ritardi.shared.quandoRicordare(adessoMs: adesso())
        await Promemoria.imposta(
            "indennizzo", acceso: true, quandoMs: quando.quandoMs, titolo: t(.indennizzoPromemoria, p.treno?.treno ?? ""), testo: p.promemoria, apri: "indennizzo"
        )
        let permesso = await UNUserNotificationCenter.current().notificationSettings().authorizationStatus
        ricordato = permesso == .denied ? t(.notificheSpente) : quando.testo
    }
}

// MARK: - Riepilogo del ritardo

/// La scheda da mostrare al lavoro o a scuola; [larga] per l'immagine da condividere.
struct SchedaRiepilogoRitardo: View {
    let r: RiepilogoRitardo

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            VStack(alignment: .leading, spacing: 3) {
                Text(t(.ritardoEtichetta).uppercased()).font(.caption.weight(.bold)).kerning(0.8).foregroundStyle(Binario.scuroTesto2)
                Text(r.treno).font(.title2.weight(.bold)).foregroundStyle(.white)
                Text(r.giorno).font(.subheadline).foregroundStyle(Binario.scuroTesto2)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(20)
            .background(Binario.scuro)
            VStack(alignment: .leading, spacing: 10) {
                riga(t(.ritardoPartenza), r.partenza)
                riga(t(.ritardoPrevisto), r.previsto)
                if let reale = r.reale { riga(t(.ritardoReale), reale, forte: true) }
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    Text(r.ritardo).font(.largeTitle.weight(.bold)).lineLimit(1).minimumScaleFactor(0.6)
                    if !r.soppresso { Text(t(.ritardoAllArrivo)).font(.subheadline) }
                    Spacer(minLength: 0)
                }
                .foregroundStyle(Binario.errore)
                .padding(.horizontal, 18).padding(.vertical, 10)
                .background(Binario.erroreSfondo, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                .padding(.vertical, 4)
                Text(r.fonte).font(.caption).foregroundStyle(Binario.testo2).fixedSize(horizontal: false, vertical: true)
            }
            .padding(20)
        }
        .background(Binario.scheda)
        .clipShape(RoundedRectangle(cornerRadius: 24, style: .continuous))
        .accessibilityElement(children: .combine)
    }

    private func riga(_ nome: String, _ valore: String, forte: Bool = false) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 12) {
            Text(nome).foregroundStyle(Binario.testo2)
            Spacer(minLength: 0)
            Text(valore).fontWeight(forte ? .bold : .regular).foregroundStyle(Binario.testo).multilineTextAlignment(.trailing)
        }
        .font(.callout)
    }
}

/// «Riepilogo del ritardo» come nella tavola iOS-RiepilogoRitardo.
struct ContenutoRiepilogoRitardo: View {
    let r: RiepilogoRitardo?
    var caricamento = false
    var errore = false
    var immagine: Image?
    var onSalva: () -> Void = {}
    var onRimborsi: () -> Void = {}
    var onRiprova: () -> Void = {}

    var body: some View {
        Schermata(spazio: 10) {
            Nota(testo: t(.ritardoIntro)).padding(.horizontal, 12)
            if let r {
                SchedaRiepilogoRitardo(r: r).shadow(color: .black.opacity(0.08), radius: 12, y: 6)
                HStack(spacing: 10) {
                    if let immagine {
                        ShareLink(item: immagine, message: Text(r.testo), preview: SharePreview(r.treno, image: immagine)) { condividi }.buttonStyle(.plain)
                    } else {
                        ShareLink(item: r.testo) { condividi }.buttonStyle(.plain)
                    }
                    Button(action: onSalva) {
                        Text(t(.ritardoSalvaInFoto)).font(.callout.weight(.semibold)).lineLimit(1).minimumScaleFactor(0.75).foregroundStyle(Binario.verdeTesto)
                            .padding(.horizontal, 10).frame(maxWidth: .infinity, minHeight: 52).vetro(in: Capsule())
                    }
                    .buttonStyle(.plain)
                }
            } else {
                StatoVuoto(caso: caricamento ? .attesa : errore ? .errore(onRiprova) : .testo(t(.ritardoNonAncora)))
            }
            GruppoRighe {
                Button(action: onRimborsi) { RigaMenu(titolo: t(.ritardoRimborsi), sotto: t(.ritardoRimborsiNota)) }.buttonStyle(.plain)
            }
        }
    }

    private var condividi: some View {
        Text(t(.condividi)).font(.callout.weight(.semibold)).foregroundStyle(.white)
            .frame(maxWidth: .infinity, minHeight: 52).background(Binario.verde, in: Capsule())
            .shadow(color: Binario.verde.opacity(0.22), radius: 10, y: 6)
    }
}

/// Il riepilogo di un viaggio del diario, o del treno di oggi con quel numero.
struct VistaRiepilogoRitardo: View {
    @EnvironmentObject private var ambiente: Ambiente
    var viaggio: String?
    var numero: Int32?
    /// La corsa già aperta: fra due treni con lo stesso numero, proprio quella.
    var andamento: Andamento?
    @State private var r: RiepilogoRitardo?
    @State private var caricamento = true
    @State private var errore = false
    @State private var immagine: UIImage?
    @State private var messaggio: String?
    @State private var rimborsi = false

    var body: some View {
        ContenutoRiepilogoRitardo(
            r: r, caricamento: caricamento, errore: errore, immagine: immagine.map { Image(uiImage: $0) },
            onSalva: { Task { await salva() } },
            onRimborsi: { rimborsi = true },
            onRiprova: { Task { await carica(); if let r { immagine = disegna(r) } } }
        )
        .navigationTitle(t(.ritardoTitolo))
        .navigationBarTitleDisplayMode(.inline)
        .navigationDestination(isPresented: $rimborsi) { VistaIndennizzo() }
        .avvisino($messaggio)
        .task {
            await carica()
            if let r { immagine = disegna(r) }
        }
    }

    private func carica() async {
        defer { caricamento = false }
        if let viaggio, let v = ambiente.viaggi.first(where: { $0.id == viaggio }) {
            r = Ritardi.shared.riepilogo(v: v)
            if r != nil { return }
        }
        guard let numero else { return }
        errore = false
        let trovato: Andamento?
        if let andamento {
            trovato = andamento
        } else {
            do {
                trovato = try await ambiente.viaggiaTreno.andamentoDiOggi(numero: numero)
            } catch {
                errore = !Task.isCancelled
                return
            }
        }
        guard let a = trovato else { return }
        let seguito = ambiente.dati.trenoSeguito(adessoMs: adesso()).flatMap { $0.numero == numero ? $0 : nil }
        r = Ritardi.shared.riepilogo(a: a, sali: seguito?.sali, scendi: seguito?.scendi)
    }

    /// L'immagine è sempre in chiaro: si legge anche stampata.
    private func disegna(_ r: RiepilogoRitardo) -> UIImage? {
        let disegno = ImageRenderer(content: SchedaRiepilogoRitardo(r: r).frame(width: 360).padding(16).background(Color.white).environment(\.colorScheme, .light))
        disegno.scale = 3
        return disegno.uiImage
    }

    private func salva() async {
        guard let immagine else { return }
        let stato = await PHPhotoLibrary.requestAuthorization(for: .addOnly)
        guard stato == .authorized || stato == .limited else {
            messaggio = t(.fotoNegate)
            return
        }
        messaggio = t(await Self.scrivi(immagine) ? .ritardoSalvata : .fileNonSalvato)
    }

    private nonisolated static func scrivi(_ immagine: UIImage) async -> Bool {
        do {
            try await PHPhotoLibrary.shared().performChanges { PHAssetChangeRequest.creationRequestForAsset(from: immagine) }
            return true
        } catch {
            return false
        }
    }
}
