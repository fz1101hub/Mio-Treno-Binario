import Shared
import SwiftUI

/// «Sveglia» come nella tavola iOS-Sveglia.
struct ContenutoSveglia: View {
    let p: PaginaSveglia
    @Binding var accesa: Bool
    @Binding var ora: Date
    @Binding var massimo: Int32
    var disponibile = true
    /// Le sveglie di Mio Treno sono spente nelle impostazioni di iOS.
    var negata = false
    var rifiutata = false
    /// «Aggiorna app in background» è spento: niente controlli.
    var senzaSfondo = false
    var onTreno: () -> Void = {}
    @State private var scegliOra = false

    var body: some View {
        Schermata {
            HStack(alignment: .center, spacing: 12) {
                VStack(alignment: .leading, spacing: 4) {
                    Button { withAnimation { scegliOra.toggle() } } label: {
                        Text(p.ora).font(.system(size: 60, weight: .light)).monospacedDigit().foregroundStyle(Binario.testo).minimumScaleFactor(0.6).lineLimit(1)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(t(.oraSveglia) + " " + p.ora)
                    Button(action: onTreno) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(p.giorni)
                            Text(p.treno)
                        }
                        .font(.callout).foregroundStyle(Binario.testo2).multilineTextAlignment(.leading)
                    }
                    .buttonStyle(.plain)
                    .accessibilityHint(t(.svegliaScegliTreno))
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                Toggle(t(.svegliaAttiva), isOn: $accesa).labelsHidden().tint(Binario.verde)
            }
            .padding(16)
            .scheda()
            if scegliOra {
                DatePicker(t(.svegliaOra), selection: $ora, displayedComponents: .hourAndMinute)
                    .datePickerStyle(.wheel).labelsHidden().frame(maxWidth: .infinity).scheda()
            }
            if !disponibile {
                Riquadro(titolo: t(.svegliaIos26), tono: .avviso)
            } else if accesa, negata {
                Button { Apri.link(UIApplication.openSettingsURLString) } label: { Riquadro(titolo: t(.svegliaNegata), testo: t(.apriImpostazioni), tono: .avviso) }.buttonStyle(.plain)
            }
            if accesa, disponibile, !negata, rifiutata { Riquadro(titolo: t(.svegliaNonMessa), tono: .avviso) }
            if accesa, disponibile, senzaSfondo { RiquadroImpostazioni(testo: t(.sfondoSpento)) }
            TitoloGruppo(testo: t(.anticipaMassimo))
            Selettore(voci: [15, 30, 45].map { VoceScelta(Int32($0), t(.minutiBreve, String($0))) }, scelta: $massimo)
            Nota(testo: p.notaMassimo).padding(.horizontal, 12)
            TitoloGruppo(testo: t(.quandoAnticipa))
            GruppoRighe {
                ForEach([Chiave.motivoSoppresso, .motivoSciopero, .motivoCoincidenza], id: \.name) { k in
                    Text(t(k)).font(.callout).foregroundStyle(Binario.testo).frame(maxWidth: .infinity, alignment: .leading)
                        .padding(.horizontal, 16).padding(.vertical, 12)
                }
            }
            if accesa, !p.prossimi.isEmpty {
                TitoloGruppo(testo: t(.prossimiGiorni))
                GruppoRighe {
                    ForEach(Array(p.prossimi.enumerated()), id: \.offset) { _, g in
                        HStack(spacing: 12) {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(g.giorno).font(.callout).foregroundStyle(Binario.testo)
                                Text(g.nota).font(.footnote).foregroundStyle(Binario.testo2)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                            Text(g.ora).font(.title3.weight(.medium)).monospacedDigit().foregroundStyle(Binario.testo)
                        }
                        .padding(.horizontal, 16).padding(.vertical, 10)
                        .accessibilityElement(children: .combine)
                    }
                }
            }
            Nota(testo: t(.svegliaPiedeIphone)).padding(.horizontal, 12)
        }
    }
}

struct VistaSveglia: View {
    @EnvironmentObject private var ambiente: Ambiente
    @Environment(\.scenePhase) private var fase
    @State private var scegliTreno = false
    @State private var negata = GestoreSveglia.negata

