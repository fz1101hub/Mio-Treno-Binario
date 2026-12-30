import AlarmKit
import Foundation
import Shared
import SwiftUI
import UserNotifications

/// Funzione «Sveglia» su iPhone (iOS 26, AlarmKit): una sveglia di sistema che si ripete nei giorni scelti. La sera prima
/// e 75 minuti prima, se iOS lascia girare l'app in background, controlla scioperi e treno: se serve, aggiunge una sveglia
/// più presto. Quella di tutti i giorni resta: non suona mai più tardi.
@MainActor
final class GestoreSveglia {
    static let shared = GestoreSveglia()

    private let chiaveBase = "sveglia.base"
    private let chiaveExtra = "sveglia.extra"
    /// Le impostazioni con cui è in programma la sveglia di sistema: resta scritta, perché l'app può ripartire.
    private let chiaveFirma = "sveglia.firma"
    private var firmaProgrammata: String?

    static var disponibile: Bool {
        if #available(iOS 26.0, *) { return true }
        return false
    }

    /// L'utente ha negato le sveglie a Mio Treno: accesa, non suonerebbe.
    static var negata: Bool {
        if #available(iOS 26.0, *) { return AlarmManager.shared.authorizationState == .denied }
        return false
    }

    /// Accesa, permessa, ma iOS non l'ha presa in carico: la schermata lo dice.
    var rifiutata = false

    /// Da chiamare a ogni cambiamento dei dati.
    func aggiorna(ambiente: Ambiente) {
        // Accesa al primo avvio senza aver visto a che ora suona: aspetta che si apra la sua schermata.
        let attiva = ambiente.dati.attiva(funzione: .sveglia) && ambiente.dati.svegliaConfermata
        let imp = ambiente.dati.sveglia
        let firma = "\(attiva)-\(imp.ora):\(imp.minuto)-\(imp.giorni)"
        guard firma != firmaProgrammata else { return }
        firmaProgrammata = firma
        if #available(iOS 26.0, *) {
            Task { await programma(imp: imp, attiva: attiva, firma: firma) }
        }
        if attiva { programmaInBackground(imp: imp) } else { Sfondo.togli(.sveglia) }
    }

    /// Il permesso è cambiato nelle impostazioni di iOS: si riprova.
    func riprova(ambiente: Ambiente) {
        guard UserDefaults.standard.string(forKey: chiaveFirma) == nil else { return }
        firmaProgrammata = nil
        aggiorna(ambiente: ambiente)
    }

    /// Il controllo della sera prima (scioperi) o quello di 75 minuti prima (anche il treno): il primo che deve venire.
    private func programmaInBackground(imp: ImpostazioniSveglia) {
        guard let prossima = Sveglia.shared.prossima(imp: imp, adessoMs: adesso())?.int64Value else { return Sfondo.togli(.sveglia) }
        let momenti = [Sveglia.shared.controlloSera(svegliaMs: prossima), Sveglia.shared.controllo(svegliaMs: prossima)]
        // Fatti tutti e due, si ricomincia dopo che ha suonato.
        Sfondo.chiedi(.sveglia, quandoMs: momenti.filter { $0 > adesso() + 60_000 }.min() ?? prossima + 60_000)
    }

    /// In background: se il treno salta o c'è sciopero, una sveglia in più, più presto.
    func controlla(ambiente: Ambiente) async {
        let imp = ambiente.dati.sveglia
        guard ambiente.dati.attiva(funzione: .sveglia), ambiente.dati.svegliaConfermata else { return }
        defer { programmaInBackground(imp: imp) }
        guard let prossima = Sveglia.shared.prossima(imp: imp, adessoMs: adesso())?.int64Value, prossima - adesso() < 14 * 3_600_000 else { return }
        let avvisi = (try? await ambiente.avvisiRfi.avvisi()) ?? []
        await ambiente.aggiornaScioperi()
        guard let esito = try? await Sveglia.shared.valuta(
            viaggiaTreno: ambiente.viaggiaTreno, leFrecce: ambiente.leFrecce, avvisi: avvisi, scioperi: ambiente.scioperi,
            tratta: ambiente.dati.tratte().first, imp: imp, svegliaMs: prossima, adessoMs: adesso()
        ) else { return }
        guard esito.anticipo > 0 else {
            // Il treno è soppresso ma nessuno prima fa al caso: la sveglia resta com'è, e lo si dice.
            if let motivo = esito.motivo { await avvisa(motivo) }
            return
        }
        let quando = max(prossima - Int64(esito.anticipo) * 60_000, adesso() + 5_000)
        if #available(iOS 26.0, *) {
            // Se ce n'è già una più presto (lo sciopero visto la sera) resta quella.
            let gia = SveglieDiSistema.ora(chiave: chiaveExtra)
            guard gia <= adesso() || quando < gia else { return }
            _ = await SveglieDiSistema.metti(.fixed(Date(timeIntervalSince1970: Double(quando) / 1000)), titolo: Sveglia.shared.titolo(esito: esito), chiave: chiaveExtra, ora: quando)
        }
    }

    private func avvisa(_ motivo: String) async {
        let c = UNMutableNotificationContent()
        c.title = t(.svegliaTitolo)
        c.body = motivo
        c.userInfo = [Tocchi.dove: "mattino"]
        try? await UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "sveglia-motivo", content: c, trigger: nil))
    }

    @available(iOS 26.0, *)
    private func programma(imp: ImpostazioniSveglia, attiva: Bool, firma: String) async {
        let memoria = UserDefaults.standard
        // Già in programma con le stesse impostazioni, da prima che l'app ripartisse: resta anche quella anticipata.
        if memoria.string(forKey: chiaveFirma) == firma, !attiva || SveglieDiSistema.esiste(chiave: chiaveBase) { return }
        SveglieDiSistema.togli(chiave: chiaveExtra)
        memoria.removeObject(forKey: chiaveFirma)
        guard attiva, !imp.giorni.isEmpty else {
            SveglieDiSistema.togli(chiave: chiaveBase)
            memoria.set(firma, forKey: chiaveFirma)
            return
        }
        guard await SveglieDiSistema.chiedi() else { return }
        // Mentre si aspettava la risposta le impostazioni possono essere cambiate: ci pensa il giro dopo.
        guard firmaProgrammata == firma else { return }
        let settimana: [Locale.Weekday] = [.monday, .tuesday, .wednesday, .thursday, .friday, .saturday, .sunday]
        let giorni: [Locale.Weekday] = (1...7).filter { imp.giorno(n: Int32($0)) }.map { settimana[$0 - 1] }
        let orario = Alarm.Schedule.Relative(
            time: Alarm.Schedule.Relative.Time(hour: Int(imp.ora), minute: Int(imp.minuto)),
            repeats: .weekly(giorni)
        )
        if await SveglieDiSistema.metti(.relative(orario), titolo: t(.svegliaTitolo), chiave: chiaveBase, ora: 0) {
            memoria.set(firma, forKey: chiaveFirma)
            rifiutata = false
        } else {
            firmaProgrammata = nil // si riprova al prossimo cambiamento; intanto resta quella di prima
            rifiutata = true
        }
    }
}

