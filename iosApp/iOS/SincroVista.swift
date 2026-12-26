import AVFoundation
import CoreImage.CIFilterBuiltins
import Shared
import SwiftUI

// MARK: - Sincronizzazione

/// «Sincronizzazione» come nella tavola iOS-Sincronizzazione; Google Drive non c'è ancora.
struct ContenutoSincronizzazione: View {
    @Binding var icloud: Bool
    /// «Allineato 2 min fa»; nil con la sincronizzazione spenta.
    var quando: String?
    var onOra: () -> Void = {}
    var onAllinea: () -> Void = {}
    var onCopie: () -> Void = {}

    var body: some View {
        Schermata {
            VStack(spacing: 8) {
                Image(systemName: icloud ? "checkmark" : "iphone").font(.title2.weight(.semibold)).foregroundStyle(.white)
                    .inScatola().frame(width: 52, height: 52).background(icloud ? Binario.verde : Color(esadecimale: 0x8E8E93), in: Circle()).accessibilityHidden(true)
                Text(icloud ? quando ?? t(.sincroIcloudAccesa) : t(.sincroSpenta)).font(.title3.weight(.semibold)).foregroundStyle(Binario.testo).multilineTextAlignment(.center)
                Text(t(icloud ? .sincroSoloIcloud : .sincroSpentaIphone)).font(.footnote).foregroundStyle(Binario.testo2).multilineTextAlignment(.center)
                if icloud {
                    Button(action: onOra) {
                        Text(t(.sincroOra)).font(.subheadline.weight(.semibold)).foregroundStyle(.white).padding(.horizontal, 18).frame(minHeight: 40)
                            .background(Binario.verde, in: Capsule())
                    }
                    .buttonStyle(.plain)
                    .padding(.top, 2)
                }
            }
            .frame(maxWidth: .infinity).padding(16).scheda()
            TitoloGruppo(testo: t(.doveSalvano))
            GruppoRighe {
                RigaInterruttore(titolo: t(.icloud), sotto: t(.sincroIcloudBreve), acceso: $icloud)
                RigaMenu(titolo: t(.googleDrive), sotto: t(.sincroGoogleNota), valore: t(.inArrivo), freccia: false)
            }
            TitoloGruppo(testo: t(.senzaAccount))
            GruppoRighe {
                Button(action: onAllinea) { RigaMenu(titolo: t(.allineaTitolo), sotto: t(.allineaBreveIphone)) }.buttonStyle(.plain)
                Button(action: onCopie) { RigaMenu(titolo: t(.copieTitolo), sotto: t(.copieBreveIphone)) }.buttonStyle(.plain)
            }
            Nota(testo: t(.sincroPiede)).padding(.horizontal, 12)
        }
    }
}

struct VistaSincronizzazione: View {
    @Binding var percorso: [DestinazionePerTe]
    @State private var icloud = SincroICloud.shared.attiva
    @State private var ora = adesso()
    @State private var messaggio: String?

    var body: some View {
        ContenutoSincronizzazione(
            icloud: $icloud, quando: quando,
            onOra: {
                SincroICloud.shared.sincronizza()
                ora = adesso()
                messaggio = SincroICloud.shared.esito()
            },
            onAllinea: { percorso.append(.allinea) }, onCopie: { percorso.append(.copie) }
        )
        .onChange(of: icloud) { _, nuovo in
            SincroICloud.shared.imposta(nuovo)
            ora = adesso()
            if nuovo, SincroICloud.shared.senzaAccesso { messaggio = SincroICloud.shared.esito() }
        }
        .avvisino($messaggio)
        .navigationTitle(t(.sezSincro))
        .navigationBarTitleDisplayMode(.inline)
        .task {
            while !Task.isCancelled {
                ora = adesso()
                try? await Task.sleep(nanoseconds: 30_000_000_000)
            }
        }
    }

    private var quando: String? {
        guard icloud, let ultima = SincroICloud.shared.ultima else { return nil }
        let minuti = (ora - ultima) / 60_000
        if minuti < 1 { return t(.sincroAdesso) }
        return minuti < 60 ? t(.sincroMinutiFa, String(minuti)) : t(.sincroAlle, oraMinuti(ultima))
    }
}

// MARK: - Allinea

/// Un codice QR disegnato con quadretti netti.
private struct CodiceDisegnato: View {
    let testo: String