    var body: some View {
        let dati = ambiente.dati
        let imp = dati.svegliaDa(stato: ambiente.stato)
        let s = SchedaSveglia.shared
        let tratta = dati.tratteDa(stato: ambiente.stato).first
        let p = s.pagina(imp: imp, tratta: tratta, scioperi: ambiente.scioperi, adessoMs: adesso())
        ContenutoSveglia(
            p: p,
            accesa: Binding(get: { dati.attiva(funzione: .sveglia) }, set: { nuovo in
                dati.impostaFunzione(funzione: .sveglia, accesa: nuovo)
                dati.confermaSveglia()
                if nuovo { Task { await Permessi.chiedi(per: .sveglia); negata = GestoreSveglia.negata } }
            }),
            ora: Binding(
                get: { Calendar.current.date(bySettingHour: Int(imp.ora), minute: Int(imp.minuto), second: 0, of: Date()) ?? Date() },
                set: { data in
                    let parti = Calendar.current.dateComponents([.hour, .minute], from: data)
                    dati.sveglia = s.conOra(imp: dati.sveglia, ora: Int32(parti.hour ?? 6), minuto: Int32(parti.minute ?? 30))
                }
            ),
            massimo: Binding(get: { p.massimo }, set: { dati.sveglia = s.conMassimo(imp: dati.sveglia, minuti: $0) }),
            disponibile: GestoreSveglia.disponibile, negata: negata, rifiutata: GestoreSveglia.shared.rifiutata,
            senzaSfondo: UIApplication.shared.backgroundRefreshStatus != .available,
            onTreno: { scegliTreno = true }
        )
        .navigationTitle(t(.svegliaTitolo))
        .navigationBarTitleDisplayMode(.inline)
        .task { await ambiente.aggiornaScioperi() }
        // Vista l'ora, la sveglia accesa al primo avvio può suonare.
        .onAppear { dati.confermaSveglia() }
        .onChange(of: fase) { _, nuova in
            // Di ritorno dalle impostazioni di iOS.
            guard nuova == .active else { return }
            negata = GestoreSveglia.negata
            if !negata { GestoreSveglia.shared.riprova(ambiente: ambiente) }
        }
        .sheet(isPresented: $scegliTreno) { SceltaTrenoMattina(tratta: tratta).environmentObject(ambiente).presentationDetents([.medium, .large]) }
    }
}

/// Il foglio per scegliere i giorni e il treno della mattina (domani, dopo l'ora della sveglia).
private struct SceltaTrenoMattina: View {
    @EnvironmentObject private var ambiente: Ambiente
    @Environment(\.dismiss) private var chiudi
    let tratta: Tratta?
    @State private var treni: [Soluzione]?
    @State private var errore = false

    var body: some View {
        let imp = ambiente.dati.svegliaDa(stato: ambiente.stato)
        let iniziali = t(.giorniBrevi).components(separatedBy: ",")
        NavigationStack {
            Schermata {
                TitoloGruppo(testo: t(.svegliaGiorni))
                HStack(spacing: 6) {
                    ForEach(1...7, id: \.self) { g in
                        let scelto = imp.giorno(n: Int32(g))
                        Button { ambiente.dati.sveglia = SchedaSveglia.shared.conGiorno(imp: imp, giorno: Int32(g)) } label: {
                            Text(g <= iniziali.count ? iniziali[g - 1] : String(g)).font(.callout.weight(.semibold))
                                .foregroundStyle(scelto ? .white : Binario.testo)
                                .frame(maxWidth: .infinity, minHeight: 44)
                                .background(scelto ? Binario.verde : Binario.scheda, in: Circle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel(Formati.shared.nomeGiorno(giorno: Int32(g)))
                        .accessibilityAddTraits(scelto ? .isSelected : [])
                    }
                }
                TitoloGruppo(testo: t(.treniMattina))
                if let tratta {
                    Nota(testo: tratta.nome).padding(.horizontal, 12)
                    if let treni {
                        GruppoRighe {
                            ForEach(Array(treni.enumerated()), id: \.offset) { _, s in
                                let numero = s.tratte.first?.numero?.int32Value
                                let scelto = numero != nil && numero == imp.numero?.int32Value
                                Button {
                                    ambiente.dati.sveglia = SchedaSveglia.shared.conTreno(imp: imp, s: s)
                                    chiudi()
                                } label: {
                                    HStack(spacing: 12) {
                                        Text(s.partenza).font(.body.weight(.semibold)).monospacedDigit()
                                        Text(s.tratte.first?.nomeTreno ?? "").font(.callout).frame(maxWidth: .infinity, alignment: .leading)
                                        if scelto { Image(systemName: "checkmark").font(.body.weight(.semibold)).foregroundStyle(Binario.verdeTesto) }
                                    }
                                    .foregroundStyle(Binario.testo)
                                    .padding(.horizontal, 16).frame(minHeight: 52).contentShape(Rectangle())
                                }
                                .buttonStyle(.plain)
                                .accessibilityAddTraits(scelto ? .isSelected : [])
                            }
                        }
                    } else {
                        StatoVuoto(caso: errore ? .testo(t(.erroreRete)) : .attesa)
                    }
                } else {
                    Nota(testo: t(.nessunaTratta)).padding(.horizontal, 12)
                }
            }
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button(t(.fatto)) { chiudi() } } }
            .task {
                guard let tratta else { return }
                do {
                    treni = try await SchedaSveglia.shared.treni(leFrecce: ambiente.leFrecce, tratta: tratta, imp: imp, adessoMs: adesso())
                } catch {
                    if !Task.isCancelled { errore = true }
                }
            }
        }
    }
}