/// «Sveglia prima di scendere»: da iOS 26 una sveglia di sistema, che suona forte finché non la spegni anche con il
/// telefono in silenzioso. Si sposta con il ritardo del treno.
@MainActor
enum SvegliaFermata {
    private static let chiave = "sveglia.fermata"
    private static let chiaveChi = "sveglia.fermata.chi"
    /// Suonata più di un quarto d'ora prima del tempo giusto (il ritardo è cresciuto ad app chiusa): allora suona di nuovo.
    static let moltoPrima: Int64 = 15 * 60_000

    /// [chi]: il treno e la fermata, perché suoni una volta sola anche se poi il ritardo cambia.
    /// Restituisce false se iOS non permette sveglie di sistema: allora servono le notifiche.
    /// [scattata]: i 5 minuti sono già cominciati (il treno ha recuperato), quindi suona subito.
    static func imposta(chi: String, quandoMs: Int64?, titolo: String, accesa: Bool, scattata: Bool) async -> Bool {
        guard #available(iOS 26.0, *), accesa else {
            togli()
            return false
        }
        guard SveglieDiSistema.permesse else { return false }
        let programmata = SveglieDiSistema.ora(chiave: chiave)
        if UserDefaults.standard.string(forKey: chiaveChi) == chi {
            if programmata > 0, programmata <= adesso(), (quandoMs ?? 0) - programmata <= moltoPrima { return true } // ha già suonato
        } else {
            UserDefaults.standard.set(chi, forKey: chiaveChi)
        }
        if let quandoMs {
            if abs(programmata - quandoMs) <= 30_000, SveglieDiSistema.esiste(chiave: chiave) { return true }
            return await metti(quandoMs, titolo)
        }
        guard programmata > adesso() else { return true }
        // Il treno ha recuperato e i 5 minuti sono già cominciati: suona adesso. Se invece non c'è più niente da aspettare
        // (soppresso, o non ferma più lì) la sveglia si toglie, senza suonare.
        if scattata { return await metti(adesso() + 3_000, titolo.isEmpty ? t(.svegliaTitolo) : titolo) }
        SveglieDiSistema.togli(chiave: chiave)
        return true
    }

    /// La prima volta che si segue un treno con la sveglia accesa.
    static func chiediPermesso() async {
        if #available(iOS 26.0, *) { _ = await SveglieDiSistema.chiedi() }
    }

    static func togli() {
        UserDefaults.standard.removeObject(forKey: chiaveChi)
        guard #available(iOS 26.0, *) else { return }
        // Quella che sta suonando la spegni tu; con l'ora a zero può essercene una che iOS sta ancora mettendo.
        let ora = SveglieDiSistema.ora(chiave: chiave)
        if ora == 0 || ora > adesso() { SveglieDiSistema.togli(chiave: chiave) }
    }

    @available(iOS 26.0, *)
    private static func metti(_ quandoMs: Int64, _ titolo: String) async -> Bool {
        await SveglieDiSistema.metti(.fixed(Date(timeIntervalSince1970: Double(quandoMs) / 1000)), titolo: titolo, chiave: chiave, ora: quandoMs)
    }
}

