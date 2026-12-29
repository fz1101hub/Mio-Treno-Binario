package it.miotreno.app

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
import androidx.compose.material3.Text
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import it.miotreno.app.ui.AzioniGita
import it.miotreno.app.ui.ContenutoGite
import it.miotreno.app.ui.ContenutoUltimo
import it.miotreno.app.ui.ScelteGita
import it.miotreno.app.ui.colori
import it.miotreno.core.stima.TrenoPossibile
import it.miotreno.core.stima.EsitoSuCheTreno
import it.miotreno.core.schermate.StatoLinea
import it.miotreno.core.schermate.LivelloLinea
import it.miotreno.core.schermate.EtichettaEntro
import it.miotreno.core.schermate.Comodita
import it.miotreno.core.puntualita.BinarioSolito
import it.miotreno.app.ui.SceltaEntro
import it.miotreno.app.ui.ContenutoCercaTreno
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.remember
import it.miotreno.core.gita.Meta
import it.miotreno.core.gita.TrenoGita
import it.miotreno.core.schermate.ContoVista
import it.miotreno.core.schermate.GruppoMete
import it.miotreno.core.schermate.PaginaGite
import it.miotreno.core.schermate.RigaMeta
import it.miotreno.core.schermate.SceltaPillola
import it.miotreno.core.schermate.UltimoVista
import it.miotreno.core.schermate.TonoPassaggio
import it.miotreno.core.schermate.SezioneFermata
import it.miotreno.core.schermate.SceltaStrada
import it.miotreno.core.schermate.RischioVista
import it.miotreno.core.schermate.RigaPassaggio
import it.miotreno.core.schermate.PaginaFermate
import it.miotreno.core.schermate.PaginaFermata
import it.miotreno.core.citta.FermataSalvata
import it.miotreno.app.ui.ContenutoFermate
import it.miotreno.app.ui.ContenutoFermata
import it.miotreno.app.ui.AzioniFermate
import it.miotreno.app.ui.AzioniFermata
import it.miotreno.app.ui.AzioniDettaglio
import it.miotreno.app.ui.AzioniPartenze
import it.miotreno.app.ui.ContenutoPreferenze
import it.miotreno.app.ui.StatoPreferito
import it.miotreno.app.ui.SchedaPreferito
import it.miotreno.app.ui.ContenutoPreferiti
import it.miotreno.app.ui.SezioneFrancia
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.preferenze.PreferenzeViaggio
import it.miotreno.app.ui.AvvisoVista
import it.miotreno.app.ui.ContenutoAvvisi
import it.miotreno.app.ui.GruppoAvvisi
import it.miotreno.app.ui.TipoAvviso
import it.miotreno.app.ui.AzioniTreno
import it.miotreno.app.ui.ContenutoTreno
import it.miotreno.app.ui.DatiTreno
import it.miotreno.app.ui.FermataTreno
import it.miotreno.app.ui.AzioniStazione
import it.miotreno.app.ui.ContenutoStazione
import it.miotreno.app.ui.RigaStazione
import it.miotreno.app.ui.TipoTreno
import it.miotreno.app.ui.ContenutoPerTe
import it.miotreno.app.ui.VocePerTe
import it.miotreno.app.ui.ContenutoDettaglio
import it.miotreno.app.ui.DatiDettaglio
import it.miotreno.app.ui.Servizio
import it.miotreno.app.ui.TappaDettaglio
import it.miotreno.app.ui.AzioniRisultati
import it.miotreno.app.ui.ContenutoRisultati
import it.miotreno.app.ui.FasciaCambio
import it.miotreno.app.ui.SchedaRisultato
import it.miotreno.app.ui.StatoBinario
import it.miotreno.app.ui.TrattoScheda
import it.miotreno.app.ui.AzioniViaggio
import it.miotreno.app.ui.ContenutoAvvisami
import it.miotreno.app.ui.AzioniLavoro
import it.miotreno.app.ui.AvvisoAscensore
import it.miotreno.app.ui.ContenutoAccessibilita
import it.miotreno.app.ui.RigaAccesso
import it.miotreno.app.ui.StazioneAccessibile
import it.miotreno.core.schermate.RigaFrancia
import it.miotreno.core.schermate.StatoAccesso
import it.miotreno.core.schermate.TonoSemplice
import it.miotreno.core.schermate.VistaSempliceDati
import it.miotreno.app.ui.ContenutoSemplice
import it.miotreno.app.ui.AzioniPianoB
import it.miotreno.app.ui.ContenutoIndennizzo
import it.miotreno.app.ui.AzioniAllinea
import it.miotreno.app.ui.ContenutoAllinea
import it.miotreno.app.ui.ContenutoCopie
import it.miotreno.app.ui.ContenutoPianoB
import it.miotreno.app.ui.AzioniAgenda
import it.miotreno.app.ui.ContenutoAgenda
import it.miotreno.app.ui.ContenutoEstero
import it.miotreno.app.ui.ContenutoRegionali
import it.miotreno.core.orario.LineeRegionali
import it.miotreno.core.schermate.CorsaRegionale
import it.miotreno.core.schermate.GruppoAgenda
import it.miotreno.core.schermate.PaginaRegionale
import it.miotreno.core.schermate.RigaAgenda
import it.miotreno.core.schermate.RigaEstero
import it.miotreno.core.schermate.SchedaEstero
import it.miotreno.app.ui.ContenutoSincronizzazione
import it.miotreno.core.schermate.RigaCopia
import it.miotreno.core.schermate.SchedaCopie
import it.miotreno.core.modello.Stazione
import it.miotreno.core.tratte.Tratta
import it.miotreno.core.preferenze.TipoPreferenza
import it.miotreno.core.schermate.PaginaPolso
import it.miotreno.core.schermate.OpzioniWidget
import it.miotreno.core.schermate.CorsaBreve
import it.miotreno.app.ui.ContenutoWidget
import it.miotreno.app.ui.ContenutoRiepilogoRitardo
import it.miotreno.core.schermate.FasciaIndennizzo
import it.miotreno.core.schermate.OpzionePianoB
import it.miotreno.core.schermate.RigaUrbana
import it.miotreno.core.schermate.StradaUrbana
import it.miotreno.core.citta.ModoUrbano
import it.miotreno.core.citta.TipoTratto
import it.miotreno.core.schermate.PaginaIndennizzo
import it.miotreno.core.schermate.PaginaPianoB
import it.miotreno.core.schermate.RiepilogoRitardo
import it.miotreno.core.schermate.TrenoInRitardo
import it.miotreno.app.ui.ContenutoPuntualita
import it.miotreno.core.puntualita.FasciaOraria
import it.miotreno.core.puntualita.GiornoTreno
import it.miotreno.core.puntualita.PuntualitaDellaTratta
import it.miotreno.core.puntualita.RigaPuntualita
import it.miotreno.core.puntualita.TrenoTratta
import it.miotreno.app.ui.ContenutoCambioOrario
import it.miotreno.app.ui.RigaCambio
import it.miotreno.core.cambio.EsitoCambio
import it.miotreno.app.ui.AvvisoLavori
import it.miotreno.app.ui.ContenutoLavori
import it.miotreno.app.ui.ContenutoViaggiLavoro
import it.miotreno.app.ui.VoceLavoro
import it.miotreno.app.ui.AzioniSveglia
import it.miotreno.app.ui.ContenutoSveglia
import it.miotreno.app.ui.GiornoSveglia
import it.miotreno.app.ui.ContenutoFonti
import it.miotreno.app.ui.ContenutoInformazioni
import it.miotreno.app.ui.ContenutoPrivacy
import it.miotreno.app.ui.AzioniAbbonamento
import it.miotreno.app.ui.ContenutoAbbonamento
import it.miotreno.app.ui.ContenutoBonus
import it.miotreno.app.ui.ContenutoSpese730
import it.miotreno.app.ui.VoceSpesa
import it.miotreno.core.abbonamento.Abbonamento
import it.miotreno.core.abbonamento.EsitoPeriodo
import it.miotreno.core.abbonamento.MeseBonus
import it.miotreno.core.abbonamento.TipoAbbonamento
import it.miotreno.app.ui.Casella
import it.miotreno.app.ui.Colore
import it.miotreno.app.ui.ContenutoAnno
import it.miotreno.app.ui.ContenutoAssistente
import it.miotreno.app.ui.ContenutoMese
import it.miotreno.app.ui.RigaRecord
import it.miotreno.app.ui.ContenutoPrimoAvvio
import it.miotreno.app.ui.AzioniImpostazioni
import it.miotreno.app.ui.ContenutoFunzioni
import it.miotreno.app.ui.ContenutoImpostazioni
import it.miotreno.app.ui.StatoImpostazioni
import it.miotreno.app.ui.VoceFunzione
import it.miotreno.app.ui.VoceImpostazione
import it.miotreno.app.ChiaroScuro
import it.miotreno.core.funzioni.Funzione
import it.miotreno.app.ui.AzioniOrariSalvati
import it.miotreno.app.ui.ContenutoOrariSalvati
import it.miotreno.app.ui.VoceOrarioSalvato
import it.miotreno.app.ui.AvvisoMattino
import it.miotreno.app.ui.AzioniMattino
import it.miotreno.app.ui.ContenutoMattino
import it.miotreno.app.ui.IndennizzoVista
import it.miotreno.app.ui.MeteoVista
import it.miotreno.app.ui.SeLoPerdiVista
import it.miotreno.app.ui.UscitaVista
import it.miotreno.app.ui.ColonnaEstremo
import it.miotreno.app.ui.ContenutoPrimoUltimo
import it.miotreno.app.ui.SchedaEstremo
import it.miotreno.app.ui.AzioniInViaggio
import it.miotreno.app.ui.ContenutoFinestrino
import it.miotreno.app.ui.ContenutoInViaggio
import it.miotreno.core.linee.Uscita
import it.miotreno.core.schermate.AdessoFinestrino
import it.miotreno.core.schermate.BigliettoVista
import it.miotreno.core.schermate.ConsiglioPosto
import it.miotreno.core.tratte.Biglietto
import it.miotreno.core.tratte.Tariffa
import it.miotreno.core.seguito.FermataViaggio
import it.miotreno.core.seguito.StatoViaggio
import it.miotreno.core.seguito.TipoFermataViaggio
import it.miotreno.app.ui.OpzioneVista
import it.miotreno.app.ui.CambioViaggio
import it.miotreno.app.ui.ContenutoViaggio
import it.miotreno.core.risultati.FiltroSoluzioni
import it.miotreno.core.risultati.StatoCoincidenza
import it.miotreno.app.ui.AzioniPianifica
import it.miotreno.app.ui.ContenutoPartenze
import it.miotreno.app.ui.CorsaPartenza
import it.miotreno.app.ui.BarraSezioni
import it.miotreno.app.ui.ContenutoPianifica
import it.miotreno.app.ui.Icone
import it.miotreno.app.ui.RigaTrattaBreve
import it.miotreno.app.ui.TemaMioTreno
import it.miotreno.app.ui.VoceSezione
import it.miotreno.core.sempre.RigaSempre
import it.miotreno.core.sempre.SceltaSempre
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Disegna le schermate con i dati di esempio delle tavole M3, alla stessa misura (390×844 dp, 3x),
 * per confrontarle una accanto all'altra. La CI pubblica le immagini sul ramo ci-risultati.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w390dp-h844dp-xxhdpi", application = Application::class)