    var body: some View {
        if let immagine = Self.disegna(testo) {
            Image(uiImage: immagine).interpolation(.none).resizable().scaledToFit().padding(10).background(Color.white)
                .accessibilityLabel(t(.codiceImmagine))
        }
    }

    static func disegna(_ testo: String) -> UIImage? {
        let filtro = CIFilter.qrCodeGenerator()
        filtro.message = Data(testo.utf8)
        filtro.correctionLevel = "L"
        guard let uscita = filtro.outputImage, let cg = CIContext().createCGImage(uscita, from: uscita.extent) else { return nil }
        return UIImage(cgImage: cg)
    }
}

enum ModoAllinea: Hashable { case mostra, inquadra }

/// «Allinea con un altro telefono» come nella tavola iOS-Allinea.
struct ContenutoAllinea<Camera: View>: View {
    @Binding var modo: ModoAllinea
    let codice: String?
    var contiene: String?
    var fileArrivato = false
    var onEsporta: () -> Void = {}
    var onImporta: () -> Void = {}
    var onUnisci: () -> Void = {}
    var onLascia: () -> Void = {}
    @ViewBuilder let fotocamera: Camera

    var body: some View {
        Schermata {
            if fileArrivato {
                VStack(alignment: .leading, spacing: 10) {
                    Text(t(.fileArrivato)).font(.body.weight(.semibold)).foregroundStyle(Binario.ok)
                    Text(t(.codicePrima)).font(.footnote).foregroundStyle(Binario.testo3)
                    PulsantePrimario(testo: t(.fileUnisci), azione: onUnisci)
                    Button(t(.annulla), action: onLascia).font(.callout.weight(.semibold)).tint(Binario.verdeTesto).frame(maxWidth: .infinity, minHeight: 44)
                }
                .padding(16)
                .background(Binario.okSfondo, in: RoundedRectangle(cornerRadius: 24, style: .continuous))
            }
            Selettore(voci: [VoceScelta(ModoAllinea.mostra, t(.codiceMostra)), VoceScelta(ModoAllinea.inquadra, t(.codiceInquadra))], scelta: $modo)
            if modo == .mostra { mostra } else { inquadra }
            TitoloGruppo(testo: t(.fileDistanza))
            VStack(alignment: .leading, spacing: 12) {
                Text(t(.fileComeIphone)).font(.subheadline).foregroundStyle(Binario.testo)
                HStack(spacing: 8) {
                    bottone(t(.esportaFile), onEsporta)
                    bottone(t(.importaFile), onImporta)
                }
                Text(t(.fileAvviso)).font(.footnote).foregroundStyle(Binario.avviso)
            }
            .padding(16)
            .scheda()
            Nota(testo: t(.allineaPiede)).padding(.horizontal, 12)
        }
    }

    private var mostra: some View {
        VStack(spacing: 12) {
            if let codice {
                // I codici fitti prendono tutta la larghezza: si leggono meglio.
                CodiceDisegnato(testo: codice).frame(maxWidth: codice.count > 700 ? .infinity : 200)
                (Text(t(.codiceIstruzioni) + " ") + Text(t(.codiceInquadra)).fontWeight(.semibold)).font(.subheadline).foregroundStyle(Binario.testo)
                if let contiene { Text(contiene).font(.footnote).foregroundStyle(Binario.testo2) }
            } else {
                Text(t(.codiceTroppo)).font(.subheadline).foregroundStyle(Binario.testo)
            }
        }
        .multilineTextAlignment(.center)
        .frame(maxWidth: .infinity)
        .padding(16)
        .scheda()
    }

    @ViewBuilder
    private var inquadra: some View {
        ZStack {
            Color(esadecimale: 0x10231B)
            fotocamera
            VStack(spacing: 14) {
                Image(systemName: "viewfinder").font(.system(size: 180, weight: .ultraLight)).foregroundStyle(Color(esadecimale: 0x7FDBB5)).accessibilityHidden(true)
                Text(t(.codiceAltro)).font(.subheadline).foregroundStyle(Binario.scuroTesto2)
            }
        }
        .frame(height: 320)
        .clipShape(RoundedRectangle(cornerRadius: 24, style: .continuous))
        Nota(testo: t(.codicePrima)).padding(.horizontal, 12)
    }

    private func bottone(_ testo: String, _ azione: @escaping () -> Void) -> some View {
        Button(action: azione) {
            Text(testo).font(.callout.weight(.semibold)).foregroundStyle(Binario.verdeTesto)
                .frame(maxWidth: .infinity, minHeight: 46).background(Binario.riempimento, in: Capsule())
        }
        .buttonStyle(.plain)
    }
}

