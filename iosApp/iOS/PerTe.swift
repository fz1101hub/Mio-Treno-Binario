import CoreLocation
import Shared
import SwiftUI

/// Dove si può andare dalla scheda Per te.
enum DestinazionePerTe: Hashable {
    case preferiti, treno, inViaggio, mattino, puntualita, mese, anno, lavori, cambio, accessibilita, orari
    case impostazioni, funzioni, informazioni, fonti, privacy, sincronizzazione, siri
    case abbonamento, bonus, spese, lavoro, sveglia, preferenze, avvisi, indennizzo, allinea, copie, agenda, estero, regionali, gita, risultati
    /// Il treno di oggi con quel numero, dal promemoria di un viaggio.
    case trenoNumero(Int32)
    /// «codice|nome|codice|nome|numero», dalla notifica del treno seguito.
    case pianoB(String)
}

/// «Per te» come nella tavola iOS-PerTe: le tue stazioni, le tratte salvate, il tuo viaggio.
struct ContenutoPerTe<Altro: View>: View {
    let stazioni: [VocePerTe]
    let tratte: [VocePerTe]
    let viaggio: [VocePerTe]
    var onVoce: (String) -> Void = { _ in }
    var onTogli: (String) -> Void = { _ in }
    var onPrima: (String) -> Void = { _ in }
    /// La tratta che si chiama già «Casa → Lavoro».
    var casaLavoro: String?
    var onCasaLavoro: (String?) -> Void = { _ in }
    var onAggiungi: () -> Void = {}
    @ViewBuilder let altro: Altro

    var body: some View {
        Schermata {
            if !stazioni.isEmpty {
                TitoloSezione(testo: t(.mieStazioni))
                gruppo(stazioni, togli: true)
            }
            TitoloSezione(testo: t(.tratteSalvate), azione: (t(.aggiungi), onAggiungi))
            if tratte.isEmpty {
                Nota(testo: t(.nessunaTratta))
            } else {
                gruppo(tratte, togli: true)
                Nota(testo: t(tratte.count > 1 ? .trattePremiPrima : .trattePremi)).padding(.horizontal, 12)
            }
            altro
            TitoloSezione(testo: t(.ilMioViaggio))
            gruppo(viaggio, togli: false)
        }
    }

    private func gruppo(_ voci: [VocePerTe], togli: Bool) -> some View {
        GruppoRighe {
            ForEach(voci, id: \.chiave) { v in
                Button { onVoce(v.chiave) } label: {
                    RigaMenu(titolo: v.titolo, sotto: v.sotto, lettera: (String(v.titolo.prefix(1)).uppercased(), Self.colore(v.chiave)))
                }
                .buttonStyle(.plain)
                .contextMenu {
                    // Sveglia, riepilogo e widget usano la prima tratta.
                    if v.chiave.hasPrefix(PerTe.shared.TRATTA), v.chiave != voci.first?.chiave {
                        Button { onPrima(v.chiave) } label: { Label(t(.mettiPerPrima), systemImage: "arrow.up.to.line") }
                    }
                    if v.chiave.hasPrefix(PerTe.shared.TRATTA) {
                        if v.chiave == casaLavoro {
                            Button { onCasaLavoro(nil) } label: { Label(t(.usaNomiStazioni), systemImage: "textformat") }
                        } else {
                            Button { onCasaLavoro(v.chiave) } label: { Label(t(.chiamaCasaLavoro), systemImage: "house") }
                        }
                    }
                    if togli { Button(role: .destructive) { onTogli(v.chiave) } label: { Label(t(.elimina), systemImage: "trash") } }
                }
            }
        }
    }

    /// Verde le stazioni, verde scuro le tratte, arancio i treni di ogni giorno, petrolio agenda e orari, viola il resto.
    private static func colore(_ chiave: String) -> Color {
        if chiave.hasPrefix(PerTe.shared.STAZIONE) { return Binario.verde }
        if chiave.hasPrefix(PerTe.shared.TRATTA) { return Binario.verdeTratte }
        let ogniGiorno = [PerTe.shared.PREFERITI, PerTe.shared.SEGUITO, PerTe.shared.MATTINO, PerTe.shared.LAVORI, PerTe.shared.CAMBIO]
        if ogniGiorno.contains(chiave) { return Binario.arancio }
        if [PerTe.shared.AGENDA, PerTe.shared.ORARI, PerTe.shared.ALTRE_FERROVIE, PerTe.shared.GITA].contains(chiave) { return Color(esadecimale: 0x0E7490) }
        return chiave == PerTe.shared.IMPOSTAZIONI ? Color(esadecimale: 0x6C6C70) : Binario.viola
    }
}

