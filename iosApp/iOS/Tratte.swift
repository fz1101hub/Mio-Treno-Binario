import Shared
import SwiftUI

/// Funzione «Calendario»: per gli appuntamenti in altre città, il treno da prendere dalla stazione di casa.
struct SchedaCalendario: View {
    @EnvironmentObject private var ambiente: Ambiente
    let casa: Stazione?
    @State private var permesso = LettoreCalendario.permesso
    @State private var proposte: [Proposta]?
    @State private var errore = false

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            if !permesso {
                Text(t(.calendarioPermesso)).font(.subheadline).foregroundStyle(Binario.testo2)
                Button(t(LettoreCalendario.negato ? .apriImpostazioni : .calendarioConsenti)) {
                    // Dopo un rifiuto iOS non lo chiede più: si dà dalle impostazioni.
                    if LettoreCalendario.negato { Apri.link(UIApplication.openSettingsURLString) } else { Task { permesso = await LettoreCalendario.chiedi() } }
                }
                .font(.callout.weight(.semibold)).tint(Binario.verdeTesto)
            } else if casa == nil {
                Text(t(.nessunaTratta)).font(.subheadline).foregroundStyle(Binario.testo2)
            } else if let proposte {
                if proposte.isEmpty {
                    Text(t(errore ? .erroreRete : .calendarioNessuno)).font(.subheadline).foregroundStyle(Binario.testo2)
                }
                ForEach(Array(proposte.enumerated()), id: \.offset) { i, p in
                    if i > 0 { Divisore(inizio: 0) }
                    VStack(alignment: .leading, spacing: 2) {
                        Text(p.appuntamento.titolo).font(.callout.weight(.semibold)).foregroundStyle(Binario.testo)
                        Text(p.quando).font(.footnote).foregroundStyle(Binario.testo2)
                        Text(p.treno).font(.subheadline).foregroundStyle(Binario.testo)
                    }
                    .accessibilityElement(children: .combine)
                }
            } else {
                ProgressView().frame(maxWidth: .infinity)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
        .scheda()
        .mentreSiVede("permesso") { permesso = LettoreCalendario.permesso }
        .task(id: "\(permesso)-\(casa?.codice ?? "")") { await carica() }
    }

    private func carica() async {
        guard permesso, let casa else { return }
        let ora = adesso()
        if let memoria = ambiente.ultimeProposte, memoria.casa == casa.codice, ora - memoria.quando < 30 * 60_000 {
            proposte = memoria.proposte
            return
        }
        let tutti = LettoreCalendario.appuntamenti(da: ora, a: ora + Int64(Calendario.shared.GIORNI) * 86_400_000)
        var trovate: [Proposta] = []
        errore = false
        for a in Calendario.shared.daGuardare(appuntamenti: tutti, adessoMs: ora) {
            do {
                if let p = try await Calendario.shared.proponi(leFrecce: ambiente.leFrecce, casa: casa, appuntamento: a) {
                    trovate.append(p)
                }
            } catch {
                if Task.isCancelled { return }
                errore = true
            }
        }
        // Con un errore di rete la prossima volta si riprova: «nessuna proposta» non si tiene in memoria.
        if !errore { ambiente.ultimeProposte = (ora, casa.codice, trovate) }
        proposte = trovate
    }
}

/// Funzione «Non perdere l'ultimo treno»: gli ultimi due treni della sera per tornare a casa.
struct SchedaUltimo: View {
    @EnvironmentObject private var ambiente: Ambiente
    let tratta: Tratta
    @State private var treni: [Soluzione]?
    @State private var errore = false

    var body: some View {
        let verso = tratta.ritorno()
        VStack(alignment: .leading, spacing: 6) {
            if let treni {
                if treni.isEmpty {
                    Text(t(.ultimoNessuno)).font(.callout).foregroundStyle(Binario.avviso)
                }
                ForEach(Array(treni.enumerated()), id: \.offset) { i, s in
                    Text(UltimoTreno.shared.descrizione(s: s, verso: verso))
                        .font(i == treni.count - 1 ? .callout.weight(.semibold) : .callout).foregroundStyle(Binario.testo)
                }
            } else if errore {
                Text(t(.erroreRete)).font(.callout).foregroundStyle(Binario.testo2)
            } else {
                ProgressView().frame(maxWidth: .infinity)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
        .scheda()
        .task(id: tratta.id) {
            do {
                treni = try await UltimoTreno.shared.cerca(leFrecce: ambiente.leFrecce, tratta: verso, adessoMs: adesso(), quanti: 2)
            } catch {
                if !Task.isCancelled { errore = true }
            }
        }
    }
}
