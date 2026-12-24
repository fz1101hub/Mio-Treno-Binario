import Shared
import SwiftUI

private let indirizzoCodice = "https://github.com/fz1101hub/Mio-Treno-Binario"

struct VistaInformazioni: View {
    @EnvironmentObject private var ambiente: Ambiente
    @Binding var percorso: [DestinazionePerTe]
    @State private var presentazione = false

    static var versione: String { Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "?" }

    var body: some View {
        Schermata {
            VStack(spacing: 6) {
                Marchio(lato: 72)
                Text(t(.appNome)).font(.title2.weight(.bold)).foregroundStyle(Binario.testo)
                Text(t(.infoVersione, Self.versione)).font(.subheadline).foregroundStyle(Binario.testo2)
            }
            .frame(maxWidth: .infinity).padding(20).scheda()
            .accessibilityElement(children: .combine)
            TitoloGruppo(testo: t(.contribuisci))
            GruppoRighe {
                esterna(t(.codiceSorgente), t(.codiceNota)) { Apri.link(indirizzoCodice) }
                esterna(t(.segnala), t(.segnalaNota), azione: segnala)
                esterna(t(.traduci), t(.traduciNota)) { Apri.link(indirizzoCodice + "/blob/main/shared/testi/testi.tsv") }
            }
            TitoloGruppo(testo: t(.trasparenza))
            GruppoRighe {
                Button { percorso.append(.fonti) } label: { RigaMenu(titolo: t(.fontiDati), sotto: t(.fontiNota)) }.buttonStyle(.plain)
                Button { percorso.append(.privacy) } label: { RigaMenu(titolo: t(.privacyDati), sotto: t(.privacyNota)) }.buttonStyle(.plain)
                RigaMenu(titolo: t(.licenzeSoftware), sotto: t(.licenza), freccia: false)
            }
            Nota(testo: t(.infoIndipendente)).padding(.horizontal, 12)
            Button(t(.rivediPresentazione)) { presentazione = true }
                .font(.callout.weight(.medium)).underline().tint(Binario.verdeTesto).frame(maxWidth: .infinity, minHeight: 44)
        }
        .navigationTitle(t(.informazioni))
        .navigationBarTitleDisplayMode(.inline)
        .sheet(isPresented: $presentazione) { Presentazione() }
    }

    private func esterna(_ titolo: String, _ nota: String, azione: @escaping () -> Void) -> some View {
        Button(action: azione) { RigaMenu(titolo: titolo, sotto: nota, esterno: true) }.buttonStyle(.plain)
    }

    /// Una segnalazione già compilata con le versioni, nessun dato personale.
    private func segnala() {
        let corpo = "\n\n---\nMio Treno \(Self.versione) · iOS \(UIDevice.current.systemVersion)"
        Apri.link(indirizzoCodice + "/issues/new?body=" + (corpo.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? ""))
    }
}

/// «Rivedi la presentazione»: le promesse del primo avvio, senza toccare i dati.
private struct Presentazione: View {
    @Environment(\.dismiss) private var chiudi

    var body: some View {
        VStack(spacing: 16) {
            Spacer()
            Marchio(lato: 96)
            Text(t(.appNome)).font(.largeTitle.weight(.bold))
            Text(t(.primoSottotitolo)).foregroundStyle(Binario.testo2).multilineTextAlignment(.center)
            GruppoRighe {
                ForEach([Chiave.primoPromessaPubblicita, .primoPromessaCodice, .primoPromessaDati], id: \.name) { k in
                    Label { Text(t(k)).font(.callout).frame(maxWidth: .infinity, alignment: .leading) } icon: {
                        Image(systemName: "checkmark").foregroundStyle(Binario.verdeTesto)
                    }
                    .padding(.horizontal, 16).padding(.vertical, 14)
                }
            }
            Spacer()
            PulsantePrimario(testo: t(.chiudi)) { chiudi() }
        }
        .padding(16)
        .sfondoBinario()
    }
}

/// «Fonti dei dati» come nella tavola iOS-Fonti.
struct ContenutoFonti: View {
    let fonti: [FonteDati]

