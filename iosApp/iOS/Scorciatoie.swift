import Shared
import SwiftUI
import UIKit

/// Le voci che compaiono tenendo premuta l'icona, come su Android: la prima tratta nel verso del momento, il ritorno, i
/// treni seguiti e le partenze dalla stazione aperta per ultima. Si preparano uscendo dall'app.
@MainActor
enum Scorciatoie {
    static func aggiorna(ambiente: Ambiente) {
        let dati = ambiente.dati
        var voci: [UIApplicationShortcutItem] = []
        let prima = dati.tratte().first
        if let prima {
            let andata = voce("andata:" + prima.id, prima.nomeBreve, "tram.fill")
            let ritorno = voce("ritorno:" + prima.id, prima.ritorno().nomeBreve, "tram.fill")
            let adessoRitorno = prima.versoDelMomento(adessoMs: adesso(), girare: dati.ritornoDalle13).id != prima.id
            voci += adessoRitorno ? [ritorno, andata] : [andata, ritorno]
        }
        voci.append(voce("inViaggio", t(.treniSeguiti), "location.fill"))
        if let s = dati.ultimaStazione ?? prima?.da {
            voci.append(voce("stazione:" + s.codice + "|" + s.nome, t(.scorciatoiaPartenze, s.nomeBello), "building.columns.fill"))
        }
        UIApplication.shared.shortcutItems = voci
    }

    private static func voce(_ apri: String, _ nome: String, _ icona: String) -> UIApplicationShortcutItem {
        UIApplicationShortcutItem(type: apri, localizedTitle: nome, localizedSubtitle: nil, icon: UIApplicationShortcutIcon(systemImageName: icona), userInfo: nil)
    }

    static func apri(_ voce: UIApplicationShortcutItem) { Ambiente.condiviso.daAprire = voce.type }
}

/// SwiftUI non dice quale voce dell'icona è stata toccata: la passano questi due.
final class Delegato: NSObject, UIApplicationDelegate {
    func application(
        _ application: UIApplication, configurationForConnecting sessione: UISceneSession, options: UIScene.ConnectionOptions
    ) -> UISceneConfiguration {
        if let voce = options.shortcutItem { Scorciatoie.apri(voce) }
        let configurazione = UISceneConfiguration(name: nil, sessionRole: sessione.role)
        configurazione.delegateClass = DelegatoScena.self
        return configurazione
    }
}

final class DelegatoScena: NSObject, UIWindowSceneDelegate {
    func windowScene(_ windowScene: UIWindowScene, performActionFor voce: UIApplicationShortcutItem, completionHandler: @escaping (Bool) -> Void) {
        Scorciatoie.apri(voce)
        completionHandler(true)
    }
}
