import CoreLocation
import Foundation
import Shared

/// La posizione del telefono, una volta sola e solo quando la chiede l'utente. Non esce dal telefono.
@MainActor
final class PosizioneTelefono: NSObject, CLLocationManagerDelegate {
    static let shared = PosizioneTelefono()

    private let gestore = CLLocationManager()
    private var attesa: CheckedContinuation<Posizione?, Never>?
    private var attesaPermesso: CheckedContinuation<Void, Never>?

    override init() {
        super.init()
        gestore.delegate = self
        gestore.desiredAccuracy = kCLLocationAccuracyHundredMeters
    }

    func attuale() async -> Posizione? {
        if gestore.authorizationStatus == .notDetermined {
            await withCheckedContinuation { (c: CheckedContinuation<Void, Never>) in
                attesaPermesso = c
                gestore.requestWhenInUseAuthorization()
            }
        }
        let stato = gestore.authorizationStatus
        guard stato == .authorizedWhenInUse || stato == .authorizedAlways else { return nil }
        attesa?.resume(returning: nil)
        return await withCheckedContinuation { (c: CheckedContinuation<Posizione?, Never>) in
            attesa = c
            gestore.requestLocation()
        }
    }

    nonisolated func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        let ultima = locations.last
        Task { @MainActor in
            self.attesa?.resume(returning: ultima.map { Posizione(lat: $0.coordinate.latitude, lon: $0.coordinate.longitude) })
            self.attesa = nil
        }
    }

    nonisolated func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {
        Task { @MainActor in
            self.attesa?.resume(returning: nil)
            self.attesa = nil
        }
    }

    nonisolated func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        Task { @MainActor in
            guard manager.authorizationStatus != .notDetermined else { return }
            self.attesaPermesso?.resume()
            self.attesaPermesso = nil
        }
    }
}
