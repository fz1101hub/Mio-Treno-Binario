import AlarmKit
import Shared
import SwiftUI
import UserNotifications

/// «Impostazioni» come nella tavola iOS-Impostazioni.
struct ContenutoImpostazioni: View {
    let attive: Int32
    let totali: Int32
    let sincro: (titolo: String, nota: String)
    @Binding var ritorno: Bool
    @Binding var meteo: Bool
    let abbonamento: (nota: String, avviso: Bool)
    @Binding var aspetto: String
    @Binding var googleMaps: Bool
    @Binding var avvisi: Bool
    @Binding var silenzio: Bool
    /// Le voci dei soldi e del mese, solo con la loro funzione accesa.
    var altre: [(titolo: String, dove: DestinazionePerTe)] = []
    var onVai: (DestinazionePerTe) -> Void = { _ in }
    var onLingua: () -> Void = {}
    /// La lingua scelta solo per l'app; nil = quella dell'iPhone.
    var lingua: String?

    var body: some View {
        Schermata(spazio: 10) {
            scheda(icona: "checkmark", titolo: sincro.titolo, nota: sincro.nota) { onVai(.sincronizzazione) }
            scheda(icona: "switch.2", titolo: t(.funzioniTitolo), nota: t(.funzioniScegli, String(attive), String(totali))) { onVai(.funzioni) }
            TitoloGruppo(testo: t(.sezTutti))
            GruppoRighe {
                RigaInterruttore(titolo: t(.ritornoTitolo), sotto: t(.ritornoNota), acceso: $ritorno)
                RigaInterruttore(titolo: t(.meteoTitolo), sotto: t(.meteoNota), acceso: $meteo)
                voce(t(.abbonamentoTitolo), sotto: abbonamento.nota, colore: abbonamento.avviso ? Binario.avviso : Binario.testo2) { onVai(.abbonamento) }
                ForEach(altre.indices, id: \.self) { i in voce(altre[i].titolo) { onVai(altre[i].dove) } }
                voce(t(.preferenzeViaggio)) { onVai(.preferenze) }
            }
            TitoloGruppo(testo: t(.sezQuiIphone))
            GruppoRighe {
                RigaMenu(titolo: t(.tema), sotto: t(.temiInArrivoBreve), valore: t(.temaBinario), freccia: false)
                HStack(spacing: 12) {
                    Text(t(.aspetto)).font(.callout)
                    Selettore(voci: [VoceScelta("sistema", t(.sistema)), VoceScelta("chiaro", t(.chiaro)), VoceScelta("scuro", t(.scuro))], scelta: $aspetto)
                }
                .padding(.horizontal, 16).frame(minHeight: 56)
                voce(t(.lingua), valore: lingua ?? t(.linguaValore), azione: onLingua)
                Button { googleMaps.toggle() } label: {
                    RigaMenu(
                        titolo: t(.comeArrivoStazione), sotto: t(googleMaps ? .mappeGoogleNota : .mappeAppleNota),
                        valore: googleMaps ? t(.googleMaps) : t(.mappeApple), freccia: false
                    )
                }
                .buttonStyle(.plain)
                RigaInterruttore(titolo: t(.avvisiQuiIphone), sotto: t(.avvisiQuiNota), acceso: $avvisi)
                RigaInterruttore(titolo: t(.silenzioTitolo), sotto: t(.silenzioNota), acceso: $silenzio)
            }
            TitoloGruppo(testo: t(.sezFuoriApp))
            GruppoRighe {
                voce(t(.siriTitolo), sotto: t(.siriStato)) { onVai(.siri) }
                RigaMenu(titolo: t(.widgetVoce), sotto: t(.widgetNotaIphone), freccia: false)
                RigaMenu(titolo: t(.controlloCentro), sotto: t(.controlloCentroNota), freccia: false)
                RigaMenu(titolo: t(.orologioApple), sotto: t(.orologioAppleNota), freccia: false)
            }
            TitoloGruppo(testo: t(.gruppoAltro))
            GruppoRighe {
                voce(t(.avvisiScioperi)) { onVai(.avvisi) }
                voce(t(.indennizziAssistenza), sotto: t(.indennizziNota)) { onVai(.indennizzo) }
                voce(t(.privacyDati)) { onVai(.privacy) }
                voce(t(.fontiDati)) { onVai(.fonti) }
                voce(t(.informazioniContribuisci), sotto: t(.informazioniNota)) { onVai(.informazioni) }
            }
        }
    }

