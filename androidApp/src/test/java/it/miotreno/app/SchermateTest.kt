package it.miotreno.app

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import it.miotreno.app.ui.AzioniPartenze
import it.miotreno.app.ui.AzioniRisultati
import it.miotreno.app.ui.ContenutoRisultati
import it.miotreno.app.ui.FasciaCambio
import it.miotreno.app.ui.SchedaRisultato
import it.miotreno.app.ui.StatoBinario
import it.miotreno.app.ui.TrattoScheda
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
                CorsaPartenza("1", "18:20", "IC 597", "Torino P. Nuova", "9", binarioPrima = "7", ritardo = 0, preferito = true),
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
}
