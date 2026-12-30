import SwiftUI
import XCTest
import Shared
@testable import MioTreno

/// Una prova per tavola: la schermata iPhone con dati fissi, da confrontare con la tavola «iOS-*» dello stesso nome.
@MainActor
final class SchermateTest: XCTestCase {
    /// In italiano dall'inizio: anche i titoli scritti nelle prove.
    override func setUp() async throws { Fotografo.prepara() }

    private func k(_ n: Int) -> KotlinInt { KotlinInt(int: Int32(n)) }

    /// Una schermata aperta da un'altra: con la freccia per tornare indietro e il titolo piccolo al centro.
    private func dentro<V: View>(_ nome: String, _ titolo: String, scuro: Bool = false, grande: Bool = false, @ViewBuilder _ vista: @escaping () -> V) {
        Fotografo.foto(nome, scuro: scuro, caso: self) {
            NavigationStack(path: .constant([1])) {
                Color.clear.navigationDestination(for: Int.self) { _ in
                    vista().navigationTitle(titolo).navigationBarTitleDisplayMode(grande ? .large : .inline)
                }
            }
        }
    }

    /// Una delle tre schede, con la barra in basso.
    private func scheda<V: View>(_ nome: String, _ quale: Scheda, _ titolo: String, scuro: Bool = false, @ViewBuilder _ vista: @escaping () -> V) {
        Fotografo.foto(nome, scuro: scuro, caso: self) {
            TabView(selection: .constant(quale)) {
                ForEach([Scheda.pianifica, .partenze, .perTe], id: \.self) { s in
                    NavigationStack { if s == quale { vista().navigationTitle(titolo) } else { Color.clear } }
                        .tabItem {
                            switch s {
                            case .pianifica: Label(t(.schedaPianifica), systemImage: "magnifyingglass")
                            case .partenze: Label(t(.schedaPartenze), systemImage: "clock")
                            case .perTe: Label(t(.schedaPerTe), systemImage: "person")
                            }
                        }
                        .tag(s)
                }
            }
        }
    }

    // MARK: - Pianifica, risultati, viaggio

    private var tratte: [RigaTrattaBreve] {
        [
            RigaTrattaBreve(id: "1", nome: "Casa → Lavoro", sotto: "8:12 · Regionale 3214 · bin. 5", ritardo: k(3), storico: false, preferita: true, soppresso: false),
            RigaTrattaBreve(id: "2", nome: "Roma → Torino", sotto: "17:40 · Frecciarossa 9518 · bin. 12", ritardo: k(5), storico: false, preferita: false, soppresso: false),
            RigaTrattaBreve(id: "3", nome: "Ostiense → Trastevere", sotto: "17:51 · Regionale 21844 · bin. 1", ritardo: k(0), storico: false, preferita: false, soppresso: false),
        ]
    }

    func testPianifica() {
        scheda("iOS-Pianifica", .pianifica, t(.schedaPianifica)) {
            ContenutoPianifica(da: "Roma Termini", a: "Torino Porta Nuova", giorno: "Oggi", ora: "Adesso", tratte: self.tratte)
        }
    }

    func testPianificaScura() {
        scheda("iOS-Pianifica-scura", .pianifica, t(.schedaPianifica), scuro: true) {
            ContenutoPianifica(da: "Roma Termini", a: "Torino Porta Nuova", giorno: "Oggi", ora: "Adesso", tratte: self.tratte)
        }
    }

    func testRisultati() {
        dentro("iOS-Risultati", "Roma → Torino") {
            ContenutoRisultati(aggiornato: "Tempo reale · 17:28", filtro: .constant(.tutti), righe: [
                RigaRisultato(
                    chiave: "1", parte: "17:40", arriva: "22:05", treni: "Frecciarossa 9518", binario: "12", statoBinario: .confermato, binarioPrima: nil,
                    ritardo: self.k(5), storico: false, soppresso: false, durata: "4h 25m", cambi: "diretto", statoCambi: nil, nota: "parte 17:45",
                    prezzo: "da 49 €", preferita: true, avviso: nil, prima: nil, dopo: nil
                ),
                RigaRisultato(
                    chiave: "2", parte: "17:57", arriva: "23:05", treni: "Intercity 597 + Regionale 2027", binario: "7", statoBinario: .cambiato, binarioPrima: "5",
                    ritardo: self.k(12), storico: false, soppresso: false, durata: "5h 08m", cambi: "1 cambio a rischio", statoCambi: .rischio, nota: "parte 18:09",
                    prezzo: "da 29 €", preferita: false,
                    avviso: FasciaCambio(stato: .rischio, titolo: "Coincidenza a rischio a Milano Centrale", sotto: "Restano 4 minuti per cambiare", storico: "Di solito riesce 8 volte su 10"), prima: nil, dopo: nil
                ),
                RigaRisultato(
                    chiave: "3", parte: "18:40", arriva: "23:05", treni: "Frecciarossa 9520", binario: "9", statoBinario: .previsto, binarioPrima: nil,
                    ritardo: self.k(2), storico: true, soppresso: false, durata: "4h 25m", cambi: "diretto", statoCambi: nil, nota: nil,
                    prezzo: "da 59 €", preferita: false, avviso: nil, prima: nil, dopo: nil
                ),
            ])
        }
    }

    func testDettaglio() {
        dentro("iOS-Dettaglio", "Frecciarossa 9518") {
            ContenutoDettaglio(
                d: DatiDettaglio(
                    ritardo: self.k(5), soppresso: false, sottoRitardo: "parte 17:45", treno: "Frecciarossa 9518", tratta: "Roma Termini → Torino Porta Nuova",
                    panoramica: [
                        TappaDettaglio(ora: "17:40", nome: "Roma Termini", nota: "Partenza · parte alle 17:45", avviso: true, estremo: true),
                        TappaDettaglio(ora: "19:10", nome: "Firenze S. M. Novella", nota: "Fermata intermedia", avviso: false, estremo: false),
                        TappaDettaglio(ora: "22:05", nome: "Torino Porta Nuova", nota: "Arrivo · previsto alle 22:10", avviso: true, estremo: true),
                    ],
                    fermate: [
                        TappaDettaglio(ora: "17:40", nome: "Roma Termini", nota: "", avviso: false, estremo: true),
                        TappaDettaglio(ora: "19:14", nome: "Firenze S.M.N.", nota: "+5′", avviso: true, estremo: false),
                        TappaDettaglio(ora: "19:55", nome: "Bologna Centrale", nota: "", avviso: false, estremo: false),
                        TappaDettaglio(ora: "22:05", nome: "Torino Porta Nuova", nota: "", avviso: false, estremo: true),
                    ],
                    durata: "4h 25m", binario: "12", servizi: [.wifi, .bar, .sedia, .prese], affidabilita: "in orario 24 volte su 30 nell'ultimo mese, ritardo medio 4 min (statistiche non ufficiali)", co2: t(.co2Testo, "20", "107"),
                    stazionePartenza: "Roma Termini", seguito: false, binarioSolito: nil
                ),
                tappa: Tappa(
                    origine: "Roma Termini", destinazione: "Torino Porta Nuova", partenzaMs: 1_796_143_200_000, arrivoMs: 1_796_159_100_000, partenza: "17:40", arrivo: "22:05",
                    sigla: "FR", categoria: "Frecciarossa", numero: self.k(9518), piediPrimaMinuti: nil, piediDopoMinuti: nil, indicativo: false, suLefrecce: false
                ),
                scheda: .constant(0),
                posto: ConsiglioPosto(destra: KotlinBoolean(bool: true), titolo: "Siediti a destra", sotto: "Fiesole, Città della Pieve, Lago di Alviano", ombra: ""),
                uscita: ConsiglioUscita(titolo: "Sali in testa", sotto: "A Torino Porta Nuova ti trovi davanti all'uscita, come hai segnato tu")
            )
        }
    }

    // MARK: - Dal finestrino, l'uscita, stesso treno, la tua Italia

    private var posto: ConsiglioPosto {
        ConsiglioPosto(
            destra: KotlinBoolean(bool: true), titolo: "Siediti a destra", sotto: "Lago Trasimeno, Monte Amiata. Da quella parte però batte il sole.",
            ombra: "A sinistra: il sole sta a destra per 45 min"
        )
    }

    func testFinestrino() {
        func riga(_ ora: String, _ titolo: String, _ sotto: String, _ tipo: TipoRigaFinestrino, _ spicca: Bool = false) -> RigaFinestrino {
            RigaFinestrino(ora: ora, titolo: titolo, sotto: sotto, tipo: tipo, spicca: spicca, inizioMs: 0, fineMs: 0)
        }
        let pagina = PaginaFinestrino(
            treno: "Regionale 7513", tratta: "Terontola-Cortona → Foligno", posto: posto,
            righe: [
                riga("11:46", "Lago Trasimeno", "a destra, per 5 min", .acqua, true), riga("11:58", "Galleria di 1,2 km", "1 min al buio", .galleria),
                riga("12:14", "Cattedrale di San Lorenzo", "chiesa · a destra, per 4 min", .luogo), riga("12:31", "Assisi", "borgo in alto · a sinistra, per 4 min", .luogo, true),
                riga("12:33", "Monte Subasio", "montagna · a sinistra, per 3 min", .monte), riga("12:47", "Spello", "borgo in alto · a sinistra, per 1 min", .luogo),
            ],
            note: [t(.versoDiMarcia), t(.finestrinoFonti)], uscita: ConsiglioUscita(titolo: "Sali in testa", sotto: "A Foligno ti trovi davanti all'uscita, come hai segnato tu")
        )
        dentro("iOS-Finestrino", t(.finestrinoTitolo)) { ContenutoFinestrino(p: pagina) }
    }

