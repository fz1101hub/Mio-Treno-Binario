import Shared
import SwiftUI

/// «Treni preferiti» come nella tavola iOS-Preferiti, senza rete.
struct ContenutoPreferiti: View {
    let aggiornato: String
    let treni: [SchedaPreferito]
    var onTreno: (Int32) -> Void = { _ in }
    var onTogli: (Int32) -> Void = { _ in }
    /// «Il treno di sempre»: la scelta, i treni che si possono guardare e che cosa fare quando cambia.
    var sempre = SceltaSempre.companion.da(testo: nil)
    var righeSempre: [RigaSempre] = []
    var onSempre: (SceltaSempre) -> Void = { _ in }

    var body: some View {
        Schermata(spazio: 10) {
            Nota(testo: aggiornato).padding(.horizontal, 12)
            if treni.isEmpty {
                StatoVuoto(caso: .testo(t(.nessunTrenoPreferito)))
            } else {
                GruppoRighe {
                    ForEach(treni, id: \.numero) { s in
                        Button { onTreno(s.numero) } label: { riga(s) }
                            .buttonStyle(.plain)
                            .contextMenu { Button(role: .destructive) { onTogli(s.numero) } label: { Label(t(.togliPreferiti), systemImage: "heart.slash") } }
                    }
                }
            }
            Nota(testo: t(.puoiSalvarneIphone)).padding(.horizontal, 12)
            if !righeSempre.isEmpty { sezioneSempre }
        }
    }

    /// Un interruttore per treno e, se ce n'è uno acceso, i giorni.
    @ViewBuilder
    private var sezioneSempre: some View {
        let acceso = righeSempre.contains { $0.acceso }
        TitoloGruppo(testo: t(.sempreTitolo))
        GruppoRighe {
            ForEach(righeSempre, id: \.numero) { r in
                RigaInterruttore(titolo: r.titolo, sotto: r.sotto, acceso: Binding(get: { r.acceso }, set: { onSempre(sempre.conTreno(numero: r.numero, acceso: $0)) }))
            }
            if acceso {
                VStack(alignment: .leading, spacing: 8) {
                    Text(t(.svegliaGiorni)).font(.footnote).foregroundStyle(Binario.testo2)
                    SceltaGiorni(scelti: { sempre.giorno(n: $0) }, sfondo: Binario.riempimento) { onSempre(sempre.commutaGiorno(giorno: $0)) }
                }
                .padding(.horizontal, 16).padding(.vertical, 12)
            }
        }
        if acceso { RiquadroNotificheSpente() }
        Nota(testo: t(.sempreNotaIphone)).padding(.horizontal, 12)
    }

    private func riga(_ s: SchedaPreferito) -> some View {
        HStack(alignment: .center, spacing: 12) {
            VStack(alignment: .leading, spacing: 2) {
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    Text(s.ora).font(.title3.weight(.bold)).monospacedDigit().foregroundStyle(Binario.testo).strikethrough(s.stato == .soppresso)
                    Text(s.treno).font(.subheadline).foregroundStyle(Binario.testo2)
                }
                if !s.tratta.isEmpty { Text(s.tratta).font(.subheadline).foregroundStyle(Binario.testo) }
                if let b = s.binario {
                    if let prima = s.binarioPrima {
                        Text(t(.binarioCambiatoEra, b, prima)).font(.footnote).foregroundStyle(Binario.avviso)
                    } else {
                        Text(s.statoBinario == .confermato ? "\(t(.binarioParola)) \(b)" : t(.binarioPrevistoFrase, b))
                            .font(.footnote).foregroundStyle(Binario.testo2)
                    }
                }
                if let nota = s.nota { Text(nota).font(.footnote).foregroundStyle(s.stato == .soppresso ? Binario.errore : Binario.testo2) }
            }
            .multilineTextAlignment(.leading)
            .frame(maxWidth: .infinity, alignment: .leading)
            VStack(alignment: .trailing, spacing: 2) {
                stato(s)
                if let sotto = s.sotto { Text(sotto).font(.footnote).foregroundStyle(Binario.testo2) }
            }
        }
        .padding(.horizontal, 16).padding(.vertical, 12)
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }

    @ViewBuilder
    private func stato(_ s: SchedaPreferito) -> some View {
        switch s.stato {
        case .ritardo:
            let tono = Tono.ritardo(s.ritardo)
            Text(TestoRitardo.shared.numero(minuti: s.ritardo)).font(.title3.weight(.bold)).foregroundStyle(tono.colore)
        case .partito: Text(t(.partitoFrase)).font(.callout.weight(.semibold)).foregroundStyle(Binario.verdeTesto)
        case .soppresso: Text(t(.soppresso)).font(.callout.weight(.semibold)).foregroundStyle(Binario.errore)
        case .nonCircola: Text(t(.nonCircolaFrase)).font(.callout.weight(.semibold)).foregroundStyle(Binario.testo2)
        default: Text("–").font(.callout.weight(.semibold)).foregroundStyle(Binario.testo2)
        }
    }
}

struct VistaPreferiti: View {
    @EnvironmentObject private var ambiente: Ambiente
    let onAggiungi: () -> Void
    @State private var andamenti: [Int32: Andamento?] = [:]
    @State private var quando = adesso()
    @State private var aperto: Int32?
    @State private var sempre = GestoreSempre.shared.scelta

    var body: some View {
        let preferiti = ambiente.dati.treniPreferitiDa(stato: ambiente.stato)
        ContenutoPreferiti(
            aggiornato: t(.treniPreferitiAggiornati, String(preferiti.count), oraMinuti(quando)),
            treni: preferiti.map { x in
                guard let a = andamenti[x.numero] else { return SchedaPreferitiKt.schedaPreferitoInAttesa(t: x) }
                return SchedaPreferitiKt.schedaPreferito(t: x, andamento: a)
            },
            onTreno: { aperto = $0 },
            onTogli: { ambiente.dati.togliTrenoPreferito(numero: $0) },
            sempre: sempre, righeSempre: TrenoDiSempre.shared.righe(preferiti: preferiti, scelta: sempre),
            onSempre: { nuova in
                // Il permesso delle notifiche si chiede quando si accende un treno.
                if nuova.treni.count > sempre.treni.count { GestoreSempre.shared.chiediNotifiche() }
                withAnimation(.snappy) { sempre = nuova }
                GestoreSempre.shared.scelta = nuova
                GestoreSempre.shared.aggiorna(ambiente: ambiente)
            }
        )
        .navigationTitle(t(.treniPreferiti))
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button(action: onAggiungi) { Image(systemName: "plus") }.accessibilityLabel(t(.aggiungiTreno))
            }
        }
        .navigationDestination(item: $aperto) { n in VistaTrenoNumero(numero: n) }
        .refreshable { await carica(preferiti) }
        .mentreSiVede(preferiti.map { String($0.numero) }.joined(separator: ","), ogni: 60) { await carica(preferiti) }
    }

    private func carica(_ treni: [TrenoPreferito]) async {
        for x in treni {
            guard !Task.isCancelled else { return }
            do {
                andamenti[x.numero] = .some(try await Preferiti.shared.andamento(viaggiaTreno: ambiente.viaggiaTreno, t: x))
            } catch {
                // Senza risposta resta quello di prima; se non c'è, «non si sa»: «non circola» lo dice solo la fonte.
            }
        }
        quando = adesso()
    }
}