struct VistaAllinea: View {
    @EnvironmentObject private var ambiente: Ambiente
    @State private var modo: ModoAllinea = .mostra
    @State private var permesso = AVCaptureDevice.authorizationStatus(for: .video) == .authorized
    @State private var importa = false
    @State private var messaggio: String?
    @State private var file: URL?

    var body: some View {
        let codice = CodiceAllinea.shared.crea(stato: ambiente.stato)
        ContenutoAllinea(
            modo: $modo, codice: codice?.testo, contiene: codice.map { SchedaCopie.shared.contieneCodice(byte: $0.byte) }, fileArrivato: ambiente.fileDaUnire != nil,
            onEsporta: { file = scrivi() },
            onImporta: { importa = true },
            onUnisci: {
                if let testo = ambiente.fileDaUnire { unisci(testo) }
                ambiente.fileDaUnire = nil
            },
            onLascia: { ambiente.fileDaUnire = nil },
            fotocamera: { if permesso { Fotocamera(onCodice: letto) } }
        )
        .navigationTitle(t(.allineaTitolo))
        .navigationBarTitleDisplayMode(.inline)
        .task(id: modo) {
            guard modo == .inquadra, !permesso else { return }
            permesso = await AVCaptureDevice.requestAccess(for: .video)
            if !permesso { messaggio = t(.fotocameraNegata) }
        }
        .sheet(item: $file) { url in Condivisione(oggetti: [url]).presentationDetents([.medium, .large]) }
        .fileImporter(isPresented: $importa, allowedContentTypes: [.json, .plainText, .data]) { esito in
            guard case .success(let url) = esito else { return }
            if let testo = Self.leggi(url) { unisci(testo) } else { messaggio = t(.fileNonValido) }
        }
        .avvisino($messaggio)
    }

    private func letto(_ codice: String) {
        messaggio = SchedaCopie.shared.esito(e: ambiente.copie.unisciCodice(codice: codice, adessoMs: adesso()), daCodice: true)
    }

    private func unisci(_ testo: String) {
        messaggio = SchedaCopie.shared.esito(e: ambiente.unisciFile(testo), daCodice: false)
    }

    private func scrivi() -> URL? {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("mio-treno.json")
        do {
            try ambiente.registro.esportaFile().write(to: url, atomically: true, encoding: .utf8)
            return url
        } catch {
            messaggio = t(.fileNonSalvato)
            return nil
        }
    }

    /// Un file scelto o arrivato da un'altra app; al massimo 4 MB.
    static func leggi(_ url: URL) -> String? {
        let accesso = url.startAccessingSecurityScopedResource()
        defer { if accesso { url.stopAccessingSecurityScopedResource() } }
        guard let peso = try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize, peso < 4_000_000 else { return nil }
        let testo = try? String(contentsOf: url, encoding: .utf8)
        // La copia che iOS mette in Inbox contiene tratte e abbonamenti: letta, non serve più.
        if url.deletingLastPathComponent().lastPathComponent == "Inbox" { try? FileManager.default.removeItem(at: url) }
        return testo
    }
}

extension URL: @retroactive Identifiable {
    public var id: String { absoluteString }
}

/// Il foglio di condivisione di iOS (AirDrop, Messaggi, email).
struct Condivisione: UIViewControllerRepresentable {
    let oggetti: [Any]

    func makeUIViewController(context: Context) -> UIActivityViewController { UIActivityViewController(activityItems: oggetti, applicationActivities: nil) }

    func updateUIViewController(_ controller: UIActivityViewController, context: Context) {}
}

/// La fotocamera che cerca un codice QR: chiama [onCodice] una volta per ogni codice diverso.
private struct Fotocamera: UIViewRepresentable {
    let onCodice: (String) -> Void

    func makeCoordinator() -> Lettore { Lettore() }

    func makeUIView(context: Context) -> Anteprima {
        let vista = Anteprima()
        vista.strato.videoGravity = .resizeAspectFill
        vista.strato.session = context.coordinator.sessione
        context.coordinator.onCodice = onCodice
        context.coordinator.avvia()
        return vista
    }

    func updateUIView(_ vista: Anteprima, context: Context) { context.coordinator.onCodice = onCodice }

    static func dismantleUIView(_ vista: Anteprima, coordinator: Lettore) { coordinator.ferma() }

