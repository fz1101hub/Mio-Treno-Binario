import Shared
import SwiftUI
import UserNotifications

// Gli elementi comuni delle tavole iPhone (iOS-*): sfondo raggruppato, schede bianche con raggio 24, testo
// secondario 6C6C70, verde 00703E, pillole, etichette dei minuti, binari, pulsanti pieni e in vetro (Liquid Glass
// da iOS 26, materiale sfocato prima). I testi usano gli stili di sistema, così seguono la dimensione scelta
// nell'iPhone: alla grandezza normale sono quelli delle tavole (34, 20, 17, 15, 13 punti).

extension Binario {
    static let sfondo = Color(light: 0xF2F2F7, dark: 0x000000)
    static let scheda = Color(light: 0xFFFFFF, dark: 0x1C1C1E)
    static let testo = Color(light: 0x111111, dark: 0xFFFFFF)
    static let testo2 = Color(light: 0x6C6C70, dark: 0xAEAEB2)
    static let testo3 = Color(light: 0x3A3A3C, dark: 0xD1D1D6)
    static let separatore = Color(light: 0xE5E5EA, dark: 0x38383A)
    /// Pillole, campi e bottoni rotondi dentro le schede.
    static let riempimento = Color(light: 0xF2F2F7, dark: 0x2C2C2E)
    /// La scheda scelta nella barra in basso e i fondi verdi leggeri.
    static let tonale = Color(red: 0, green: 112 / 255, blue: 62 / 255).opacity(0.12)
    static let verdeTesto = Color(light: 0x00703E, dark: 0x7FDBB5)
    static let neutroSfondo = Color(red: 118 / 255, green: 118 / 255, blue: 128 / 255).opacity(0.12)
}

/// Il tono di un'etichetta o di un riquadro.
enum Tono {
    case ok, avviso, errore, neutro

    var colore: Color {
        switch self {
        case .ok: Binario.ok
        case .avviso: Binario.avviso
        case .errore: Binario.errore
        case .neutro: Binario.testo3
        }
    }

    var sfondo: Color {
        switch self {
        case .ok: Binario.okSfondo
        case .avviso: Binario.avvisoSfondo
        case .errore: Binario.erroreSfondo
        case .neutro: Binario.neutroSfondo
        }
    }

    /// Il tono di un ritardo in minuti: in orario verde, fino a 9 arancio, da 10 rosso.
    static func ritardo(_ minuti: Int32?, soppresso: Bool = false) -> Tono {
        if soppresso { return .errore }
        guard let minuti else { return .neutro }
        return minuti <= 0 ? .ok : (minuti < 10 ? .avviso : .errore)
    }
}

/// Lo sfondo di ogni schermata.
struct SfondoBinario: ViewModifier {
    func body(content: Content) -> some View {
        content.background(Binario.sfondo.ignoresSafeArea())
    }
}

extension View {
    func sfondoBinario() -> some View { modifier(SfondoBinario()) }

    /// Una scheda bianca con gli angoli da 24 punti.
    func scheda(_ raggio: CGFloat = 24) -> some View {
        background(Binario.scheda, in: RoundedRectangle(cornerRadius: raggio, style: .continuous))
    }

    /// Il vetro di iOS 26 (Liquid Glass), o un materiale sfocato sulle versioni prima.
    @ViewBuilder
    func vetro<S: Shape>(in forma: S, interattivo: Bool = true) -> some View {
        if #available(iOS 26.0, *) {
            glassEffect(interattivo ? .regular.interactive() : .regular, in: forma)
        } else {
            background(.ultraThinMaterial, in: forma)
                .overlay(forma.stroke(Color.white.opacity(0.75), lineWidth: 1))
                .shadow(color: .black.opacity(0.10), radius: 9, y: 6)
        }
    }
}

/// Le righe di una scheda, separate da una linea che parte dopo il margine.
struct GruppoRighe<Contenuto: View>: View {
    @ViewBuilder let contenuto: Contenuto

