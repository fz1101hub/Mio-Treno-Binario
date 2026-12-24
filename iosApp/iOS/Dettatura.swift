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
    @Published var negata = false

    private let motore = AVAudioEngine()
    private var richiesta: SFSpeechAudioBufferRecognitionRequest?
    private var compito: SFSpeechRecognitionTask?
    private var silenzio: Task<Void, Never>?
    private var fine: ((String) -> Void)?

    func comincia(_ fine: @escaping (String) -> Void) async {
        guard !attiva else { return }
        self.fine = fine
        testo = ""
        negata = false
        guard await Self.permessoVoce(), await AVAudioApplication.requestRecordPermission(),
              let riconoscitore = SFSpeechRecognizer(locale: Locale(identifier: Locale.preferredLanguages.first ?? "it-IT")),
              riconoscitore.isAvailable
        else {
            negata = true
            return
        }
        do {
            let sessione = AVAudioSession.sharedInstance()
            try sessione.setCategory(.record, mode: .measurement, options: .duckOthers)
            try sessione.setActive(true, options: .notifyOthersOnDeactivation)
            let r = SFSpeechAudioBufferRecognitionRequest()
            r.shouldReportPartialResults = true
            if riconoscitore.supportsOnDeviceRecognition { r.requiresOnDeviceRecognition = true }
            richiesta = r
            Self.collega(motore.inputNode, a: r)
            motore.prepare()
            try motore.start()
            attiva = true
            attendi(6)
            compito = Self.riconosci(riconoscitore, r) { [weak self] frase, finita in
                Task { @MainActor in
                    guard let self, self.attiva else { return }
                    if let frase { self.testo = frase }
                    if finita { self.chiudi(usa: true) } else { self.attendi(1.6) }
                }
            }
        } catch {
            negata = true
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
        VStack(spacing: 18) {
            Image(systemName: dettatura.negata ? "mic.slash" : "mic.fill")
                .font(.system(size: 34, weight: .semibold))
                .foregroundStyle(dettatura.negata ? Binario.errore : Binario.verdeTesto)
                .symbolEffect(.pulse, isActive: dettatura.attiva)
            Text(testo).font(.title3).multilineTextAlignment(.center).foregroundStyle(Binario.testo)
            if dettatura.negata {
                PulsanteSecondario(testo: t(.schedaImpostazioni)) { Apri.link(UIApplication.openSettingsURLString) }
            } else {
                PulsantePrimario(testo: t(.cerca), abilitato: !dettatura.testo.isEmpty) { dettatura.chiudi(usa: true) }
            }
        }
        .padding(24)
        .presentationDetents([.height(260)])
        .presentationDragIndicator(.visible)
    }

    private var testo: String {
        if dettatura.negata { return t(.dettaNegata) }
        return dettatura.testo.isEmpty ? t(.dettaDescrizione) : dettatura.testo
    }
}