    var body: some View {
        Schermata(spazio: 12) {
            Text(t(.fontiIntro)).font(.subheadline).foregroundStyle(Binario.testo2).padding(.horizontal, 4)
            GruppoRighe {
                ForEach(fonti, id: \.nome) { f in
                    HStack(spacing: 12) {
                        Circle().fill(Binario.verdeTesto).frame(width: 8, height: 8).accessibilityHidden(true)
                        VStack(alignment: .leading, spacing: 1) {
                            Text(f.nome).font(.callout).foregroundStyle(Binario.testo)
                            Text(f.nota).font(.footnote).foregroundStyle(Binario.testo2)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        Text(t(.attiva)).font(.footnote.weight(.semibold)).foregroundStyle(Binario.ok)
                    }
                    .padding(.horizontal, 16).padding(.vertical, 8).frame(minHeight: 56)
                    .accessibilityElement(children: .combine)
                }
            }
            Nota(testo: t(.infoIndipendente)).padding(.horizontal, 12)
        }
    }
}

struct VistaFonti: View {
    @State private var data: String?

    var body: some View {
        ContenutoFonti(fonti: Fonti.shared.elenco(dataOrario: data))
            .navigationTitle(t(.fontiDati))
            .navigationBarTitleDisplayMode(.inline)
            .task { data = await OrarioSulTelefono.shared.data() }
    }
}

/// «Privacy e dati» come nella tavola iOS-Privacy.
struct VistaPrivacy: View {
    @EnvironmentObject private var ambiente: Ambiente
    @Binding var percorso: [DestinazionePerTe]
    @State private var conferma = false
    @State private var esporta = false
    @State private var documento = DocumentoMioTreno(testo: "")
    @State private var messaggio: String?

    var body: some View {
        Schermata {
            HStack(alignment: .top, spacing: 12) {
                Image(systemName: "checkmark.shield").font(.title2).foregroundStyle(Binario.ok).accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 4) {
                    Text(t(.privacyTitolo)).font(.body.weight(.semibold))
                    Text(t(.privacyTesto)).font(.subheadline)
                }
                .foregroundStyle(Binario.ok)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(16)
            .background(Binario.okSfondo, in: RoundedRectangle(cornerRadius: 24, style: .continuous))
            TitoloGruppo(testo: t(.doveDati))
            GruppoRighe {
                RigaMenu(titolo: t(.suIphone), sotto: t(.suTelefonoNota), freccia: false)
                RigaMenu(titolo: t(.nelIcloud), sotto: t(.nelIcloudNota), freccia: false)
            }
            TitoloGruppo(testo: t(.posizione))
            Text(t(.posizioneTesto)).font(.subheadline).foregroundStyle(Binario.testo)
                .frame(maxWidth: .infinity, alignment: .leading).padding(16).scheda()
            TitoloGruppo(testo: t(.richiesteFonti))
            GruppoRighe {
                Button { percorso.append(.fonti) } label: { RigaMenu(titolo: t(.partonoIphone), sotto: t(.partonoTelefonoNota)) }.buttonStyle(.plain)
            }
            TitoloGruppo(testo: t(.tuoiDati))
            GruppoRighe {
                Button {
                    documento = DocumentoMioTreno(testo: ambiente.registro.esportaFile())
                    esporta = true
                } label: { RigaMenu(titolo: t(.esportaTutto), freccia: false, coloreTitolo: Binario.verdeTesto) }
                .buttonStyle(.plain)
                Button { conferma = true } label: { RigaMenu(titolo: t(.cancellaTutto), freccia: false, coloreTitolo: Binario.errore) }.buttonStyle(.plain)
            }
            Nota(testo: t(.cancellaNota)).padding(.horizontal, 12)
        }
        .navigationTitle(t(.privacyDati))
        .navigationBarTitleDisplayMode(.inline)
        .confirmationDialog(t(.cancellaTutto), isPresented: $conferma, titleVisibility: .visible) {
            Button(t(.cancellaTutto), role: .destructive, action: cancella)
            Button(t(.annulla), role: .cancel) {}
        } message: { Text(t(.cancellaNota)) }
        .fileExporter(isPresented: $esporta, document: documento, contentType: .json, defaultFilename: "mio-treno") { esito in
            if case .success = esito { messaggio = t(.fileSalvato) }
        }
        .avvisino($messaggio)
    }