    var body: some View {
        VStack(spacing: 0) {
            Group(subviews: contenuto) { righe in
                ForEach(Array(righe.enumerated()), id: \.offset) { i, riga in
                    if i > 0 { Divisore() }
                    riga
                }
            }
        }
        .scheda()
        .clipShape(RoundedRectangle(cornerRadius: 24, style: .continuous))
    }
}

struct Divisore: View {
    var inizio: CGFloat = 16

    var body: some View {
        Binario.separatore.frame(height: 1).padding(.leading, inizio)
    }
}

/// «Le tue tratte», «Fermate»: il titolo di una sezione (20 punti, grassetto).
struct TitoloSezione: View {
    let testo: String
    var azione: (String, () -> Void)?

    var body: some View {
        HStack(alignment: .firstTextBaseline) {
            Text(testo).font(.title3.weight(.bold)).foregroundStyle(Binario.testo)
                .accessibilityAddTraits(.isHeader)
            Spacer()
            if let azione {
                Button(azione.0, action: azione.1).font(.subheadline.weight(.semibold)).tint(Binario.verdeTesto)
            }
        }
        .padding(.horizontal, 4)
        .padding(.top, 10)
    }
}

/// Una nota piccola sotto o tra le schede (13 punti, grigio).
struct Nota: View {
    let testo: String
    var colore: Color = Binario.testo2

    var body: some View {
        Text(testo).font(.footnote).foregroundStyle(colore).padding(.horizontal, 4)
            .fixedSize(horizontal: false, vertical: true)
    }
}

/// «Oggi», «Adesso», «Preferenze»: le pillole grigie alte 34 punti.
struct Pillola: View {
    let testo: String
    var icona: String?
    var scelta = false
    let azione: () -> Void

    var body: some View {
        Button(action: azione) { FormaPillola(testo: testo, icona: icona, scelta: scelta) }.buttonStyle(.plain)
    }
}

/// I sette giorni da accendere, da lunedì.
struct SceltaGiorni: View {
    let scelti: (Int32) -> Bool
    var sfondo = Binario.scheda
    let onTocca: (Int32) -> Void