    private func regionale(_ titolo: String, concluso: Bool) -> StatoViaggio {
        StatoViaggio(
            treno: "Regionale 7513 · per Foligno", titolo: titolo, arrivo: "Arrivo previsto 13:02", prossima: concluso ? nil : "Tuoro sul Trasimeno",
            prossimaPrevista: "11:47", prossimaProgrammata: "11:47", ritardo: 0, soppresso: false, concluso: concluso, scendi: "Foligno",
            fermate: concluso ? [] : [FermataViaggio(ora: "11:47", nome: "Tuoro sul Trasimeno", tipo: .prossima), FermataViaggio(ora: "13:02", nome: "Foligno", tipo: .tua)],
            notificaTitolo: "", notificaTesto: ""
        )
    }

    func testInViaggioFuori() {
        dentro("iOS-InViaggioFuori", t(.inViaggio)) {
            ContenutoInViaggio(
                v: self.regionale("Scendi tra 9 fermate", concluso: false), stima: TestoStima(titolo: t(.stimaTitolo), sotto: t(.stimaSpentaSotto)), stimaAccesa: .constant(false),
                sveglia: .constant(true), fuori: AdessoFinestrino(vista: "Fra 3 min a destra: Lago Trasimeno", galleria: "Prossima galleria fra 14 min")
            )
        }
    }

    func testUscita() {
        dentro("iOS-Uscita", t(.inViaggio)) {
            ContenutoInViaggio(
                v: self.regionale("Arrivato a Foligno", concluso: true), stima: TestoStima(titolo: t(.stimaTitolo), sotto: t(.stimaSpentaSotto)), stimaAccesa: .constant(false),
                sveglia: .constant(false), chiediUscita: "Foligno", uscitaSegnata: .testa, finito: true
            )
        }
    }

    func testStessoTreno() {
        let vuota = Soluzione(origine: "", destinazione: "", partenzaMs: 0, arrivoMs: 0, partenza: "", arrivo: "", durata: "", tratte: [], prezzoCentesimi: nil, stato: "", prima: [], dopo: [], sosta: nil)
        func riga(_ nome: String, _ mia: String, _ altra: String, _ arrivo: String, _ quanto: String) -> RigaInsieme {
            RigaInsieme(
                treno: TrenoInsieme(nome: nome, mio: vuota, suo: vuota, ioRaggiungo: nil, altraRaggiunge: nil, insiemeDalMs: 0, arrivaMs: 0),
                nome: nome, mia: mia, altra: altra, arrivo: arrivo, insieme: "insieme " + quanto, voce: nome
            )
        }
        let insieme = PaginaInsieme(
            quanti: "3 treni insieme", colonna: "arrivo",
            righe: [
                riga("Regionale veloce 4096", "Tu: 8:02 da Roma Termini", "Orvieto: sale alle 9:18", "11:43", "2h 25m"),
                riga("Frecciarossa 9416", "Tu: 9:50 da Roma Termini", "Orvieto: Regionale 18752 alle 9:21, sale a Arezzo", "11:41", "36 min"),
                riga("Intercity 586", "Tu: 11:26 da Roma Termini", "Orvieto: sale alle 12:24", "14:20", "1h 56m"),
            ],
            messaggio: nil, nota: t(.insiemeNota), riprova: false
        )
        let giorni = ["Oggi", "Domani", "gio 31", "ven 1", "sab 2"].enumerated().map { SceltaPillola(valore: Int32($0.offset), nome: $0.element) }
        dentro("iOS-StessoTreno", t(.gitaTitolo)) {
            ContenutoGite(
                da: "Roma Termini", altra: "Orvieto", giorni: giorni, giorno: .constant(2), durata: .constant(180), entro: .constant(22), pagina: nil,
                modo: .constant(SchedaGite.shared.STESSO_TRENO), dove: "Firenze S. M. Novella", insieme: insieme
            )
        }
    }

    /// L'orario, le linee e l'elenco delle città devono stare dentro l'app: senza, si scoprirebbe solo al primo viaggio senza rete.
    func testDatiDentroLApp() {
        for (nome, tipo) in [("orario", "bin"), ("linee", "bin"), ("indice", "json"), ("puntualita", "tsv")] {
            XCTAssertNotNil(Bundle.main.path(forResource: nome, ofType: tipo), "nell'app manca \(nome).\(tipo)")
        }
    }

    /// La mappa vera, con le linee dell'app e qualche viaggio finto.
    func testItalia() async throws {
        let parte: Int64 = 1_777_874_400_000
        func viaggio(_ id: String, _ sigla: String, _ fermate: [String]) -> Viaggio {
            Viaggio(
                id: id, sigla: sigla + " 1", categoria: sigla, da: "", a: "", partenzaMs: parte, ritardo: 0, soppresso: false, lavoro: false, prezzoCentesimi: nil,
                arrivoMs: KotlinLong(value: parte + 5_400_000), arrivoRealeMs: nil, fermate: fermate
            )
        }
        let viaggi = [
            viaggio("1", "FR", ["S08409", "S06421", "S05043", "S01700"]), viaggio("2", "RV", ["S01700", "S00219"]), viaggio("3", "FR", ["S08409", "S09218"]),
            viaggio("4", "IC", ["S05043", "S07113"]), viaggio("5", "REG", ["S08409", "S08217", "S08209"]),
        ]
        guard let italia = try await SchedaItalia.shared.pagina(viaggi: viaggi, anno: 2026) else { return XCTFail("le linee non si leggono") }
        XCTAssertNotNil(italia.percento, "nessun viaggio è finito sulle linee")
        dentro("iOS-Italia", "Il tuo 2026") {
            ContenutoAnno(
                p: PaginaAnno(
                    titolo: "Il tuo 2026", sottotitolo: "Dal 1° gennaio al 29 dicembre", viaggi: "5 viaggi", km: "1.402 km", paragone: "Più della distanza in volo tra Roma e Parigi",
                    caselle: [], mesi: [], iniziali: [], notaMesi: nil, record: [], vuoto: false, anno: 2026, nota: t(.statNotaAnnoVeri)
                ),
                italia: italia
            )
        }
    }

    func testSegui() {
        Fotografo.foto("iOS-Segui", caso: self) {
            ContenutoSegui(
                titolo: "Segui il Frecciarossa 9518", sottotitolo: "Roma Termini 17:40 → Torino Porta Nuova 22:05",
                opzioni: [
                    OpzioneVista(titolo: "Prima della partenza", sotto: "30 minuti prima, con binario e ritardo", acceso: true),
                    OpzioneVista(titolo: "Quando sta arrivando a Torino", sotto: "Per chi ti aspetta o per prepararti a scendere", acceso: true),
                    OpzioneVista(titolo: "Quando devo uscire", sotto: "8 minuti a piedi, ritardo incluso", acceso: false),
                    OpzioneVista(titolo: "Cambio di binario", sotto: "Appena cambia, con una vibrazione", acceso: true),
                    OpzioneVista(titolo: "Ritardo che cresce", sotto: "Ogni 5 minuti in più", acceso: true),
                    OpzioneVista(titolo: "Se la coincidenza è a rischio", sotto: "Solo nei viaggi con cambio", acceso: false),
                    OpzioneVista(titolo: "Sveglia prima di scendere", sotto: "5 minuti prima di Torino P. Nuova, anche se dormi", acceso: true),
                    OpzioneVista(titolo: "Live Activity durante il viaggio", sotto: "Ritardo e fermate su schermata di blocco e Dynamic Island", acceso: true),
                    OpzioneVista(titolo: t(.opzFinestrino), sotto: t(.opzFinestrinoSotto), acceso: false),
                ],
                anticipo: .constant(10),
                biglietto: BigliettoVista(scelte: Biglietto.shared.scelte(sigla: "FR"), scelta: 1, regola: Biglietto.shared.regola(t: .base, partenzaMs: 1_777_909_200_000) ?? "")
            )
        }
    }

    func testInViaggio() {
        dentro("iOS-InViaggio", t(.inViaggio)) {
            ContenutoInViaggio(
                v: StatoViaggio(
                    treno: "Frecciarossa 9518 · per Torino P. Nuova", titolo: "Scendi tra 4 fermate", arrivo: "Arrivo previsto 22:11 · binario 17",
                    prossima: "Bologna Centrale", prossimaPrevista: "19:55", prossimaProgrammata: "19:49", ritardo: 6, soppresso: false, concluso: false,
                    scendi: "Torino Porta Nuova",
                    fermate: [
                        FermataViaggio(ora: "19:14", nome: "Firenze S.M.N.", tipo: .passata), FermataViaggio(ora: "19:55", nome: "Bologna Centrale", tipo: .prossima),
                        FermataViaggio(ora: "21:01", nome: "Milano Centrale", tipo: .dopo), FermataViaggio(ora: "22:11", nome: "Torino Porta Nuova", tipo: .tua),
                    ],
                    notificaTitolo: "", notificaTesto: ""
                ),
                stima: TestoStima(titolo: "Stima dalla posizione: +7′", sotto: "Il dato ufficiale è di 3 minuti fa"), stimaAccesa: .constant(true), sveglia: .constant(true)
            )
        }
    }

    // MARK: - Partenze, tabellone

