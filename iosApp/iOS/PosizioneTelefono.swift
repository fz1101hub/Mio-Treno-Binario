import CoreLocation
import Foundation
import Shared

/// La posizione del telefono, una volta sola e solo quando serve a una funzione accesa. Non esce dal telefono.
@MainActor
final class PosizioneTelefono: NSObject, CLLocationManagerDelegate {
    static let shared = PosizioneTelefono()

    private let gestore = CLLocationManager()
    /// Più schermate possono chiederla insieme: a iOS si chiede una volta, la risposta vale per tutte.
    private var attese: [UUID: CheckedContinuation<CLLocation?, Never>] = [:]
    private var attesePermesso: [CheckedContinuation<Void, Never>] = []

    override init() {
        super.init()
        gestore.delegate = self
        gestore.desiredAccuracy = kCLLocationAccuracyHundredMeters
    }

    /// Oltre, i minuti a piedi e «che treno sono» sarebbero inventati («Posizione esatta» spenta dà un punto a chilometri).
    private static let precisione: CLLocationAccuracy = 600

    /// Con [precisa] torna nil se iOS dà solo un punto approssimativo. Al massimo [secondi]: Siri e le schermate non restano ad aspettare.
    func attuale(precisa: Bool = false, secondi: Double = 12) async -> Posizione? {
        guard let dove = await posizione(secondi: secondi) else { return nil }
        if precisa, dove.horizontalAccuracy < 0 || dove.horizontalAccuracy > Self.precisione { return nil }
        return Posizione(lat: dove.coordinate.latitude, lon: dove.coordinate.longitude)
    }

    /// Come [attuale], con l'ora, la direzione e la velocità: per «Su che treno sono?». Con la posizione approssimativa non si può dire.
    func rilevamento() async -> Rilevamento? {
        guard let dove = await posizione(secondi: 12), dove.horizontalAccuracy >= 0, dove.horizontalAccuracy <= 3000 else { return nil }
        return Rilevamento(
            dove: Posizione(lat: dove.coordinate.latitude, lon: dove.coordinate.longitude), quandoMs: Int64(dove.timestamp.timeIntervalSince1970 * 1000),
            precisioneMetri: dove.horizontalAccuracy, direzione: dove.course >= 0 && dove.speed > 0 ? KotlinDouble(double: dove.course) : nil,
            velocita: dove.speed >= 0 ? KotlinDouble(double: dove.speed) : nil
        )
    }

    private func posizione(secondi: Double) async -> CLLocation? {
        if gestore.authorizationStatus == .notDetermined {
            await withCheckedContinuation { (c: CheckedContinuation<Void, Never>) in
                attesePermesso.append(c)
                if attesePermesso.count == 1 { gestore.requestWhenInUseAuthorization() }
            }
        }
        let stato = gestore.authorizationStatus
        guard stato == .authorizedWhenInUse || stato == .authorizedAlways else { return nil }
        // Quella di meno di un minuto fa va bene così.
        if let nota = gestore.location, -nota.timestamp.timeIntervalSinceNow < 60, nota.horizontalAccuracy >= 0, nota.horizontalAccuracy <= 250 {
            return nota
        }
        let mia = UUID()
        return await withCheckedContinuation { (c: CheckedContinuation<CLLocation?, Never>) in
            attese[mia] = c
            if attese.count == 1 { gestore.requestLocation() }
            Task { @MainActor in
                try? await Task.sleep(nanoseconds: UInt64(secondi * 1_000_000_000))
                self.attese.removeValue(forKey: mia)?.resume(returning: nil)
            }
        }
    }

    private func rispondi(_ posizione: CLLocation?) {
        let tutte = attese.values
        attese = [:]
        tutte.forEach { $0.resume(returning: posizione) }
    }

    nonisolated func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        let ultima = locations.last
        Task { @MainActor in
            self.rispondi(ultima)
        }
    }

    nonisolated func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {
        Task { @MainActor in self.rispondi(nil) }
    }

    nonisolated func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        Task { @MainActor in
            guard manager.authorizationStatus != .notDetermined else { return }
            let tutte = self.attesePermesso
            self.attesePermesso = []
            tutte.forEach { $0.resume() }
        }
    }
}