    var body: some View {
        let iniziali = t(.giorniBrevi).components(separatedBy: ",")
        HStack(spacing: 6) {
            ForEach(1...7, id: \.self) { g in
                let scelto = scelti(Int32(g))
                Button { onTocca(Int32(g)) } label: {
                    Text(g <= iniziali.count ? iniziali[g - 1] : String(g)).font(.callout.weight(.semibold))
                        .foregroundStyle(scelto ? .white : Binario.testo)
                        .frame(maxWidth: .infinity, minHeight: 44)
                        .background(scelto ? Binario.verde : sfondo, in: Circle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(Formati.shared.nomeGiorno(giorno: Int32(g)))
                .accessibilityAddTraits(scelto ? .isSelected : [])
            }
        }
    }
}

/// Una pillola che apre un menu con una scelta sola.
struct PillolaMenu<Valore: Hashable>: View {
    let testo: String
    var scelta = false
    let titolo: String
    let voci: [(valore: Valore, nome: String)]
    let valore: Valore
    let azione: (Valore) -> Void

    var body: some View {
        Menu {
            Picker(titolo, selection: Binding(get: { valore }, set: { azione($0) })) {
                ForEach(voci, id: \.valore) { Text($0.nome).tag($0.valore) }
            }
        } label: { FormaPillola(testo: testo, scelta: scelta) }
        .buttonStyle(.plain)
    }
}

/// Il disegno della pillola, alta 34 punti.
private struct FormaPillola: View {
    let testo: String
    var icona: String?
    let scelta: Bool

    var body: some View {
        HStack(spacing: 6) {
            if let icona { Image(systemName: icona).font(.subheadline) }
            Text(testo).font(.subheadline).lineLimit(1)
        }
        .foregroundStyle(scelta ? Binario.verdeTesto : Binario.testo)
        .padding(.horizontal, 12)
        .frame(minHeight: 34)
        .background(scelta ? Binario.tonale : Binario.riempimento, in: Capsule())
    }
}

/// «+5′», «0′», «di solito +2′»: l'etichetta alta 26 punti dei minuti.
struct EtichettaMinuti: View {
    let testo: String
    let tono: Tono
    /// «+5′» letto da VoiceOver: «5 minuti di ritardo».
    var voce: String?

    var body: some View {
        Text(testo)
            .font(.footnote.weight(.bold))
            .foregroundStyle(tono.colore)
            .padding(.horizontal, 10)
            .frame(minHeight: 26)
            .background(tono.sfondo, in: Capsule())
            .accessibilityLabel(voce ?? testo)
    }

    /// «+5′» per un ritardo, «0′» in orario, «−2′» in anticipo, «soppresso».
    static func ritardo(_ minuti: Int32?, soppresso: Bool = false, storico: Bool = false) -> EtichettaMinuti {
        if soppresso { return EtichettaMinuti(testo: t(.soppresso), tono: .errore) }
        let voce = Polso.shared.ritardoAVoce(ritardo: minuti.map { KotlinInt(int: $0) }, soppresso: false)
        guard let minuti else { return EtichettaMinuti(testo: "–", tono: .neutro, voce: voce) }
        let numero = TestoRitardo.shared.numero(minuti: minuti)
        if storico { return EtichettaMinuti(testo: t(.diSolito, numero), tono: .neutro, voce: t(.diSolito, voce)) }
        return EtichettaMinuti(testo: numero, tono: Tono.ritardo(minuti), voce: voce)
    }
}

/// Il binario: verde se confermato, bordato se non ancora confermato, arancio se è cambiato (col vecchio barrato).
struct ChipBinario: View {
    let numero: String
    var prima: String?
    var confermato = true

    var body: some View {
        HStack(spacing: 6) {
            if let prima, prima != numero {
                Text(prima).font(.subheadline).strikethrough().foregroundStyle(Binario.testo2)
            }
            let cambiato = prima != nil && prima != numero
            Text(numero)
                .font(.footnote.weight(.bold))
                .foregroundStyle(cambiato ? Binario.avviso : (confermato ? Binario.ok : Binario.testo3))
                .padding(.horizontal, 6)
                .frame(minWidth: 28, minHeight: 24)
                .background(
                    RoundedRectangle(cornerRadius: 7, style: .continuous)
                        .fill(cambiato ? Binario.avvisoSfondo : (confermato ? Binario.okSfondo : Color.clear))
                )
                .overlay(
                    RoundedRectangle(cornerRadius: 7, style: .continuous)
                        .strokeBorder(cambiato ? Color(light: 0xE2B48A, dark: 0x8A5A2B) : (confermato ? Color.clear : Color(esadecimale: 0x8E8E93)), lineWidth: 1)
                )
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Polso.shared.binarioAVoce(numero: numero, prima: prima, confermato: confermato))
    }
}

/// Il pulsante pieno verde a tutta larghezza («Cerca soluzioni», «Segui questo viaggio»).
struct PulsantePrimario: View {
    let testo: String
    var abilitato = true
    let azione: () -> Void

    var body: some View {
        Button(action: azione) {
            Text(testo)
                .font(.body.weight(.semibold))
                .foregroundStyle(.white)
                .frame(maxWidth: .infinity, minHeight: 52)
                .background(Binario.verde.opacity(abilitato ? 1 : 0.4), in: Capsule())
                .shadow(color: Binario.verde.opacity(abilitato ? 0.22 : 0), radius: 10, y: 6)
        }
        .buttonStyle(.plain)
        .disabled(!abilitato)
    }
}

/// Il pulsante bianco con il testo verde («Salva orario»).
struct PulsanteSecondario: View {
    let testo: String
    let azione: () -> Void

    var body: some View {
        Button(action: azione) {
            Text(testo)
                .font(.body.weight(.semibold))
                .foregroundStyle(Binario.verdeTesto)
                .frame(maxWidth: .infinity, minHeight: 50)
                .background(Binario.scheda, in: Capsule())
        }
        .buttonStyle(.plain)
    }
}

/// Il bottone rotondo in vetro (microfono, indietro, aggiorna).
struct BottoneVetro: View {
    let icona: String
    let descrizione: String
    var dimensione: CGFloat = 44
    var tinta: Color = Binario.testo
    let azione: () -> Void

    var body: some View {
        Button(action: azione) {
            Image(systemName: icona)
                .font(.system(size: dimensione * 0.42, weight: .semibold))
                .foregroundStyle(tinta)
                .frame(width: dimensione, height: dimensione)
                .contentShape(Circle())
        }
        .buttonStyle(.plain)
        .vetro(in: Circle())
        .accessibilityLabel(descrizione)
    }
}

/// Un riquadro colorato dentro una scheda («Coincidenza a rischio a Milano Centrale»).
struct Riquadro: View {
    let titolo: String
    var testo: String?
    var tono: Tono = .neutro

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(titolo).font(.subheadline.weight(.semibold))
            if let testo { Text(testo).font(.footnote) }
        }
        .foregroundStyle(tono == .neutro ? Binario.testo3 : tono.colore)
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .background(tono == .neutro ? Binario.riempimento : tono.sfondo, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .accessibilityElement(children: .combine)
    }
}

/// Un riquadro piccolo con etichetta e valore («Durata 4h 25m», «Binario 12»).
struct Casella: View {
    let etichetta: String
    let valore: String
    var colore: Color = Binario.testo

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(etichetta).font(.caption).foregroundStyle(Binario.testo2)
            Text(valore).font(.body.weight(.semibold)).foregroundStyle(colore).lineLimit(1).minimumScaleFactor(0.7)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, 10)
        .padding(.vertical, 8)
        .background(Binario.riempimento, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .accessibilityElement(children: .combine)
    }
}