    func testPartenze() {
        scheda("iOS-Partenze", .partenze, t(.schedaPartenze)) {
            ContenutoPartenze(
                da: "Roma Ostiense", a: "Roma Tiburtina", aggiornato: "Tempo reale · 17:28",
                prossima: CorsaPartenza(
                    chiave: "1", ora: "17:42", treno: "Regionale 3274", destinazione: "Fara Sabina", binario: "9", binarioPrima: nil, ritardo: self.k(3),
                    storico: false, soppresso: false, parteAlle: "parte 17:45", ultimo: false, preferito: true, binarioSolito: nil
                ),
                altre: [
                    CorsaPartenza(chiave: "2", ora: "17:57", treno: "Regionale 3276", destinazione: "Orte", binario: "9", binarioPrima: nil, ritardo: self.k(-2), storico: false, soppresso: false, parteAlle: nil, ultimo: false, preferito: false, binarioSolito: nil),
                    CorsaPartenza(chiave: "3", ora: "18:12", treno: "Regionale 3278", destinazione: "Fara Sabina", binario: "7", binarioPrima: "9", ritardo: self.k(12), storico: false, soppresso: false, parteAlle: nil, ultimo: false, preferito: false, binarioSolito: nil),
                    CorsaPartenza(chiave: "4", ora: "18:27", treno: "Regionale 3280", destinazione: "Orte", binario: nil, binarioPrima: nil, ritardo: nil, storico: false, soppresso: true, parteAlle: nil, ultimo: true, preferito: false, binarioSolito: nil),
                ]
            )
        }
    }

    func testStazione() {
        dentro("iOS-Stazione", "Roma Termini") {
            ContenutoStazione(aggiornato: "Tempo reale · 17:28", tipo: .constant(.partenze), filtro: .constant(.tutti), righe: [
                RigaStazione(chiave: "1", ora: "17:40", luogo: "Torino Porta Nuova", treno: "Frecciarossa 9518", binario: "12", statoBinario: .confermato, binarioPrima: nil, ritardo: self.k(5), storico: false, soppresso: false, nota: nil, tipo: .frecce),
                RigaStazione(chiave: "2", ora: "17:45", luogo: "Napoli Centrale", treno: "Italo 9943", binario: "7", statoBinario: .cambiato, binarioPrima: "9", ritardo: self.k(0), storico: false, soppresso: false, nota: nil, tipo: .italo),
                RigaStazione(chiave: "3", ora: "17:51", luogo: "Civitavecchia", treno: "Regionale 12278", binario: "28", statoBinario: .previsto, binarioPrima: nil, ritardo: nil, storico: false, soppresso: true, nota: "Soppresso", tipo: .regionali),
            ])
        }
    }

    // MARK: - Per te

    func testPerTe() {
        scheda("iOS-PerTe", .perTe, t(.schedaPerTe)) {
            ContenutoPerTe(
                stazioni: [VocePerTe(chiave: "stazione:1", titolo: "Roma Ostiense", sotto: "A piedi 8 min"), VocePerTe(chiave: "stazione:2", titolo: "Roma Tiburtina", sotto: nil)],
                tratte: [VocePerTe(chiave: "tratta:1", titolo: "Ostiense → Tiburtina", sotto: "Dopo le 13 si gira da sola")],
                viaggio: [
                    VocePerTe(chiave: "preferiti", titolo: "Treni preferiti", sotto: "4 di 6 · si aggiornano da soli"),
                    VocePerTe(chiave: "seguito", titolo: "Treni seguiti e promemoria", sotto: "1 treno seguito · prima del treno, quando uscire"),
                    VocePerTe(chiave: "mattino", titolo: "Riepilogo del mattino", sotto: "Ogni giorno feriale alle 7:30"),
                    VocePerTe(chiave: "puntualita", titolo: "Puntualità delle tratte", sotto: "Ultimi 30 giorni"),
                    VocePerTe(chiave: "mese", titolo: "Il tuo dicembre in treno", sotto: "Dicembre: 38 viaggi, 142 minuti persi in ritardi"),
                    VocePerTe(chiave: "impostazioni", titolo: "Impostazioni", sotto: "Sincronizzazione, abbonamento, aspetto, avvisi"),
                ]
            ) { EmptyView() }
        }
    }

    func testPreferiti() {
        dentro("iOS-Preferiti", t(.treniPreferiti)) {
            ContenutoPreferiti(aggiornato: "4 di 6 · si aggiornano da soli · ultimo controllo 7:30", treni: [
                SchedaPreferito(numero: 3210, ora: "6:58", treno: "Regionale 3210", tratta: "Roma Ostiense → Roma Tiburtina", binario: "5", statoBinario: .confermato, binarioPrima: nil, stato: .partito, ritardo: 0, sotto: "alle 7:00", nota: nil, partitoAlle: "7:00"),
                SchedaPreferito(numero: 3212, ora: "7:42", treno: "Regionale 3212", tratta: "Roma Ostiense → Roma Tiburtina", binario: "7", statoBinario: .cambiato, binarioPrima: "5", stato: .ritardo, ritardo: 3, sotto: "parte 7:45", nota: nil, partitoAlle: nil),
                SchedaPreferito(numero: 2180, ora: "17:30", treno: "Regionale 2180", tratta: "Roma Tiburtina → Roma Ostiense", binario: "13", statoBinario: .previsto, binarioPrima: nil, stato: .soppresso, ritardo: 0, sotto: nil, nota: nil, partitoAlle: nil),
                SchedaPreferito(numero: 2190, ora: "19:12", treno: "Regionale 2190", tratta: "Roma Tiburtina → Roma Ostiense", binario: "13", statoBinario: .previsto, binarioPrima: nil, stato: .nonCircola, ritardo: 0, sotto: "oggi", nota: nil, partitoAlle: nil),
            ])
        }
    }

    func testRiepilogo() {
        dentro("iOS-Riepilogo", t(.ilTuoMattino)) {
            ContenutoMattino(
                testata: TestataMattino(ora: "7:52", saluto: "Buongiorno", sottotitolo: "Martedì 1 dicembre · andata: Ostiense → Tiburtina"),
                meteo: MeteoVista(titolo: "Roma Ostiense 9°, pioggia dalle 8:30", sotto: "Porta l'ombrello.", pioggia: true),
                uscita: UscitaVista(
                    etichetta: "Esci tra", minuti: "15 min", sotto: "alle 8:07 · 8 min a piedi, ritardo incluso", treno: "Regionale 3214 delle 8:12", binario: "7",
                    binarioPrima: "5", statoBinario: .cambiato, ritardo: self.k(3), storico: false, nota: "parte 8:15"
                ),
                seLoPerdi: SeLoPerdiVista(
                    ora: "8:27", testo: "Regionale 3216 · esci alle 8:19", binario: "5", statoBinario: .confermato, ritardo: self.k(0), storico: false,
                    treno: "Regionale 3216", esci: "esci alle 8:19"
                ),
                avvisi: [
                    AvvisoMattino(titolo: "FL1: rallentamenti tra Ostiense e Trastevere", testo: "Guasto agli impianti, ritardi fino a 15 minuti", sciopero: false),
                    AvvisoMattino(titolo: "Sciopero giovedì 3 e venerdì 4 dicembre", testo: "Dalle 21 di giovedì alle 21 di venerdì", sciopero: true),
                ],
                indennizzo: IndennizzoVista(percentuale: "25%", testo: "Il Frecciarossa 9518 di ieri è arrivato con 68 minuti di ritardo", link: "")
            )
        }
    }

    func testOrariSalvati() {
        dentro("iOS-OrariSalvati", t(.orariSalvati)) {
            ContenutoOrariSalvati(voci: [
                VoceOrario(id: "1", nome: "Torino da mamma", cosa: "Roma Termini → Torino P. Nuova · 4 soluzioni dalle 17:40", quando: "Oggi, salvato alle 17:28", testo: ""),
                VoceOrario(id: "2", nome: "Bologna lunedì", cosa: "Milano Centrale → Bologna C. · 6 soluzioni dalle 7:05", quando: "Lunedì 7 dicembre, salvato ieri alle 21:10", testo: ""),
                VoceOrario(id: "3", nome: "Tabellone Termini", cosa: "Roma Termini · partenze dalle 17:30", quando: "Oggi, salvato alle 17:31", testo: ""),
            ])
        }
    }

    func testPuntualita() {
        dentro("iOS-Puntualita", t(.puntualitaTitolo)) {
            ContenutoPuntualita(
                voci: ["Casa → Lavoro", "Ritorno", "Palestra"], scelta: .constant(0),
                riassunto: RiassuntoPuntualita(
                    titolo: "Ultimi 30 giorni · Roma Ostiense → Roma Tiburtina", percentuale: 90, media: 3,
                    fasce: [("0′", "9 giorni", 0.3), ("1–5′", "17 giorni", 0.57), ("6–15′", "1 giorno", 0.03), ("16–30′", "3 giorni", 0.1), ("oltre 30′", "0 giorni", 0)]
                        .map { FasciaRitardo(etichetta: $0.0, valore: $0.1, quota: Float($0.2)) },
                    grafico: [1, 0, 2, 0, 0, 22, 1, 0, 1, 7, 0, 0, 0, 1, 30, 0, 2, 0, 1, 2, 0, 0, 1, 18, 0, 1, 0, 0, 2, 1].enumerated()
                        .map { GiornoGrafico(posto: Int32($0.offset), ritardo: Int32($0.element), soppresso: false) }
                ),
                migliore: FasciaPuntuale(titolo: "Fascia migliore", ore: "8:10–8:30", dettaglio: "+2′ di media · Reg 3216 29/30"),
                peggiore: FasciaPuntuale(titolo: "Fascia peggiore", ore: "7:40–8:00", dettaglio: "+7′ di media · Reg 3218 21/30"),
                treni: [
                    RigaTrenoPuntuale(ora: "7:42", treno: "Regionale 3212", inOrario: "26/30", media: 3),
                    RigaTrenoPuntuale(ora: "7:57", treno: "Regionale 3218", inOrario: "21/30", media: 11),
                ],
                registra: .constant(true), binario: .constant(true), onCancella: nil
            )
        }
    }

    // MARK: - Abbonamento e soldi

