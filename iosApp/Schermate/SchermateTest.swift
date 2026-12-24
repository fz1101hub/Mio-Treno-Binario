import SwiftUI
import XCTest
import Shared
@testable import MioTreno

/// Una prova per tavola: la schermata iPhone con dati fissi, da confrontare con la tavola «iOS-*» dello stesso nome.
@MainActor
final class SchermateTest: XCTestCase {
    func testPianifica() {
        Fotografo.foto("iOS-Pianifica", caso: self) {
            VistaPianifica().environmentObject(Ambiente.condiviso)
        }
    }
}