extension Binario {
    /// Le schede scure («In viaggio», «Quando uscire», abbonamento).
    static let scuro = Color(light: 0x003A28, dark: 0x06382A)
    static let scuroTesto2 = Color(esadecimale: 0xC9F2E1)
    static let ambra = Color(esadecimale: 0xFFD8A8)
    static let viola = Color(esadecimale: 0x4F4DC9)
    static let arancio = Color(esadecimale: 0xB25000)
    static let verdeTratte = Color(esadecimale: 0x2D6A55)
    /// Le barre dei grafici.
    static let barraVerde = Color(light: 0x147A56, dark: 0x4CC38A)
    static let barraAvviso = Color(light: 0x8F4F14, dark: 0xFFB86B)
}

/// «Per tutti i tuoi dispositivi»: il titolo piccolo sopra un gruppo (13 punti).
struct TitoloGruppo: View {
    let testo: String

    var body: some View {
        Text(testo).font(.footnote.weight(.semibold)).foregroundStyle(Binario.testo2)
            .padding(.horizontal, 16)
            .padding(.top, 10)
            .frame(maxWidth: .infinity, alignment: .leading)
            .accessibilityAddTraits(.isHeader)
    }
}

extension View {
    /// Un'icona o una lettera in un riquadro di misura fissa: con i caratteri grandissimi si ferma prima di uscirne.
    func inScatola() -> some View { dynamicTypeSize(...DynamicTypeSize.xLarge) }
}

/// Il contenuto di una riga di menu: icona o lettera, titolo, nota, valore e freccia.
struct RigaMenu: View {
    let titolo: String
    var sotto: String?
    var valore: String?
    var lettera: (String, Color)?
    var icona: (String, Color)?
    var freccia = true
    var coloreSotto: Color = Binario.testo2
    var coloreTitolo: Color = Binario.testo
    var esterno = false

