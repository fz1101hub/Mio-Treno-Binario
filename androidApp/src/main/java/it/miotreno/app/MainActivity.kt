package it.miotreno.app

import android.content.Intent
import android.os.Bundle
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import it.miotreno.app.ui.AppMioTreno
import it.miotreno.app.ui.TemaMioTreno
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Testi.lingua = Lingua.daCodice(Locale.getDefault().language)
        enableEdgeToEdge()
        // Solo all'avvio: girando il telefono non si riapre la schermata della notifica.
        if (savedInstanceState == null) apri(intent)
        setContent {
            val chiaroScuro by app.locali.chiaroScuro.collectAsState()
            TemaMioTreno(chiaroScuro) {
                AppMioTreno(app)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        apri(intent)
    }

    private fun apri(intent: Intent?) {
        intent?.getStringExtra(APRI)?.let { (application as MioTrenoApp).daAprire.value = it }
    }

    companion object {
        const val APRI = "it.miotreno.app.APRI"
        const val APRI_IN_VIAGGIO = "inViaggio"
        const val APRI_MATTINO = "mattino"

        /** Le schermate che una notifica può aprire col loro nome. */
        val APRIBILI = setOf(APRI_MATTINO, "avvisi", "lavori", "abbonamento", "bonus", "spese730", "indennizzo", "sveglia")

        /** Seguite dall'id della tratta, o da «codice|nome» della stazione. */
        const val APRI_TRATTA = "tratta:"
        const val APRI_RITORNO = "ritorno:"
        const val APRI_STAZIONE = "stazione:"

        /** Dal widget: «Le tue partenze» su quella tratta (vuoto = la prima). */
        const val APRI_PARTENZE = "partenze:"

        /** «codice|nome|codice|nome|numero»: da dove, a dove e il treno che seguivi. */
        const val APRI_PIANO_B = "pianoB:"
    }
}