    private func cancella() {
        GestoreSegui.shared.smetti(ambiente: ambiente)
        ambiente.registro.cancellaTutto()
        for o in ambiente.orariSalvati { ambiente.orari.togli(id: o.id) }
        for v in ambiente.viaggi { ambiente.diario.togli(id: v.id) }
        messaggio = t(.cancellato)
    }
}

/// «Sincronizzazione»: iCloud e il file da passare a un altro telefono (anche Android).
struct VistaSincronizzazione: View {
    @EnvironmentObject private var ambiente: Ambiente
    @State private var icloud = SincroICloud.shared.attiva
    @State private var esporta = false
    @State private var importa = false
    @State private var documento = DocumentoMioTreno(testo: "")
    @State private var messaggio: String?

    var body: some View {
        Schermata {
            VStack(spacing: 8) {
                Image(systemName: icloud ? "checkmark" : "iphone").font(.title2.weight(.semibold)).foregroundStyle(.white)
                    .frame(width: 52, height: 52).background(Binario.verde, in: Circle()).accessibilityHidden(true)
                Text(t(icloud ? .sincroIcloudAccesa : .sincroSoloQuiIphone)).font(.title3.weight(.semibold)).foregroundStyle(Binario.testo).multilineTextAlignment(.center)
                Text(t(icloud ? .sincroIcloudNota : .sincroSoloQuiNota)).font(.footnote).foregroundStyle(Binario.testo2).multilineTextAlignment(.center)
            }
            .frame(maxWidth: .infinity).padding(16).scheda()
            TitoloGruppo(testo: t(.doveSalvano))
            GruppoRighe { RigaInterruttore(titolo: t(.icloud), sotto: t(.sincroIcloudNota), acceso: $icloud) }
            TitoloGruppo(testo: t(.allineaTitolo))
            VStack(alignment: .leading, spacing: 12) {
                Text(t(.allineaNota)).font(.subheadline).foregroundStyle(Binario.testo)
                HStack(spacing: 8) {
                    bottone(t(.esportaFile)) {
                        documento = DocumentoMioTreno(testo: ambiente.registro.esportaFile())
                        esporta = true
                    }
                    bottone(t(.importaFile)) { importa = true }
                }
                Text(t(.fileAvviso)).font(.footnote).foregroundStyle(Binario.avviso)
            }
            .padding(16)
            .scheda()
            Nota(testo: t(.sincroVocePerVoce)).padding(.horizontal, 12)
        }
        .onChange(of: icloud) { _, nuovo in SincroICloud.shared.imposta(nuovo) }
        .navigationTitle(t(.sezSincro))
        .navigationBarTitleDisplayMode(.inline)
        .fileExporter(isPresented: $esporta, document: documento, contentType: .json, defaultFilename: "mio-treno") { esito in
            if case .success = esito { messaggio = t(.fileSalvato) }
        }
        .fileImporter(isPresented: $importa, allowedContentTypes: [.json, .plainText, .data]) { esito in
            guard case .success(let url) = esito else { return }
            leggi(url)
        }
        .avvisino($messaggio)
    }

    private func bottone(_ testo: String, azione: @escaping () -> Void) -> some View {
        Button(action: azione) {
            Text(testo).font(.callout.weight(.semibold)).foregroundStyle(Binario.verdeTesto)
                .frame(maxWidth: .infinity, minHeight: 46).background(Binario.riempimento, in: Capsule())
        }
        .buttonStyle(.plain)
    }

    private func leggi(_ url: URL) {
        let accesso = url.startAccessingSecurityScopedResource()
        defer { if accesso { url.stopAccessingSecurityScopedResource() } }
        guard let testo = try? String(contentsOf: url, encoding: .utf8) else {
            messaggio = t(.fileNonValido)
            return
        }
        switch ambiente.registro.unisciDaFile(testo: testo) {
        case .uniti: messaggio = t(.datiUniti)
        case .uguali: messaggio = t(.datiGiaUguali)
        default: messaggio = t(.fileNonValido)
        }
    }
}
