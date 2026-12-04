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
import it.miotreno.app.ui.AzioniPianifica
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
        compose.onRoot().captureRoboImage(System.getProperty("user.dir") + "/build/schermate/$nome.png")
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
}
