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
    @State private var finoACasa: UltimoVista?
    @State private var senzaOrari = false
    @State private var scelgoCasa = false

    var body: some View {
        let verso = tratta.ritorno()
        let _ = ambiente.stato
        let casa = ambiente.dati.indirizzoCasa
        VStack(alignment: .leading, spacing: 6) {
            if let utile = finoACasa, treni?.isEmpty != true {
                Text(utile.titolo).font(.body.weight(.semibold)).foregroundStyle(Binario.testo)
                if let sotto = utile.sotto { Text(sotto).font(.subheadline).foregroundStyle(Binario.testo2) }
                if let avviso = utile.avviso { Text(avviso).font(.subheadline.weight(.medium)).foregroundStyle(Binario.avviso) }
            } else if let treni {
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
            if senzaOrari, treni?.isEmpty == false { Text(t(.ultimoSenzaOrari)).font(.footnote).foregroundStyle(Binario.testo2) }
            if let casa {
                HStack(spacing: 12) {
                    Button(TornoACasa.shared.casa(s: casa)) { scelgoCasa = true }.tint(Binario.verdeTesto)
                    Spacer(minLength: 8)
                    Button(t(.rimuovi)) { ambiente.dati.indirizzoCasa = nil }.tint(Binario.errore)
                }
                .font(.subheadline.weight(.semibold))
                .padding(.top, 4)
            } else {
                Text(t(.ultimoAggiungiNota)).font(.footnote).foregroundStyle(Binario.testo2)
                Button(t(.ultimoAggiungiCasa)) { scelgoCasa = true }.font(.subheadline.weight(.semibold)).tint(Binario.verdeTesto).padding(.top, 4)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
        .scheda()
        .sheet(isPresented: $scelgoCasa) {
            NavigationStack {
                RicercaStazione(titolo: t(.ultimoIndirizzoCasa), ancheOrario: true, indirizzi: true) { s in
                    ambiente.dati.indirizzoCasa = TornoACasa.shared.indirizzo(s: s)
                    scelgoCasa = false
                }
                .toolbar { ToolbarItem(placement: .cancellationAction) { Button(t(.annulla)) { scelgoCasa = false } } }
            }
        }
        .task(id: tratta.id + (casa?.codice ?? "")) {
            finoACasa = nil
            senzaOrari = false
            guard let casa else { return }
            do {
                let u = try await UltimoTreno.shared.finoACasa(leFrecce: ambiente.leFrecce, tratta: verso, casa: casa, adessoMs: adesso())
                if Task.isCancelled { return }
                finoACasa = u.map { TornoACasa.shared.vista(u: $0, verso: verso) }
                senzaOrari = u == nil
            } catch {}
        }
        .task(id: tratta.id) {
            do {
                treni = try await UltimoTreno.shared.cerca(leFrecce: ambiente.leFrecce, tratta: verso, adessoMs: adesso(), quanti: 2)
            } catch {
                if !Task.isCancelled { errore = true }
            }
        }
    }
}
