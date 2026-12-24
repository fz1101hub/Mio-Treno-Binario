import CoreLocation
import Shared
import SwiftUI

/// «Il tuo mattino» come nella tavola iOS-Riepilogo: meteo, quando uscire, se lo perdi, avvisi e indennizzo.
struct ContenutoMattino: View {
    let testata: TestataMattino
    var meteo: MeteoVista?
    var uscita: UscitaVista?
    var seLoPerdi: SeLoPerdiVista?
    var avvisi: [AvvisoMattino] = []
    var indennizzo: IndennizzoVista?
    var caricamento = false
    var onAvvisami: () -> Void = {}
    var onSeLoPerdi: () -> Void = {}
    var onAvviso: () -> Void = {}
    var onIndennizzo: () -> Void = {}

    var body: some View {
        Schermata(spazio: 10) {
            VStack(alignment: .leading, spacing: 2) {
                Text(testata.saluto).font(.title.weight(.bold)).foregroundStyle(Binario.testo).accessibilityAddTraits(.isHeader)
                Text(testata.sottotitolo).font(.subheadline).foregroundStyle(Binario.testo2)
            }
            .padding(.horizontal, 4)
            if let meteo { schedaMeteo(meteo) }
            if let uscita { schedaUscita(uscita) } else if caricamento { StatoVuoto(caso: .attesa) }
            if let seLoPerdi { schedaDopo(seLoPerdi) }
            if !avvisi.isEmpty {
                GruppoRighe {
                    ForEach(Array(avvisi.enumerated()), id: \.offset) { _, a in
                        Button(action: onAvviso) {
                            HStack(alignment: .top, spacing: 12) {
                                PuntoAvviso(tipo: a.sciopero ? .sciopero : .guasto).padding(.top, 5)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(a.titolo).font(.callout.weight(.semibold)).foregroundStyle(Binario.testo)
                                    if !a.testo.isEmpty { Text(a.testo).font(.subheadline).foregroundStyle(Binario.testo2) }
                                }
                                .multilineTextAlignment(.leading)
                                Spacer(minLength: 0)
                            }
                            .padding(.horizontal, 16).padding(.vertical, 12).contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
            if let indennizzo {
                Button(action: onIndennizzo) {
                    HStack(spacing: 12) {
                        Text(indennizzo.percentuale).font(.subheadline.weight(.bold)).foregroundStyle(Binario.ok)
                            .frame(width: 44, height: 44).background(Binario.okSfondo, in: Circle())
                        VStack(alignment: .leading, spacing: 2) {
                            Text(t(.indennizzoDaChiedere)).font(.callout.weight(.semibold)).foregroundStyle(Binario.testo)
                            Text(indennizzo.testo).font(.subheadline).foregroundStyle(Binario.testo2)
                        }
                        .multilineTextAlignment(.leading)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        Freccia()
                    }
                    .padding(16)
                    .scheda()
                }
                .buttonStyle(.plain)
            }
        }
    }

    private func schedaMeteo(_ m: MeteoVista) -> some View {
        HStack(spacing: 12) {
            Image(systemName: m.pioggia ? "cloud.rain" : "sun.max").font(.title3)
                .foregroundStyle(m.pioggia ? Color(light: 0x1A5FB4, dark: 0x9CC8FF) : Binario.avviso)
                .frame(width: 40, height: 40)
                .background(m.pioggia ? Color(light: 0xE3F0FD, dark: 0x12324F) : Binario.avvisoSfondo, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 2) {
                Text(m.titolo).font(.callout.weight(.semibold)).foregroundStyle(Binario.testo)
                Text(m.sotto).font(.subheadline).foregroundStyle(Binario.testo2)
            }
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 16).padding(.vertical, 12)
        .scheda()
        .accessibilityElement(children: .combine)
    }

    private func schedaUscita(_ u: UscitaVista) -> some View {
        SchedaScura {
            VStack(alignment: .leading, spacing: 6) {
                Text(t(.quandoUscire)).font(.footnote.weight(.semibold)).foregroundStyle(Binario.scuroTesto2)
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    Text(u.etichetta).font(u.minuti == nil ? .largeTitle.weight(.bold) : .title3)
                    if let minuti = u.minuti { Text(minuti).font(.system(size: 46, weight: .bold)).monospacedDigit().minimumScaleFactor(0.6).lineLimit(1) }
                }
                Text(u.sotto).font(.subheadline).foregroundStyle(Binario.scuroTesto2)
                HStack(spacing: 8) {
                    Text(u.treno).font(.callout.weight(.semibold)).frame(maxWidth: .infinity, alignment: .leading)
                    if let r = u.ritardo?.int32Value { pillola(r, u) }
                }
                .padding(.top, 6)
                if let b = u.binario {
                    HStack(spacing: 6) {
                        Text(t(.binarioParola))
                        if let prima = u.binarioPrima { Text(prima).strikethrough().foregroundStyle(Binario.scuroTesto2) }
                        Text(b).fontWeight(.bold)
                    }
                    .font(.subheadline)
                    .accessibilityElement(children: .combine)
                }
                Button(action: onAvvisami) {
                    Text(t(.avvisamiUscire)).font(.callout.weight(.semibold)).frame(maxWidth: .infinity, minHeight: 46)
                        .background(Color.white.opacity(0.18), in: Capsule())
                }
                .buttonStyle(.plain)
                .padding(.top, 6)
            }
        }
    }

    /// «+3′ · 8:15» in ambra quando ritarda, «0′» chiaro in orario, «di solito +2′» se non è ancora partito.
    private func pillola(_ r: Int32, _ u: UscitaVista) -> some View {
        let numero = r > 0 ? "+\(r)′" : "0′"
        let testo = u.storico ? t(.diSolito, numero) : numero
        return Text(testo).font(.footnote.weight(.bold))
            .foregroundStyle(r > 0 && !u.storico ? Color(esadecimale: 0x5A3000) : Binario.scuro)
            .padding(.horizontal, 10).frame(minHeight: 28)
            .background(r > 0 && !u.storico ? Binario.ambra : Binario.scuroTesto2, in: Capsule())
    }

    private func schedaDopo(_ s: SeLoPerdiVista) -> some View {
        Button(action: onSeLoPerdi) {
            HStack(spacing: 12) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(t(.seLoPerdi)).font(.footnote).foregroundStyle(Binario.testo2)
                    HStack(alignment: .firstTextBaseline, spacing: 8) {
                        Text(s.ora).font(.title3.weight(.bold)).monospacedDigit()
                        Text([s.treno, s.binario.map { t(.binario, $0) }].compactMap { $0 }.joined(separator: " · ")).font(.callout)
                    }
                    .foregroundStyle(Binario.testo)
                    if let esci = s.esci { Text(esci).font(.footnote).foregroundStyle(Binario.testo2) }
                }
                .multilineTextAlignment(.leading)
                .frame(maxWidth: .infinity, alignment: .leading)
                if let r = s.ritardo?.int32Value { EtichettaMinuti.ritardo(r, storico: s.storico) }
            }
            .padding(.horizontal, 16).padding(.vertical, 12)
            .scheda()
        }
        .buttonStyle(.plain)
    }
}