    private func voce(
        _ titolo: String, sotto: String? = nil, valore: String? = nil, colore: Color = Binario.testo2, azione: @escaping () -> Void
    ) -> some View {
        Button(action: azione) { RigaMenu(titolo: titolo, sotto: sotto, valore: valore, coloreSotto: colore) }.buttonStyle(.plain)
    }

    private func scheda(icona: String, titolo: String, nota: String, azione: @escaping () -> Void) -> some View {
        Button(action: azione) {
            HStack(spacing: 12) {
                Image(systemName: icona).font(.callout.weight(.semibold)).foregroundStyle(Binario.ok)
                    .inScatola().frame(width: 40, height: 40).background(Binario.okSfondo, in: Circle())
                VStack(alignment: .leading, spacing: 2) {
                    Text(titolo).font(.callout.weight(.semibold)).foregroundStyle(Binario.testo)
                    Text(nota).font(.footnote).foregroundStyle(Binario.testo2).multilineTextAlignment(.leading)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                Freccia()
            }
            .padding(.horizontal, 14).padding(.vertical, 12)
            .scheda()
        }
        .buttonStyle(.plain)
    }
}

struct VistaImpostazioni: View {
    @EnvironmentObject private var ambiente: Ambiente
    @Binding var percorso: [DestinazionePerTe]
    @AppStorage("aspetto") private var aspetto = "sistema"
    @AppStorage(Locali.chiaveAvvisi) private var avvisi = true
    @AppStorage(Locali.chiaveSilenzio) private var silenzio = true
    @State private var google = Apri.googleMaps

    var body: some View {
        let dati = ambiente.dati
        let icloud = SincroICloud.shared.attiva
        ContenutoImpostazioni(
            attive: dati.numeroFunzioniAttive(), totali: Funzione.companion.quante,
            sincro: (icloud ? t(.sincroIcloudAccesa) : t(.sincroSoloQuiIphone), icloud ? t(.sincroIcloudNota) : t(.sincroSoloQuiNota)),
            ritorno: Binding(get: { dati.ritornoDalle13Da(stato: ambiente.stato) }, set: { dati.ritornoDalle13 = $0 }),
            meteo: Binding(get: { dati.meteoRiepilogoDa(stato: ambiente.stato) }, set: { dati.meteoRiepilogo = $0 }),
            abbonamento: abbonamento, aspetto: $aspetto, googleMaps: $google, avvisi: $avvisi, silenzio: $silenzio, altre: altre,
            onVai: { percorso.append($0) },
            onLingua: { Apri.link(UIApplication.openSettingsURLString) },
            lingua: linguaScelta()
        )
        .onChange(of: google) { _, nuovo in Apri.googleMaps = nuovo }
        .onChange(of: avvisi) { _, _ in GestoreSegui.shared.riprendi(ambiente: ambiente) }
        .onChange(of: silenzio) { _, _ in GestoreSegui.shared.riprendi(ambiente: ambiente) }
        .navigationTitle(t(.schedaImpostazioni))
    }

    private var altre: [(titolo: String, dove: DestinazionePerTe)] {
        let voci: [(Funzione, DestinazionePerTe)] = [(.bonus, .bonus), (.spese, .spese), (.mese, .mese)]
        return voci.filter { ambiente.dati.attiva(funzione: $0.0) }.map { (t($0.0.nome), $0.1) }
    }

    private var abbonamento: (nota: String, avviso: Bool) {
        let ora = adesso()
        guard let a = ambiente.dati.abbonamentoAttuale(adessoMs: ora) ?? ambiente.dati.ultimoAbbonamento() else { return (t(.nessunAbbonamento), false) }
        let stato = a.stato(adessoMs: ora)
        return ("\(a.da.nomeBello) ↔ \(a.a.nomeBello) · \(stato.prefix(1).lowercased() + stato.dropFirst())", a.giorniAllaScadenza(adessoMs: ora) <= 7)
    }
}

/// «Funzioni» come nella tavola iOS-Funzioni: ognuna si accende quando serve.
struct VistaFunzioni: View {
    @EnvironmentObject private var ambiente: Ambiente
    @Binding var percorso: [DestinazionePerTe]
    @State private var messaggio: String?

