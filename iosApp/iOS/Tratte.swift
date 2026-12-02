import SwiftUI
import Shared

/// Una tratta salvata con i prossimi tre treni (orari da lefrecce.it, ritardo da ViaggiaTreno).
struct SchedaTratta: View {
    @EnvironmentObject private var ambiente: Ambiente
    let tratta: Tratta
    @State private var ritorno = false
    @State private var treni: [ProssimoTreno]?
    @State private var errore = false

    private var mostrata: Tratta { ritorno ? tratta.ritorno() : tratta }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                NavigationLink {
                    VistaRisultati(da: mostrata.da, a: mostrata.a, quandoMs: adesso())
                } label: {
                    Text(mostrata.nome).font(.headline).lineLimit(2)
                }
                Spacer()
                Button(t(.ritorno)) { ritorno.toggle() }
                    .buttonStyle(.bordered)
                    .controlSize(.small)
            }
            if let treni {
                if treni.isEmpty {
                    Text(t(.nessunTreno)).font(.subheadline).foregroundStyle(.secondary)
                }
                ForEach(Array(treni.enumerated()), id: \.offset) { _, p in
                    RigaProssimo(prossimo: p)
                }
                // Funzione «Piano B»: se il primo treno salta o ha molto ritardo, quale prendere.
                if ambiente.dati.attiva(funzione: .pianoB), let piano = PianoB.companion.cerca(treni: treni) {
                    Text(piano.messaggio)
                        .font(.subheadline)
                        .foregroundStyle(Binario.avviso)
                        .padding(10)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(Binario.avvisoSfondo, in: RoundedRectangle(cornerRadius: 12))
                }
            } else if errore {
                Text(t(.erroreRete)).font(.subheadline).foregroundStyle(.secondary)
            } else {
                ProgressView()
            }
        }
        .padding(.vertical, 4)
        .task(id: mostrata.id) {
            treni = nil
            errore = false
            while !Task.isCancelled {
                do {
                    treni = try await ProssimiTreni.shared.cerca(
                        leFrecce: ambiente.leFrecce, viaggiaTreno: ambiente.viaggiaTreno, tratta: mostrata, quanti: 3
                    )
                    errore = false
                } catch {
                    if treni == nil && !Task.isCancelled { errore = true }
                }
                try? await Task.sleep(nanoseconds: 120_000_000_000)
            }
        }
    }
}

private struct RigaProssimo: View {
    let prossimo: ProssimoTreno

    var body: some View {
        let s = prossimo.soluzione
        HStack(spacing: 8) {
            Text("\(s.partenza) → \(s.arrivo)").font(.subheadline.weight(.bold)).monospacedDigit()
            if prossimo.soppresso || prossimo.ritardo != nil {
                EtichettaRitardo(ritardo: prossimo.ritardo?.int32Value ?? 0, soppresso: prossimo.soppresso)
            }
            Text(s.tratte.map { $0.nomeTreno }.joined(separator: " · "))
                .font(.caption)
                .foregroundStyle(.secondary)
                .lineLimit(1)
            Spacer(minLength: 4)
            if let b = prossimo.binario {
                Text(t(.binario, b)).font(.caption)
            }
        }
        .accessibilityElement(children: .combine)
    }
}

/// Funzione «Cambio orario»: come cambiano i treni di punta della tratta con l'orario nuovo.
struct SchedaCambio: View {
    @EnvironmentObject private var ambiente: Ambiente
    let tratta: Tratta
    let cambioMs: Int64
    @State private var confronto: Confronto?
    @State private var errore = false

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(tratta.nome).font(.headline)
            if let c = confronto {
                if c.uguale {
                    Text(t(.cambioUguale, tratta.nome)).foregroundStyle(Binario.ok)
                } else {
                    ForEach(c.righe, id: \.self) { riga in
                        Text(riga).foregroundStyle(Binario.avviso)
                    }
                }
            } else if errore {
                Text(t(.erroreRete)).foregroundStyle(.secondary)
            } else {
                Text(t(.cambioInCorso)).foregroundStyle(.secondary)
            }
        }
        .task(id: chiave) { await carica() }
    }

    private var chiave: String { "\(tratta.id)-\(cambioMs)" }

    private func carica() async {
        if let pronto = ambiente.confrontiCambio[chiave] {
            confronto = pronto
            return
        }
        do {
            if let c = try await CambioOrario.shared.confronta(leFrecce: ambiente.leFrecce, tratta: tratta, cambioMs: cambioMs) {
                ambiente.confrontiCambio[chiave] = c
                confronto = c
            } else {
                errore = true
            }
        } catch {
            if !Task.isCancelled { errore = true }
        }
    }
}