struct VistaPerTe: View {
    @EnvironmentObject private var ambiente: Ambiente
    @EnvironmentObject private var piano: PianoViaggio
    @Binding var percorso: [DestinazionePerTe]
    let onStazione: (Stazione) -> Void
    let onTratta: (String) -> Void
    let onCerca: () -> Void
    @State private var piedi: [String: Int32] = [:]
    @State private var nuovaDa: Stazione?
    @State private var aggiungi = false
    @State private var scegliA = false

    var body: some View {
        let dati = ambiente.dati
        let stazioni = dati.stazioniPreferiteDa(stato: ambiente.stato)
        let tratte = dati.tratteDa(stato: ambiente.stato)
        NavigationStack(path: $percorso) {
            ContenutoPerTe(
                stazioni: stazioni.map { s in
                    VocePerTe(chiave: PerTe.shared.STAZIONE + s.codice, titolo: dati.nomeConLuogo(s: s), sotto: piedi[s.codice].map { t(.aPiediMin, String($0)) })
                },
                tratte: PerTe.shared.tratte(tratte: tratte),
                viaggio: PerTe.shared.viaggio(
                    dati: dati, tratte: tratte, viaggi: ambiente.viaggi, orariSalvati: Int32(ambiente.orariSalvati.count),
                    avvisi: ambiente.ultimiAvvisi?.1, adessoMs: adesso()
                ),
                onVoce: { apri($0, stazioni) },
                onTogli: { chiave in
                    if chiave.hasPrefix(PerTe.shared.STAZIONE) { dati.togliPreferita(codice: String(chiave.dropFirst(PerTe.shared.STAZIONE.count))) }
                    if chiave.hasPrefix(PerTe.shared.TRATTA) { dati.togliTratta(id: String(chiave.dropFirst(PerTe.shared.TRATTA.count))) }
                },
                onPrima: { chiave in dati.mettiPerPrima(id: String(chiave.dropFirst(PerTe.shared.TRATTA.count))) },
                casaLavoro: tratte.first { $0.casaLavoro == .andata }.map { PerTe.shared.TRATTA + $0.id },
                onCasaLavoro: { chiave in dati.impostaCasaLavoro(id: chiave.map { String($0.dropFirst(PerTe.shared.TRATTA.count)) }) },
                onAggiungi: { aggiungi = true }
            ) {
                if dati.attiva(funzione: .ultimo), let prima = tratte.first, UltimoTreno.shared.daMostrare(adessoMs: adesso()) {
                    TitoloSezione(testo: t(.ultimoTitolo))
                    SchedaUltimo(tratta: prima)
                }
                if dati.attiva(funzione: .calendario) {
                    TitoloSezione(testo: t(.calendarioTitolo))
                    SchedaCalendario(casa: tratte.first?.da)
                }
            }
            .navigationTitle(t(.schedaPerTe))
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button { percorso.append(.impostazioni) } label: { Image(systemName: "gearshape") }
                        .accessibilityLabel(t(.schedaImpostazioni))
                }
            }
            .navigationDestination(for: DestinazionePerTe.self) { d in destinazione(d) }
        }
        .sheet(isPresented: $aggiungi, onDismiss: { nuovaDa = nil }) {
            NavigationStack {
                RicercaStazione(titolo: t(.partenzaDa), ancheOrario: true) { s in
                    nuovaDa = s
                    scegliA = true
                }
                .navigationDestination(isPresented: $scegliA) {
                    RicercaStazione(titolo: t(.arrivoA), ancheOrario: true) { s in
                        if let da = nuovaDa, da.codice != s.codice { _ = ambiente.dati.aggiungiTratta(da: da, a: s) }
                        aggiungi = false
                    }
                }
                .toolbar { ToolbarItem(placement: .cancellationAction) { Button(t(.annulla)) { aggiungi = false } } }
            }
        }
        .task(id: stazioni.map(\.codice).joined()) { await contaPiedi(stazioni) }
    }

    @ViewBuilder
    private func destinazione(_ d: DestinazionePerTe) -> some View {
        switch d {
        case .preferiti: VistaPreferiti { percorso.append(.treno) }
        case .treno: VistaTreno()
        case .inViaggio: VistaInViaggio()
        case .mattino: VistaMattino(trattaId: nil)
        case .puntualita: VistaPuntualita()
        case .mese: VistaRiepilogoViaggi(annuale: false)
        case .anno: VistaRiepilogoViaggi(annuale: true)
        case .lavori: VistaLavori()
        case .cambio: VistaCambioOrario()
        case .accessibilita: VistaAccessibilita()
        case .orari: VistaOrariSalvati()
        case .impostazioni: VistaImpostazioni(percorso: $percorso)
        case .funzioni: VistaFunzioni(percorso: $percorso)
        case .informazioni: VistaInformazioni(percorso: $percorso)
        case .fonti: VistaFonti()
        case .privacy: VistaPrivacy(percorso: $percorso)
        case .sincronizzazione: VistaSincronizzazione(percorso: $percorso)
        case .allinea: VistaAllinea()
        case .copie: VistaCopie()
        case .agenda: VistaAgenda(onCerca: onCerca)
        case .estero: VistaEstero(onRegionali: { percorso.append(.regionali) })
        case .gita:
            VistaGite { g in
                piano.apri(g)
                percorso.append(.risultati)
            }
        case .risultati: VistaRisultati(piano: piano)
        case .regionali: VistaRegionali()
        case .trenoNumero(let n): VistaTrenoNumero(numero: n)
        case .siri: VistaSiri()
        case .abbonamento: VistaAbbonamento(percorso: $percorso, onCerca: onCerca)
        case .bonus: VistaBonus()
        case .spese: VistaSpese()
        case .lavoro: VistaViaggiLavoro()
        case .sveglia: VistaSveglia()
        case .preferenze: VistaPreferenze { if !percorso.isEmpty { percorso.removeLast() } }
        case .avvisi: VistaAvvisi()
        case .indennizzo: VistaIndennizzo()
        case .pianoB(let dove):
            if let p = SchedaPianoB.shared.daIndirizzo(testo: dove) { VistaPianoB(tratta: p.tratta, numero: p.numero?.int32Value) }
        }
    }

    private func apri(_ chiave: String, _ stazioni: [Stazione]) {
        let p = PerTe.shared
        if chiave.hasPrefix(p.STAZIONE) {
            if let s = stazioni.first(where: { p.STAZIONE + $0.codice == chiave }) { onStazione(s) }
            return
        }
        if chiave.hasPrefix(p.TRATTA) {
            onTratta(String(chiave.dropFirst(p.TRATTA.count)))
            return
        }
        let dove: [String: DestinazionePerTe] = [
            p.PREFERITI: .preferiti, p.SEGUITO: .inViaggio, p.MATTINO: .mattino, p.PUNTUALITA: .puntualita, p.MESE: .mese, p.ANNO: .anno,
            p.LAVORI: .lavori, p.CAMBIO: .cambio, p.ACCESSIBILITA: .accessibilita, p.ORARI: .orari, p.IMPOSTAZIONI: .impostazioni,
            p.AGENDA: .agenda, p.ALTRE_FERROVIE: .estero, p.GITA: .gita,
        ]
        guard let d = dove[chiave] else { return }
        // Senza un treno seguito si va a cercarne uno.
        let fermo = ambiente.dati.trenoSeguito(adessoMs: adesso()) == nil && ambiente.dati.appenaFinito(adessoMs: adesso()) == nil
        percorso.append(d == .inViaggio && fermo ? .treno : d)
    }

    /// «A piedi 8 min»: solo se la posizione è già consentita.
    private func contaPiedi(_ stazioni: [Stazione]) async {
        let stato = CLLocationManager().authorizationStatus
        guard stato == .authorizedWhenInUse || stato == .authorizedAlways, !stazioni.isEmpty,
              let tu = await PosizioneTelefono.shared.attuale(precisa: true) else { return }
        let passo = ambiente.dati.preferenzeViaggio.passo.metriAlMinuto
        for s in stazioni {
            guard let p = try? await ambiente.viaggiaTreno.posizioneStazione(codice: s.codice) else { continue }
            let minuti = Assistente.companion.minutiAPiedi(tu: tu, stazione: p, metriAlMinuto: passo)
            if minuti <= PerTe.shared.MASSIMO_A_PIEDI { piedi[s.codice] = minuti }
        }
    }
}
