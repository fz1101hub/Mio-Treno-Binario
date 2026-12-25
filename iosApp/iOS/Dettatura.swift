import AVFoundation
import Shared
import Speech
import SwiftUI

/// «Detta»: il riconoscimento vocale di iOS (sul telefono, se la lingua lo permette). Quando smetti di parlare la
/// frase diventa partenza, arrivo, giorno e ora.
@MainActor
final class Dettatura: ObservableObject {
    @Published var testo = ""
    @Published var attiva = false
    /// Il permesso non c'è: si cambia nelle Impostazioni.
    @Published var negata = false
    /// Il riconoscimento non va adesso (senza rete, lingua non disponibile, microfono occupato).
    @Published var assente = false

    private let motore = AVAudioEngine()
    private var richiesta: SFSpeechAudioBufferRecognitionRequest?
    private var compito: SFSpeechRecognitionTask?
    private var silenzio: Task<Void, Never>?
    private var fine: ((String) -> Void)?

    private var inizio = Date()

    /// La lingua dell'app con il paese, come la vuole il riconoscimento: quello del telefono se la lingua è la stessa.
    private static func lingua() -> Locale {
        let codice = Testi.shared.lingua.codice
        let sue = SFSpeechRecognizer.supportedLocales()
        func uguale(_ l: Locale) -> Bool { l.language.languageCode?.identifier == codice }
        if uguale(.current), let c = Locale.current.region?.identifier, let l = sue.first(where: { uguale($0) && $0.region?.identifier == c }) { return l }
        let paese = ["it": "IT", "en": "GB", "fr": "FR", "es": "ES", "de": "DE", "pt": "PT"][codice] ?? "IT"
        return sue.first { uguale($0) && $0.region?.identifier == paese } ?? sue.first(where: uguale) ?? Locale(identifier: "\(codice)-\(paese)")
    }

    func comincia(_ fine: @escaping (String) -> Void) async {
        guard !attiva else { return }
        self.fine = fine
        testo = ""
        negata = false
        assente = false
        guard await Self.permessoVoce(), await AVAudioApplication.requestRecordPermission() else {
            negata = true
            return
        }
        guard let riconoscitore = SFSpeechRecognizer(locale: Self.lingua()), riconoscitore.isAvailable else {
            assente = true
            return
        }
        do {
            let sessione = AVAudioSession.sharedInstance()
            try sessione.setCategory(.record, mode: .measurement, options: .duckOthers)
            try sessione.setActive(true, options: .notifyOthersOnDeactivation)
            let r = SFSpeechAudioBufferRecognitionRequest()
            r.shouldReportPartialResults = true
            if riconoscitore.supportsOnDeviceRecognition { r.requiresOnDeviceRecognition = true }
            // Senza microfono (o già in uso) il formato è vuoto, e installTap chiuderebbe l'app.
            let formato = motore.inputNode.outputFormat(forBus: 0)
            guard formato.sampleRate > 0, formato.channelCount > 0 else {
                assente = true
                try? sessione.setActive(false, options: .notifyOthersOnDeactivation)
                return
            }
            richiesta = r
            Self.collega(motore.inputNode, a: r)
            motore.prepare()
            try motore.start()
            attiva = true
            inizio = Date()
            attendi(6)
            compito = Self.riconosci(riconoscitore, r) { [weak self] frase, finita in
                Task { @MainActor in
                    guard let self, self.attiva else { return }
                    if let frase { self.testo = frase }
                    // Un errore subito, prima di una parola: si dice. Più tardi è solo silenzio, e si chiude.
                    if finita, self.testo.isEmpty, Date().timeIntervalSince(self.inizio) < 2 { self.assente = true }
                    if finita { self.chiudi(usa: true) } else { self.attendi(1.6) }
                }
            }
        } catch {
            assente = true
            chiudi(usa: false)
        }
    }

    func chiudi(usa: Bool) {
        silenzio?.cancel()
        guard attiva || richiesta != nil else { return }
        attiva = false
        motore.stop()
        motore.inputNode.removeTap(onBus: 0)
        richiesta?.endAudio()
        compito?.cancel()
        richiesta = nil
        compito = nil
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
        if usa, !testo.isEmpty { fine?(testo) }
        fine = nil
    }

    /// Dopo un po' di silenzio la frase è finita.
    private func attendi(_ secondi: Double) {
        silenzio?.cancel()
        silenzio = Task { @MainActor in
            try? await Task.sleep(nanoseconds: UInt64(secondi * 1_000_000_000))
            if !Task.isCancelled { chiudi(usa: true) }
        }
    }

    // Fuori dal main actor: iOS chiama questi blocchi su code sue.

    private nonisolated static func permessoVoce() async -> Bool {
        await withCheckedContinuation { c in
            SFSpeechRecognizer.requestAuthorization { c.resume(returning: $0 == .authorized) }
        }
    }

    private nonisolated static func collega(_ ingresso: AVAudioInputNode, a richiesta: SFSpeechAudioBufferRecognitionRequest) {
        ingresso.removeTap(onBus: 0)
        ingresso.installTap(onBus: 0, bufferSize: 1024, format: ingresso.outputFormat(forBus: 0)) { pezzo, _ in
            richiesta.append(pezzo)
        }
    }

    private nonisolated static func riconosci(
        _ riconoscitore: SFSpeechRecognizer, _ richiesta: SFSpeechAudioBufferRecognitionRequest, _ esito: @escaping (String?, Bool) -> Void
    ) -> SFSpeechRecognitionTask {
        riconoscitore.recognitionTask(with: richiesta) { risultato, errore in
            esito(risultato?.bestTranscription.formattedString, errore != nil || risultato?.isFinal == true)
        }
    }
}

/// Il foglio che si vede mentre detti.
struct FoglioDettatura: View {
    @ObservedObject var dettatura: Dettatura

    var body: some View {
        let ferma = dettatura.negata || dettatura.assente
        VStack(spacing: 18) {
            Image(systemName: ferma ? "mic.slash" : "mic.fill")
                .font(.system(size: 34, weight: .semibold))
                .foregroundStyle(ferma ? Binario.errore : Binario.verdeTesto)
                .symbolEffect(.pulse, isActive: dettatura.attiva)
            Text(testo).font(.title3).multilineTextAlignment(.center).foregroundStyle(Binario.testo)
            if dettatura.negata {
                PulsanteSecondario(testo: t(.schedaImpostazioni)) { Apri.link(UIApplication.openSettingsURLString) }
            } else if !dettatura.assente {
                PulsantePrimario(testo: t(.cerca), abilitato: !dettatura.testo.isEmpty) { dettatura.chiudi(usa: true) }
            }
        }
        .padding(24)
        .frame(maxWidth: .infinity)
        .presentationDetents([.height(260), .medium])
        .presentationDragIndicator(.visible)
    }

    private var testo: String {
        if dettatura.negata { return t(.dettaNegata) }
        if dettatura.assente { return t(.dettaAssente) }
        return dettatura.testo.isEmpty ? t(.dettaDescrizione) : dettatura.testo
    }
}
