import CoreLocation
import Foundation
import Shared

/// La posizione del telefono, una volta sola e solo quando serve a una funzione accesa. Non esce dal telefono.
@MainActor
final class PosizioneTelefono: NSObject, CLLocationManagerDelegate {
    static let shared = PosizioneTelefono()

    private let gestore = CLLocationManager()
    /// Più schermate possono chiederla insieme: a iOS si chiede una volta, la risposta vale per tutte.
    private var attese: [CheckedContinuation<Posizione?, Never>] = []
    private var attesePermesso: [CheckedContinuation<Void, Never>] = []

    override init() {
        super.init()
        gestore.delegate = self
        gestore.desiredAccuracy = kCLLocationAccuracyHundredMeters
    }

    func attuale() async -> Posizione? {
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
            return Posizione(lat: nota.coordinate.latitude, lon: nota.coordinate.longitude)
        }
        return await withCheckedContinuation { (c: CheckedContinuation<Posizione?, Never>) in
            attese.append(c)
            if attese.count == 1 { gestore.requestLocation() }
        }
    }

    private func rispondi(_ posizione: Posizione?) {
        let tutte = attese
        attese = []
        tutte.forEach { $0.resume(returning: posizione) }
    }

    nonisolated func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        let ultima = locations.last
        Task { @MainActor in
            self.rispondi(ultima.map { Posizione(lat: $0.coordinate.latitude, lon: $0.coordinate.longitude) })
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