    var body: some View {
        HStack(spacing: 12) {
            if let lettera {
                Text(lettera.0).font(.subheadline.weight(.bold)).foregroundStyle(.white)
                    .inScatola().frame(width: 30, height: 30)
                    .background(lettera.1, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                    .accessibilityHidden(true)
            }
            if let icona {
                Image(systemName: icona.0).font(.subheadline.weight(.semibold)).foregroundStyle(.white)
                    .inScatola().frame(width: 32, height: 32)
                    .background(icona.1, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                    .accessibilityHidden(true)
            }
            VStack(alignment: .leading, spacing: 1) {
                Text(titolo).font(.callout).foregroundStyle(coloreTitolo)
                if let sotto, !sotto.isEmpty { Text(sotto).font(.footnote).foregroundStyle(coloreSotto) }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .multilineTextAlignment(.leading)
            if let valore { Text(valore).font(.callout).foregroundStyle(Binario.testo2) }
            if esterno {
                Image(systemName: "arrow.up.right").font(.footnote.weight(.semibold)).foregroundStyle(Binario.testo2).accessibilityHidden(true)
            } else if freccia {
                Freccia()
            }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 8)
        .frame(minHeight: 56)
        .contentShape(Rectangle())
    }
}

struct Freccia: View {
    var body: some View {
        Image(systemName: "chevron.right").font(.footnote.weight(.semibold))
            .foregroundStyle(Color(light: 0xB9B9BE, dark: 0x636366))
            .accessibilityHidden(true)
    }
}

/// Una riga con l'interruttore di iOS e, se serve, una nota in piccolo in fondo («Solo su questo iPhone»).
struct RigaInterruttore: View {
    let titolo: String
    var sotto: String?
    var coda: String?
    @Binding var acceso: Bool

    var body: some View {
        Toggle(isOn: $acceso) {
            VStack(alignment: .leading, spacing: 1) {
                Text(titolo).font(.callout).foregroundStyle(Binario.testo)
                if let sotto, !sotto.isEmpty { Text(sotto).font(.footnote).foregroundStyle(Binario.testo2) }
                if let coda { Text(coda).font(.caption.weight(.semibold)).foregroundStyle(Binario.testo2).padding(.top, 1) }
            }
        }
        .tint(Binario.verde)
        .padding(.horizontal, 16)
        .padding(.vertical, 8)
        .frame(minHeight: 60)
    }
}

/// La scheda verde scura in cima a molte schermate.
struct SchedaScura<Contenuto: View>: View {
    @ViewBuilder let contenuto: Contenuto

    var body: some View {
        contenuto
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(16)
            .foregroundStyle(.white)
            .background(Binario.scuro, in: RoundedRectangle(cornerRadius: 24, style: .continuous))
    }
}

/// «Scade tra 6 giorni», «Tocca un tuo treno»: un'etichetta con sfondo pieno.
struct Etichetta: View {
    let testo: String
    var colore: Color = Binario.avviso
    var sfondo: Color = Binario.avvisoSfondo

    var body: some View {
        Text(testo).font(.caption.weight(.bold)).foregroundStyle(colore)
            .padding(.horizontal, 10).frame(minHeight: 24)
            .background(sfondo, in: Capsule())
    }
}

/// Una voce di un selettore.
struct VoceScelta<Valore: Hashable>: Identifiable {
    let id: Valore
    let nome: String

    init(_ id: Valore, _ nome: String) {
        self.id = id
        self.nome = nome
    }
}

/// Una scelta tra poche voci, con il controllo segmentato di iOS.
struct Selettore<Valore: Hashable>: View {
    let voci: [VoceScelta<Valore>]
    @Binding var scelta: Valore

    var body: some View {
        Picker("", selection: $scelta) {
            ForEach(voci) { v in Text(v.nome).tag(v.id) }
        }
        .pickerStyle(.segmented)
        .labelsHidden()
    }
}

/// Le pillole che vanno a capo da sole quando non ci stanno.
struct Flusso: Layout {
    var spazio: CGFloat = 8

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        disponi(proposal.width ?? .infinity, subviews).misura
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        for (i, punto) in disponi(bounds.width, subviews).punti.enumerated() {
            subviews[i].place(at: CGPoint(x: bounds.minX + punto.x, y: bounds.minY + punto.y), proposal: Self.proposta(subviews[i], bounds.width))
        }
    }

    /// La sua misura, o tutta la riga se con i caratteri grandi da sola non ci sta: allora il testo va a capo.
    private static func proposta(_ vista: LayoutSubview, _ larghezza: CGFloat) -> ProposedViewSize {
        vista.sizeThatFits(.unspecified).width > larghezza ? ProposedViewSize(width: larghezza, height: nil) : .unspecified
    }

    private func disponi(_ larghezza: CGFloat, _ viste: Subviews) -> (misura: CGSize, punti: [CGPoint]) {
        var x: CGFloat = 0, y: CGFloat = 0, alta: CGFloat = 0, massima: CGFloat = 0
        var punti: [CGPoint] = []
        for v in viste {
            let m = v.sizeThatFits(Self.proposta(v, larghezza))
            if x > 0, x + m.width > larghezza {
                x = 0
                y += alta + spazio
                alta = 0
            }
            punti.append(CGPoint(x: x, y: y))
            x += m.width + spazio
            alta = max(alta, m.height)
            massima = max(massima, x - spazio)
        }
        return (CGSize(width: massima, height: y + alta), punti)
    }
}

/// Lo schema delle schermate: contenuto che scorre, margini di 16 punti e sfondo raggruppato.
struct Schermata<Contenuto: View>: View {
    var spazio: CGFloat = 8
    @ViewBuilder let contenuto: Contenuto

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: spazio) { contenuto }
                .padding(.horizontal, 16)
                .padding(.bottom, 24)
                .colonnaLeggibile()
        }
        .sfondoBinario()
    }
}