class SchermateTest {
    @get:Rule
    val compose = createComposeRule()

    @Before
    fun lingua() {
        Testi.lingua = Lingua.IT
    }

    private fun foto(nome: String, sezione: Int?, contenuto: @Composable () -> Unit) {
        compose.setContent {
            TemaMioTreno {
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxWidth().weight(1f)) { contenuto() }
                    if (sezione != null) {
                        BarraSezioni(
                            voci = listOf(
                                VoceSezione(Testi.t(Chiave.SCHEDA_PIANIFICA), Icone.Cerca),
                                VoceSezione(Testi.t(Chiave.SCHEDA_PARTENZE), Icone.Treno),
                                VoceSezione(Testi.t(Chiave.SCHEDA_PER_TE), Icone.Persona),
                            ),
                            scelta = sezione,
                            onScegli = {},
                        )
                    }
                }
            }
        }
        compose.onRoot().captureRoboImage((System.getProperty("user.dir") ?: ".") + "/build/schermate/$nome.png")
    }

    @Test
    fun pianifica() = foto("M3-Pianifica", 0) {
        ContenutoPianifica(
            da = "Roma Termini",
            a = "Torino Porta Nuova",
            data = "Oggi",
            ora = "Adesso",
            tratte = listOf(
                RigaTrattaBreve("1", "Roma → Torino", "Prossimo 17:40 · bin. 12", 5, preferita = true),
                RigaTrattaBreve("2", "Milano → Bologna", "Prossimo 17:55 · bin. 16", 0),
            ),
            avvisiNuovi = true,
            azioni = AzioniPianifica(),
        )
    }

    @Test
    fun partenze() = foto("M3-Partenze", 1) {
        ContenutoPartenze(
            da = "Roma Termini",
            a = "Torino Porta Nuova",
            aggiornato = "Dati in tempo reale · aggiornati alle 17:28",
            prossima = CorsaPartenza("p", "17:40", "Frecciarossa 9518", "Torino Porta Nuova", "12", ritardo = 5, parteAlle = "parte 17:45"),
            altre = listOf(
                CorsaPartenza("1", "18:20", "IC 597", "Torino P. Nuova", "9", binarioPrima = "7", ritardo = -2, preferito = true),
                CorsaPartenza("2", "19:05", "FR 9522", "Torino P. Nuova", "14", ritardo = 2, storico = true, preferito = true),
                CorsaPartenza("3", "19:50", "FR 9526", "Torino P. Nuova", "10", ritardo = 4, storico = true, ultimo = true, preferito = true),
            ),
            caricamento = false,
            errore = false,
            avvisiNuovi = true,
            azioni = AzioniPartenze(),
        )
    }

    @Test
    fun risultati() = foto("M3-Risultati", 0) {
        ContenutoRisultati(
            titolo = "Roma → Torino",
            sottotitolo = "Oggi · Solo andata",
            aggiornato = "Tempo reale · aggiornati alle 17:28",
            filtro = FiltroSoluzioni.TUTTI,
            schede = listOf(
                SchedaRisultato(
                    "1",
                    listOf(
                        TrattoScheda("Frecciarossa 9518", "17:40", "Roma Termini", "12", StatoBinario.CONFERMATO, null,
                            "22:05", "Torino Porta Nuova", "17", 5, false, false, "parte 17:45"),
                    ),
                    "4h 25m", "Diretto", null, null,
                ),
                SchedaRisultato(
                    "2",
                    listOf(
                        TrattoScheda("Frecciarossa 9542", "17:50", "Roma Termini", "11", StatoBinario.CONFERMATO, null,
                            "20:45", "Milano Centrale", "14", 12, false, false, "parte 18:02"),
                        TrattoScheda("Regionale veloce 2027", "21:05", "Milano Centrale", "6", StatoBinario.PREVISTO, null,
                            "22:58", "Torino Porta Nuova", "8", 3, true, false, "26/30 in orario",
                            FasciaCambio(StatoCoincidenza.RISCHIO, "Coincidenza a rischio a Milano Centrale",
                                "Arrivi alle 20:57: restano 8 min, ne servono 10", "Di solito riesce 25 volte su 30")),
                    ),
                    "5h 08m", "1 cambio a rischio", StatoCoincidenza.RISCHIO, null,
                ),
                SchedaRisultato(
                    "3",
                    listOf(
                        TrattoScheda("Intercity 597", "18:20", "Roma Termini", "9", StatoBinario.CAMBIATO, "7",
                            "21:15", "Pisa Centrale", "4", 0, false, false, "parte 18:20"),
                    ),
                    "7h 35m", "Diretto", null, null,
                ),
            ),
            caricamento = false,
            errore = false,
            avviso = null,
            nota = null,
            azioni = AzioniRisultati(),
        )
    }

    @Test
    fun viaggio() = foto("M3-Viaggio", null) {
        ContenutoViaggio(
            titolo = "Roma Termini → Torino P. Nuova",
            sottotitolo = "Oggi · 5h 08m · 1 cambio · CO₂ stimata ~21 kg a persona (auto ~107 kg)",
            tratti = listOf(
                TrattoScheda("Frecciarossa 9542", "17:50", "Roma Termini", "11", StatoBinario.CONFERMATO, null,
                    "20:45", "Milano Centrale", "14", 12, false, false, "parte 18:02"),
                TrattoScheda("Regionale veloce 2027", "21:05", "Milano Centrale", "6", StatoBinario.PREVISTO, null,
                    "22:58", "Torino Porta Nuova", "8", 3, true, false, "26/30 in orario", bici = true),
            ),
            cambi = listOf(
                CambioViaggio(
                    FasciaCambio(StatoCoincidenza.RISCHIO, "Coincidenza a rischio a Milano Centrale",
                        "Arrivi alle 20:57: restano 8 min, ne servono 10", "Di solito riesce 25 volte su 30"),
                    "Se la perdi: Regionale veloce 2029 alle 21:35",
                ),
            ),
            azioni = AzioniViaggio(),
        )
    }

    private val strada = StradaUrbana(
        prima = listOf(
            RigaUrbana(TipoTratto.PIEDI, ModoUrbano.BUS, "A piedi 7 min", "fino a Garbatella · 450 m", "8:18", "8:25", null, "", ""),
            RigaUrbana(TipoTratto.MEZZO, ModoUrbano.METRO, "Metro B verso Rebibbia", "da Garbatella a Termini · 5 fermate", "8:25", "8:34", 0x0570B5, "", ""),
            RigaUrbana(TipoTratto.PIEDI, ModoUrbano.BUS, "A piedi 4 min", "fino a Roma Termini · 230 m", "8:34", "8:38", null, "", ""),
        ),
        dopo = listOf(
            RigaUrbana(TipoTratto.MEZZO, ModoUrbano.METRO, "Metro M2 verso Abbiategrasso", "da Centrale FS a P.ta Genova FS · 8 fermate", "12:12", "12:25", 0x73FF01, "", ""),
            RigaUrbana(TipoTratto.MEZZO, ModoUrbano.BUS, "Bus 47 verso Bisceglie", "da P.ta Genova FS a Via Vigevano · 2 fermate", "12:28", "12:31", null, "", ""),
        ),
        brevePrima = "Esci alle 8:18 · Metro B", breveDopo = "Poi Metro M2 + Bus 47 · sei lì alle 12:31", nota = "Orari previsti di metro e bus, senza ritardi",
    )
    private val trenoPorta = TrattoScheda(
        "Frecciarossa 9618", "8:45", "Roma Termini", "4", StatoBinario.CONFERMATO, null, "12:01", "Milano Centrale", "14", 0, false, false, "parte 8:45",
    )

    @Test
    fun portaRisultati() = foto("M3-PortaRisultati", 0) {
        ContenutoRisultati(
            titolo = "Via Ostiense 100 → Via Vigevano 20", sottotitolo = "Oggi · Solo andata", aggiornato = "Tempo reale · aggiornati alle 8:02",
            filtro = FiltroSoluzioni.TUTTI,
            schede = listOf(
                SchedaRisultato("1", listOf(trenoPorta), "4h 13m", "Diretto", null, "da 49 €", urbano = strada),
                SchedaRisultato("2", emptyList(), "20 min", "Diretto", null, null, urbano = strada.copy(breveDopo = null, dopo = emptyList())),
            ),
            caricamento = false, errore = false, avviso = null, nota = null, azioni = AzioniRisultati(),
        )
    }

    @Test
    fun portaViaggio() = foto("M3-PortaViaggio", null) {
        ContenutoViaggio(
            titolo = "Via Ostiense 100, Roma → Via Vigevano 20, Milano", sottotitolo = "Oggi · 4h 13m · diretto", tratti = listOf(trenoPorta), cambi = emptyList(),
            azioni = AzioniViaggio(), urbano = strada,
        )
    }

    // Le quattro tavole nuove: l'itinerario in diretta, il bus in ritardo, le fermate vicine e una fermata.

    private val stradaViva = StradaUrbana(
        prima = listOf(
            RigaUrbana(TipoTratto.PIEDI, ModoUrbano.BUS, "A piedi 4 min", "fino a Marmorata/Galvani · 200 m", "8:10", "8:14", null, "", ""),
            RigaUrbana(
                TipoTratto.MEZZO, ModoUrbano.BUS, "Bus 23 verso Pincherle", "da Marmorata/Galvani a Ostiense-Piramide · 1 fermata", "8:16", "8:18", null, "", "",
                "8:15", "+1′", "In diretta · passa fra 10 min", TonoPassaggio.RITARDO,
            ),
            RigaUrbana(TipoTratto.PIEDI, ModoUrbano.BUS, "A piedi 3 min", "fino a Piramide · 120 m", "8:18", "8:21", null, "", ""),
            RigaUrbana(
                TipoTratto.MEZZO, ModoUrbano.METRO, "Metro B1 verso Jonio", "da Piramide a Termini · 4 fermate", "8:22", "8:29", 0x0570B5, "", "",
                stato = "Orario previsto",
            ),
            RigaUrbana(TipoTratto.PIEDI, ModoUrbano.BUS, "A piedi 4 min", "fino a Roma Termini · 190 m", "8:29", "8:33", null, "", ""),
        ),
        dopo = emptyList(), brevePrima = null, breveDopo = null, nota = "In diretta da Roma Mobilità. Degli altri mezzi si sa solo l'orario previsto",
    )

    @Test
    fun itinerarioInDiretta() = foto("M3-ItinerarioDiretta", null) {
        ContenutoViaggio(
            titolo = "Via Marmorata 60 → Milano Centrale", sottotitolo = "Oggi · 3h 51m · aggiornato alle 8:06", tratti = listOf(trenoPorta), cambi = emptyList(),
            azioni = AzioniViaggio(), urbano = stradaViva,
        )
    }

    @Test
    fun busInRitardo() = foto("M3-BusInRitardo", null) {
        ContenutoViaggio(
            titolo = "Via Marmorata 60 → Milano Centrale", sottotitolo = "Oggi · aggiornato alle 8:08", tratti = listOf(trenoPorta), cambi = emptyList(),
            azioni = AzioniViaggio(), urbano = stradaViva,
            rischio = RischioVista(
                "Bus 23: 9 minuti di ritardo", "Passa alle 8:24 invece delle 8:15. Se lo aspetti, a Roma Termini hai solo 3 min.", "Per prendere il treno delle 8:45",
                listOf(
                    SceltaStrada("A piedi 13 min + Metro B", "Esci alle 8:13 · A piedi 13 min fino a Piramide", "A Roma Termini alle 8:38", "7 min di margine", true),
                    SceltaStrada("Aspetta Bus 23", "Passa alle 8:24 · poi Metro B1 delle 8:31", "A Roma Termini alle 8:42", "3 min di margine", false),
                ),
                "Cambia strada", "I minuti di margine contano anche la strada fino in stazione.",
            ),
        )
    }

    private fun mezzo(targa: String, verso: String, fra: String, poi: String?, ora: String, stato: String, tono: TonoPassaggio, soppresso: Boolean = false, colore: Int? = null) =
        RigaPassaggio(targa, if (colore == null) ModoUrbano.BUS else ModoUrbano.METRO, colore, verso, fra, poi, ora, stato, tono, soppresso, "$targa $verso")

    @Test
    fun fermateVicine() = foto("M3-Fermate", 1) {
        fun fermata(nome: String) = FermataSalvata(nome, 41.87, 12.48)
        ContenutoFermate(
            PaginaFermate(
                "Fermate vicino a te · aggiornato alle 8:12",
                listOf(
                    SezioneFermata(
                        fermata("Ostiense-Piramide"), "Ostiense-Piramide", "Bus · 1 min a piedi",
                        listOf(
                            mezzo("780", "Partigiani", "2 min", "poi 8:30 · 8:51", "8:14", "In orario", TonoPassaggio.VIVO),
                            mezzo("23", "Clodio", "3 min", "poi 8:26 · 8:38", "8:15", "+3′", TonoPassaggio.RITARDO),
                            mezzo("715", "Teatro Marcello", "5 min", "poi 8:35 · 8:57", "8:17", "+5′", TonoPassaggio.RITARDO),
                        ),
                        true,
                    ),
                    SezioneFermata(
                        fermata("Piramide"), "Piramide", "Metro · 1 min a piedi",
                        listOf(
                            mezzo("B1", "Jonio", "1 min", "poi 8:22 · 8:31", "8:13", "orario", TonoPassaggio.ORARIO, colore = 0x0570B5),
                            mezzo("B", "Rebibbia", "6 min", "poi 8:27 · 8:36", "8:18", "orario", TonoPassaggio.ORARIO, colore = 0x0570B5),
                        ),
                        false,
                    ),
                    SezioneFermata(
                        fermata("Campo Boario"), "Campo Boario", "Bus · 2 min a piedi",
                        listOf(mezzo("83", "L.go Valsabbia", "11 min", "poi 8:42", "8:23", "orario", TonoPassaggio.ORARIO)), false,
                    ),
                ),
                "Il puntino vuol dire in diretta, da Roma Mobilità. «Orario»: quel mezzo non dice dove si trova.", null,
            ),
            altrove = false, senzaPosizione = false, scioperi = 0, azioni = AzioniFermate(),
        )
    }

    @Test
    fun fermateSenzaPosizione() = foto("M3-FermateSenzaPosizione", 1) {
        ContenutoFermate(null, altrove = false, senzaPosizione = true, scioperi = 1, azioni = AzioniFermate())
    }

    @Test
    fun unaFermata() = foto("M3-Fermata", null) {
        ContenutoFermata(
            "Ostiense-Piramide",
            PaginaFermata(
                "Ostiense-Piramide", "Bus · 1 min a piedi · aggiornato alle 8:12", listOf("23", "96", "715", "716", "780"),
                listOf(
                    mezzo("780", "Partigiani", "2 min", null, "8:14", "In orario", TonoPassaggio.VIVO),
                    mezzo("23", "Clodio", "3 min", null, "8:15", "+3′", TonoPassaggio.RITARDO),
                    mezzo("715", "Teatro Marcello", "5 min", null, "8:17", "+5′", TonoPassaggio.RITARDO),
                    mezzo("716", "Ballarin", "6 min", null, "8:18", "orario", TonoPassaggio.ORARIO),
                    mezzo("715", "Tiberio Imperatore", "", null, "8:24", "Soppressa", TonoPassaggio.ORARIO, soppresso = true),
                    mezzo("96", "Partigiani", "14 min", null, "8:26", "orario", TonoPassaggio.ORARIO),
                    mezzo("23", "Clodio", "9:26", null, "9:26", "orario", TonoPassaggio.ORARIO),
                ),
                "Il puntino vuol dire in diretta, da Roma Mobilità. «Orario»: quel mezzo non dice dove si trova.", null,
            ),
            linea = null, preferita = true, azioni = AzioniFermata(),
        )
    }

    @Test
    fun avvisami() = foto("M3-Avvisami", null) {
        Box(Modifier.fillMaxSize().background(Color(0xFFF4F7F6))) {
            // Sotto il foglio: il dettaglio corsa, velato (come nella tavola).
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.height(64.dp), contentAlignment = Alignment.CenterStart) {
                    Text("Dettaglio corsa", fontSize = 18.sp, fontWeight = FontWeight.Medium, color = Color(0xFF17241F))
                }
                Box(Modifier.height(28.dp).background(Color(0xFFFFF1E2), RoundedCornerShape(14.dp)).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                    Text("+5 min", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color(0xFF8F4F14))
                }
            }
            Box(Modifier.fillMaxSize().background(Color(0x7A10231B)))
            ContenutoAvvisami(
                titolo = "Segui il Frecciarossa 9518",
                sottotitolo = "Roma Termini 17:40 → Torino Porta Nuova 22:05",
                opzioni = listOf(
                    OpzioneVista("10 minuti prima della partenza", "Con il ritardo di quel momento", true),
                    OpzioneVista("Quando sta arrivando a Firenze", "Per chi aspetta qualcuno: scegli quanto prima", false),
                    OpzioneVista("Quando devo uscire", "Conto 15 min fino a Roma Termini, ritardo incluso", true),
                    OpzioneVista("Se cambia il binario", "Ti diciamo il nuovo e quello di prima", true),
                    OpzioneVista("Se il ritardo arriva a 5 minuti", "Con il nuovo orario di arrivo", true),
                    OpzioneVista("Se la coincidenza è a rischio", "Solo nei viaggi con cambio", false),
                    OpzioneVista("Sveglia prima di scendere", "5 minuti prima di Torino P. Nuova, anche se dormi", true),
                    OpzioneVista("In evidenza durante il viaggio", "Live Update con ritardo e prossima fermata, anche nella barra di stato", true),
                    OpzioneVista("I posti più belli", "Un avviso poco prima, con il lato da cui guardare", false),
                ),
                anticipo = 10,
                biglietto = BigliettoVista(
                    Biglietto.scelte("FR"), 1, Biglietto.regola(Tariffa.BASE, it.miotreno.core.tempo.OraRoma.aEpoch(2026, 12, 1, 17, 40)).orEmpty(),
                ),
                onCambia = { _, _ -> },
                onAnticipo = {},
                onAnteprima = {},
                onFatto = {},
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }

    @Test
    fun inViaggio() = foto("M3-InViaggio", null) {
        ContenutoInViaggio(
            v = StatoViaggio(
                treno = "Frecciarossa 9518 · per Torino P. Nuova",
                titolo = "Scendi tra 4 fermate",
                arrivo = "Arrivo previsto 22:11 · binario 17",
                prossima = "Bologna Centrale",
                prossimaPrevista = "19:55",
                prossimaProgrammata = "19:49",
                ritardo = 6,
                soppresso = false,
                concluso = false,
                scendi = "Torino Porta Nuova",
                fermate = listOf(
                    FermataViaggio("19:10", "Firenze S. M. Novella", TipoFermataViaggio.PASSATA),
                    FermataViaggio("19:49", "Bologna Centrale", TipoFermataViaggio.PROSSIMA),
                    FermataViaggio("20:55", "Milano Centrale", TipoFermataViaggio.DOPO),
                    FermataViaggio("21:52", "Torino Porta Susa", TipoFermataViaggio.DOPO),
                    FermataViaggio("22:05", "Torino Porta Nuova", TipoFermataViaggio.TUA),
                ),
                notificaTitolo = "FR 9518 · +6 min · scendi tra 4 fermate",
                notificaTesto = "Prossima: Bologna C. 19:55 · arrivo 22:11, bin. 17",
            ),
            stimaAccesa = true,
            stimaTitolo = "Stima dalla tua posizione: circa +8 min",
            stimaSotto = "Arrivo ~22:13. È una stima: vale il dato ufficiale. La posizione resta sul telefono.",
            sveglia = true,
            azioni = AzioniInViaggio(),
        )
    }

    @Test
    fun dalFinestrino() = foto("M3-Finestrino", null) { ContenutoFinestrino(CampioniFinestrino.pagina, onIndietro = {}) }

    private fun viaggioRegionale(titolo: String, concluso: Boolean) = StatoViaggio(
        treno = "Regionale 7513 · per Foligno", titolo = titolo, arrivo = "Arrivo previsto 13:02", prossima = if (concluso) null else "Tuoro sul Trasimeno", prossimaPrevista = "11:47",
        prossimaProgrammata = "11:47", ritardo = 0, soppresso = false, concluso = concluso, scendi = "Foligno",
        fermate = if (concluso) emptyList() else listOf(FermataViaggio("11:47", "Tuoro sul Trasimeno", TipoFermataViaggio.PROSSIMA), FermataViaggio("13:02", "Foligno", TipoFermataViaggio.TUA)),
        notificaTitolo = "REG 7513 · in orario", notificaTesto = "Prossima: Tuoro 11:47 · arrivo 13:02",
    )

    @Test
    fun inViaggioFuori() = foto("M3-InViaggioFuori", null) {
        ContenutoInViaggio(
            v = viaggioRegionale("Scendi tra 9 fermate", false), stimaAccesa = false, stimaTitolo = Testi.t(Chiave.STIMA_TITOLO), stimaSotto = Testi.t(Chiave.STIMA_SPENTA_SOTTO), sveglia = true,
            azioni = AzioniInViaggio(), fuori = AdessoFinestrino("Fra 3 min a destra: Lago Trasimeno", "Prossima galleria fra 14 min"),
        )
    }

    @Test
    fun dovEraLUscita() = foto("M3-Uscita", null) {
        ContenutoInViaggio(
            v = viaggioRegionale("Arrivato a Foligno", true), stimaAccesa = false, stimaTitolo = Testi.t(Chiave.STIMA_TITOLO), stimaSotto = Testi.t(Chiave.STIMA_SPENTA_SOTTO), sveglia = false,
            azioni = AzioniInViaggio(), chiediUscita = "Foligno", uscitaSegnata = Uscita.TESTA, finito = true,
        )
    }

    @Test
    fun stessoTreno() = foto("M3-StessoTreno", null) {
        ContenutoGite(
            ScelteGita(
                "Roma Termini", listOf("Oggi", "Domani", "gio 31", "ven 1", "sab 2").mapIndexed { i, n -> SceltaPillola(i, n) }, 2, 180, 22, "Orvieto",
                it.miotreno.core.schermate.SchedaGite.STESSO_TRENO, "Firenze S. M. Novella",
            ),
            null, AzioniGita(), CampioniFinestrino.stessoTreno,
        )
    }

    @Test
    fun italiaInTreno() {
        val italia = CampioniFinestrino.italia() ?: return
        foto("M3-Italia", null) {
            ContenutoAnno(
                titolo = "Il tuo 2026 in treno", sottotitolo = "Dal 1° gennaio al 29 dicembre", viaggi = "5 viaggi", km = "1.402 km", paragone = "Più della distanza in volo tra Roma e Parigi",
                caselle = emptyList(), mesi = emptyList(), notaMesi = null, record = emptyList(), vuoto = false, condivisa = false, onCondividi = {}, onIndietro = {}, italia = italia,
                nota = Testi.t(Chiave.STAT_NOTA_ANNO_VERI),
            )
        }
    }

    @Test
    fun avvisaChiTiAspetta() = foto("M3-AvvisaChiAspetta", null) {
        ContenutoInViaggio(
            v = StatoViaggio(
                treno = "Frecciarossa 9518 · per Torino P. Nuova",
                titolo = "Scendi tra 4 fermate",
                arrivo = "Arrivo previsto 22:11 · binario 17",
                prossima = "Bologna Centrale",
                prossimaPrevista = "19:55",
                prossimaProgrammata = "19:49",
                ritardo = 6,
                soppresso = false,
                concluso = false,
                scendi = "Torino Porta Nuova",
                fermate = listOf(
                    FermataViaggio("19:10", "Firenze S. M. Novella", TipoFermataViaggio.PASSATA),
                    FermataViaggio("19:49", "Bologna Centrale", TipoFermataViaggio.PROSSIMA),
                    FermataViaggio("20:55", "Milano Centrale", TipoFermataViaggio.DOPO),
                    FermataViaggio("21:52", "Torino Porta Susa", TipoFermataViaggio.DOPO),
                    FermataViaggio("22:05", "Torino Porta Nuova", TipoFermataViaggio.TUA),
                ),
                notificaTitolo = "FR 9518 · +6 min · scendi tra 4 fermate",
                notificaTesto = "Prossima: Bologna C. 19:55 · arrivo 22:11, bin. 17",
            ),
            stimaAccesa = true,
            stimaTitolo = "Stima dalla tua posizione: circa +8 min",
            stimaSotto = "Arrivo ~22:13. È una stima: vale il dato ufficiale. La posizione resta sul telefono.",
            sveglia = true,
            azioni = AzioniInViaggio(), avvisa = true,
        )
    }

    @Test
    fun primoUltimo() = foto("M3-PrimoUltimo", null) {
        ContenutoPrimoUltimo(
            verso = 1,
            tratta = "Roma Tiburtina → Roma Ostiense",
            giorni = listOf("Oggi", "Domani", "Sabato", "Domenica"),
            giorno = 0,
            schede = listOf(
                SchedaEstremo("Ultimo treno di stasera", "23:42", "Regionale 2299", "13", "Penultimo 23:12", ColonnaEstremo.DI_SOLITO, 2, "ultimo mese"),
                SchedaEstremo("Primo treno di domani", "5:38", "Regionale 2201", "11", "Secondo 6:08", ColonnaEstremo.DI_SOLITO, 0, "ultimo mese"),
            ),
            caricamento = false,
            errore = null,
            onVerso = {},
            onGiorno = {},
            onIndietro = {},
        )
    }

    @Test
    fun mattino() = foto("M3-Riepilogo", null) {
        ContenutoMattino(
            ora = "07:52",
            saluto = "Buongiorno",
            sottotitolo = "Martedì 1 dicembre · andata: Casa → Lavoro",
            meteo = MeteoVista("Roma Ostiense 9°, pioggia dalle 8:30", "Porta l'ombrello.", pioggia = true),
            uscita = UscitaVista(
                "Esci tra", "15 min", "alle 8:07 · 8 min a piedi, ritardo incluso", "Regionale 3214 delle 8:12",
                "7", "5", StatoBinario.CAMBIATO, 3, false, "parte 8:15",
            ),
            seLoPerdi = SeLoPerdiVista("8:27", "Regionale 3216 · esci alle 8:19", "5", StatoBinario.CONFERMATO, 0, false),
            avvisi = listOf(
                AvvisoMattino("FL1: rallentamenti tra Ostiense e Trastevere", "Guasto agli impianti, ritardi fino a 15 minuti", sciopero = false),
                AvvisoMattino(
                    "Sciopero nazionale giovedì 3 e venerdì 4 dicembre",
                    "Dalle 21 di giovedì alle 21 di venerdì · regionali garantiti 6–9 e 18–21", sciopero = true,
                ),
            ),
            indennizzo = IndennizzoVista("25%", "Il Frecciarossa 9518 di ieri è arrivato con 68 minuti di ritardo", ""),
            caricamento = false,
            azioni = AzioniMattino(),
        )
    }

    @Test
    fun orariSalvati() = foto("M3-OrariSalvati", null) {
        ContenutoOrariSalvati(
            voci = listOf(
                VoceOrarioSalvato("1", "Torino da mamma", "Roma Termini → Torino P. Nuova · 4 soluzioni dalle 17:40", "Oggi, salvato alle 17:28"),
                VoceOrarioSalvato("2", "Bologna lunedì", "Milano Centrale → Bologna C. · 6 soluzioni dalle 7:05", "Lunedì 7 dicembre, salvato ieri alle 21:10"),
                VoceOrarioSalvato("3", "Tabellone Termini", "Roma Termini · partenze dalle 17:30", "Oggi, salvato alle 17:31"),
                VoceOrarioSalvato("4", "FR 9518", "Frecciarossa 9518 · tutte le fermate", "Oggi, salvato alle 17:33"),
            ),
            azioni = AzioniOrariSalvati(),
        )
    }

    @Test
    fun impostazioni() = foto("M3-Impostazioni", null) {
        ContenutoImpostazioni(
            StatoImpostazioni(
                funzioniAttive = 10, funzioniTotali = 19, ritorno = true, meteo = true,
                viaggi = listOf(
                    VoceImpostazione("Abbonamento", "Roma Ostiense ↔ Roma Tiburtina · scade tra 6 giorni", coloreAvviso = true) {},
                    VoceImpostazione("Indennizzo dell'abbonamento", "Probabilmente ti spetta il 10% · dall'8 dicembre") {},
                    VoceImpostazione("Spese per il 730", "2026: 47,50 € di detrazione") {},
                    VoceImpostazione("Il tuo mese in treno", "Novembre: 38 viaggi, 142 minuti persi in ritardi") {},
                ),
                chiaroScuro = ChiaroScuro.SISTEMA, googleMaps = true, avvisi = true, silenzio = true,
                collegamenti = listOf(VoceImpostazione("Orologio", "Wear OS", onClick = null), VoceImpostazione("Widget", "2 sulla Home", onClick = null)),
                altro = listOf(
                    VoceImpostazione("Indennizzi e assistenza", "Ritardi da rimborsare, poi il sito di Trenitalia o Italo") {},
                    VoceImpostazione("Informazioni e contribuisci", "Codice aperto, segnalazioni, traduzioni, licenze") {},
                ),
            ),
            AzioniImpostazioni(),
        )
    }

    @Test
    fun funzioni() = foto("M3-Funzioni", null) {
        val qui = "SOLO SU QUESTO TELEFONO"
        val tutti = "SU TUTTI I TUOI DISPOSITIVI"
        fun v(f: Funzione, nome: String, nota: String, dove: String, accesa: Boolean, link: Boolean = false) =
            VoceFunzione(f, nome, nota, dove, dove == qui, accesa, true, link)
        ContenutoFunzioni(
            gruppi = listOf(
                "Ti avvisano da sole" to listOf(
                    v(Funzione.SVEGLIA, "Sveglia che segue il treno", "Anticipa la sveglia se il treno salta o c'è sciopero; non la posticipa mai. Usa le sveglie del telefono", qui, true),
                    v(Funzione.PIANO_B, "Piano B quando il treno salta", "Se il treno è soppresso o ha più di 30 minuti di ritardo, mostra subito le alternative", tutti, false, true),
                    v(Funzione.LAVORI, "Lavori e bus sostitutivi", "Avvisa giorni prima se i lavori di RFI toccano le tue tratte", tutti, true, true),
                ),
            ),
            conteggio = "10 attive su 19",
            sveglia = "6:45 nei giorni feriali · per il Regionale 3214",
            onCambia = { _, _ -> }, onVedi = {}, onSveglia = {}, onIndietro = {},
        )
    }

    @Test
    fun primoAvvio() = foto("M3-PrimoAvvio", null) {
        ContenutoPrimoAvvio(0, null, null, emptySet(), {}, {}, {}, {}, { _, _ -> }, {})
    }

    @Test
    fun primoAvvioCasa() = foto("M3-PrimoAvvio1", null) {
        ContenutoPrimoAvvio(1, "Roma Ostiense", "Roma Tiburtina", emptySet(), {}, {}, {}, {}, { _, _ -> }, {})
    }

    @Test
    fun primoAvvioFunzioni() = foto("M3-PrimoAvvio2", null) {
        ContenutoPrimoAvvio(2, null, null, emptySet(), {}, {}, {}, {}, { _, _ -> }, {})
    }

    @Test
    fun primoAvvioDati() = foto("M3-PrimoAvvio3", null) {
        ContenutoPrimoAvvio(3, null, null, emptySet(), {}, {}, {}, {}, { _, _ -> }, {})
    }

    @Test
    fun mese() = foto("M3-Mese", null) {
        ContenutoMese(
            titolo = "Il tuo novembre in treno",
            sottotitolo = "Novembre 2026 · Casa ↔ Lavoro",
            caselle = listOf(
                Casella("38", "viaggi", "21 giorni feriali", Colore.TESTO),
                Casella("31", "in orario", "82% · entro 15 minuti", Colore.BUONO),
                Casella("142′", "persi in ritardi", "3,7 minuti a viaggio", Colore.AVVISO),
                Casella("~50 kg", "di CO₂ in meno", "rispetto all'auto, stima", Colore.TESTO),
            ),
            settimane = listOf(34, 21, 48, 31, 8),
            etichette = listOf("2–6", "9–13", "16–20", "23–27", "30"),
            treni = listOf(
                RigaRecord("Il più affidabile", "Regionale 3216 delle 8:27", "29 volte su 30 in orario", Colore.BUONO),
                RigaRecord("Il meno affidabile", "Regionale 3218 delle 7:57", "+11 min di media", Colore.ERRORE),
            ),
            ritardo = "Venerdì 27 novembre · Regionale 3218" to "+23 min",
            vuoto = false,
            onIndietro = {},
        )
    }

    @Test
    fun anno() = foto("M3-Anno", null) {
        ContenutoAnno(
            titolo = "Il tuo 2026 in treno",
            sottotitolo = "Dal 1° gennaio al 30 novembre · il riepilogo completo arriva il 31 dicembre",
            viaggi = "409 viaggi", km = "≈ 7.400 km", paragone = "Più della distanza in volo tra Roma e New York",
            caselle = listOf(
                Casella("81%", "in orario", "entro 15 minuti", Colore.BUONO),
                Casella("21 ore", "perse in ritardi", "1.284 minuti, 3,1 a viaggio", Colore.AVVISO),
                Casella("~950 kg", "di CO₂ in meno", "rispetto all'auto, stima", Colore.TESTO),
                Casella("6", "scioperi", "4 senza effetti sui tuoi treni", Colore.TESTO),
            ),
            mesi = listOf(98, 156, 121, 87, 104, 133, 142, 61, 128, 112, 142),
            notaMesi = "Il mese peggiore è stato febbraio: 156 minuti",
            record = listOf(
                RigaRecord("Il treno che hai preso di più", "Regionale 3214 delle 8:12", "163 volte", Colore.TESTO),
                RigaRecord("Il più affidabile", "Regionale 3216 delle 8:27", "94% in orario", Colore.BUONO),
                RigaRecord("Il ritardo più lungo", "Frecciarossa 9545 · venerdì 13 marzo", "+58 min", Colore.ERRORE),
            ),
            vuoto = false, condivisa = false, onCondividi = {}, onIndietro = {},
        )
    }

    @Test
    fun abbonamento() = foto("M3-Abbonamento", null) {
        val inizio = it.miotreno.core.tempo.OraRoma.aEpoch(2025, 12, 8, 0, 0)
        val a = Abbonamento.nuovo(
            TipoAbbonamento.ANNUALE, it.miotreno.core.modello.Stazione("S08415", "Roma Ostiense"),
            it.miotreno.core.modello.Stazione("S08217", "Roma Tiburtina"), inizio, 25000,
        )
        ContenutoAbbonamento(
            a = a, adessoMs = it.miotreno.core.tempo.OraRoma.aEpoch(2026, 12, 1, 9, 0), anticipo = 7,
            notaPromemoria = "Avviso attivo da lunedì 30 novembre: lo vedi ogni mattina nel riepilogo fino alla scadenza.",
            partiDaTratta = true, soloValidi = true,
            statoBonus = "Probabilmente ti spetta il 10% · dall'8 dicembre", bonusBuono = true,
            statoSpese = "2026: 47,50 € di detrazione", azioni = AzioniAbbonamento(),
        )
    }

    private val contoDiProva = ContoVista(
        "Roma Ostiense ↔ Orte", Stazione("S08415", "Roma Ostiense"), Stazione("S08300", "Orte"), false, "5,20", "82,00", 34,
        "Nel diario ce ne sono 34 negli ultimi 30 giorni. Andata e ritorno contano due.", "L'abbonamento ti conviene",
        "34 biglietti da 5,20 € fanno 176,80 €; l'abbonamento costa 82,00 €. Risparmi 94,80 € al mese.", "L'abbonamento costa meno da 16 viaggi al mese in su.", true,
    )

    @Test
    fun tiConviene() = foto("M3-TiConviene", null) {
        ContenutoAbbonamento(
            a = null, adessoMs = 0L, anticipo = 0, notaPromemoria = null, partiDaTratta = false, soloValidi = false, statoBonus = null, bonusBuono = false, statoSpese = null,
            azioni = AzioniAbbonamento(), conto = contoDiProva,
        )
    }

    @Test
    fun ultimoPerCasa() = foto("M3-UltimoPerCasa", null) {
        Column(
            Modifier.fillMaxSize().background(colori.sfondo).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ContenutoUltimo(
                listOf("22:12"), UltimoVista(
                    "Prendi il 22:12: a casa alle 23:24", "Roma Termini → Roma Trastevere, poi Tram 8 delle 22:51",
                    "C'è anche il 23:12, ma dopo non ci sono più mezzi.",
                ), false, false, "Casa: Via Marmorata 60", {}, {},
            )
            ContenutoUltimo(listOf("22:12 → 22:31 · Regionale 21844", "23:12 → 23:31 · Regionale 21848"), null, false, false, null, {}, {})
        }
    }

    @Test
    fun doveVadoInGiornata() = foto("M3-Giornata", null) {
        val da = Stazione("S08409", "Roma Termini")
        fun meta(nome: String, sotto: String, torna: String, arrivi: String) = RigaMeta(
            Meta(Stazione(nome, nome), 0, TrenoGita("", 0L, 0L), TrenoGita("", 0L, 0L)),
            nome, sotto, torna, "arrivi $arrivi", nome,
        )
        ContenutoGite(
            ScelteGita(da.nomeBello, listOf("Oggi", "Domani", "mar 29", "mer 30", "gio 31").mapIndexed { i, n -> SceltaPillola(i, n) }, 2, 90, 22),
            PaginaGite(
                "77 mete con treno diretto",
                listOf(
                    GruppoMete("Fino a 1h", listOf(
                        meta("Latina", "32 min · primo treno 7:06", "21:00", "21:34"), meta("Civitavecchia", "45 min · primo treno 7:12", "20:44", "21:48"),
                        meta("Santa Marinella", "55 min · primo treno 7:12", "20:51", "21:48"),
                    )),
                    GruppoMete("Fino a 1h 30m", listOf(
                        meta("Napoli Centrale", "1h 8m · primo treno 7:01", "20:20", "21:30"), meta("Terni", "1h 2m · primo treno 7:10", "19:17", "20:55"),
                        meta("Anzio", "1h 5m · primo treno 7:42", "20:12", "21:25"),
                    )),
                ),
                null, null,
            ),
            AzioniGita(),
        )
    }

    @Test
    fun metaStrada() = foto("M3-MetaStrada", null) {
        fun posto(nome: String, io: String, altra: String, insieme: String) = RigaMeta(
            Meta(Stazione(nome, nome), 0, TrenoGita("", 0L, 0L), TrenoGita("", 0L, 0L)), nome, io + "\n" + altra, insieme, "insieme", nome,
        )
        ContenutoGite(
            ScelteGita("Roma Termini", listOf("Oggi", "Domani", "mar 29", "mer 30", "gio 31").mapIndexed { i, n -> SceltaPillola(i, n) }, 2, 180, 22, "Milano Centrale"),
            PaginaGite(
                "2 posti per incontrarvi",
                listOf(
                    GruppoMete("A metà strada", listOf(
                        posto("Firenze S. M. Novella", "Tu 1h 35m · parti alle 7:21", "Da Milano 1h 51m · parte alle 7:09", "10h 51m"),
                        posto("Bologna Centrale", "Tu 2h 3m · parti alle 7:00", "Da Milano 1h 5m · parte alle 7:59", "10h 29m"),
                    )),
                ),
                null, Testi.t(Chiave.META_NOTA), colonna = "tempo insieme",
            ),
            AzioniGita(),
        )
    }

    @Test
    fun arrivoEntro() = foto("M3-ArrivoEntro", 0) {
        fun scheda(chiave: String, treno: String, parte: String, arriva: String, ritardo: Int, e: EtichettaEntro?) = SchedaRisultato(
            chiave, listOf(TrattoScheda(treno, parte, "Pavia", null, StatoBinario.PREVISTO, null, arriva, "Milano Centrale", null, ritardo, true, false, "27/30 in orario")),
            "35 min", "Diretto", null, "da 4,60 €", entro = e,
        )
        ContenutoRisultati(
            titolo = "Pavia → Milano",
            sottotitolo = "Domani entro le 9:30 · Solo andata",
            aggiornato = "Tempo reale · aggiornati alle 21:28",
            filtro = FiltroSoluzioni.TUTTI,
            schede = listOf(
                scheda("1", "Regionale veloce 3020", "8:47", "9:25", 8, EtichettaEntro(Comodita.AL_LIMITE, Testi.t(Chiave.ENTRO_AL_LIMITE), "di solito arriva alle 9:33")),
                scheda("2", "Intercity 653", "8:26", "9:01", 3, EtichettaEntro(Comodita.ULTIMO, Testi.t(Chiave.ENTRO_ULTIMO), "arrivi 29 min prima")),
                scheda("3", "Frecciarossa 9710", "8:06", "8:36", 0, EtichettaEntro(Comodita.PRIMA, Testi.t(Chiave.ENTRO_QUELLO_PRIMA), "arrivi 54 min prima")),
            ),
            caricamento = false, errore = false, avviso = null, nota = null, azioni = AzioniRisultati(),
        )
    }

    @Test
    fun sceltaEntro() = foto("M3-SceltaEntro", null) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.padding(16.dp)) { SceltaEntro(true) {} }
            ContenutoPianifica(da = "Pavia", a = "Milano Centrale", data = "Domani", ora = "Entro le 9:30", tratte = emptyList(), avvisiNuovi = false, azioni = AzioniPianifica())
        }
    }

    @Test
    fun conUnaTappa() = foto("M3-Tappa", 0) {
        ContenutoPianifica(
            da = "Roma Termini", a = "Milano Centrale", data = "Domani", ora = "8:30",
            tratte = listOf(RigaTrattaBreve("1", "Roma → Torino", "Prossimo 17:40 · bin. 12", 5, preferita = true)),
            avvisiNuovi = false, azioni = AzioniPianifica(), tappa = "Bologna Centrale" to 180,
        )
    }

    @Test
    fun risultatiTappa() = foto("M3-RisultatiTappa", 0) {
        ContenutoRisultati(
            titolo = "Roma → Milano", sottotitolo = "Domani 8:30 · tappa a Bologna", aggiornato = "Tempo reale · aggiornati alle 17:28", filtro = FiltroSoluzioni.TUTTI,
            schede = listOf(
                SchedaRisultato(
                    "1",
                    listOf(
                        TrattoScheda("Frecciarossa 9618", "8:45", "Roma Termini", "12", StatoBinario.PREVISTO, null, "10:52", "Bologna Centrale", "17", 3, true, false, "26/30 in orario"),
                        TrattoScheda("Frecciarossa 9630", "13:55", "Bologna Centrale", "18", StatoBinario.PREVISTO, null, "15:01", "Milano Centrale", null, 2, true, false, "27/30 in orario",
                            FasciaCambio(StatoCoincidenza.ORARIO, Testi.t(Chiave.TAPPA_TITOLO, "Bologna Centrale", "3h 3m"), Testi.t(Chiave.TAPPA_SOTTO, "10:52", "13:55"), null)),
                    ),
                    "6h 16m", Testi.t(Chiave.UNA_TAPPA), null, "da 71,80 €",
                ),
            ),
            caricamento = false, errore = false, avviso = null, nota = null, azioni = AzioniRisultati(),
        )
    }

    @Test
    fun trenoDiSempre() = foto("M3-TrenoDiSempre", null) {
        ContenutoPreferiti(
            aggiornato = "2 di 6 · si aggiornano da soli · 7:30",
            treni = listOf(
                SchedaPreferito(3214, "8:12", "Regionale 3214", "Roma Ostiense → Roma Tiburtina", "7", StatoBinario.CONFERMATO, null, StatoPreferito.RITARDO, 3, "parte 8:15", null, null),
            ),
            onIndietro = {}, onAggiungi = {}, onTreno = {},
            sempre = SceltaSempre(setOf(3214)),
            righeSempre = listOf(
                RigaSempre(3214, "8:12 · REG 3214", "Roma Ostiense → Roma Tiburtina", true),
                RigaSempre(3274, "17:42 · REG 3274", "Roma Tiburtina → Roma Ostiense", false),
            ),
        )
    }

    @Test
    fun suCheTreno() = foto("M3-SuCheTreno", null) {
        ContenutoCercaTreno(
            "", {}, remember { FocusRequester() }, false,
            EsitoSuCheTreno(
                Testi.t(Chiave.SU_CHE_TRENO_QUESTO),
                listOf(
                    TrenoPossibile(2357, "Regionale veloce 2357", "per Milano Centrale", "fra Pavia e Milano Rogoredo · prossima fermata 8:17", 3),
                    TrenoPossibile(10454, "Regionale 10454", "per Milano Greco Pirelli", "fra Pavia e Milano Rogoredo · prossima fermata 8:26", null),
                ),
                null,
            ),
        )
    }

    @Test
    fun binarioSolitoELinea() = foto("M3-BinarioSolito", 1) {
        ContenutoPartenze(
            da = "Roma Termini",
            a = "Orte",
            aggiornato = "Dati in tempo reale · aggiornati alle 17:28",
            prossima = CorsaPartenza("p", "18:42", "Regionale 3274", "Orte", null, ritardo = 3, storico = true, binarioSolito = BinarioSolito("8", 28, 30)),
            altre = listOf(
                CorsaPartenza("1", "19:12", "Regionale 3276", "Orte", null, ritardo = 2, storico = true, binarioSolito = BinarioSolito("5", 21, 30)),
                CorsaPartenza("2", "19:42", "Regionale 3278", "Orte", "7", ritardo = 0),
            ),
            caricamento = false,
            errore = false,
            avvisiNuovi = false,
            azioni = AzioniPartenze(),
            linea = StatoLinea("Sulla linea 4 treni su 7 con oltre 10 minuti di ritardo", LivelloLinea.IN_RITARDO),
        )
    }

    @Test
    fun bonus() = foto("M3-Bonus", null) {
        val percento = listOf(9, 10, 15, 11, 8, 8, 10, 12, 7, 11, 10, 12)
        val mesi = percento.mapIndexed { i, pc -> MeseBonus(if (i == 0) 2025 else 2026, if (i == 0) 12 else i, 100, pc) }
        ContenutoBonus(
            etichetta = "ANNUALE · OSTIENSE ↔ TIBURTINA",
            e = EsitoPeriodo(3912, 446, 114, mesi, true, true, 2500, false, it.miotreno.core.tempo.OraRoma.aEpoch(2026, 12, 8, 0, 0)),
            prezzoCentesimi = 25000, ricorda = true, onRicorda = {}, onSito = {}, onIndietro = {},
        )
    }

    @Test
    fun spese730() = foto("M3-Spese730", null) {
        ContenutoSpese730(
            anni = listOf(2026, 2025), anno = 2026, detrazione = "47,50 €",
            sotto = "Con il rinnovo arrivi a 274 €: conta fino a 250 €",
            voci = listOf(
                VoceSpesa("Settimanale Metrebus Roma", "Pagato il 12 marzo", false, "24 €"),
                VoceSpesa("Annuale regionale Ostiense ↔ Tiburtina", "Rinnovo del 7 dicembre · da confermare quando paghi", true, "250 €"),
            ),
            ricorda = true, onAnno = {}, onAggiungi = {}, onRicorda = {}, onIndietro = {},
        )
    }

    @Test
    fun assistente() = foto("M3-Assistente", null) {
        ContenutoAssistente(listOf("Casa → Lavoro", "Lavoro → Casa", "Treni seguiti", "Partenze da Roma Ostiense"), {}, {})
    }

    @Test
    fun informazioni() = foto("M3-Informazioni", null) {
        ContenutoInformazioni("1.0", {}, {}, {}, {}, {}, {}, {})
    }

    @Test
    fun fonti() = foto("M3-Fonti", null) {
        ContenutoFonti {}
    }

    @Test
    fun privacy() = foto("M3-Privacy", null) {
        ContenutoPrivacy(null, {}, {}, {}, {})
    }

    @Test
    fun sveglia() = foto("M3-Sveglia", null) {
        ContenutoSveglia(
            ora = "6:45", giorni = "Nei giorni feriali", treno = "Per il Regionale 3214 delle 8:12 · Casa → Lavoro",
            accesa = true, massimo = 30,
            notaMassimo = "Se il 3214 salta, ti sveglia in tempo per quello prima, il Regionale 3218 delle 7:57: la sveglia passa alle 6:30. Se salta anche quello, non va mai prima delle 6:15.",
            prossimi = listOf(
                GiornoSveglia("Mercoledì 2 dicembre", "Nessun problema sulla linea", "6:45"),
                GiornoSveglia("Giovedì 3 dicembre", "Lo sciopero inizia alle 21: il mattino non cambia", "6:45"),
                GiornoSveglia("Venerdì 4 dicembre", "Sciopero, ma il 3214 delle 8:12 è nella fascia garantita 6–9", "6:45"),
                GiornoSveglia("Lunedì 7 dicembre", "Nessun problema sulla linea", "6:45"),
            ),
            servePermesso = false, azioni = AzioniSveglia(),
        )
    }

    @Test
    fun cambioOrario() = foto("M3-CambioOrario", null) {
        ContenutoCambioOrario(
            da = "Da domenica 13 dicembre", titolo = "Cambiano 2 dei tuoi treni", sotto = "Controllato sul nuovo orario alle 18:30",
            righe = listOf(
                RigaCambio("Casa → Lavoro", "Regionale 3214 delle 8:12", EsitoCambio.UGUALE, "Stesso orario, stesso numero. La sveglia resta alle 6:45."),
                RigaCambio("Casa → Lavoro", "Regionale 3218 delle 7:57", EsitoCambio.CAMBIA, "Diventa Regionale 3210 e parte alle 7:54."),
                RigaCambio("Lavoro → Casa", "Regionale 3274 delle 17:42", EsitoCambio.CAMBIA, "Parte alle 17:39 invece che alle 17:42."),
            ),
            errore = false, pulsante = true, notaPulsante = null, fatto = false, onAggiorna = {}, onIndietro = {},
        )
    }

    @Test
    fun puntualita() = foto("M3-Puntualita", null) {
        val righe = listOf(
            RigaPuntualita(TrenoTratta("7:42", 462, "REG 3212", 3212, "REG"), 26, 30, 3),
            RigaPuntualita(TrenoTratta("7:57", 477, "REG 3218", 3218, "REG"), 21, 30, 11),
            RigaPuntualita(TrenoTratta("8:12", 492, "REG 3214", 3214, "REG"), 25, 30, 4),
            RigaPuntualita(TrenoTratta("8:27", 507, "REG 3216", 3216, "REG"), 29, 30, 1),
        )
        ContenutoPuntualita(
            voci = listOf("Casa → Lavoro", "Ritorno", "Palestra"), scelta = 0,
            tratta = "Roma Ostiense → Roma Tiburtina",
            dati = PuntualitaDellaTratta(
                righe, 84, 5, listOf(36, 52, 13, 12, 7),
                FasciaOraria("8:10", "8:30", righe[3]), FasciaOraria("7:50", "8:10", righe[1]),
            ),
            stato = null, onScegli = {}, onIndietro = {},
            giorni = listOf(1, 0, 2, 0, 0, 22, 1, 0, 1, 4, 0, 0, 0, 1, 30, 0, 2, 0, 1, 2, 0, 0, 1, 18, 0, 1, 0, 0, 2, 1).mapIndexed { i, r ->
                i to GiornoTreno("2026-11-%02d".format(i + 1), 3214, "REG", "S1", "S2", r, false, null, 0)
            },
            registra = true, binario = true,
        )
    }

    @Test
    fun sincronizzazione() = foto("M3-Sincronizzazione", null) { ContenutoSincronizzazione({}, {}, {}) }

    @Test
    fun allinea() = foto("M3-Allinea", null) {
        ContenutoAllinea(0, "MT1:" + "0123456789ABCDEF".repeat(6), SchedaCopie.contieneCodice(2_150), null, false, AzioniAllinea())
    }

    @Test
    fun copie() = foto("M3-Copie", null) {
        ContenutoCopie(
            listOf(
                RigaCopia("1", "Oggi, martedì 1 dicembre", "alle 7:00 · 6 tratte, 9 preferiti"),
                RigaCopia("2", "Prima dell'importazione da codice", "lunedì 30 novembre, 21:14 · 6 tratte, 8 preferiti"),
                RigaCopia("3", "Lunedì 30 novembre", "alle 7:00 · 5 tratte, 8 preferiti"),
                RigaCopia("4", "Domenica 29 novembre", "alle 7:00 · 5 tratte, 8 preferiti"),
                RigaCopia("5", "Sabato 28 novembre", "alle 7:00 · 5 tratte, 8 preferiti"),
                RigaCopia("6", "Venerdì 27 novembre", "alle 7:00 · 5 tratte, 7 preferiti"),
                RigaCopia("7", "Giovedì 26 novembre", "alle 7:00 · 5 tratte, 7 preferiti"),
                RigaCopia("8", "Mercoledì 25 novembre", "alle 7:00 · 5 tratte, 7 preferiti"),
            ),
            "3", null, {}, {}, {},
        )
    }

    @Test
    fun agenda() = foto("M3-Agenda", null) {
        ContenutoAgenda(
            listOf(
                GruppoAgenda(
                    "Venerdì 4 dicembre", "Sciopero dalle 21 di giovedì alle 21 di venerdì",
                    "Le fasce 6–9 e 18–21 valgono per i regionali: per il FR 9530 conta l'elenco dei treni garantiti. Te lo ricordo giovedì alle 18.",
                    listOf(RigaAgenda("1", "8:10", "9:46", "FR 9530", "Roma Termini → Firenze S.M.N.", "Promemoria 1 ora prima", 60, null)),
                ),
                GruppoAgenda(
                    "Domenica 6 dicembre", null, null,
                    listOf(RigaAgenda("2", "18:15", "19:51", "FR 9545", "Firenze S.M.N. → Roma Termini", "Promemoria 30 minuti prima", 30, null)),
                ),
            ),
            testo = null, trovato = null, aperto = null, onApriRiga = {}, azioni = AzioniAgenda(),
        )
    }

    @Test
    fun regionali() = foto("M3-Regionali", null) {
        ContenutoRegionali(
            linee = LineeRegionali.TUTTE.take(5), scelta = "lido",
            v = PaginaRegionale(
                "Roma–Lido", "Porta San Paolo → Cristoforo Colombo · Cotral", "arriva a Cristoforo Colombo alle",
                listOf("17:31" to "18:08", "17:41" to "18:18", "17:51" to "18:28", "18:01" to "18:38", "18:11" to "18:48", "18:21" to "18:58", "18:31" to "19:08")
                    .map { CorsaRegionale(it.first, it.second) },
                true, "Primo 5:20 · ultimo 23:30", "Da Porta San Paolo, oggi",
            ),
            caricamento = false, onLinea = {}, onGira = {}, onAltri = {}, onIndietro = {},
        )
    }

    @Test
    fun estero() = foto("M3-Estero", null) {
        ContenutoEstero(
            stazione = "Lugano", stazioni = SchedaEstero.STAZIONI, fonte = "Dati FFS via transport.opendata.ch · 17:28",
            righe = listOf(
                RigaEstero("1", "17:32", "Milano Centrale", "EuroCity 317 · arriva alle 18:45", "3", null, 4), RigaEstero("2", "17:38", "Chiasso", "S10", "2", "1", 0),
                RigaEstero("3", "17:45", "Zürich HB", "InterCity 2", "1", null, 0), RigaEstero("4", "17:59", "Bellinzona", "RE80", "2", null, 2),
            ),
            caricamento = false, errore = false, francia = SezioneFrancia(treniFrancesi, altri = true),
            onStazione = {}, onRiprova = {}, onRegionali = {}, onIndietro = {},
        )
    }

    private val treniFrancesi: List<RigaFrancia>
        get() {
            fun soluzione(da: String, a: String) = Soluzione(da, a, 0, 0, "", "", "", emptyList(), null, "")
            return listOf(
                RigaFrancia(
                    "1", "Frecciarossa 9296", null, "Milano Centrale 16:25 → Paris Gare de Lyon 23:33", "Trenitalia France · prima fermata in Francia: Modane", null, 7, false,
                    soluzione("Milano Centrale", "Paris Gare de Lyon"),
                ),
                RigaFrancia(
                    "2", "TER 86014", "2", "Ventimiglia 17:41 → Monaco Monte Carlo 18:07", "Nice Ville 18:31 · Grasse 19:26", "Avviso SNCF: Bus entre Menton et Monaco après 21h", 0, false,
                    soluzione("Ventimiglia", "Monaco Monte Carlo"),
                ),
            )
        }

    /** Andata e ritorno: le due righe del ritorno in Pianifica e i due versi nei risultati. */
    @Test
    fun andataRitorno() = foto("AndataRitorno", 0) {
        ContenutoPianifica(
            da = "Roma Termini", a = "Torino Porta Nuova", data = "Oggi", ora = "Adesso",
            tratte = listOf(RigaTrattaBreve("1", "Roma → Torino", "Prossimo 17:40 · bin. 12", 5, preferita = true)),
            avvisiNuovi = false, azioni = AzioniPianifica(), ritorno = "Domani" to "18:00",
        )
    }

    @Test
    fun risultatiRitorno() = foto("RisultatiRitorno", 0) {
        ContenutoRisultati(
            titolo = "Torino → Roma", sottotitolo = "Domani 18:00 · Andata e ritorno", aggiornato = "Tempo reale · aggiornati alle 17:28", filtro = FiltroSoluzioni.TUTTI,
            schede = listOf(
                SchedaRisultato(
                    "1",
                    listOf(
                        TrattoScheda("Frecciarossa 9551", "18:00", "Torino Porta Nuova", "17", StatoBinario.PREVISTO, null, "22:20", "Roma Termini", null, 3, true, false, "26/30 in orario"),
                    ),
                    "4h 20m", "Diretto", null, "da 49 €",
                ),
            ),
            caricamento = false, errore = false, avviso = null, nota = null, azioni = AzioniRisultati(), ritorno = true,
        )
    }

    @Test
    fun widget() = foto("M3-Widget", null) {
        fun corsa(ora: String, treno: String, binario: String, prima: String?, confermato: Boolean, ritardo: Int) =
            CorsaBreve(ora, ora, treno, treno, "", binario, prima, confermato, ritardo, false, 0)
        ContenutoWidget(
            o = OpzioniWidget("Torino", null, true, false, setOf(TipoPreferenza.REGIONALI, TipoPreferenza.BUS)),
            tratte = listOf(Tratta("1", Stazione("S08409", "ROMA TERMINI"), Stazione("S00219", "TORINO PORTA NUOVA"))),
            ritorno = false,
            anteprima = PaginaPolso(
                "Torino · Roma → Torino",
                listOf(
                    corsa("17:40", "Frecciarossa 9518", "12", null, true, 5), corsa("17:50", "FR 9542 + RV 2027", "11", null, true, 12),
                    corsa("18:20", "Intercity 597", "9", "7", true, 0),
                ),
                false,
            ),
            ora = "17:28", pulsante = Testi.t(Chiave.WIDGET_METTI), onCambia = {}, onPulsante = {}, onIndietro = {},
        )
    }

    /** Un Frecciarossa soppresso: le alternative sono solo di Trenitalia, e si passa dal personale. */
    @Test
    fun pianoBPrenotato() = foto("M3-PianoB-Freccia", null) {
        ContenutoPianoB(
            PaginaPianoB(
                "Frecciarossa 9535 soppresso", "Partenza delle 16:05 · martedì 29 dicembre", true, "Per arrivare a Napoli Centrale",
                listOf(
                    OpzionePianoB("1", "16:25 → 17:38", "+20 min sul previsto", "Frecciarossa 9425 · binario 7 · in orario", null, true, 0),
                    OpzionePianoB("2", "16:26 → 18:31", "+1h 13m sul previsto", "Intercity 591 · binario 11 · in orario", null, true, 0),
                ),
                "",
                diritti = listOf(Testi.t(Chiave.DIRITTO_RIMBORSO), Testi.t(Chiave.DIRITTO_ALTRO_TRENO), Testi.t(Chiave.DIRITTO_CHI)),
            ),
            scelta = "1", caricamento = false, errore = false, segui = "Segui il Frecciarossa 9425", azioni = AzioniPianoB(),
        )
    }

    @Test
    fun pianoB() = foto("M3-PianoB", null) {
        ContenutoPianoB(
            PaginaPianoB(
                "Regionale 3214 soppresso", "Partenza delle 8:12 · giovedì 10 dicembre", true, "Per arrivare a Roma Tiburtina",
                listOf(
                    OpzionePianoB("1", "8:27 → 8:44", "+15 min sul previsto", "Regionale 3216 · binario 5 · in orario", "Vale il tuo abbonamento", true, 0),
                    OpzionePianoB("3", "8:15 → 8:33", "+4 min sul previsto", "Metro B da Piramide · 4 min a piedi", "Serve un biglietto ATAC", false, null, inCitta = true),
                    OpzionePianoB("2", "8:42 → 8:59", "+30 min sul previsto", "Regionale 3220 · binario 5 · in orario", "Vale il tuo abbonamento", true, 0),
                ),
                "",
            ),
            scelta = "1", caricamento = false, errore = false, segui = "Segui il Regionale 3216", azioni = AzioniPianoB(),
        )
    }

    @Test
    fun indennizzo() = foto("M3-Indennizzo", null) {
        ContenutoIndennizzo(
            PaginaIndennizzo(
                TrenoInRitardo("Ieri, lunedì 30 novembre", "Frecciarossa 9518", "Roma Termini → Torino Porta Nuova", "22:05", "23:13", "+68′"),
                "Ti spetta il 25% del biglietto", "se il tuo viaggio finiva a Torino Porta Nuova.",
                listOf(
                    FasciaIndennizzo("30–59 min", "Bonus del 25%, solo sulle Frecce, offerto da Trenitalia", false),
                    FasciaIndennizzo("60–119 min", "25% del biglietto · il tuo caso", true), FasciaIndennizzo("da 120 min", "50% del biglietto", false),
                ),
                "Chiedilo a Trenitalia", "", "",
            ),
            ricordato = null, onChiedi = {}, onRicorda = {}, onIndietro = {},
        )
    }

    @Test
    fun riepilogoRitardo() = foto("M3-RiepilogoRitardo", null) {
        ContenutoRiepilogoRitardo(
            RiepilogoRitardo(
                "Regionale 3218", "Venerdì 27 novembre 2026", "Roma Ostiense 7:57", "Roma Tiburtina 8:14", "8:37", "+23 min", false,
                "Fonte: ViaggiaTreno, rilevato alle 8:37 a Roma Tiburtina. Non è un documento ufficiale.", "",
            ),
            caricamento = false, messaggio = null, onCondividi = {}, onSalva = {}, onRimborsi = {}, onIndietro = {},
        )
    }

    @Test
    fun vistaSemplice() = foto("M3-VistaSemplice", null) {
        ContenutoSemplice(
            VistaSempliceDati(
                "Per tornare a casa", "Da Roma Tiburtina a Roma Ostiense", "17:42", "Binario 9", "È in orario", TonoSemplice.OK,
                "Esci tra 10 minuti: arrivi con calma.", "Voglio andare al lavoro", "Sto arrivando",
            ),
            stato = 1, onAvvisa = {}, onAltro = {}, onEsci = {},
        )
    }

    @Test
    fun accessibilita() = foto("M3-Accessibilita", null) {
        ContenutoAccessibilita(
            sotto = "Le tue stazioni · stato degli ascensori da RFI, controllato alle 18:30",
            stazioni = listOf(StazioneAccessibile("Ostiense", true), StazioneAccessibile("Tiburtina", false), StazioneAccessibile("Termini", false)),
            scelta = 0,
            avvisi = listOf(AvvisoAscensore("Ascensore per i binari 7 e 8 fermo", "Riparazione prevista entro giovedì 10 dicembre.")),
            righe = listOf(
                RigaAccesso("Percorso senza gradini", "sì", StatoAccesso.SI),
                RigaAccesso("Percorso con ascensore", "in parte fermo", StatoAccesso.IN_PARTE),
                RigaAccesso("Percorso tattile dall'ingresso", "sì", StatoAccesso.SI),
                RigaAccesso("Marciapiede alto 55 cm", "sì", StatoAccesso.SI),
                RigaAccesso("Sala Blu di riferimento", "Roma", StatoAccesso.SI),
            ),
            messaggio = null, ricorda = true,
            onScegli = {}, onPagina = {}, onRicorda = {}, onChiama = {}, onVerde = {}, onOnline = {}, onIndietro = {},
        )
    }

    @Test
    fun lavori() = foto("M3-Lavori", null) {
        ContenutoLavori(
            sotto = "Avvisi ai viaggiatori di RFI · Lazio · controllati alle 18:30",
            schede = listOf(
                AvvisoLavori(
                    "Nomina le tue stazioni", true, "Lunedì 21 dicembre",
                    "Roma Tiburtina: lavori ai binari, i treni FL1 cambiano binario e alcuni partono qualche minuto prima.",
                    "Nomina Roma Tiburtina: controlla i tuoi treni di quel giorno.", "https://www.rfi.it",
                ),
                AvvisoLavori(
                    "Nel fine settimana", false, "Sabato 12 dicembre",
                    "Tra Roma Ostiense e Roma Tiburtina alcuni treni FL1 sono sostituiti da bus.",
                    "Non nomina le tue stazioni.", "https://www.rfi.it",
                ),
            ),
            errore = false, giorniPrima = 3, onGiorniPrima = {}, onLink = {}, onIndietro = {},
        )
    }

    @Test
    fun notaSpese() = foto("M3-NotaSpese", null) {
        ContenutoViaggiLavoro(
            etichetta = "Novembre 2026 · 4 viaggi", totale = "204,70 €", daCompletare = 1,
            voci = listOf(
                VoceLavoro("1", "Giovedì 12 novembre", "Roma Termini → Milano Centrale", "Frecciarossa 9524 · 7:10 → 10:10", "89,90 €"),
                VoceLavoro("2", "Venerdì 13 novembre", "Milano Centrale → Roma Termini", "Frecciarossa 9545 · 18:00 → 21:10", "79,90 €"),
                VoceLavoro("3", "Martedì 24 novembre", "Roma Termini → Napoli Centrale", "Frecciarossa 9611 · 8:00 → 9:10", "34,90 €"),
                VoceLavoro("4", "Martedì 24 novembre", "Napoli Centrale → Roma Termini", "Intercity 704 · 17:50 → 20:05", null),
            ),
            altri = emptyList(), file = null, azioni = AzioniLavoro(),
        )
    }

    @Test
    fun dettaglio() = foto("M3-Dettaglio", null) {
        ContenutoDettaglio(
            d = DatiDettaglio(
                ritardo = 5,
                soppresso = false,
                sottoRitardo = "parte alle 17:45 · dati delle 17:28",
                treno = "Frecciarossa 9518",
                tratta = "Roma → Torino",
                panoramica = listOf(
                    TappaDettaglio("17:40", "Roma Termini", "Partenza · parte alle 17:45", avviso = true, estremo = true),
                    TappaDettaglio("19:10", "Firenze S. M. Novella", "Fermata intermedia", avviso = false, estremo = false),
                    TappaDettaglio("22:05", "Torino Porta Nuova", "Arrivo · previsto alle 22:10", avviso = true, estremo = true),
                ),
                fermate = emptyList(),
                durata = "4h 25m",
                binario = "12",
                servizi = Servizio.per("FR"),
                affidabilita = "in orario 24 volte su 30 nell'ultimo mese, ritardo medio 4 min (statistiche non ufficiali)",
                co2 = "~20 kg a persona, contro ~107 kg in auto",
                stazionePartenza = "Roma Termini",
                seguito = false,
            ),
            scheda = 0,
            onScheda = {},
            azioni = AzioniDettaglio(),
            posto = ConsiglioPosto(true, "Siediti a destra", "Fiesole, Città della Pieve, Lago di Alviano", ""),
            uscita = CampioniFinestrino.uscita.copy(sotto = "A Torino Porta Nuova ti trovi davanti all'uscita, come hai segnato tu"),
        )
    }

    @Test
    fun perTe() = foto("M3-PerTe", 2) {
        ContenutoPerTe(
            stazioni = listOf(
                VocePerTe("1", Icone.Casa, "Casa · Roma Ostiense", "A piedi 8 min fino alla stazione"),
                VocePerTe("2", Icone.Valigia, "Lavoro · Roma Tiburtina", "A piedi 12 min fino alla stazione"),
            ),
            tratte = listOf(
                VocePerTe("3", Icone.Percorso, "andata · Casa → Lavoro", "Si apre da sola prima delle 13"),
                VocePerTe("4", Icone.Percorso, "ritorno · Lavoro → Casa", "Si apre da sola dopo le 13"),
                VocePerTe("5", Icone.Percorso, "palestra · Ostiense → Trastevere", "Tratta con un nome scelto da te"),
            ),
            viaggio = listOf(
                VocePerTe("6", Icone.Stella, "Treni preferiti", "4 di 6 · si aggiornano da soli"),
                VocePerTe("7", Icone.Campanella, "Promemoria e avvisi", "2 treni seguiti · prima del treno, quando uscire"),
                VocePerTe("8", Icone.Mattino, "Riepilogo del mattino", "Ogni giorno feriale alle 7:30"),
                VocePerTe("9", Icone.Grafico, "Puntualità delle tratte", "Ultimi 30 giorni"),
                VocePerTe("10", Icone.CalendarioNota, "Il tuo mese in treno", "Novembre: 38 viaggi, 142 minuti persi in ritardi"),
                VocePerTe("11", Icone.Stella, "Il tuo 2026 in treno", "409 viaggi finora · completo il 31 dicembre"),
            ),
            onVoce = {},
            onAggiungiTratta = {},
        )
    }

    @Test
    fun stazione() = foto("M3-Stazione", null) {
        fun r(ora: String, luogo: String, treno: String, bin: String, stato: StatoBinario, prima: String?, min: Int?, nota: String?, tipo: TipoTreno) =
            RigaStazione(treno, ora, luogo, treno, bin, stato, prima, min ?: 0, false, min == null, nota, tipo)
        ContenutoStazione(
            nome = "Roma Termini",
            preferita = false,
            tipo = 0,
            aggiornato = "Si aggiorna da solo · 17:28 · ViaggiaTreno e Italo",
            filtro = TipoTreno.TUTTI,
            righe = listOf(
                r("17:35", "Napoli Centrale", "Italo 9917", "15", StatoBinario.CONFERMATO, null, 3, null, TipoTreno.ITALO),
                r("17:40", "Torino Porta Nuova", "Frecciarossa 9518", "12", StatoBinario.CONFERMATO, null, 5, null, TipoTreno.FRECCE),
                r("17:44", "Fiumicino Aeroporto", "Regionale 3330", "24", StatoBinario.CONFERMATO, null, 0, null, TipoTreno.REGIONALI),
                r("17:50", "Milano Centrale", "Frecciarossa 9542", "11", StatoBinario.CONFERMATO, null, 12, "Guasto a un treno a Roma Prenestina", TipoTreno.FRECCE),
                r("17:56", "Cassino", "Regionale 2427", "9", StatoBinario.PREVISTO, null, null, "Bus alle 18:05 da piazza dei Cinquecento", TipoTreno.REGIONALI),
                r("18:10", "Milano Centrale", "Frecciarossa 9544", "13", StatoBinario.CONFERMATO, null, 0, null, TipoTreno.FRECCE),
                r("18:20", "Torino Porta Nuova", "Intercity 597", "9", StatoBinario.CAMBIATO, "7", 0, null, TipoTreno.INTERCITY),
            ),
            caricamento = false,
            errore = false,
            azioni = AzioniStazione(),
        )
    }

    @Test
    fun treno() = foto("M3-Treno", null) {
        ContenutoTreno(
            d = DatiTreno(
                titolo = "Regionale 2179",
                sotto = "FL1 · Orte → Fiumicino Aeroporto",
                ultimo = "Roma Tiburtina alle 8:05",
                prossimaNome = "Roma Ostiense",
                prossimaPrevista = "8:22",
                prossimaOrario = "8:14",
                ritardo = 8,
                soppresso = false,
                dati = "dati 8:06",
                fermate = listOf(
                    FermataTreno("6:58", null, "Orte", "Partito alle 7:00", true, false, null, false),
                    FermataTreno("7:44", null, "Monterotondo", "Passato alle 7:50", true, false, null, false),
                    FermataTreno("7:57", null, "Roma Tiburtina", "Passato alle 8:05", true, false, null, false),
                    FermataTreno("8:14", "8:22", "Roma Ostiense", "Stimato alle 8:22", false, false, "7", true),
                    FermataTreno("8:19", "8:27", "Roma Trastevere", "Stimato alle 8:27", false, false, "3", false),
                    FermataTreno("8:47", "8:55", "Fiumicino Aeroporto", "Stimato alle 8:55", false, false, "2", false),
                ),
                preferito = false,
                seguito = false,
            ),
            azioni = AzioniTreno(),
        )
    }

    @Test
    fun avvisi() = foto("M3-Avvisi", null) {
        ContenutoAvvisi(
            filtri = listOf("Le mie linee", "Tutto il Lazio", "Stazioni"),
            filtro = 0,
            gruppi = listOf(
                GruppoAvvisi(
                    "Sulla tua linea",
                    listOf(
                        AvvisoVista(TipoAvviso.GUASTO, "FL1: rallentamenti tra Ostiense e Trastevere", "Guasto agli impianti di circolazione. Ritardi fino a 15 minuti.", "Trenitalia · aggiornato alle 7:40", null),
                        AvvisoVista(TipoAvviso.INFO, "FL1: lavori dal 6 all'8 dicembre", "Bus al posto dei treni tra Roma Trastevere e Fiumicino Aeroporto, dalle 22 a fine servizio.", "Trenitalia", null),
                    ),
                ),
                GruppoAvvisi(
                    "Nelle tue stazioni",
                    listOf(AvvisoVista(TipoAvviso.INFO, "Roma Tiburtina: ascensore del binario 13 fermo", "Usa l'ascensore del binario 11.", "RFI", null)),
                ),
                GruppoAvvisi(
                    "Scioperi",
                    listOf(
                        AvvisoVista(TipoAvviso.SCIOPERO, "Sciopero nazionale dei treni", "Dalle 21 di giovedì 3 alle 21 di venerdì 4 dicembre. Regionali garantiti 6–9 e 18–21; Frecce e Intercity solo quelli in elenco.", "Ministero dei Trasporti", null),
                        AvvisoVista(TipoAvviso.SCIOPERO, "Lazio · Cotral", "Lunedì 14 dicembre 8:30–12:30: possibili cancellazioni su Roma–Lido e Roma–Viterbo.", "Ministero dei Trasporti", null),
                    ),
                ),
            ),
            promemoria = true,
            onFiltro = {},
            onPromemoria = {},
            onGarantiti = {},
            onAvviso = {},
            onIndietro = {},
        )
    }

    @Test
    fun preferenze() = foto("M3-Preferenze", null) {
        ContenutoPreferenze(PreferenzeViaggio(), onCambia = {}, onSalaBlu = {}, onApplica = {}, onIndietro = {})
    }
}