    final class Anteprima: UIView {
        override class var layerClass: AnyClass { AVCaptureVideoPreviewLayer.self }
        var strato: AVCaptureVideoPreviewLayer { layer as! AVCaptureVideoPreviewLayer }
    }

    final class Lettore: NSObject, AVCaptureMetadataOutputObjectsDelegate {
        let sessione = AVCaptureSession()
        var onCodice: (String) -> Void = { _ in }
        private var ultimo: String?
        private let coda = DispatchQueue(label: "it.miotreno.fotocamera")

        func avvia() {
            guard let camera = AVCaptureDevice.default(for: .video), let ingresso = try? AVCaptureDeviceInput(device: camera), sessione.canAddInput(ingresso) else { return }
            sessione.addInput(ingresso)
            let uscita = AVCaptureMetadataOutput()
            guard sessione.canAddOutput(uscita) else { return }
            sessione.addOutput(uscita)
            uscita.setMetadataObjectsDelegate(self, queue: .main)
            uscita.metadataObjectTypes = [.qr]
            let sessione = sessione
            coda.async { sessione.startRunning() }
        }

        func ferma() {
            let sessione = sessione
            coda.async { sessione.stopRunning() }
        }

        func metadataOutput(_ output: AVCaptureMetadataOutput, didOutput metadataObjects: [AVMetadataObject], from connection: AVCaptureConnection) {
            guard let testo = (metadataObjects.first as? AVMetadataMachineReadableCodeObject)?.stringValue, testo != ultimo else { return }
            ultimo = testo
            onCodice(testo)
        }
    }
}

// MARK: - Copie di sicurezza

/// «Copie di sicurezza» come nella tavola iOS-Copie.
struct ContenutoCopie: View {
    let righe: [RigaCopia]
    var scelta: String?
    var onScegli: (String) -> Void = { _ in }
    var onRipristina: () -> Void = {}

    var body: some View {
        Schermata {
            Nota(testo: t(.copieNotaIphone)).padding(.horizontal, 12)
            if righe.isEmpty {
                StatoVuoto(caso: .testo(t(.copieNessuna)))
            } else {
                GruppoRighe {
                    ForEach(righe, id: \.id) { r in
                        Button { onScegli(r.id) } label: {
                            HStack(spacing: 12) {
                                VStack(alignment: .leading, spacing: 1) {
                                    Text(r.nome).font(.callout).foregroundStyle(Binario.testo)
                                    Text(r.nota).font(.footnote).foregroundStyle(Binario.testo2)
                                }
                                .multilineTextAlignment(.leading)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                if r.id == scelta { Image(systemName: "checkmark").font(.body.weight(.semibold)).foregroundStyle(Binario.verdeTesto) }
                            }
                            .padding(.horizontal, 16).padding(.vertical, 8).frame(minHeight: 56).contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityAddTraits(r.id == scelta ? .isSelected : [])
                    }
                }
            }
        }
        .safeAreaInset(edge: .bottom) {
            if !righe.isEmpty {
                VStack(spacing: 8) {
                    PulsantePrimario(testo: t(.copieRipristina), azione: onRipristina)
                    Text(t(.copiePiede)).font(.footnote).foregroundStyle(Binario.testo2).multilineTextAlignment(.center)
                }
                .padding(.horizontal, 16).padding(.top, 10).padding(.bottom, 8)
                .background(Binario.sfondo)
            }
        }
    }
}

struct VistaCopie: View {
    @EnvironmentObject private var ambiente: Ambiente
    @State private var righe: [RigaCopia] = []
    @State private var scelta: String?
    @State private var messaggio: String?

    var body: some View {
        ContenutoCopie(righe: righe, scelta: questa?.id, onScegli: { scelta = $0 }, onRipristina: ripristina)
            .navigationTitle(t(.copieTitolo))
            .navigationBarTitleDisplayMode(.inline)
            .avvisino($messaggio)
            .onAppear(perform: rileggi)
    }

    private var questa: RigaCopia? { righe.first { $0.id == scelta } ?? righe.first }

    private func rileggi() { righe = SchedaCopie.shared.righe(copie: ambiente.copie.tutte(), adessoMs: adesso()) }

    private func ripristina() {
        guard let questa, ambiente.copie.ripristina(id: questa.id, adessoMs: adesso()) else { return }
        scelta = questa.id
        messaggio = SchedaCopie.shared.ripristinata(riga: questa)
        rileggi()
    }
}
