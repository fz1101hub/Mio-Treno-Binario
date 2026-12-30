import Shared
import SwiftUI
import UniformTypeIdentifiers
import UserNotifications

private let indirizzoCodice = Progetto.shared.CODICE

struct VistaInformazioni: View {
    @EnvironmentObject private var ambiente: Ambiente
    @Binding var percorso: [DestinazionePerTe]
    @State private var presentazione = false
    @State private var licenze = false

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
                Button { licenze = true } label: { RigaMenu(titolo: t(.licenzeSoftware), sotto: t(.licenza)) }.buttonStyle(.plain)
            }
            Nota(testo: t(.infoIndipendente)).padding(.horizontal, 12)
            Button(t(.rivediPresentazione)) { presentazione = true }
                .font(.callout.weight(.medium)).underline().tint(Binario.verdeTesto).frame(maxWidth: .infinity, minHeight: 44)
        }
        .navigationTitle(t(.informazioni))
        .navigationBarTitleDisplayMode(.inline)
        .sheet(isPresented: $presentazione) { Presentazione() }
        .navigationDestination(isPresented: $licenze) { VistaLicenze() }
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

/// Le librerie dentro l'app, ognuna con la sua licenza e il collegamento al progetto.
private struct VistaLicenze: View {
    var body: some View {
        Schermata {
            GruppoRighe {
                ForEach(Licenze.shared.iphone, id: \.nome) { l in
                    Button { Apri.link(l.link) } label: { RigaMenu(titolo: l.nome, sotto: l.licenza, esterno: true) }.buttonStyle(.plain)
                }
                Button { Apri.link(Licenze.shared.TESTO_APACHE) } label: { RigaMenu(titolo: "Apache License 2.0", coloreTitolo: Binario.verdeTesto, esterno: true) }.buttonStyle(.plain)
            }
        }
        .navigationTitle(t(.licenzeSoftware))
        .navigationBarTitleDisplayMode(.inline)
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
                ForEach([Chiave.primoPromessa1, .primoPromessa2, .primoPromessa3], id: \.name) { k in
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
                    Button { if let link = f.link { Apri.link(link) } } label: { HStack(spacing: 12) {
                        Circle().fill(f.risponde?.boolValue == false ? Binario.avviso : f.risponde == nil ? Binario.testo2.opacity(0.4) : Binario.verdeTesto).frame(width: 8, height: 8).accessibilityHidden(true)
                        VStack(alignment: .leading, spacing: 1) {
                            Text(f.nome).font(.callout).foregroundStyle(Binario.testo)
                            Text(f.nota).font(.footnote).foregroundStyle(Binario.testo2)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        if let stato = f.stato { Text(stato).font(.footnote.weight(.semibold)).foregroundStyle(f.risponde?.boolValue == false ? Binario.avviso : Binario.ok) }
                    }
                    .padding(.horizontal, 16).padding(.vertical, 8).frame(minHeight: 56).contentShape(Rectangle()) }
                    .buttonStyle(.plain).allowsHitTesting(f.link != nil)
                    .accessibilityElement(children: .combine)
                }
            }
            Nota(testo: t(.infoIndipendente)).padding(.horizontal, 12)
        }
    }
}

struct VistaFonti: View {
    @State private var fonti: [FonteDati] = []