    var body: some View {
        let _ = ambiente.stato
        Schermata {
            Text(t(.funzioniSpiegazioneIphone)).font(.subheadline).foregroundStyle(Binario.testo2).padding(.horizontal, 4)
            RiquadroNotificheSpente()
            ForEach(GruppoFunzioni.companion.tutti, id: \.name) { gruppo in
                TitoloGruppo(testo: t(gruppo.titolo))
                GruppoRighe {
                    ForEach(PaginaFunzioni.shared.funzioni(g: gruppo), id: \.chiave) { f in riga(f) }
                }
            }
            if let sveglia = PaginaFunzioni.shared.sveglia(dati: ambiente.dati) {
                GruppoRighe {
                    Button { percorso.append(.sveglia) } label: {
                        RigaMenu(titolo: t(.impostaSveglia), sotto: sveglia, coloreTitolo: Binario.verdeTesto)
                    }
                    .buttonStyle(.plain)
                }
                .padding(.top, 8)
            }
            Nota(testo: t(.funzioniNota)).padding(.top, 6)
        }
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            TitoloBarra(
                titolo: t(.funzioniTitolo),
                sotto: t(.funzioniAttive, String(ambiente.dati.numeroFunzioniAttive()), String(Funzione.companion.quante))
            )
        }
        .avvisino($messaggio)
    }

    @ViewBuilder
    private func riga(_ f: Funzione) -> some View {
        let dove = t(PaginaFunzioni.shared.soloQui(f: f) ? .doveQuiIphone : .doveTuttiIphone)
        // Prima di iOS 26 le app non possono suonare come una sveglia: qui si dice, invece di accenderla per niente.
        let sveglia = f == .sveglia && !GestoreSveglia.disponibile
        if f.disponibile, !sveglia {
            VStack(alignment: .leading, spacing: 0) {
                RigaInterruttore(titolo: t(f.nome), sotto: t(f.nota), coda: dove, acceso: acceso(f))
                if PaginaFunzioni.shared.conSchermata(f: f), let d = Self.schermata(f) {
                    Button(t(.vediCome)) { percorso.append(d) }
                        .font(.footnote.weight(.semibold)).tint(Binario.verdeTesto)
                        .padding(.horizontal, 16).padding(.bottom, 10)
                }
            }
        } else {
            VStack(alignment: .leading, spacing: 1) {
                Text(t(f.nome)).font(.callout).foregroundStyle(Binario.testo2)
                Text(t(f.nota)).font(.footnote).foregroundStyle(Binario.testo2)
                Text(t(sveglia ? .svegliaIos26 : .inArrivo)).font(.caption.weight(.semibold)).foregroundStyle(Binario.testo2)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 16).padding(.vertical, 8)
            .accessibilityElement(children: .combine)
        }
    }

    private static func schermata(_ f: Funzione) -> DestinazionePerTe? {
        switch f {
        case .riepilogo: .mattino
        case .bonus: .bonus
        case .spese: .spese
        case .notaSpese: .lavoro
        case .mese: .mese
        case .anno: .anno
        case .lavori: .lavori
        case .cambioOrario: .cambio
        case .salaBlu: .accessibilita
        default: nil
        }
    }

    private func acceso(_ f: Funzione) -> Binding<Bool> {
        Binding(get: { ambiente.dati.attiva(funzione: f) }, set: { nuovo in
            ambiente.dati.impostaFunzione(funzione: f, accesa: nuovo)
            guard nuovo else { return }
            Task { await Permessi.chiedi(per: f) }
            if PaginaFunzioni.shared.vuoleTratta(f: f), ambiente.dati.tratte().isEmpty { messaggio = t(.funzioneSenzaTratta) }
            // Prima di suonare la sveglia mostra a che ora.
            if f == .sveglia { percorso.append(.sveglia) }
        })
    }
}