extension View {
    /// Su iPad e in orizzontale il contenuto resta in una colonna al centro, non da un bordo all'altro.
    func colonnaLeggibile() -> some View {
        frame(maxWidth: 700, alignment: .leading).frame(maxWidth: .infinity)
    }
}

/// Titolo e sottotitolo al centro della barra, come nelle tavole («Roma → Torino», «Oggi · Solo andata»).
struct TitoloBarra: ToolbarContent {
    let titolo: String
    var sotto: String?

    var body: some ToolbarContent {
        ToolbarItem(placement: .principal) {
            VStack(spacing: 0) {
                Text(titolo).font(.headline).lineLimit(1).minimumScaleFactor(0.7)
                if let sotto { Text(sotto).font(.caption).foregroundStyle(Binario.testo2).lineLimit(1) }
            }
            .accessibilityElement(children: .combine)
            .accessibilityAddTraits(.isHeader)
        }
    }
}

/// Attesa, errore con «Riprova», o un messaggio al centro.
struct StatoVuoto: View {
    enum Caso { case attesa, errore(() -> Void), testo(String) }
    let caso: Caso

    var body: some View {
        VStack(spacing: 12) {
            switch caso {
            case .attesa:
                ProgressView()
            case .errore(let riprova):
                Text(t(.erroreRete)).foregroundStyle(Binario.testo2).multilineTextAlignment(.center)
                Button(t(.riprova), action: riprova).buttonStyle(.borderedProminent).tint(Binario.verde)
            case .testo(let testo):
                Text(testo).foregroundStyle(Binario.testo2).multilineTextAlignment(.center)
            }
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 40)
        .padding(.horizontal, 24)
    }
}

/// Un messaggio breve che compare in basso e se ne va («Orario salvato»).
struct Avvisino: ViewModifier {
    @Binding var testo: String?

    func body(content: Content) -> some View {
        content.overlay(alignment: .bottom) {
            if let testo {
                Text(testo).font(.subheadline.weight(.semibold)).foregroundStyle(Binario.testo)
                    .padding(.horizontal, 18).padding(.vertical, 12)
                    .vetro(in: Capsule(), interattivo: false)
                    .padding(.bottom, 24)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
                    .task(id: testo) {
                        AccessibilityNotification.Announcement(testo).post()
                        try? await Task.sleep(nanoseconds: 2_200_000_000)
                        withAnimation { self.testo = nil }
                    }
            }
        }
        .animation(.snappy, value: testo)
    }
}

extension View {
    func avvisino(_ testo: Binding<String?>) -> some View { modifier(Avvisino(testo: testo)) }

    /// Come `task(id:)`, ma solo con l'app davanti: bloccando il telefono si ferma, e al ritorno riparte subito con i dati di
    /// adesso (l'attesa di un minuto non passa mentre il telefono dorme). Con [ogni] si ripete.
    func mentreSiVede<ID: Equatable>(_ id: ID, ogni secondi: Double? = nil, _ azione: @escaping @MainActor () async -> Void) -> some View {
        modifier(MentreSiVede(id: id, secondi: secondi, azione: azione))
    }
}