/// Il mattino collegato ai dati: treni, posizione, meteo (Open-Meteo), avvisi, sciopero e indennizzo da chiedere.
struct VistaMattino: View {
    @EnvironmentObject private var ambiente: Ambiente
    let trattaId: String?
    @State private var treni: [ProssimoTreno] = []
    @State private var diSolito: [KotlinInt: KotlinInt] = [:]
    @State private var piedi: Int32?
    @State private var meteo: MeteoVista?
    @State private var lineaAvviso: AvvisoMattino?
    @State private var caricamento = true
    @State private var ora = adesso()
    @State private var richiesta: RichiestaSegui?
    @State private var aperta: Soluzione?
    @State private var avvisi = false
    @State private var rimborsi = false

    private var base: Tratta? {
        let tratte = ambiente.dati.tratteDa(stato: ambiente.stato)
        return tratte.first { $0.id == trattaId } ?? tratte.first
    }

    private var tratta: Tratta? { base?.versoDelMomento(adessoMs: ora, girare: ambiente.dati.ritornoDalle13) }

    var body: some View {
        let vista = Mattino.shared.vista(tratta: tratta, treni: treni, diSolito: diSolito, piedi: piedi.map { KotlinInt(int: $0) }, adessoMs: ora)
        let dopo = vista.seLoPerdi.flatMap { s in treni.first { $0.soluzione.partenza == s.ora } }
        let indennizzo = Mattino.shared.indennizzo(viaggi: ambiente.viaggi, adessoMs: ora)
        ContenutoMattino(
            testata: Mattino.shared.testata(base: base, mostrata: tratta, adessoMs: ora),
            meteo: meteo, uscita: vista.uscita, seLoPerdi: vista.seLoPerdi,
            avvisi: [lineaAvviso, Mattino.shared.sciopero(scioperi: ambiente.scioperi, adessoMs: ora)].compactMap { $0 },
            indennizzo: indennizzo, caricamento: caricamento,
            onAvvisami: { if let primo = vista.primo { Task { await avvisami(primo) } } },
            onSeLoPerdi: { aperta = dopo?.soluzione },
            onAvviso: { avvisi = true },
            onIndennizzo: { rimborsi = true }
        )
        .navigationTitle(t(.ilTuoMattino))
        .navigationBarTitleDisplayMode(.inline)
        .navigationDestination(isPresented: $avvisi) { VistaAvvisi() }
        .navigationDestination(isPresented: $rimborsi) { VistaIndennizzo() }
        .navigationDestination(item: $aperta) { s in
            if s.cambi > 0 { VistaViaggio(soluzione: s, da: tratta?.da, a: tratta?.a) } else { VistaDettaglio(soluzione: s) }
        }
        .sheet(item: $richiesta) { r in FoglioSegui(richiesta: r) }
        .refreshable { await carica() }
        .task(id: tratta?.id) { await carica() }
    }

