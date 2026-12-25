import Shared
import SwiftUI

/// «Accessibilità» come nella tavola iOS-Accessibilita.
struct ContenutoAccessibilita: View {
    var sotto: String?
    let stazioni: [StazioneAccessibile]
    @Binding var scelta: Int
    /// RFI non risponde: dello stato degli ascensori non si sa niente.
    var nonSiSa = false
    var onRiprova: () -> Void = {}
    var avvisi: [AvvisoAscensore] = []
    var righe: [RigaAccesso]?
    var messaggio: String?
    @Binding var ricorda: Bool
    var onPagina: () -> Void = {}
    var onChiama: () -> Void = {}
    var onVerde: () -> Void = {}
    var onOnline: () -> Void = {}

    var body: some View {
        Schermata {
            if stazioni.count > 1 {
                if stazioni.count <= 3 {
                    Selettore(voci: stazioni.enumerated().map { VoceScelta($0.offset, nome($0.element)) }, scelta: $scelta)
                } else {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(stazioni.indices, id: \.self) { i in PillolaFiltro(testo: nome(stazioni[i]), scelta: i == scelta) { scelta = i } }
                        }
                    }
                }
            }
            if let sotto { Nota(testo: sotto).padding(.horizontal, 12) }
            if nonSiSa {
                VStack(alignment: .leading, spacing: 8) {
                    Text(t(.accessibilitaNonLetta)).font(.callout).foregroundStyle(Binario.avviso)
                    Button(t(.riprova), action: onRiprova).font(.callout.weight(.semibold)).tint(Binario.avviso)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(16)
                .background(Binario.avvisoSfondo, in: RoundedRectangle(cornerRadius: 24, style: .continuous))
            }
            ForEach(Array(avvisi.enumerated()), id: \.offset) { _, a in
                VStack(alignment: .leading, spacing: 4) {
                    Text(a.titolo).font(.callout.weight(.semibold)).foregroundStyle(Binario.avviso)
                    Text(a.testo).font(.callout).foregroundStyle(Binario.testo)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(16)
                .background(Binario.avvisoSfondo, in: RoundedRectangle(cornerRadius: 24, style: .continuous))
                .overlay { RoundedRectangle(cornerRadius: 24, style: .continuous).strokeBorder(Color(light: 0xE8A15C, dark: 0x8A5A2B), lineWidth: 2) }
                .accessibilityElement(children: .combine)
            }
            if let righe {
                TitoloGruppo(testo: t(.comeSiArriva))
                GruppoRighe {
                    ForEach(Array(righe.enumerated()), id: \.offset) { _, r in
                        HStack(spacing: 12) {
                            Text(r.nome).font(.callout).foregroundStyle(Binario.testo).frame(maxWidth: .infinity, alignment: .leading)
                            Text(r.valore.prefix(1).uppercased() + r.valore.dropFirst()).font(.callout)
                                .foregroundStyle(r.stato == .inParte ? Binario.avviso : Binario.testo2)
                        }
                        .padding(.horizontal, 16).padding(.vertical, 10).frame(minHeight: 50)
                        .accessibilityElement(children: .combine)
                    }
                }
            } else {
                StatoVuoto(caso: messaggio.map { .testo($0) } ?? .attesa)
            }
            GruppoRighe {
                Button(action: onPagina) { RigaMenu(titolo: t(.apriPaginaRfi), coloreTitolo: Binario.verdeTesto, esterno: true) }.buttonStyle(.plain)
            }
            GruppoRighe { RigaInterruttore(titolo: t(.ricordaSalaBlu), sotto: t(.ricordaSalaBluSotto), acceso: $ricorda) }.padding(.top, 6)
            TitoloGruppo(testo: t(.prenotaAssistenza))
            GruppoRighe {
                Button(action: onChiama) { RigaMenu(titolo: t(.salaBluChiama, SalaBlu.shared.TELEFONO)) }.buttonStyle(.plain)
                Button(action: onVerde) { RigaMenu(titolo: t(.salaBluVerde, SalaBlu.shared.NUMERO_VERDE)) }.buttonStyle(.plain)
                Button(action: onOnline) { RigaMenu(titolo: t(.salaBluOnline), esterno: true) }.buttonStyle(.plain)
            }
            Nota(testo: t(.accessibilitaPiede)).padding(.horizontal, 12)
        }
    }

    private func nome(_ s: StazioneAccessibile) -> String { s.guasto?.boolValue == true ? s.nome + " ⚠︎" : s.nome }
}

struct VistaAccessibilita: View {
    @EnvironmentObject private var ambiente: Ambiente
    @State private var scelta = 0
    @State private var guasti: [GuastoRfi]?
    @State private var controllato: Int64?
    @State private var errore = false
    @State private var giro = 0
    @State private var schede: [String: SchedaAccessibilita?] = [:]

    var body: some View {
        let dati = ambiente.dati
        let stazioni = Accessibilita.shared.stazioni(preferite: dati.stazioniPreferiteDa(stato: ambiente.stato), tratte: dati.tratteDa(stato: ambiente.stato))
        let corrente = scelta < stazioni.count ? stazioni[scelta] : nil
        let tutti = guasti ?? []
        let delle = corrente.map { Accessibilita.shared.guastiDi(guasti: tutti, s: $0) } ?? []
        let letta: SchedaAccessibilita?? = corrente.flatMap { schede[$0.codice] }
        ContenutoAccessibilita(
            sotto: controllato.map { t(.accessibilitaSotto, oraMinuti($0)) },
            stazioni: Accessibilita.shared.chip(stazioni: stazioni, guasti: guasti), scelta: $scelta,
            nonSiSa: errore && corrente != nil, onRiprova: { giro += 1 },
            avvisi: Accessibilita.shared.avvisi(guasti: delle),
            righe: letta.flatMap { $0 }.map { Accessibilita.shared.righe(s: $0, guasti: guasti == nil ? nil : delle) },
            messaggio: corrente == nil ? t(.accessibilitaSenzaStazioni) : letta != nil ? t(.schedaNonLetta) : nil,
            ricorda: Binding(get: { dati.attiva(funzione: .salaBlu) }, set: { dati.impostaFunzione(funzione: .salaBlu, accesa: $0) }),
            onPagina: { Apri.link(corrente.flatMap { Accessibilita.shared.pagina(s: $0) } ?? SalaBlu.shared.ASCENSORI) },
            onChiama: { Apri.link(SalaBlu.shared.uriTelefono) },
            onVerde: { Apri.link(SalaBlu.shared.uriNumeroVerde) },
            onOnline: { Apri.link(SalaBlu.shared.ONLINE) }
        )
        .navigationTitle(t(.accessibilitaTitolo))
        .navigationBarTitleDisplayMode(.inline)
        .task(id: giro) {
            errore = false
            if giro > 0 { schede = schede.filter { $0.value != nil } }
            do {
                guasti = try await ambiente.accessibilitaRfi.guasti()
                controllato = adesso()
            } catch {
                // Non si sa: non vuol dire che gli ascensori funzionano.
                if !Task.isCancelled { errore = true }
            }
        }
        .task(id: "\(corrente?.codice ?? "")-\(giro)") {
            guard let s = corrente, schede[s.codice] == nil else { return }
            let scheda = try? await ambiente.accessibilitaRfi.scheda(stazione: s)
            guard !Task.isCancelled else { return }
            schede[s.codice] = .some(scheda)
        }
    }
}