    private var abbonamento: Abbonamento {
        Abbonamento(
            id: "1", tipo: "ANNUALE", da: Stazione(codice: "S08406", nome: "ROMA OSTIENSE"), a: Stazione(codice: "S08217", nome: "ROMA TIBURTINA"),
            inizioMs: 1_765_100_000_000, scadenzaMs: 1_796_600_000_000, prezzoCentesimi: k(25_000), veloce: false, pagatoMs: nil
        )
    }

    func testAbbonamento() {
        dentro("iOS-Abbonamento", t(.abbonamentoTitolo)) {
            ContenutoAbbonamento(
                p: PaginaAbbonamento(
                    abbonamento: self.abbonamento, tipo: "Annuale regionale", stato: "Scade tra 6 giorni", giorni: 6, validoFino: "Valido fino a lunedì 7 dicembre 2026",
                    notaPromemoria: "Avviso attivo da lunedì 30 novembre: lo vedi ogni mattina nel riepilogo fino alla scadenza.",
                    notaTratta: "Pianifica propone già Roma Ostiense e Roma Tiburtina", statoBonus: "Probabilmente ti spetta il 10% · dall'8 dicembre", bonusBuono: true,
                    statoSpese: "2026: 47,50 € di detrazione"
                ),
                anticipo: .constant(7), partiDaTratta: .constant(true), soloValidi: .constant(false)
            )
        }
    }

    func testBonus() {
        dentro("iOS-Bonus", t(.funzioneBonus)) {
            ContenutoBonus(
                p: PaginaBonus(
                    etichetta: "Annuale · Ostiense ↔ Tiburtina", titolo: "Probabilmente ti spetta il 10%", righe: ["Circa 25 € sui 250 € che hai pagato", "Puoi chiederlo da martedì 8 dicembre, entro 12 mesi"],
                    percentuale: "11,4%", suViaggi: "446 su 3.912 treni della tratta controllati da Mio Treno",
                    mesi: zip("DGFMAMGLASON", [9, 11, 18, 13, 9, 10, 12, 15, 8, 14, 11, 15]).map { MeseIndennizzo(iniziale: String($0.0), nome: String($0.0), percentuale: Int32($0.1), oltreSoglia: $0.1 >= 10) },
                    massimo: 20, spetta: true, conDati: true, ricorda: "Ricordamelo l'8 dicembre", chiedibileDaMs: 0
                ),
                ricorda: .constant(true)
            )
        }
    }

    func testSpese730() {
        dentro("iOS-Spese730", t(.funzioneSpese)) {
            ContenutoSpese(
                anni: [2026, 2025], anno: .constant(2026),
                p: PaginaSpese(anno: 2026, etichetta: "Spese 2026 · nel 730 del 2027", detrazione: "47,50 €", sotto: "Con il rinnovo arrivi a 274 €: conta fino a 250 €", voci: [
                    VoceSpesa(nome: "Settimanale Metrebus Roma", nota: "Dal 12 marzo", avviso: false, prezzo: "24 €"),
                    VoceSpesa(nome: "Annuale regionale Ostiense ↔ Tiburtina", nota: "Dal 7 dicembre · prezzo da aggiungere", avviso: true, prezzo: nil),
                ]),
                ricorda: .constant(true)
            )
        }
    }

    func testMese() {
        dentro("iOS-Mese", "Il tuo novembre") {
            ContenutoMese(p: PaginaMese(
                titolo: "Il tuo novembre", sottotitolo: "Novembre 2026 · Roma Ostiense ↔ Roma Tiburtina",
                caselle: [
                    CasellaNumeri(valore: "38", nome: "viaggi", nota: "21 giorni feriali", colore: .testo), CasellaNumeri(valore: "31", nome: "in orario", nota: "82% · entro 15 minuti", colore: .buono),
                    CasellaNumeri(valore: "142′", nome: "persi in ritardi", nota: "3,7 minuti a viaggio", colore: .avviso), CasellaNumeri(valore: "~50 kg", nome: "di CO₂ in meno", nota: "rispetto all'auto, stima", colore: .testo),
                ],
                settimane: [34, 21, 48, 31, 8].map(self.k), etichette: ["2–6", "9–13", "16–20", "23–27", "30"],
                treni: [
                    RigaRecord(titolo: "Il più affidabile", nome: "Regionale 3216 delle 8:27", valore: "29 su 30", colore: .buono),
                    RigaRecord(titolo: "Il meno affidabile", nome: "Regionale 3218 delle 7:57", valore: "+11 min", colore: .errore),
                ],
                ritardoPiuLungo: "Venerdì 27 novembre · Regionale 3218", minutiPiuLungo: "+23 min", idPiuLungo: "1", vuoto: false
            ))
        }
    }

    func testAnno() {
        dentro("iOS-Anno", "Il tuo 2026") {
            ContenutoAnno(p: PaginaAnno(
                titolo: "Il tuo 2026", sottotitolo: "Dal 1° gennaio al 30 novembre", viaggi: "409 viaggi", km: "≈ 7.400 km", paragone: "Più della distanza in volo tra Roma e New York",
                caselle: [
                    CasellaNumeri(valore: "81%", nome: "in orario", nota: "entro 15 minuti", colore: .buono), CasellaNumeri(valore: "21 ore", nome: "perse in ritardi", nota: "1.284 minuti, 3,1 a viaggio", colore: .avviso),
                    CasellaNumeri(valore: "~950 kg", nome: "di CO₂ in meno", nota: "rispetto all'auto, stima", colore: .testo), CasellaNumeri(valore: "6", nome: "soppressi", nota: "treni che non hai potuto prendere", colore: .testo),
                ],
                mesi: [97, 156, 121, 88, 103, 132, 142, 61, 128, 111, 142].map(self.k), iniziali: "GFMAMGLASON".map(String.init), notaMesi: "Il mese peggiore è stato febbraio: 156 minuti",
                record: [RigaRecord(titolo: "Il treno che hai preso di più", nome: "Regionale 3214 delle 8:12", valore: "163 volte", colore: .testo)], vuoto: false, anno: 2026, nota: t(.statNotaAnno)
            ))
        }
    }

    func testNotaSpese() {
        dentro("iOS-NotaSpese", t(.funzioneNotaSpese)) {
            ContenutoLavoro(
                p: PaginaLavoro(
                    mese: "Novembre 2026", etichetta: "Novembre 2026 · 4 viaggi", totale: "204,70 €", daCompletare: 1, stato: "1 prezzo da completare",
                    voci: [
                        VoceLavoro(id: "1", data: "Giovedì 12 novembre", tratta: "Roma Termini → Milano Centrale", treno: "Frecciarossa 9524 · 7:10", prezzo: "89,90 €"),
                        VoceLavoro(id: "2", data: "Venerdì 13 novembre", tratta: "Milano Centrale → Roma Termini", treno: "Frecciarossa 9545 · 18:00", prezzo: "79,90 €"),
                        VoceLavoro(id: "3", data: "Martedì 24 novembre", tratta: "Napoli Centrale → Roma Termini", treno: "Intercity 704 · 17:50", prezzo: nil),
                    ],
                    altri: [], viaggi: []
                ),
                file: [URL(fileURLWithPath: "/tmp/viaggi.csv")]
            )
        }
    }

    // MARK: - Funzioni

    func testLavori() {
        dentro("iOS-Lavori", t(.lavoriSchermata)) {
            ContenutoLavori(
                p: PaginaLavori(sotto: "Avvisi ai viaggiatori di RFI · Lazio · controllati alle 18:30", schede: [
                    AvvisoLavori(etichetta: "Tocca un tuo treno", tocca: true, titolo: "Lunedì 21 dicembre", testo: "Roma Tiburtina: lavori ai binari, i treni FL1 cambiano binario e alcuni partono qualche minuto prima.", nota: "Nomina Roma Tiburtina: controlla il tuo treno.", link: ""),
                    AvvisoLavori(etichetta: "Nel fine settimana", tocca: false, titolo: "Sabato 12 dicembre", testo: "Tra Roma Ostiense e Roma Tiburtina alcuni treni FL1 sono sostituiti da bus.", nota: "Non tocca le tue stazioni.", link: ""),
                ]),
                giorni: .constant(3)
            )
        }
    }

    func testSveglia() {
        dentro("iOS-Sveglia", t(.svegliaTitolo)) {
            ContenutoSveglia(
                p: PaginaSveglia(ora: "6:45", giorni: "Nei giorni feriali", treno: "Per il Regionale 3214 delle 8:12", massimo: 30, notaMassimo: "Al massimo 30 minuti prima: mai prima delle 6:15.", prossimi: [
                    GiornoSveglia(giorno: "Mercoledì 2 dicembre", nota: "Nessun problema sulla linea", ora: "6:45"),
                    GiornoSveglia(giorno: "Giovedì 3 dicembre", nota: "Lo sciopero inizia alle 21: il mattino non cambia", ora: "6:45"),
                ]),
                accesa: .constant(true), ora: .constant(Date()), massimo: .constant(30)
            )
        }
    }

    func testCambioOrario() {
        dentro("iOS-CambioOrario", t(.cambioSchermata)) {
            ContenutoCambio(p: PaginaCambio(da: "Da domenica 13 dicembre", titolo: "Cambiano 2 dei tuoi treni", sotto: "Controllato sul nuovo orario oggi alle 18:30", righe: [
                RigaCambio(etichetta: "Casa → Lavoro", treno: "Regionale 3214 delle 8:12", esito: .uguale, testo: "Stesso orario, stesso numero. La sveglia resta alle 6:45."),
                RigaCambio(etichetta: "Casa → Lavoro", treno: "Regionale 3218 delle 7:57", esito: .cambia, testo: "Diventa Regionale 3210 e parte alle 7:54."),
                RigaCambio(etichetta: "Lavoro → Casa", treno: "Regionale 3274 delle 17:42", esito: .cambia, testo: "Parte alle 17:39 invece che alle 17:42."),
            ], pulsante: true, notaPulsante: nil))
        }
    }