/// Funzione «Lavori e bus sostitutivi»: gli avvisi RFI recenti che nominano le stazioni delle tratte.
struct SchedaLavori: View {
    @EnvironmentObject private var ambiente: Ambiente
    let tratte: [Tratta]
    @State private var avvisi: [AvvisoRfi]?
    @State private var errore = false

    var body: some View {
        Group {
            if let avvisi {
                if avvisi.isEmpty {
                    Text(t(.lavoriNessuno)).foregroundStyle(.secondary)
                }
                ForEach(avvisi, id: \.link) { a in
                    if let url = URL(string: a.link) {
                        Link(destination: url) {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(a.titoloBello).font(.headline).foregroundStyle(.primary)
                                Text(t(.lavoriDal, a.data) + (a.regione.isEmpty ? "" : " · \(a.regione)"))
                                    .font(.caption).foregroundStyle(.secondary)
                            }
                        }
                    }
                }
            } else if errore {
                Text(t(.erroreRete)).foregroundStyle(.secondary)
            } else {
                ProgressView()
            }
        }
        .task(id: tratte.map(\.id).joined(separator: ",")) { await carica() }
    }

    private func carica() async {
        let ora = adesso()
        var tutti: [AvvisoRfi]
        if let memoria = ambiente.ultimiAvvisi, ora - memoria.0 < 30 * 60_000 {
            tutti = memoria.1
        } else {
            do {
                tutti = try await ambiente.avvisiRfi.avvisi()
                ambiente.ultimiAvvisi = (ora, tutti)
            } catch {
                if !Task.isCancelled { errore = true }
                return
            }
        }
        avvisi = Lavori.shared.perTratte(avvisi: tutti, tratte: tratte, adessoMs: ora)
    }
}

/// Funzione «Calendario»: per gli appuntamenti in altre città, il treno da prendere dalla stazione di casa.
struct SchedaCalendario: View {
    @EnvironmentObject private var ambiente: Ambiente
    let casa: Stazione?
    @State private var permesso = LettoreCalendario.permesso
    @State private var proposte: [Proposta]?
    @State private var errore = false

    var body: some View {
        Group {
            if !permesso {
                Text(t(.calendarioPermesso))
                Button(t(.calendarioConsenti)) {
                    Task { permesso = await LettoreCalendario.chiedi() }
                }
            } else if casa == nil {
                Text(t(.nessunaTratta)).foregroundStyle(.secondary)
            } else if let proposte {
                if proposte.isEmpty {
                    Text(t(errore ? .erroreRete : .calendarioNessuno)).foregroundStyle(.secondary)
                }
                ForEach(Array(proposte.enumerated()), id: \.offset) { _, p in
                    VStack(alignment: .leading, spacing: 2) {
                        Text(p.appuntamento.titolo).font(.headline)
                        Text(p.quando).font(.caption).foregroundStyle(.secondary)
                        Text(p.treno)
                    }
                    .accessibilityElement(children: .combine)
                }
            } else {
                ProgressView()
            }
        }
        .task(id: "\(permesso)-\(casa?.codice ?? "")") { await carica() }
    }

    private func carica() async {
        guard permesso, let casa else { return }
        let ora = adesso()
        if let memoria = ambiente.ultimeProposte, ora - memoria.0 < 30 * 60_000 {
            proposte = memoria.1
            return
        }
        let tutti = LettoreCalendario.appuntamenti(da: ora, a: ora + Int64(Calendario.shared.GIORNI) * 86_400_000)
        var trovate: [Proposta] = []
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
        ambiente.ultimeProposte = (ora, trovate)
        proposte = trovate
    }
}