/// I permessi si chiedono solo quando si accende la funzione che li usa.
@MainActor
enum Permessi {
    static func notifiche() async {
        _ = try? await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound, .badge])
    }

    static func chiedi(per f: Funzione) async {
        if f == .calendario, !LettoreCalendario.permesso { _ = await LettoreCalendario.chiedi() }
        if f == .stazione || f == .stima { _ = await PosizioneTelefono.shared.attuale() }
        if PaginaFunzioni.shared.conNotifiche(f: f) {
            await notifiche()
        }
        if f == .sveglia, #available(iOS 26.0, *) { _ = try? await AlarmManager.shared.requestAuthorization() }
    }
}

/// Primo avvio in quattro passi (tavola iOS-PrimoAvvio): promesse, casa e lavoro, funzioni, dove stanno i dati.
struct VistaPrimoAvvio: View {
    @EnvironmentObject private var ambiente: Ambiente
    @State private var passo = 0
    @State private var casa: Stazione?
    @State private var lavoro: Stazione?
    @State private var scelta: Campo?
    @State private var icloud = false

    enum Campo: String, Identifiable {
        case casa, lavoro
        var id: String { rawValue }
    }

    private static let funzioni: [Funzione] = [.sveglia, .pianoB, .cambioOrario, .riepilogo, .stazione].filter { $0 != .sveglia || GestoreSveglia.disponibile }

    var body: some View {
        let _ = ambiente.stato
        VStack(spacing: 0) {
            ZStack {
                HStack(spacing: 8) {
                    ForEach(0..<4, id: \.self) { i in
                        Capsule().fill(i <= passo ? Binario.verde : Color(esadecimale: 0xC7C7CC)).frame(width: i == passo ? 24 : 8, height: 8)
                    }
                }
                .accessibilityElement()
                .accessibilityLabel(t(.passoDi, String(passo + 1), "4"))
                HStack {
                    if passo > 0 {
                        Button { withAnimation { passo -= 1 } } label: { Image(systemName: "chevron.left").font(.body.weight(.semibold)).inScatola().frame(width: 44, height: 44) }
                            .accessibilityLabel(t(.indietro))
                    }
                    Spacer()
                    if passo == 1 || passo == 2 {
                        Button(t(.salta)) { withAnimation { passo += 1 } }.font(.body.weight(.semibold)).frame(minHeight: 44)
                    }
                }
                .tint(Binario.verdeTesto)
            }
            .padding(.horizontal, 16).frame(height: 56)
            ScrollView {
                VStack(alignment: .leading, spacing: 12) { contenuto }.padding(.horizontal, 16).padding(.bottom, 16)
            }
            PulsantePrimario(testo: t(passo == 0 ? .iniziamo : passo == 3 ? .fatto : .avanti), azione: avanti)
                .padding(.horizontal, 16).padding(.vertical, 12)
        }
        .sfondoBinario()
        .sheet(item: $scelta) { c in
            NavigationStack {
                RicercaStazione(titolo: t(c == .casa ? .casa : .lavoro), ancheOrario: true) { s in
                    if c == .casa { casa = s } else { lavoro = s }
                    scelta = nil
                }
                .toolbar { ToolbarItem(placement: .cancellationAction) { Button(t(.annulla)) { scelta = nil } } }
            }
        }
    }