private struct MentreSiVede<ID: Equatable>: ViewModifier {
    @Environment(\.scenePhase) private var fase
    let id: ID
    let secondi: Double?
    let azione: @MainActor () async -> Void

    private struct Chiave: Equatable {
        let id: ID
        let davanti: Bool
    }

    func body(content: Content) -> some View {
        let chiave = Chiave(id: id, davanti: fase != .background)
        content.task(id: chiave) {
            guard chiave.davanti else { return }
            await azione()
            while let secondi, !Task.isCancelled {
                try? await Task.sleep(nanoseconds: UInt64(secondi * 1_000_000_000))
                if !Task.isCancelled { await azione() }
            }
        }
    }
}

/// «Le notifiche sono spente», solo se è vero: per le schermate che promettono un avviso. Si rilegge tornando nell'app.
struct RiquadroNotificheSpente: View {
    @State private var spente = false

    var body: some View {
        Group {
            if spente { RiquadroImpostazioni(testo: t(.notificheSpente)) }
        }
        .mentreSiVede("notifiche") {
            spente = await UNUserNotificationCenter.current().notificationSettings().authorizationStatus == .denied
        }
    }
}

/// Un permesso che manca e si dà solo dalle impostazioni di iOS.
struct RiquadroImpostazioni: View {
    let testo: String

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(testo).font(.subheadline).foregroundStyle(Binario.avviso)
            Button(t(.apriImpostazioni)) { Apri.link(UIApplication.openSettingsURLString) }.font(.subheadline.weight(.semibold)).tint(Binario.avviso)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
        .background(Binario.avvisoSfondo, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
    }
}

/// Il foglio di iOS per mandare un testo a chi si vuole.
struct FoglioCondividi: UIViewControllerRepresentable {
    let testo: String

    func makeUIViewController(context: Context) -> UIActivityViewController { UIActivityViewController(activityItems: [testo], applicationActivities: nil) }
    func updateUIViewController(_ controllore: UIActivityViewController, context: Context) {}
}

/// Apre un indirizzo o un luogo in un'altra app.
@MainActor
enum Apri {
    static func link(_ indirizzo: String) {
        guard let url = URL(string: indirizzo) else { return }
        UIApplication.shared.open(url)
    }

    /// «Google Maps» scelto in Impostazioni; altrimenti Mappe di Apple.
    static var googleMaps: Bool {
        get { UserDefaults.standard.object(forKey: "mappe.google") as? Bool ?? true }
        set { UserDefaults.standard.set(newValue, forKey: "mappe.google") }
    }

    /// Come arrivare in stazione (o ripartire) con bus e metro.
    static func percorso(verso stazione: String, partendo: Bool = false) {
        let nome = (stazione + " stazione").addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? ""
        if googleMaps {
            link("https://www.google.com/maps/dir/?api=1&\(partendo ? "origin" : "destination")=\(nome)&travelmode=transit")
        } else {
            link("https://maps.apple.com/?\(partendo ? "saddr" : "daddr")=\(nome)&dirflg=r")
        }
    }

    /// Tra due stazioni con bus e metro.
    static func percorso(da: String, a: String) {
        let da = (da + " stazione").addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? ""
        let a = (a + " stazione").addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? ""
        link(googleMaps ? "https://www.google.com/maps/dir/?api=1&origin=\(da)&destination=\(a)&travelmode=transit" : "https://maps.apple.com/?saddr=\(da)&daddr=\(a)&dirflg=r")
    }

    /// Un pezzo di strada fra due punti («41.87,12.48»).
    static func strada(da: String, a: String, aPiedi: Bool) {
        link(googleMaps ? "https://www.google.com/maps/dir/?api=1&origin=\(da)&destination=\(a)&travelmode=\(aPiedi ? "walking" : "transit")"
            : "https://maps.apple.com/?saddr=\(da)&daddr=\(a)&dirflg=\(aPiedi ? "w" : "r")")
    }

