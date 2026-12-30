import Shared
import SwiftUI
import UserNotifications

/// «Viaggi in programma» come nella tavola iOS-Agenda. [testo] non nullo: si sta incollando una conferma.
struct ContenutoAgenda: View {
    let gruppi: [GruppoAgenda]
    var testo: Binding<String>?
    var trovato: String?
    var onImporta: () -> Void = {}
    var onAnnulla: () -> Void = {}
    var onAggiungi: () -> Void = {}
    var onGarantiti: () -> Void = {}
    var onApri: (Int32) -> Void = { _ in }
    var onPromemoria: (String, Int32) -> Void = { _, _ in }
    var onElimina: (String) -> Void = { _ in }

    var body: some View {
        Schermata {
            if let testo { importa(testo) }
            if gruppi.isEmpty, testo == nil {
                Text(t(.agendaVuota)).font(.callout).foregroundStyle(Binario.testo2)
                    .frame(maxWidth: .infinity, alignment: .leading).padding(16).scheda()
            }
            ForEach(Array(gruppi.enumerated()), id: \.offset) { _, g in
                TitoloGruppo(testo: g.giorno)
                if let titolo = g.scioperoTitolo { sciopero(titolo, g.scioperoTesto ?? "") }
                ForEach(g.viaggi, id: \.id) { v in viaggio(v) }
            }
            if testo == nil { PulsantePrimario(testo: t(.agendaImporta), azione: onImporta).padding(.top, 8) }
            Nota(testo: t(.agendaPiede)).padding(.horizontal, 12)
        }
    }

    private func importa(_ testo: Binding<String>) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(t(.agendaIncolla)).font(.subheadline.weight(.semibold)).foregroundStyle(Binario.testo)
            TextField(t(.agendaIncolla), text: testo, axis: .vertical).lineLimit(4...10).font(.callout).textInputAutocapitalization(.never)
                .padding(12).background(Binario.riempimento, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            if testo.wrappedValue.isEmpty { Text(t(.agendaCondividi)).font(.footnote).foregroundStyle(Binario.testo2) }
            if !testo.wrappedValue.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                Text(trovato ?? t(.agendaNonTrovato)).font(.footnote.weight(.semibold)).foregroundStyle(trovato != nil ? Binario.ok : Binario.avviso)
            }
            HStack(spacing: 8) {
                Button(action: onAnnulla) {
                    Text(t(.annulla)).font(.callout.weight(.semibold)).foregroundStyle(Binario.verdeTesto)
                        .frame(maxWidth: .infinity, minHeight: 50).background(Binario.riempimento, in: Capsule())
                }
                .buttonStyle(.plain)
                PulsantePrimario(testo: t(.agendaAggiungi), abilitato: trovato != nil, azione: onAggiungi)
            }
        }
        .padding(16)
        .scheda()
    }

    private func sciopero(_ titolo: String, _ testo: String) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(titolo).font(.subheadline.weight(.bold)).foregroundStyle(Binario.avviso)
            Text(testo).font(.subheadline).foregroundStyle(Binario.testo)
            Button(action: onGarantiti) { Text(t(.agendaGarantiti)).font(.subheadline.weight(.semibold)).underline().frame(minHeight: 30) }
                .buttonStyle(.plain).foregroundStyle(Binario.avviso)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
        .background(Binario.avvisoSfondo, in: RoundedRectangle(cornerRadius: 24, style: .continuous))
    }

    private func viaggio(_ v: RigaAgenda) -> some View {
        Menu {
            if let numero = v.numeroOggi?.int32Value { Button { onApri(numero) } label: { Label(t(.agendaApri), systemImage: "tram") } }
            Section {
                ForEach([30, 60, 120, 0] as [Int32], id: \.self) { m in
                    Button { onPromemoria(v.id, m) } label: {
                        if m == v.minuti { Label(SchedaAgenda.shared.promemoria(minuti: m), systemImage: "checkmark") } else { Text(SchedaAgenda.shared.promemoria(minuti: m)) }
                    }
                }
            }
            Button(role: .destructive) { onElimina(v.id) } label: { Label(t(.agendaElimina), systemImage: "trash") }
        } label: {
            VStack(alignment: .leading, spacing: 4) {
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    Text(v.parte).font(.title2.weight(.bold)).monospacedDigit().foregroundStyle(Binario.testo)
                    Text(v.arriva.isEmpty ? "" : "→ " + v.arriva).font(.callout).monospacedDigit().foregroundStyle(Binario.testo2)
                    Spacer(minLength: 8)
                    Etichetta(testo: v.treno, colore: Binario.ok, sfondo: Binario.tonale)
                }
                if !v.tratta.isEmpty { Text(v.tratta).font(.callout).foregroundStyle(Binario.testo) }
                Text(v.promemoria).font(.footnote).foregroundStyle(Binario.testo2)
            }
            .multilineTextAlignment(.leading)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(16)
            .scheda()
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .combine)
    }
}

