import BackgroundTasks
import Foundation
import Shared
import SwiftUI
#if canImport(AlarmKit)
import AlarmKit
#endif

/// Funzione «Sveglia» su iPhone (iOS 26, AlarmKit): una sveglia di sistema che si ripete nei giorni scelti.
/// Verso 75 minuti prima, se iOS lascia girare l'app in background, controlla treno e scioperi: se serve,
/// aggiunge una sveglia più presto. Quella di tutti i giorni resta: non suona mai più tardi.
@MainActor
final class GestoreSveglia {
    static let shared = GestoreSveglia()
    static let idAggiornamento = "it.miotreno.app.sveglia"

    private let chiaveBase = "sveglia.base"
    private let chiaveExtra = "sveglia.extra"
    private var firmaProgrammata: String?

    static var disponibile: Bool {
        if #available(iOS 26.0, *) { return true }
        return false
    }

    /// Da chiamare a ogni cambiamento dei dati.
    func aggiorna(ambiente: Ambiente) {
        let attiva = ambiente.dati.attiva(funzione: .sveglia)
        let imp = ambiente.dati.sveglia
        let firma = "\(attiva)-\(imp.ora):\(imp.minuto)-\(imp.giorni)"
        guard firma != firmaProgrammata else { return }
        firmaProgrammata = firma
        if #available(iOS 26.0, *) {
            Task { await programma(imp: imp, attiva: attiva) }
        }
        if attiva { programmaInBackground(imp: imp) }
    }

    /// Chiede a iOS di svegliare l'app verso 75 minuti prima della prossima sveglia.
    func programmaInBackground(imp: ImpostazioniSveglia) {
        guard let prossima = Sveglia.shared.prossima(imp: imp, adessoMs: adesso())?.int64Value else { return }
        let richiesta = BGAppRefreshTaskRequest(identifier: GestoreSveglia.idAggiornamento)
        richiesta.earliestBeginDate = Date(timeIntervalSince1970: Double(Sveglia.shared.controllo(svegliaMs: prossima)) / 1000)
        try? BGTaskScheduler.shared.submit(richiesta)
    }

    /// In background: se il treno salta o c'è sciopero, una sveglia in più, più presto.
    func controlla(ambiente: Ambiente) async {
        let imp = ambiente.dati.sveglia
        defer { programmaInBackground(imp: imp) }
        guard ambiente.dati.attiva(funzione: .sveglia),
              let prossima = Sveglia.shared.prossima(imp: imp, adessoMs: adesso())?.int64Value,
              prossima - adesso() < 3 * 3_600_000 else { return }
        let avvisi = (try? await ambiente.avvisiRfi.avvisi()) ?? []
        guard let esito = try? await Sveglia.shared.valuta(
            viaggiaTreno: ambiente.viaggiaTreno, leFrecce: ambiente.leFrecce, avvisi: avvisi,
            tratta: ambiente.dati.tratte().first, imp: imp, svegliaMs: prossima, adessoMs: adesso()
        ), esito.anticipo > 0 else { return }
        let quando = max(prossima - Int64(esito.anticipo) * 60_000, adesso() + 5_000)
        if #available(iOS 26.0, *) {
            await aggiungiAnticipata(quando: quando, titolo: Sveglia.shared.titolo(esito: esito))
        }
    }

    #if canImport(AlarmKit)
    @available(iOS 26.0, *)
    private func programma(imp: ImpostazioniSveglia, attiva: Bool) async {
        cancella(chiave: chiaveBase)
        cancella(chiave: chiaveExtra)
        guard attiva, !imp.giorni.isEmpty else { return }
        guard (try? await AlarmManager.shared.requestAuthorization()) == .authorized else { return }
        let settimana: [Locale.Weekday] = [.monday, .tuesday, .wednesday, .thursday, .friday, .saturday, .sunday]
        let giorni: [Locale.Weekday] = (1...7).filter { imp.giorno(n: Int32($0)) }.map { settimana[$0 - 1] }
        let orario = Alarm.Schedule.Relative(
            time: Alarm.Schedule.Relative.Time(hour: Int(imp.ora), minute: Int(imp.minuto)),
            repeats: .weekly(giorni)
        )
        await aggiungi(schedule: .relative(orario), titolo: t(.svegliaTitolo), chiave: chiaveBase)
    }

    @available(iOS 26.0, *)
    private func aggiungiAnticipata(quando: Int64, titolo: String) async {
        cancella(chiave: chiaveExtra)
        let data = Date(timeIntervalSince1970: Double(quando) / 1000)
        await aggiungi(schedule: .fixed(data), titolo: titolo, chiave: chiaveExtra)
    }

    @available(iOS 26.0, *)
    private func aggiungi(schedule: Alarm.Schedule, titolo: String, chiave: String) async {
        let spegni = AlarmButton(
            text: LocalizedStringResource(String.LocalizationValue(t(.svegliaSpegni))),
            textColor: .white,
            systemImageName: "stop.circle"
        )
        let avviso = AlarmPresentation.Alert(
            title: LocalizedStringResource(String.LocalizationValue(titolo)),
            stopButton: spegni
        )
        let attributi = AlarmAttributes<MetadatiSveglia>(
            presentation: AlarmPresentation(alert: avviso),
            metadata: MetadatiSveglia(),
            tintColor: Binario.verde
        )
        let configurazione = AlarmManager.AlarmConfiguration<MetadatiSveglia>.alarm(
            schedule: schedule,
            attributes: attributi,
            sound: .default
        )
        let id = UUID()
        if (try? await AlarmManager.shared.schedule(id: id, configuration: configurazione)) != nil {
            UserDefaults.standard.set(id.uuidString, forKey: chiave)
        }
    }

    @available(iOS 26.0, *)
    private func cancella(chiave: String) {
        guard let testo = UserDefaults.standard.string(forKey: chiave), let id = UUID(uuidString: testo) else { return }
        try? AlarmManager.shared.cancel(id: id)
        UserDefaults.standard.removeObject(forKey: chiave)
    }
    #else
    private func programma(imp: ImpostazioniSveglia, attiva: Bool) async {}
    private func aggiungiAnticipata(quando: Int64, titolo: String) async {}
    #endif
}

#if canImport(AlarmKit)
@available(iOS 26.0, *)
struct MetadatiSveglia: AlarmMetadata {}
#endif
