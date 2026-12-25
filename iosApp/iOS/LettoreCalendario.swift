import EventKit
import Foundation
import Shared

/// Legge gli appuntamenti dal calendario del telefono (solo lettura, solo sul telefono).
enum LettoreCalendario {
    static let archivio = EKEventStore()

    static var permesso: Bool {
        EKEventStore.authorizationStatus(for: .event) == .fullAccess
    }

    /// Già rifiutato: iOS non lo chiede più.
    static var negato: Bool { [.denied, .restricted, .writeOnly].contains(EKEventStore.authorizationStatus(for: .event)) }

    static func chiedi() async -> Bool {
        (try? await archivio.requestFullAccessToEvents()) ?? false
    }

    /// Gli appuntamenti tra due istanti, senza quelli di tutto il giorno.
    static func appuntamenti(da: Int64, a: Int64) -> [Appuntamento] {
        guard permesso else { return [] }
        let filtro = archivio.predicateForEvents(
            withStart: Date(timeIntervalSince1970: Double(da) / 1000),
            end: Date(timeIntervalSince1970: Double(a) / 1000),
            calendars: nil
        )
        return archivio.events(matching: filtro)
            .filter { !$0.isAllDay }
            .map { e in
                Appuntamento(
                    titolo: e.title ?? "",
                    luogo: e.location ?? "",
                    inizioMs: Int64(e.startDate.timeIntervalSince1970 * 1000)
                )
            }
    }
}