/// Funzione «Accessibilità e Sala Blu»: tempi di prenotazione, numeri e collegamenti di RFI.
struct SchedaSalaBlu: View {
    var body: some View {
        Text(t(.salaBluTesto)).font(.subheadline)
        collegamento(t(.salaBluChiama, SalaBlu.shared.TELEFONO), SalaBlu.shared.uriTelefono, icona: "phone")
        collegamento(t(.salaBluVerde, SalaBlu.shared.NUMERO_VERDE), SalaBlu.shared.uriNumeroVerde, icona: "phone")
        collegamento(t(.salaBluOnline), SalaBlu.shared.ONLINE, icona: "globe")
        collegamento(t(.salaBluAscensori), SalaBlu.shared.ASCENSORI, icona: "arrow.up.arrow.down")
    }

    @ViewBuilder
    private func collegamento(_ testo: String, _ indirizzo: String, icona: String) -> some View {
        if let url = URL(string: indirizzo) {
            Link(destination: url) { Label(testo, systemImage: icona) }
        }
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
        Group {
            if let treni {
                if treni.isEmpty {
                    Text(t(.ultimoNessuno)).foregroundStyle(Binario.avviso)
                }
                ForEach(Array(treni.enumerated()), id: \.offset) { i, s in
                    Text(UltimoTreno.shared.descrizione(s: s, verso: verso))
                        .font(i == treni.count - 1 ? .headline : .body)
                }
            } else if errore {
                Text(t(.erroreRete)).foregroundStyle(.secondary)
            } else {
                ProgressView()
            }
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

/// Funzione «Sveglia»: ora, giorni, treno della mattina e anticipo in caso di sciopero.
struct VistaSveglia: View {
    @EnvironmentObject private var ambiente: Ambiente
    @State private var treni: [Soluzione]?

    var body: some View {
        let imp = ambiente.dati.svegliaDa(stato: ambiente.stato)
        let tratta = ambiente.dati.tratteDa(stato: ambiente.stato).first
        let iniziali = t(.giorniBrevi).components(separatedBy: ",")
        Form {
            if !GestoreSveglia.disponibile {
                Text(t(.svegliaIos26)).foregroundStyle(Binario.avviso)
            }
            if let prossima = Sveglia.shared.prossima(imp: imp, adessoMs: adesso()) {
                Text(Sveglia.shared.descrizione(svegliaMs: prossima.int64Value)).font(.headline)
            }
            Section(t(.svegliaOra)) {
                DatePicker(t(.svegliaOra), selection: orario(imp), displayedComponents: .hourAndMinute)
            }
            Section(t(.svegliaGiorni)) {
                HStack {
                    ForEach(1...7, id: \.self) { g in
                        let scelto = imp.giorno(n: Int32(g))
                        Button(g <= iniziali.count ? iniziali[g - 1] : String(g)) {
                            let giorni = scelto
                                ? imp.giorni.replacingOccurrences(of: String(g), with: "")
                                : String((imp.giorni + String(g)).sorted())
                            ambiente.dati.sveglia = imp.doCopy(
                                ora: imp.ora, minuto: imp.minuto, giorni: giorni, numero: imp.numero, sigla: imp.sigla,
                                partenzaMinuti: imp.partenzaMinuti, anticipoSciopero: imp.anticipoSciopero
                            )
                        }
                        .buttonStyle(.bordered)
                        .tint(scelto ? Binario.verde : .secondary)
                        .accessibilityAddTraits(scelto ? .isSelected : [])
                    }
                }
            }
            Section {
                if let tratta {
                    Text(tratta.nome).font(.subheadline).foregroundStyle(.secondary)
                    if let treni {
                        ForEach(Array(treni.enumerated()), id: \.offset) { _, s in
                            let numero = s.tratte.first?.numero
                            let selezionato = numero != nil && numero?.int32Value == imp.numero?.int32Value
                            Button {
                                scegli(s, imp: imp, selezionato: selezionato)
                            } label: {
                                HStack {
                                    Text("\(s.partenza) → \(s.arrivo) · \(s.tratte.first?.nomeTreno ?? "")").foregroundStyle(.primary)
                                    Spacer()
                                    if selezionato { Image(systemName: "checkmark").foregroundStyle(Binario.verde) }
                                }
                            }
                            .accessibilityAddTraits(selezionato ? .isSelected : [])
                        }
                    } else {
                        ProgressView()
                    }
                    if imp.numero == nil {
                        Text(t(.svegliaNessunTreno)).font(.footnote).foregroundStyle(.secondary)
                    }
                } else {
                    Text(t(.nessunaTratta)).foregroundStyle(.secondary)
                }
            } header: {
                Text(t(.svegliaScegliTreno))
            }
            Section {
                Picker(t(.svegliaAnticipoSciopero), selection: anticipo(imp)) {
                    ForEach([0, 15, 30, 45, 60], id: \.self) { m in
                        Text(m == 0 ? t(.promemoriaNessuno) : t(.minutiBrevi, String(m))).tag(m)
                    }
                }
            } footer: {
                Text(t(.svegliaNota) + " " + t(.svegliaNotaIphone))
            }
        }
        .navigationTitle(t(.svegliaTitolo))
        .task(id: "\(tratta?.id ?? "")-\(imp.ora):\(imp.minuto)") { await caricaTreni(tratta: tratta, imp: imp) }
    }

    private func salva(_ nuovo: ImpostazioniSveglia) {
        ambiente.dati.sveglia = nuovo
    }

    private func orario(_ imp: ImpostazioniSveglia) -> Binding<Date> {
        Binding(
            get: {
                Calendar.current.date(bySettingHour: Int(imp.ora), minute: Int(imp.minuto), second: 0, of: Date()) ?? Date()
            },
            set: { data in
                let parti = Calendar.current.dateComponents([.hour, .minute], from: data)
                salva(imp.doCopy(
                    ora: Int32(parti.hour ?? 6), minuto: Int32(parti.minute ?? 30), giorni: imp.giorni, numero: imp.numero,
                    sigla: imp.sigla, partenzaMinuti: imp.partenzaMinuti, anticipoSciopero: imp.anticipoSciopero
                ))
            }
        )
    }

    private func anticipo(_ imp: ImpostazioniSveglia) -> Binding<Int> {
        Binding(
            get: { Int(imp.anticipoSciopero) },
            set: { m in
                salva(imp.doCopy(
                    ora: imp.ora, minuto: imp.minuto, giorni: imp.giorni, numero: imp.numero, sigla: imp.sigla,
                    partenzaMinuti: imp.partenzaMinuti, anticipoSciopero: Int32(m)
                ))
            }
        )
    }

    private func scegli(_ s: Soluzione, imp: ImpostazioniSveglia, selezionato: Bool) {
        let primo = s.tratte.first
        let d = OraRoma.shared.daEpoch(epochMs: s.partenzaMs)
        if selezionato {
            salva(imp.doCopy(
                ora: imp.ora, minuto: imp.minuto, giorni: imp.giorni, numero: nil, sigla: "",
                partenzaMinuti: nil, anticipoSciopero: imp.anticipoSciopero
            ))
        } else {
            salva(imp.doCopy(
                ora: imp.ora, minuto: imp.minuto, giorni: imp.giorni, numero: primo?.numero, sigla: primo?.nomeTreno ?? "",
                partenzaMinuti: KotlinInt(int: d.ora * 60 + d.minuto), anticipoSciopero: imp.anticipoSciopero
            ))
        }
    }

    /// I treni della tratta dopo l'ora della sveglia, domani mattina.
    private func caricaTreni(tratta: Tratta?, imp: ImpostazioniSveglia) async {
        guard let tratta else { return }
        let domani = OraRoma.shared.daEpoch(epochMs: OraRoma.shared.mezzanotte(epochMs: adesso()) + 30 * 3_600_000)
        let da = OraRoma.shared.aEpoch(anno: domani.anno, mese: domani.mese, giorno: domani.giorno, ora: imp.ora, minuto: imp.minuto)
            + 20 * 60_000
        do {
            guard let idDa = try await ambiente.leFrecce.idDi(stazione: tratta.da),
                  let idA = try await ambiente.leFrecce.idDi(stazione: tratta.a) else {
                treni = []
                return
            }
            treni = Array(try await ambiente.leFrecce.soluzioni(idDa: idDa.int64Value, idA: idA.int64Value, quandoMs: da).prefix(6))
        } catch {
            treni = []
        }
    }
}