    var body: some View {
        Group { if fonti.isEmpty { StatoVuoto(caso: .attesa).frame(maxHeight: .infinity).sfondoBinario() } else { ContenutoFonti(fonti: fonti) } }
            .navigationTitle(t(.fontiDati))
            .navigationBarTitleDisplayMode(.inline)
            // L'orario può essere ancora da leggere: non dal main.
            .task { fonti = await OrarioSulTelefono.shared.fonti() }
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
                    Text(t(.privacyTestoIphone)).font(.subheadline)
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
            Text(t(.posizioneTestoIphone)).font(.subheadline).foregroundStyle(Binario.testo)
                .frame(maxWidth: .infinity, alignment: .leading).padding(16).scheda()
            TitoloGruppo(testo: t(.richiesteFonti))
            GruppoRighe {
                Button { percorso.append(.fonti) } label: { RigaMenu(titolo: t(.partonoIphone), sotto: t(.partonoTelefonoNota)) }.buttonStyle(.plain)
                Button { Apri.link(Progetto.shared.PRIVACY) } label: { RigaMenu(titolo: t(.informativaPrivacy), sotto: t(.informativaNota), esterno: true) }.buttonStyle(.plain)
            }
            TitoloGruppo(testo: t(.tuoiDati))
            GruppoRighe {
                Button {
                    documento = DocumentoMioTreno(testo: ambiente.registro.esportaTutto(
                        diario: ambiente.diario, orari: ambiente.orari, preferiti: RegistroPreferiti.shared.scrivi(registro: GestoreRegistro.shared.leggi())
                    ))
                    esporta = true
                } label: { RigaMenu(titolo: t(.esportaTutto), freccia: false, coloreTitolo: Binario.verdeTesto) }
                .buttonStyle(.plain)
                Button { conferma = true } label: { RigaMenu(titolo: t(.cancellaTutto), freccia: false, coloreTitolo: Binario.errore) }.buttonStyle(.plain)
            }
            Nota(testo: t(.cancellaNotaIphone)).padding(.horizontal, 12)
        }
        .navigationTitle(t(.privacyDati))
        .navigationBarTitleDisplayMode(.inline)
        .confirmationDialog(t(.cancellaTutto), isPresented: $conferma, titleVisibility: .visible) {
            Button(t(.cancellaTutto), role: .destructive, action: cancella)
            Button(t(.annulla), role: .cancel) {}
        } message: { Text(t(.cancellaNotaIphone) + (SincroICloud.shared.attiva ? " " + t(.fuoriAnche) : "")) }
        .fileExporter(isPresented: $esporta, document: documento, contentType: .json, defaultFilename: "mio-treno") { esito in
            if case .success = esito { messaggio = t(.fileSalvato) } else { messaggio = t(.fileNonSalvato) }
        }
        .avvisino($messaggio)
    }

    private func cancella() {
        GestoreSegui.shared.smetti(ambiente: ambiente)
        ambiente.registro.cancellaTutto()
        ambiente.copie.cancellaTutte()
        for o in ambiente.orariSalvati { ambiente.orari.togli(id: o.id) }
        for v in ambiente.viaggi { ambiente.diario.togli(id: v.id) }
        GestoreRegistro.shared.cancellaTutto()
        SincroICloud.shared.svuota()
        Locali.azzera()
        GestoreSempre.shared.aggiorna(ambiente: ambiente)
        OrarioSulTelefono.shared.dimenticaCitta()
        UNUserNotificationCenter.current().removeAllPendingNotificationRequests()
        UNUserNotificationCenter.current().removeAllDeliveredNotifications()
        // Anche le voci dell'icona, i file ricevuti e quelli preparati da mandare.
        UIApplication.shared.shortcutItems = []
        let file = FileManager.default
        if let documenti = file.urls(for: .documentDirectory, in: .userDomainMask).first { try? file.removeItem(at: documenti.appendingPathComponent("Inbox")) }
        for f in (try? file.contentsOfDirectory(at: file.temporaryDirectory, includingPropertiesForKeys: nil)) ?? [] { try? file.removeItem(at: f) }
        messaggio = t(.cancellato)
    }
}

/// Il file di Mio Treno da salvare con «Esporta tutto».
struct DocumentoMioTreno: FileDocument {
    static var readableContentTypes: [UTType] { [.json] }

    var testo: String

    init(testo: String) {
        self.testo = testo
    }

    init(configuration: ReadConfiguration) throws {
        guard let dati = configuration.file.regularFileContents, let testo = String(data: dati, encoding: .utf8) else {
            throw CocoaError(.fileReadCorruptFile)
        }
        self.testo = testo
    }

    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper {
        FileWrapper(regularFileWithContents: Data(testo.utf8))
    }
}