    func testAccessibilita() {
        dentro("iOS-Accessibilita", t(.accessibilitaTitolo)) {
            ContenutoAccessibilita(
                sotto: "Stato degli ascensori da RFI, controllato alle 18:30",
                stazioni: [StazioneAccessibile(nome: "Ostiense", guasto: KotlinBoolean(bool: true)), StazioneAccessibile(nome: "Tiburtina", guasto: KotlinBoolean(bool: false)), StazioneAccessibile(nome: "Termini", guasto: KotlinBoolean(bool: false))],
                scelta: .constant(0), avvisi: [AvvisoAscensore(titolo: "Ascensore per i binari 7 e 8 fermo", testo: "Riparazione prevista entro giovedì 10 dicembre.")],
                righe: [
                    RigaAccesso(nome: "Percorso senza gradini", valore: "sì", stato: .si), RigaAccesso(nome: "Percorso con ascensore", valore: "in parte fermo", stato: .inParte),
                    RigaAccesso(nome: "Percorso tattile dall'ingresso", valore: "sì", stato: .si), RigaAccesso(nome: "Marciapiede alto 55 cm", valore: "sì", stato: .si),
                ],
                messaggio: nil, ricorda: .constant(true)
            )
        }
    }

    func testVistaSemplice() {
        Fotografo.foto("iOS-VistaSemplice", caso: self) {
            ContenutoSemplice(v: VistaSempliceDati(
                titolo: "Per tornare a casa", tratta: "Da Roma Tiburtina a Roma Ostiense", ora: "17:42", binario: "Binario 9", stato: "È in orario", tono: .ok,
                consiglio: "Esci tra 10 minuti: arrivi con calma.", altroViaggio: "Voglio andare al lavoro", messaggio: "Sto arrivando"
            ))
        }
    }

    // MARK: - Impostazioni

    func testImpostazioni() {
        dentro("iOS-Impostazioni", t(.schedaImpostazioni), grande: true) {
            ContenutoImpostazioni(
                attive: 10, totali: 19, sincro: (t(.sincroIcloudAccesa), "Tra i tuoi dispositivi Apple"), ritorno: .constant(true), meteo: .constant(true),
                abbonamento: ("Roma Ostiense ↔ Roma Tiburtina · scade tra 6 giorni", true), aspetto: .constant("sistema"), googleMaps: .constant(true),
                avvisi: .constant(true), silenzio: .constant(true)
            )
        }
    }

    func testFunzioni() {
        dentro("iOS-Funzioni", "") { VistaFunzioni(percorso: .constant([])).environmentObject(Ambiente.condiviso) }
    }

    func testInformazioni() {
        dentro("iOS-Informazioni", t(.informazioni)) { VistaInformazioni(percorso: .constant([])).environmentObject(Ambiente.condiviso) }
    }

    func testFonti() {
        dentro("iOS-Fonti", t(.fontiDati)) { ContenutoFonti(fonti: Fonti.shared.elenco(dataOrario: "20/12/2026")) }
    }

    func testPrivacy() {
        dentro("iOS-Privacy", t(.privacyDati)) { VistaPrivacy(percorso: .constant([])).environmentObject(Ambiente.condiviso) }
    }

    func testPrimoAvvio() {
        Fotografo.foto("iOS-PrimoAvvio", caso: self) { VistaPrimoAvvio().environmentObject(Ambiente.condiviso) }
    }

    func testSiri() {
        dentro("iOS-Siri", t(.siriTitolo)) { VistaSiri() }
    }

    // MARK: - Ritardi

    func testPianoB() {
        dentro("iOS-PianoB", t(.pianoTitolo)) {
            ContenutoPianoB(
                p: PaginaPianoB(
                    titolo: "Regionale 3214 soppresso", sotto: "Partenza delle 8:12 · giovedì 10 dicembre", soppresso: true, verso: "Per arrivare a Roma Tiburtina",
                    opzioni: [
                        OpzionePianoB(chiave: "1", orari: "8:27 → 8:44", sulPrevisto: "+15 min sul previsto", mezzo: "Regionale 3216 · binario 5 · in orario", valido: "Vale il tuo abbonamento", vale: true, ritardo: self.k(0), inCitta: false),
                        OpzionePianoB(chiave: "3", orari: "8:15 → 8:33", sulPrevisto: "+4 min sul previsto", mezzo: "Metro B da Piramide · 4 min a piedi", valido: "Serve un biglietto ATAC", vale: false, ritardo: nil, inCitta: true),
                        OpzionePianoB(chiave: "2", orari: "8:42 → 8:59", sulPrevisto: "+30 min sul previsto", mezzo: "Regionale 3220 · binario 5 · in orario", valido: "Vale il tuo abbonamento", vale: true, ritardo: self.k(0), inCitta: false),
                    ],
                    messaggio: "", nota: nil, diritti: []
                ),
                scelta: "1", segui: "Segui il Regionale 3216"
            )
        }
    }

    /// Un Frecciarossa soppresso: le alternative sono solo di Trenitalia, e si passa dal personale.
    func testPianoBPrenotato() {
        dentro("iOS-PianoB-Freccia", t(.pianoTitolo)) {
            ContenutoPianoB(
                p: PaginaPianoB(
                    titolo: "Frecciarossa 9535 soppresso", sotto: "Partenza delle 16:05 · martedì 29 dicembre", soppresso: true, verso: "Per arrivare a Napoli Centrale",
                    opzioni: [
                        OpzionePianoB(chiave: "1", orari: "16:25 → 17:38", sulPrevisto: "+20 min sul previsto", mezzo: "Frecciarossa 9425 · binario 7 · in orario", valido: nil, vale: true, ritardo: self.k(0), inCitta: false),
                        OpzionePianoB(chiave: "2", orari: "16:26 → 18:31", sulPrevisto: "+1h 13m sul previsto", mezzo: "Intercity 591 · binario 11 · in orario", valido: nil, vale: true, ritardo: self.k(0), inCitta: false),
                    ],
                    messaggio: "", nota: nil, diritti: [t(.dirittoRimborso), t(.dirittoAltroTreno), t(.dirittoChi)]
                ),
                scelta: "1", segui: "Segui il Frecciarossa 9425"
            )
        }
    }

    func testIndennizzo() {
        dentro("iOS-Indennizzo", t(.indennizzoTitolo)) {
            ContenutoIndennizzo(p: PaginaIndennizzo(
                treno: TrenoInRitardo(
                    quando: "Ieri, lunedì 30 novembre", treno: "Frecciarossa 9518", tratta: "Roma Termini → Torino Porta Nuova", previsto: "22:05", arrivato: "23:13", ritardo: "+68′"
                ),
                titolo: "Ti spetta il 25% del biglietto", condizione: "se il tuo viaggio finiva a Torino Porta Nuova.",
                fasce: [
                    FasciaIndennizzo(minuti: "30–59 min", testo: "Bonus del 25%, solo sulle Frecce, offerto da Trenitalia", tua: false),
                    FasciaIndennizzo(minuti: "60–119 min", testo: "25% del biglietto · il tuo caso", tua: true),
                    FasciaIndennizzo(minuti: "da 120 min", testo: "50% del biglietto", tua: false),
                ],
                pulsante: "Chiedilo a Trenitalia", link: "", promemoria: ""
            ))
        }
    }

    func testRiepilogoRitardo() {
        dentro("iOS-RiepilogoRitardo", t(.ritardoTitolo)) {
            ContenutoRiepilogoRitardo(r: RiepilogoRitardo(
                treno: "Regionale 3218", giorno: "Venerdì 27 novembre 2026", partenza: "Roma Ostiense 7:57", previsto: "Roma Tiburtina 8:14", reale: "8:37",
                ritardo: "+23 min", soppresso: false, fonte: "Fonte: ViaggiaTreno, rilevato alle 8:37 a Roma Tiburtina. Non è un documento ufficiale.", testo: ""
            ))
        }
    }

    // MARK: - Sincronizzazione

    func testSincronizzazione() {
        dentro("iOS-Sincronizzazione", t(.sezSincro)) { ContenutoSincronizzazione(icloud: .constant(true), quando: t(.sincroMinutiFa, "2")) }
    }

    func testAllinea() {
        dentro("iOS-Allinea", t(.allineaTitolo)) {
            ContenutoAllinea(modo: .constant(.mostra), codice: "MT1:" + String(repeating: "0123456789ABCDEF", count: 6), contiene: SchedaCopie.shared.contieneCodice(byte: 2150)) { EmptyView() }
        }
    }

    func testCopie() {
        let giorni = [("Martedì 1 dicembre", 8), ("Lunedì 30 novembre", 8), ("Domenica 29 novembre", 8), ("Sabato 28 novembre", 7), ("Venerdì 27 novembre", 7), ("Giovedì 26 novembre", 7)]
        dentro("iOS-Copie", t(.copieTitolo)) {
            ContenutoCopie(
                righe: [
                    RigaCopia(id: "0", nome: "Oggi, mercoledì 2 dicembre", nota: "alle 7:00 · 6 tratte, 9 preferiti"),
                    RigaCopia(id: "p", nome: "Prima dell'importazione da codice", nota: "martedì 1 dicembre, 21:14 · 6 tratte, 8 preferiti"),
                ] + giorni.map { RigaCopia(id: $0.0, nome: $0.0, nota: "alle 7:00 · 5 tratte, \($0.1) preferiti") },
                scelta: "Martedì 1 dicembre"
            )
        }
    }