    private func carica() async {
        ora = adesso()
        guard let tratta else {
            caricamento = false
            return
        }
        async let scioperi: Void = ambiente.aggiornaScioperi()
        async let partenze: Void = caricaTreni(tratta)
        async let linea: Void = caricaAvvisi(tratta)
        async let luogo: Void = caricaLuogo(tratta)
        _ = await (scioperi, partenze, linea, luogo)
    }

    private func caricaTreni(_ tratta: Tratta) async {
        if let trovati = try? await ProssimiTreni.shared.cerca(
            leFrecce: ambiente.leFrecce, viaggiaTreno: ambiente.viaggiaTreno, tratta: tratta, quanti: 4
        ) {
            treni = trovati
            diSolito = LeTuePartenze.shared.diSolito(treni: trovati, tratta: tratta, statistiche: await ArchivioPuntualita.shared.carica())
        }
        caricamento = false
    }

    private func caricaAvvisi(_ tratta: Tratta) async {
        lineaAvviso = Mattino.shared.avvisoLinea(avvisi: await ambiente.avvisi(), tratta: tratta, adessoMs: adesso())
    }

    /// Il tempo a piedi (solo se la posizione è già consentita) e il meteo della stazione.
    private func caricaLuogo(_ tratta: Tratta) async {
        guard let stazione = try? await ambiente.viaggiaTreno.posizioneStazione(codice: tratta.da.codice) else { return }
        let stato = CLLocationManager().authorizationStatus
        if stato == .authorizedWhenInUse || stato == .authorizedAlways, let tu = await PosizioneTelefono.shared.attuale() {
            piedi = Assistente.companion.minutiAPiedi(tu: tu, stazione: stazione, metriAlMinuto: ambiente.dati.preferenzeViaggio.passo.metriAlMinuto)
        }
        if ambiente.dati.meteoRiepilogo, let m = try? await Meteo().previsione(stazione: stazione, adessoMs: adesso()) {
            meteo = Mattino.shared.meteo(tratta: tratta, m: m)
        }
    }

    private func avvisami(_ primo: ProssimoTreno) async {
        guard let numero = primo.soluzione.tratte.first?.numero?.int32Value,
              let a = try? await ambiente.viaggiaTreno.andamentoDiOggi(numero: numero) else { return }
        richiesta = Mattino.shared.richiesta(t: primo, tratta: tratta, a: a)
    }
}