struct VistaAgenda: View {
    @EnvironmentObject private var ambiente: Ambiente
    /// «+»: si cerca un treno in Pianifica e lo si aggiunge dal suo dettaglio.
    var onCerca: () -> Void = {}
    @State private var testo: String?
    @State private var treno: Int32?

    var body: some View {
        let ora = adesso()
        let viaggi = ambiente.dati.viaggiInProgrammaDa(stato: ambiente.stato, adessoMs: ora)
        let letto = testo.flatMap { LettoreBiglietto.shared.leggi(testo: $0, adessoMs: ora) }
        ContenutoAgenda(
            gruppi: SchedaAgenda.shared.gruppi(viaggi: viaggi, scioperi: ambiente.scioperi, ricordaScioperi: ambiente.dati.promemoriaScioperi, adessoMs: ora),
            testo: testo == nil ? nil : Binding(get: { testo ?? "" }, set: { testo = $0 }),
            trovato: letto.map { SchedaAgenda.shared.trovato(v: $0) },
            onImporta: { testo = "" }, onAnnulla: { prossimoBiglietto() },
            onAggiungi: {
                guard let letto else { return }
                ambiente.dati.salvaViaggio(viaggio: letto, adessoMs: ora)
                prossimoBiglietto()
            },
            onGarantiti: { Apri.link(Avvisi.shared.TRENI_GARANTITI) },
            onApri: { treno = $0 },
            onPromemoria: { id, minuti in
                if let v = viaggi.first(where: { $0.id == id }) { ambiente.dati.salvaViaggio(viaggio: v.conPromemoria(minuti: minuti), adessoMs: ora) }
            },
            onElimina: { ambiente.dati.togliViaggio(id: $0) }
        )
        .navigationTitle(t(.agendaTitolo))
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button(action: onCerca) { Image(systemName: "plus") }.accessibilityLabel(t(.agendaAggiungiViaggio))
            }
        }
        .navigationDestination(item: $treno) { n in VistaTrenoNumero(numero: n) }
        .task { await ambiente.aggiornaScioperi() }
        .onChange(of: ambiente.testoBiglietto, initial: true) { _, nuovo in
            guard let nuovo else { return }
            // Uno si sta ancora guardando: questo aspetta il suo turno.
            if let testo, !testo.isEmpty, testo != nuovo { DatiWidget.lascia(biglietto: nuovo) } else { testo = nuovo }
            ambiente.testoBiglietto = nil
        }
    }

    /// Finito con un biglietto si passa al prossimo condiviso, se c'è: l'andata e il ritorno arrivano insieme.
    private func prossimoBiglietto() { testo = DatiWidget.prendiBiglietto() }
}

/// I promemoria dei viaggi in programma: notifiche già programmate sull'iPhone, riscritte a ogni cambiamento.
@MainActor
final class GestoreAgenda {
    static let shared = GestoreAgenda()
    private let prefisso = "agenda-"
    private var ultimi: [ViaggioInProgramma]?
    private var compito: Task<Void, Never>?

    func aggiorna(ambiente: Ambiente) {
        let viaggi = ambiente.dati.viaggiInProgramma(adessoMs: adesso())
        guard viaggi != ultimi else { return }
        ultimi = viaggi
        compito?.cancel()
        compito = Task { await programma(viaggi) }
    }

    private func programma(_ viaggi: [ViaggioInProgramma]) async {
        let centro = UNUserNotificationCenter.current()
        let vecchi = await centro.pendingNotificationRequests().map(\.identifier).filter { $0.hasPrefix(prefisso) }
        guard !Task.isCancelled else { return }
        centro.removePendingNotificationRequests(withIdentifiers: vecchi)
        let ora = adesso()
        let conPromemoria = viaggi.compactMap { v in v.promemoriaMs(adessoMs: ora).map { (v, $0.int64Value) } }
        guard !conPromemoria.isEmpty else { return }
        await Permessi.notifiche()
        for (v, quando) in conPromemoria {
            let contenuto = UNMutableNotificationContent()
            contenuto.title = SchedaAgenda.shared.notificaTitolo(v: v)
            contenuto.body = SchedaAgenda.shared.notificaTesto(v: v, ritardo: nil, binario: nil)
            contenuto.sound = Locali.inSilenzio(quando) ? nil : .default
            contenuto.userInfo = [Tocchi.dove: "treno:\(v.numero)"]
            let tra = max(1, Double(quando - ora) / 1000)
            try? await centro.add(UNNotificationRequest(
                identifier: prefisso + v.id, content: contenuto, trigger: UNTimeIntervalNotificationTrigger(timeInterval: tra, repeats: false)
            ))
        }
    }
}