    // MARK: - Agenda e altre ferrovie

    func testAgenda() {
        dentro("iOS-Agenda", t(.agendaTitolo)) {
            ContenutoAgenda(gruppi: [
                GruppoAgenda(
                    giorno: "Venerdì 4 dicembre", scioperoTitolo: "Sciopero dalle 21 di giovedì alle 21 di venerdì",
                    scioperoTesto: "Le fasce 6–9 e 18–21 valgono per i regionali: per il FR 9530 conta l'elenco dei treni garantiti. Te lo ricordo giovedì alle 18.",
                    viaggi: [RigaAgenda(id: "1", parte: "8:10", arriva: "9:46", treno: "FR 9530", tratta: "Roma Termini → Firenze S.M.N.", promemoria: "Promemoria 1 ora prima", minuti: 60, numeroOggi: nil)]
                ),
                GruppoAgenda(
                    giorno: "Domenica 6 dicembre", scioperoTitolo: nil, scioperoTesto: nil,
                    viaggi: [RigaAgenda(id: "2", parte: "18:15", arriva: "19:51", treno: "FR 9545", tratta: "Firenze S.M.N. → Roma Termini", promemoria: "Promemoria 30 minuti prima", minuti: 30, numeroOggi: nil)]
                ),
            ])
        }
    }

    func testRegionali() {
        let corse = [("17:31", "18:08"), ("17:41", "18:18"), ("17:51", "18:28"), ("18:01", "18:38"), ("18:11", "18:48"), ("18:21", "18:58"), ("18:31", "19:08")]
        dentro("iOS-Regionali", "Roma–Lido") {
            ContenutoRegionali(
                linee: Array(LineeRegionali.shared.TUTTE.prefix(5)), scelta: "lido",
                p: PaginaRegionale(
                    nome: "Roma–Lido", sotto: "Porta San Paolo → Cristoforo Colombo · Cotral", arrivaA: "arriva a Cristoforo Colombo alle", corse: corse.map { CorsaRegionale(parte: $0.0, arriva: $0.1) },
                    altre: true, primoUltimo: "Primo 5:20 · ultimo 23:30", daDove: "Da Porta San Paolo, oggi"
                )
            )
        }
    }

    func testEstero() {
        dentro("iOS-Estero", "Lugano") {
            ContenutoEstero(
                stazione: "Lugano", stazioni: SchedaEstero.shared.STAZIONI, fonte: "Dati FFS via transport.opendata.ch · 17:28",
                righe: [
                    RigaEstero(chiave: "1", ora: "17:32", luogo: "Milano Centrale", treno: "EuroCity 317 · arriva alle 18:45", binario: "3", binarioPrima: nil, ritardo: 4),
                    RigaEstero(chiave: "2", ora: "17:38", luogo: "Chiasso", treno: "S10", binario: "2", binarioPrima: "1", ritardo: 0),
                    RigaEstero(chiave: "3", ora: "17:45", luogo: "Zürich HB", treno: "InterCity 2", binario: "1", binarioPrima: nil, ritardo: 0),
                    RigaEstero(chiave: "4", ora: "17:59", luogo: "Bellinzona", treno: "RE80", binario: "2", binarioPrima: nil, ritardo: 2),
                ],
                francia: self.treniFrancesi, altriFrancia: true
            )
        }
    }

    private var treniFrancesi: [RigaFrancia] {
        func soluzione(_ da: String, _ a: String) -> Soluzione {
            Soluzione(origine: da, destinazione: a, partenzaMs: 0, arrivoMs: 0, partenza: "", arrivo: "", durata: "", tratte: [], prezzoCentesimi: nil, stato: "", prima: [], dopo: [], sosta: nil)
        }
        return [
            RigaFrancia(
                chiave: "1", treno: "Frecciarossa 9296", binario: nil, tragitto: "Milano Centrale 16:25 → Paris Gare de Lyon 23:33",
                nota: "Trenitalia France · prima fermata in Francia: Modane", avviso: nil, ritardo: k(7), soppresso: false, soluzione: soluzione("Milano Centrale", "Paris Gare de Lyon")
            ),
            RigaFrancia(
                chiave: "2", treno: "TER 86014", binario: "2", tragitto: "Ventimiglia 17:41 → Monaco Monte Carlo 18:07",
                nota: "Nice Ville 18:31 · Grasse 19:26", avviso: "Avviso SNCF: Bus entre Menton et Monaco après 21h", ritardo: k(0), soppresso: false,
                soluzione: soluzione("Ventimiglia", "Monaco Monte Carlo")
            ),
        ]
    }

    func testAndataRitorno() {
        scheda("iOS-AndataRitorno", .pianifica, t(.schedaPianifica)) {
            ContenutoPianifica(da: "Roma Termini", a: "Torino Porta Nuova", giorno: "Oggi", ora: "Adesso", tratte: self.tratte, ritorno: ("Domani", "18:00"))
        }
    }

    func testRisultatiRitorno() {
        dentro("iOS-RisultatiRitorno", "Torino → Roma") {
            ContenutoRisultati(aggiornato: "Tempo reale · 17:28", filtro: .constant(.tutti), ritorno: .constant(true), righe: [
                RigaRisultato(
                    chiave: "1", parte: "18:00", arriva: "22:20", treni: "Frecciarossa 9551", binario: "17", statoBinario: .previsto, binarioPrima: nil,
                    ritardo: self.k(3), storico: true, soppresso: false, durata: "4h 20m", cambi: "diretto", statoCambi: nil, nota: "26/30 in orario",
                    prezzo: "da 49 €", preferita: false, avviso: nil, prima: nil, dopo: nil
                ),
            ])
        }
    }

    private var strada: StradaUrbana {
        func riga(_ tipo: TipoTratto, _ modo: ModoUrbano, _ titolo: String, _ sotto: String, _ parte: String, _ arriva: String, _ colore: Int32? = nil) -> RigaUrbana {
            RigaUrbana(tipo: tipo, modo: modo, titolo: titolo, sotto: sotto, parte: parte, arriva: arriva, colore: colore.map { KotlinInt(int: $0) }, puntoDa: "", puntoA: "", barrata: nil, ritardo: nil, stato: nil, tono: .orario)
        }
        return StradaUrbana(
            prima: [
                riga(.piedi, .bus, "A piedi 7 min", "fino a Garbatella · 450 m", "8:18", "8:25"),
                riga(.mezzo, .metro, "Metro B verso Rebibbia", "da Garbatella a Termini · 5 fermate", "8:25", "8:34", 0x0570B5),
                riga(.piedi, .bus, "A piedi 4 min", "fino a Roma Termini · 230 m", "8:34", "8:38"),
            ],
            dopo: [
                riga(.mezzo, .metro, "Metro M2 verso Abbiategrasso", "da Centrale FS a P.ta Genova FS · 8 fermate", "12:12", "12:25", 0x73FF01),
                riga(.mezzo, .bus, "Bus 47 verso Bisceglie", "da P.ta Genova FS a Via Vigevano · 2 fermate", "12:28", "12:31"),
            ],
            brevePrima: "Esci alle 8:18 · Metro B", breveDopo: "Poi Metro M2 + Bus 47 · sei lì alle 12:31", nota: "Orari previsti di metro e bus, senza ritardi"
        )
    }

    func testPortaRisultati() {
        dentro("iOS-PortaRisultati", "Via Ostiense → Via Vigevano") {
            ContenutoRisultati(aggiornato: "Tempo reale · 8:02", filtro: .constant(.tutti), righe: [
                RigaRisultato(
                    chiave: "1", parte: "8:18", arriva: "12:31", treni: "Frecciarossa 9618", binario: "4", statoBinario: .confermato, binarioPrima: nil,
                    ritardo: self.k(0), storico: false, soppresso: false, durata: "4h 13m", cambi: "diretto", statoCambi: nil, nota: nil,
                    prezzo: "da 49 €", preferita: false, avviso: nil, prima: "Esci alle 8:18 · Metro B", dopo: "Poi Metro M2 + Bus 47 · sei lì alle 12:31"
                ),
                RigaRisultato(
                    chiave: "2", parte: "8:36", arriva: "12:45", treni: "Italo 9974", binario: "9", statoBinario: .previsto, binarioPrima: nil,
                    ritardo: self.k(3), storico: true, soppresso: false, durata: "4h 09m", cambi: "diretto", statoCambi: nil, nota: nil,
                    prezzo: nil, preferita: false, avviso: nil, prima: "Esci alle 8:36 · Metro B", dopo: "Poi Metro M2 · sei lì alle 12:45"
                ),
            ])
        }
    }

    func testPortaViaggio() {
        dentro("iOS-PortaViaggio", t(.viaggioPorta)) {
            ContenutoViaggio(scheda: SchedaViaggio(
                titolo: "Via Ostiense 100, Roma → Via Vigevano 20, Milano", sottotitolo: "Oggi · 4h 13m · diretto",
                tratti: [
                    TrattoScheda(
                        treno: "Frecciarossa 9618", parte: "8:45", da: "Roma Termini", binarioDa: "4", statoBinarioDa: .confermato, binarioDaPrima: nil, arriva: "12:01",
                        a: "Milano Centrale", binarioA: "14", ritardo: self.k(0), storico: false, soppresso: false, nota: nil, cambio: nil, bici: false, inCitta: false
                    ),
                ],
                cambi: [], urbano: self.strada
            ))
        }
    }

    // Le quattro tavole nuove: l'itinerario in diretta, il bus in ritardo, le fermate vicine e una fermata.