/// Le sveglie di AlarmKit di Mio Treno, ognuna con il suo nome.
@available(iOS 26.0, *)
@MainActor
enum SveglieDiSistema {
    static var permesse: Bool { AlarmManager.shared.authorizationState == .authorized }

    static func chiedi() async -> Bool { (try? await AlarmManager.shared.requestAuthorization()) == .authorized }

    /// Quando suona quella a ora fissa (0 se non c'è).
    static func ora(chiave: String) -> Int64 { Int64(UserDefaults.standard.double(forKey: chiave + ".ora")) }

    static func esiste(chiave: String) -> Bool {
        guard let id = id(chiave), let tutte = try? AlarmManager.shared.alarms else { return false }
        return tutte.contains { $0.id == id }
    }

    /// Conta le modifiche di ogni sveglia: se mentre iOS ne mette una ne arriva un'altra, o la si toglie, quella vecchia non
    /// deve restare (non la conoscerebbe più nessuno).
    private static var turni: [String: Int] = [:]

    /// Mette la sveglia al posto di quella con lo stesso nome.
    static func metti(_ quando: Alarm.Schedule, titolo: String, chiave: String, ora: Int64) async -> Bool {
        turni[chiave, default: 0] += 1
        let turno = turni[chiave, default: 0]
        // Quella di prima si toglie solo quando iOS ha accettato la nuova: meglio due che nessuna.
        let vecchia = id(chiave)
        let spegni = AlarmButton(
            text: LocalizedStringResource(String.LocalizationValue(t(.svegliaSpegni))),
            textColor: .white,
            systemImageName: "stop.circle"
        )
        let avviso = AlarmPresentation.Alert(title: LocalizedStringResource(String.LocalizationValue(titolo)), stopButton: spegni)
        let attributi = AlarmAttributes<MetadatiSveglia>(
            presentation: AlarmPresentation(alert: avviso), metadata: MetadatiSveglia(), tintColor: Binario.verde
        )
        let configurazione = AlarmManager.AlarmConfiguration<MetadatiSveglia>.alarm(schedule: quando, attributes: attributi, sound: .default)
        let nuova = UUID()
        guard (try? await AlarmManager.shared.schedule(id: nuova, configuration: configurazione)) != nil else { return false }
        guard turni[chiave, default: 0] == turno else {
            try? AlarmManager.shared.cancel(id: nuova)
            return true
        }
        if let vecchia { try? AlarmManager.shared.cancel(id: vecchia) }
        UserDefaults.standard.set(nuova.uuidString, forKey: chiave)
        UserDefaults.standard.set(Double(ora), forKey: chiave + ".ora")
        return true
    }

    static func togli(chiave: String) {
        turni[chiave, default: 0] += 1
        if let id = id(chiave) { try? AlarmManager.shared.cancel(id: id) }
        UserDefaults.standard.removeObject(forKey: chiave)
        UserDefaults.standard.removeObject(forKey: chiave + ".ora")
    }

    private static func id(_ chiave: String) -> UUID? { UserDefaults.standard.string(forKey: chiave).flatMap(UUID.init(uuidString:)) }
}

@available(iOS 26.0, *)
struct MetadatiSveglia: AlarmMetadata {}