    /// Un punto preciso, con il suo nome.
    static func punto(_ latitudine: Double, _ longitudine: Double, nome: String) {
        let scritto = nome.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? ""
        link(googleMaps ? "https://www.google.com/maps/search/?api=1&query=\(latitudine),\(longitudine)" : "https://maps.apple.com/?ll=\(latitudine),\(longitudine)&q=\(scritto)")
    }

    static func cerca(_ luogo: String) {
        let nome = luogo.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? ""
        link(googleMaps ? "https://www.google.com/maps/search/?api=1&query=\(nome)" : "https://maps.apple.com/?q=\(nome)")
    }
}

/// Le statistiche di puntualità dentro l'app (costruite in CI da quelle di Binario); nil se la build non le ha.
actor ArchivioPuntualita {
    static let shared = ArchivioPuntualita()
    private var lette = false
    private var dati: StatistichePuntualita?

    func carica() -> StatistichePuntualita? {
        if !lette {
            lette = true
            if let url = Bundle.main.url(forResource: "puntualita", withExtension: "tsv"),
               let testo = try? String(contentsOf: url, encoding: .utf8) {
                dati = StatistichePuntualita(testo: testo)
            }
        }
        return dati
    }
}

/// Un promemoria a un'ora precisa, con un nome fisso: programmarlo di nuovo lo sostituisce.
@MainActor
enum Promemoria {
    static func imposta(_ nome: String, acceso: Bool, quandoMs: Int64?, titolo: String, testo: String, apri: String? = nil) async {
        let centro = UNUserNotificationCenter.current()
        let id = "promemoria-" + nome
        guard acceso, let quandoMs, quandoMs > adesso() else {
            centro.removePendingNotificationRequests(withIdentifiers: [id])
            return
        }
        await Permessi.notifiche()
        let contenuto = UNMutableNotificationContent()
        contenuto.title = titolo
        contenuto.body = testo
        contenuto.sound = Locali.inSilenzio(quandoMs) ? nil : .default
        if let apri { contenuto.userInfo = [Tocchi.dove: apri] }
        let parti = Calendar.current.dateComponents([.year, .month, .day, .hour, .minute], from: Date(timeIntervalSince1970: Double(quandoMs) / 1000))
        try? await centro.add(UNNotificationRequest(identifier: id, content: contenuto, trigger: UNCalendarNotificationTrigger(dateMatching: parti, repeats: false)))
    }
}

/// Il tocco su una notifica apre la sua schermata; con l'app aperta le notifiche si vedono e suonano lo stesso.
@MainActor
final class Tocchi: NSObject, UNUserNotificationCenterDelegate {
    static let shared = Tocchi()
    /// La chiave di userInfo con la schermata da aprire («mattino», «avvisi», «pianoB:…»).
    nonisolated static let dove = "apri"
    /// Il messaggio pronto di «Avvisa chi ti aspetta», e le notifiche che ne hanno il pulsante.
    nonisolated static let messaggio = "messaggio"
    nonisolated static let conMessaggio = "conMessaggio"

    func avvia() {
        UNUserNotificationCenter.current().delegate = self
        aggiornaPulsanti()
    }

    /// I nomi dei pulsanti nelle notifiche, nella lingua di adesso.
    func aggiornaPulsanti() {
        let avvisa = UNNotificationAction(identifier: Self.messaggio, title: t(.avvisaChiAspetta), options: [.foreground])
        UNUserNotificationCenter.current().setNotificationCategories([UNNotificationCategory(identifier: Self.conMessaggio, actions: [avvisa], intentIdentifiers: [])])
    }

    nonisolated func userNotificationCenter(
        _ center: UNUserNotificationCenter, willPresent notification: UNNotification
    ) async -> UNNotificationPresentationOptions { [.banner, .list, .sound] }

    nonisolated func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse) async {
        let info = response.notification.request.content.userInfo
        if response.actionIdentifier == Tocchi.messaggio, let testo = info[Tocchi.messaggio] as? String {
            await MainActor.run { Ambiente.condiviso.daMandare = testo }
            return
        }
        guard let dove = info[Tocchi.dove] as? String else { return }
        await MainActor.run { Ambiente.condiviso.daAprire = dove }
    }
}