    private var trenoDelle845: TrattoScheda {
        TrattoScheda(
            treno: "Frecciarossa 9618", parte: "8:45", da: "Roma Termini", binarioDa: nil, statoBinarioDa: .confermato, binarioDaPrima: nil, arriva: "12:01",
            a: "Milano Centrale", binarioA: nil, ritardo: self.k(0), storico: false, soppresso: false, nota: nil, cambio: nil, bici: false, inCitta: false
        )
    }

    func testItinerarioInDiretta() {
        func riga(
            _ tipo: TipoTratto, _ modo: ModoUrbano, _ titolo: String, _ sotto: String, _ parte: String, _ arriva: String, colore: Int32? = nil, barrata: String? = nil,
            ritardo: String? = nil, stato: String? = nil
        ) -> RigaUrbana {
            RigaUrbana(
                tipo: tipo, modo: modo, titolo: titolo, sotto: sotto, parte: parte, arriva: arriva, colore: colore.map { KotlinInt(int: $0) }, puntoDa: "", puntoA: "",
                barrata: barrata, ritardo: ritardo, stato: stato, tono: ritardo == nil ? .orario : .ritardo
            )
        }
        let strada = StradaUrbana(
            prima: [
                riga(.piedi, .bus, "A piedi 4 min", "fino a Marmorata/Galvani · 200 m", "8:10", "8:14"),
                riga(
                    .mezzo, .bus, "Bus 23 verso Pincherle", "da Marmorata/Galvani a Ostiense-Piramide · 1 fermata", "8:16", "8:18", barrata: "8:15", ritardo: "+1′",
                    stato: "In diretta · passa fra 10 min"
                ),
                riga(.piedi, .bus, "A piedi 3 min", "fino a Piramide · 120 m", "8:18", "8:21"),
                riga(.mezzo, .metro, "Metro B1 verso Jonio", "da Piramide a Termini · 4 fermate", "8:22", "8:29", colore: 0x0570B5, stato: "Orario previsto"),
                riga(.piedi, .bus, "A piedi 4 min", "fino a Roma Termini · 190 m", "8:29", "8:33"),
            ],
            dopo: [], brevePrima: nil, breveDopo: nil, nota: "In diretta da Roma Mobilità. Degli altri mezzi si sa solo l'orario previsto"
        )
        dentro("iOS-ItinerarioDiretta", t(.viaggioPorta)) {
            ContenutoViaggio(scheda: SchedaViaggio(
                titolo: "Via Marmorata 60 → Milano Centrale", sottotitolo: "Oggi · 3h 51m · aggiornato alle 8:06", tratti: [self.trenoDelle845], cambi: [], urbano: strada
            ))
        }
        dentro("iOS-BusInRitardo", t(.viaggioPorta)) {
            ContenutoViaggio(
                scheda: SchedaViaggio(titolo: "Via Marmorata 60 → Milano Centrale", sottotitolo: "Oggi · aggiornato alle 8:08", tratti: [self.trenoDelle845], cambi: [], urbano: strada),
                rischio: RischioVista(
                    titolo: "Bus 23: 9 minuti di ritardo", testo: "Passa alle 8:24 invece delle 8:15. Se lo aspetti, a Roma Termini hai solo 3 min.",
                    sezione: "Per prendere il treno delle 8:45",
                    scelte: [
                        SceltaStrada(titolo: "A piedi 13 min + Metro B", sotto: "Esci alle 8:13 · A piedi 13 min fino a Piramide", arrivo: "A Roma Termini alle 8:38", margine: "7 min di margine", buona: true),
                        SceltaStrada(titolo: "Aspetta Bus 23", sotto: "Passa alle 8:24 · poi Metro B1 delle 8:31", arrivo: "A Roma Termini alle 8:42", margine: "3 min di margine", buona: false),
                    ],
                    pulsante: "Cambia strada", nota: "I minuti di margine contano anche la strada fino in stazione."
                )
            )
        }
    }

    private func mezzo(
        _ targa: String, _ verso: String, _ fra: String, poi: String? = nil, ora: String, _ stato: String, _ tono: TonoPassaggio, soppresso: Bool = false, metro: Bool = false
    ) -> RigaPassaggio {
        RigaPassaggio(
            targa: targa, modo: metro ? .metro : .bus, colore: metro ? KotlinInt(int: 0x0570B5) : nil, verso: verso, fra: fra, poi: poi, ora: ora, stato: stato, tono: tono,
            soppresso: soppresso, voce: "\(targa) \(verso)"
        )
    }

    private let notaDiretta = "Il puntino vuol dire in diretta, da Roma Mobilità. «Orario»: quel mezzo non dice dove si trova."

    func testFermateVicine() {
        func sezione(_ nome: String, _ sotto: String, _ righe: [RigaPassaggio], preferita: Bool = false) -> SezioneFermata {
            SezioneFermata(fermata: FermataSalvata(nome: nome, latitudine: 41.87, longitudine: 12.48), nome: nome, sotto: sotto, righe: righe, preferita: preferita)
        }
        scheda("iOS-Fermate", .partenze, t(.schedaPartenze)) {
            ContenutoFermate(
                pagina: PaginaFermate(
                    titolo: "Fermate vicino a te · aggiornato alle 8:12",
                    sezioni: [
                        sezione("Ostiense-Piramide", "Bus · 1 min a piedi", [
                            self.mezzo("780", "Partigiani", "2 min", poi: "poi 8:30 · 8:51", ora: "8:14", "In orario", .vivo),
                            self.mezzo("23", "Clodio", "3 min", poi: "poi 8:26 · 8:38", ora: "8:15", "+3′", .ritardo),
                            self.mezzo("715", "Teatro Marcello", "5 min", poi: "poi 8:35 · 8:57", ora: "8:17", "+5′", .ritardo),
                        ], preferita: true),
                        sezione("Piramide", "Metro · 1 min a piedi", [
                            self.mezzo("B1", "Jonio", "1 min", poi: "poi 8:22 · 8:31", ora: "8:13", "orario", .orario, metro: true),
                            self.mezzo("B", "Rebibbia", "6 min", poi: "poi 8:27 · 8:36", ora: "8:18", "orario", .orario, metro: true),
                        ]),
                        sezione("Campo Boario", "Bus · 2 min a piedi", [self.mezzo("83", "L.go Valsabbia", "11 min", poi: "poi 8:42", ora: "8:23", "orario", .orario)]),
                    ],
                    nota: self.notaDiretta, messaggio: nil, riprova: false
                ),
                bus: .constant(true)
            )
        }
        scheda("iOS-FermateSenzaPosizione", .partenze, t(.schedaPartenze)) { ContenutoFermate(pagina: nil, bus: .constant(true), manca: .daChiedere) }
    }

    func testUnaFermata() {
        dentro("iOS-Fermata", "Ostiense-Piramide") {
            ContenutoFermata(pagina: PaginaFermata(
                nome: "Ostiense-Piramide", sotto: "Bus · 1 min a piedi · aggiornato alle 8:12", linee: ["23", "96", "715", "716", "780"],
                righe: [
                    self.mezzo("780", "Partigiani", "2 min", ora: "8:14", "In orario", .vivo),
                    self.mezzo("23", "Clodio", "3 min", ora: "8:15", "+3′", .ritardo),
                    self.mezzo("715", "Teatro Marcello", "5 min", ora: "8:17", "+5′", .ritardo),
                    self.mezzo("716", "Ballarin", "6 min", ora: "8:18", "orario", .orario),
                    self.mezzo("715", "Tiberio Imperatore", "", ora: "8:24", "Soppressa", .orario, soppresso: true),
                    self.mezzo("96", "Partigiani", "14 min", ora: "8:26", "orario", .orario),
                ],
                nota: self.notaDiretta, messaggio: nil, riprova: false
            ))
        }
    }

    func testTiConviene() {
        let conto = ContoVista(
            tratta: "Roma Ostiense ↔ Orte", da: Stazione(codice: "S08415", nome: "Roma Ostiense"), a: Stazione(codice: "S08300", nome: "Orte"), veloce: false,
            biglietto: "5,20", mese: "82,00", viaggi: 34, notaViaggi: "Nel diario ce ne sono 34 negli ultimi 30 giorni. Andata e ritorno contano due.",
            titolo: "L'abbonamento ti conviene", testo: "34 biglietti da 5,20 € fanno 176,80 €; l'abbonamento costa 82,00 €. Risparmi 94,80 € al mese.",
            soglia: "L'abbonamento costa meno da 16 viaggi al mese in su.", conviene: true
        )
        dentro("iOS-TiConviene", t(.abbonamentoTitolo)) { Schermata { SchedaConto(conto: conto) { _, _, _ in } } }
    }

    func testDoveVadoInGiornata() {
        func meta(_ nome: String, _ sotto: String, _ torna: String, _ arrivi: String) -> RigaMeta {
            let treno = TrenoGita(nome: "", parteMs: 0, arrivaMs: 0)
            return RigaMeta(
                meta: Meta(stazione: Stazione(codice: nome, nome: nome), minuti: 0, andata: treno, ritorno: treno, peso: 0, metri: 0),
                nome: nome, sotto: sotto, ritorno: torna, arrivo: "arrivi " + arrivi, voce: nome
            )
        }
        let pagina = PaginaGite(
            quante: "77 mete con treno diretto",
            gruppi: [
                GruppoMete(titolo: "Fino a 1h", mete: [
                    meta("Latina", "32 min · primo treno 7:06", "21:00", "21:34"), meta("Civitavecchia", "45 min · primo treno 7:12", "20:44", "21:48"),
                    meta("Santa Marinella", "55 min · primo treno 7:12", "20:51", "21:48"),
                ]),
                GruppoMete(titolo: "Fino a 1h 30m", mete: [
                    meta("Napoli Centrale", "1h 8m · primo treno 7:01", "20:20", "21:30"), meta("Terni", "1h 2m · primo treno 7:10", "19:17", "20:55"),
                    meta("Anzio", "1h 5m · primo treno 7:42", "20:12", "21:25"),
                ]),
            ],
            messaggio: nil, nota: nil, riprova: false, colonna: t(.gitaUltimoRitorno)
        )
        let giorni = ["Oggi", "Domani", "mar 29", "mer 30", "gio 31"].enumerated().map { SceltaPillola(valore: Int32($0.offset), nome: $0.element) }
        dentro("iOS-Giornata", t(.gitaTitolo)) {
            ContenutoGite(da: "Roma Termini", giorni: giorni, giorno: .constant(2), durata: .constant(90), entro: .constant(22), pagina: pagina)
        }
    }