    @ViewBuilder
    private var contenuto: some View {
        switch passo {
        case 0:
            VStack(spacing: 10) {
                Marchio(lato: 96)
                Text(t(.appNome)).font(.largeTitle.weight(.bold)).foregroundStyle(Binario.testo).accessibilityAddTraits(.isHeader)
                Text(t(.primoSottotitolo)).font(.body).foregroundStyle(Binario.testo2).multilineTextAlignment(.center)
            }
            .frame(maxWidth: .infinity).padding(.top, 40).padding(.bottom, 12)
            GruppoRighe {
                ForEach([Chiave.primoPromessa1, .primoPromessa2, .primoPromessa3], id: \.name) { k in
                    HStack(spacing: 14) {
                        Image(systemName: "checkmark").font(.callout.weight(.semibold)).foregroundStyle(Binario.verdeTesto)
                        Text(t(k)).font(.callout).foregroundStyle(Binario.testo)
                        Spacer(minLength: 0)
                    }
                    .padding(.horizontal, 16).padding(.vertical, 12).frame(minHeight: 52)
                }
            }
            Nota(testo: t(.primoLinguaIphone) + " " + t(.primoNonUfficiale)).padding(.horizontal, 12)
        case 1:
            titolo(t(.primoDoveVai), t(.primoDoveVaiNota))
            GruppoRighe {
                Button { scelta = .casa } label: { RigaMenu(titolo: t(.casa), valore: casa?.nomeBello ?? t(.scegliStazione)) }.buttonStyle(.plain)
                Button { scelta = .lavoro } label: { RigaMenu(titolo: t(.lavoro), valore: lavoro?.nomeBello ?? t(.scegliStazione)) }.buttonStyle(.plain)
            }
            Nota(testo: t(.primaTrattaNota)).padding(.horizontal, 12)
        case 2:
            titolo(t(.primoCosaFaccia), t(.primoTuttoSpento))
            GruppoRighe {
                ForEach(Self.funzioni, id: \.chiave) { f in
                    RigaInterruttore(titolo: t(f.nome), sotto: t(f.nota), acceso: Binding(
                        get: { ambiente.dati.attiva(funzione: f) },
                        set: { nuovo in
                            ambiente.dati.impostaFunzione(funzione: f, accesa: nuovo)
                            if nuovo { Task { await Permessi.chiedi(per: f) } }
                        }
                    ))
                }
            }
            Nota(testo: t(.primoAltre, String(Int(Funzione.companion.quante) - Self.funzioni.count))).padding(.horizontal, 12)
        default:
            titolo(t(.primoDati), t(.primoDatiNota))
            GruppoRighe {
                scelta(t(.icloud), t(.sincroIcloudNota), icloud) { icloud = true }
                scelta(t(.soloIphone), t(.soloIphoneNota), !icloud) { icloud = false }
            }
            Nota(testo: t(.primoCambiaSincro)).padding(.horizontal, 12)
        }
    }

    private func titolo(_ testo: String, _ nota: String) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(testo).font(.title.weight(.bold)).foregroundStyle(Binario.testo).accessibilityAddTraits(.isHeader)
            Text(nota).font(.callout).foregroundStyle(Binario.testo2)
        }
        .padding(.horizontal, 4).padding(.top, 12)
    }

    private func scelta(_ nome: String, _ nota: String, _ scelto: Bool, _ azione: @escaping () -> Void) -> some View {
        Button(action: azione) {
            HStack(spacing: 12) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(nome).font(.callout).foregroundStyle(Binario.testo)
                    Text(nota).font(.footnote).foregroundStyle(Binario.testo2).multilineTextAlignment(.leading)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                Image(systemName: "checkmark").font(.body.weight(.semibold)).foregroundStyle(Binario.verdeTesto).opacity(scelto ? 1 : 0)
            }
            .padding(.horizontal, 16).padding(.vertical, 10).contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(scelto ? .isSelected : [])
    }

    private func avanti() {
        guard passo == 3 else {
            withAnimation { passo += 1 }
            return
        }
        if let casa, let lavoro, casa.codice != lavoro.codice {
            ambiente.dati.salvaCasaLavoro(casa: casa, lavoro: lavoro)
        } else if let una = casa ?? lavoro {
            // Una sola: non è una tratta, ma la stazione serve lo stesso.
            ambiente.dati.aggiungiPreferita(stazione: una)
        }
        // Anche «solo su questo iPhone»: dopo «Cancella tutto» potrebbe essere rimasto acceso.
        SincroICloud.shared.imposta(icloud)
        ambiente.dati.segnaPrimoAvvioFatto()
        // La sveglia appena accesa: si vede a che ora suona, prima che suoni.
        if ambiente.dati.attiva(funzione: .sveglia), !ambiente.dati.svegliaConfermata { ambiente.daAprire = "sveglia" }
    }
}

/// Il treno bianco sul quadrato verde.
struct Marchio: View {
    let lato: CGFloat

    var body: some View {
        RoundedRectangle(cornerRadius: lato * 0.25, style: .continuous)
            .fill(LinearGradient(colors: [Color(esadecimale: 0x119A5B), Binario.verde], startPoint: .topLeading, endPoint: .bottom))
            .frame(width: lato, height: lato)
            .overlay(Image(systemName: "tram.fill").font(.system(size: lato * 0.42)).foregroundStyle(.white))
            .accessibilityHidden(true)
    }
}