    func testMetaStrada() {
        func posto(_ nome: String, _ io: String, _ altra: String, _ insieme: String) -> RigaMeta {
            let treno = TrenoGita(nome: "", parteMs: 0, arrivaMs: 0)
            return RigaMeta(
                meta: Meta(stazione: Stazione(codice: nome, nome: nome), minuti: 0, andata: treno, ritorno: treno, peso: 0, metri: 0),
                nome: nome, sotto: io + "\n" + altra, ritorno: insieme, arrivo: "insieme", voce: nome
            )
        }
        let pagina = PaginaGite(
            quante: "2 posti per incontrarvi",
            gruppi: [
                GruppoMete(titolo: "A metà strada", mete: [
                    posto("Firenze S. M. Novella", "Tu 1h 35m · parti alle 7:21", "Da Milano 1h 51m · parte alle 7:09", "10h 51m"),
                    posto("Bologna Centrale", "Tu 2h 3m · parti alle 7:00", "Da Milano 1h 5m · parte alle 7:59", "10h 29m"),
                ]),
            ],
            messaggio: nil, nota: t(.metaNota), riprova: false, colonna: "tempo insieme"
        )
        let giorni = ["Oggi", "Domani", "mar 29", "mer 30", "gio 31"].enumerated().map { SceltaPillola(valore: Int32($0.offset), nome: $0.element) }
        dentro("iOS-MetaStrada", t(.gitaTitolo)) {
            ContenutoGite(da: "Roma Termini", altra: "Milano Centrale", giorni: giorni, giorno: .constant(2), durata: .constant(180), entro: .constant(22), pagina: pagina)
        }
    }

    func testArrivoEntro() {
        func riga(_ chiave: String, _ parte: String, _ arriva: String, _ treni: String, _ c: Comodita, _ titolo: String, _ testo: String, _ ritardo: Int, _ storico: Bool) -> RigaRisultato {
            let r = RigaRisultato(
                chiave: chiave, parte: parte, arriva: arriva, treni: treni, binario: nil, statoBinario: .previsto, binarioPrima: nil,
                ritardo: self.k(ritardo), storico: storico, soppresso: false, durata: "30 min", cambi: "diretto", statoCambi: nil, nota: nil,
                prezzo: "da 4,60 €", preferita: false, avviso: nil, prima: nil, dopo: nil
            )
            r.entro = EtichettaEntro(comodita: c, titolo: titolo, testo: testo)
            return r
        }
        dentro("iOS-ArrivoEntro", "Pavia → Milano") {
            ContenutoRisultati(aggiornato: "Tempo reale · 21:28", filtro: .constant(.tutti), righe: [
                riga("1", "8:47", "9:25", "Regionale veloce 3020", .alLimite, t(.entroAlLimite), "di solito arriva alle 9:33", 8, true),
                riga("2", "8:26", "9:01", "Intercity 653", .ultimo, t(.entroUltimo), "arrivi 29 min prima", 3, true),
                riga("3", "8:06", "8:36", "Frecciarossa 9710", .prima, t(.entroQuelloPrima), "arrivi 54 min prima", 0, true),
            ])
        }
        Fotografo.foto("iOS-SceltaEntro", caso: self) {
            VStack(spacing: 12) {
                SceltaEntro(entro: .constant(true))
                ContenutoPianifica(da: "Pavia", a: "Milano Centrale", giorno: "Domani", ora: "Entro le 9:30", tratte: self.tratte)
            }
            .padding(.top, 60)
        }
    }

    func testConUnaTappa() {
        scheda("iOS-Tappa", .pianifica, t(.schedaPianifica)) {
            ContenutoPianifica(da: "Roma Termini", a: "Milano Centrale", giorno: "Domani", ora: "8:30", tratte: self.tratte, tappa: ("Bologna Centrale", 180))
        }
        dentro("iOS-RisultatiTappa", "Roma → Milano") {
            ContenutoRisultati(aggiornato: "Tempo reale · 17:28", filtro: .constant(.tutti), righe: [
                RigaRisultato(
                    chiave: "1", parte: "8:45", arriva: "15:01", treni: "Frecciarossa 9618 + Frecciarossa 9630", binario: "12", statoBinario: .previsto, binarioPrima: nil,
                    ritardo: self.k(3), storico: true, soppresso: false, durata: "6h 16m", cambi: t(.unaTappa), statoCambi: nil, nota: t(.tappaNota, "3h 3m", "Bologna"),
                    prezzo: "da 71,80 €", preferita: false, avviso: nil, prima: nil, dopo: nil
                ),
            ])
        }
    }

    func testTrenoDiSempre() {
        dentro("iOS-TrenoDiSempre", t(.treniPreferiti)) {
            ContenutoPreferiti(
                aggiornato: "2 di 6 · si aggiornano da soli · ultimo controllo 7:30",
                treni: [
                    SchedaPreferito(numero: 3214, ora: "8:12", treno: "Regionale 3214", tratta: "Roma Ostiense → Roma Tiburtina", binario: "7", statoBinario: .confermato, binarioPrima: nil, stato: .ritardo, ritardo: 3, sotto: "parte 8:15", nota: nil, partitoAlle: nil),
                ],
                sempre: SceltaSempre.companion.da(testo: nil).conTreno(numero: 3214, acceso: true),
                righeSempre: [
                    RigaSempre(numero: 3214, titolo: "8:12 · REG 3214", sotto: "Roma Ostiense → Roma Tiburtina", acceso: true),
                    RigaSempre(numero: 3274, titolo: "17:42 · REG 3274", sotto: "Roma Tiburtina → Roma Ostiense", acceso: false),
                ]
            )
        }
    }

    func testSuCheTreno() {
        dentro("iOS-SuCheTreno", t(.cercaTrenoNumero)) {
            ProvaCercaTreno(esito: EsitoSuCheTreno(titolo: t(.suCheTrenoQuesto), treni: [
                TrenoPossibile(numero: 2357, nome: "Regionale veloce 2357", verso: "per Milano Centrale", dove: "fra Pavia e Milano Rogoredo · prossima fermata 8:17", ritardo: self.k(3)),
                TrenoPossibile(numero: 10454, nome: "Regionale 10454", verso: "per Milano Greco Pirelli", dove: "fra Pavia e Milano Rogoredo · prossima fermata 8:26", ritardo: nil),
            ], messaggio: nil))
        }
    }

    func testBinarioSolitoELinea() {
        let solito = BinarioSolito(binario: "8", volte: 28, su: 30)
        scheda("iOS-BinarioSolito", .partenze, t(.schedaPartenze)) {
            ContenutoPartenze(
                da: "Roma Termini", a: "Orte", aggiornato: "Tempo reale · 17:28",
                prossima: CorsaPartenza(
                    chiave: "1", ora: "18:42", treno: "Regionale 3274", destinazione: "Orte", binario: nil, binarioPrima: nil, ritardo: self.k(3),
                    storico: true, soppresso: false, parteAlle: nil, ultimo: false, preferito: false, binarioSolito: solito
                ),
                altre: [
                    CorsaPartenza(chiave: "2", ora: "19:12", treno: "Regionale 3276", destinazione: "Orte", binario: nil, binarioPrima: nil, ritardo: self.k(2), storico: true, soppresso: false, parteAlle: nil, ultimo: false, preferito: false, binarioSolito: BinarioSolito(binario: "5", volte: 21, su: 30)),
                ],
                linea: StatoLinea(testo: "Sulla linea 4 treni su 7 con oltre 10 minuti di ritardo", livello: .inRitardo)
            )
        }
    }

    func testAvvisaChiTiAspetta() {
        dentro("iOS-AvvisaChiAspetta", t(.inViaggio)) {
            ContenutoInViaggio(
                v: StatoViaggio(
                    treno: "Regionale 3214 · per Orte", titolo: "Scendi tra 2 fermate", arrivo: "Arrivo previsto 18:52 · binario 2", prossima: "Settebagni", prossimaPrevista: "18:31",
                    prossimaProgrammata: "18:19", ritardo: 12, soppresso: false, concluso: false, scendi: "Orte",
                    fermate: [FermataViaggio(ora: "18:31", nome: "Settebagni", tipo: .prossima), FermataViaggio(ora: "18:52", nome: "Orte", tipo: .tua)],
                    notificaTitolo: "", notificaTesto: ""
                ),
                stima: TestoStima(titolo: "Stima dalla posizione: +12′", sotto: "Il dato ufficiale è di 1 minuto fa"), stimaAccesa: .constant(true), sveglia: .constant(true),
                messaggio: "Il mio treno (REG 3214) ha 12 min di ritardo: arrivo a Orte verso le 18:52."
            )
        }
    }
}

/// La ricerca del treno ha bisogno di un suo stato per la tastiera.
private struct ProvaCercaTreno: View {
    let esito: EsitoSuCheTreno
    @State private var testo = ""
    @FocusState private var attivo: Bool

    var body: some View { ContenutoCercaTreno(testo: $testo, attivo: $attivo, esito: esito) }
}
