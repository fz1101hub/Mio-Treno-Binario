package it.miotreno.app

import android.graphics.Color
import androidx.activity.SystemBarStyle
import androidx.compose.runtime.LaunchedEffect
import it.miotreno.app.ui.temaScuro
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import it.miotreno.core.testi.Chiave
import androidx.lifecycle.lifecycleScope
import android.widget.Toast
import android.content.Intent
import androidx.core.content.IntentCompat
import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import it.miotreno.app.segui.ServizioSegui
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
        // E non riaprendola dalle app recenti: Android ridà l'intent di allora.
        if (savedInstanceState == null && (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0) apri(intent)
        setContent {
            val chiaroScuro by app.locali.chiaroScuro.collectAsState()
            // Ora e batteria si leggono anche con il tema dell'app diverso da quello del telefono.
            val buio = temaScuro(chiaroScuro)
            LaunchedEffect(buio) {
                val barre = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { buio }
                enableEdgeToEdge(barre, barre)
            }
            TemaMioTreno(chiaroScuro) {
                AppMioTreno(app)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Il treno seguito riparte se Android ha chiuso il servizio.
        ServizioSegui.riprendi(this)
        // I viaggi per l'orologio valgono tre giorni: ogni volta che si apre l'app si controlla che siano freschi.
        (application as MioTrenoApp).preparaViaggi()
        // La copia del giorno: il processo può restare vivo per giorni (widget, treno seguito).
        (application as MioTrenoApp).allApertura()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        apri(intent)
    }

    private fun apri(intent: Intent?) {
        // La mail del biglietto condivisa con Mio Treno.
        val biglietto = intent?.takeIf { it.action == Intent.ACTION_SEND && it.type == "text/plain" }?.getStringExtra(Intent.EXTRA_TEXT)
        if (biglietto != null) {
            (application as MioTrenoApp).testoBiglietto.value = biglietto.take(20_000)
            (application as MioTrenoApp).daAprire.value = "agenda"
            return
        }
        // Un file di Mio Treno aperto o mandato da un'altra app: si unisce solo dopo la conferma.
        val file = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            else -> null
        }
        if (file != null && file.scheme == "content") {
            // Da un'altra app può arrivare lentamente (un file ancora su Drive): non si legge dal thread dello schermo.
            lifecycleScope.launch {
                val testo = withContext(Dispatchers.IO) {
                    runCatching { contentResolver.openInputStream(file)?.use { f -> f.leggiFinoA(MASSIMO_FILE).decodeToString() } }.getOrNull()
                }
                if (testo == null) {
                    Toast.makeText(this@MainActivity, Testi.t(Chiave.FILE_NON_LETTO), Toast.LENGTH_LONG).show()
                } else {
                    (application as MioTrenoApp).fileDaUnire.value = testo
                    (application as MioTrenoApp).daAprire.value = "allinea"
                }
            }
            return
        }
        intent?.getStringExtra(APRI)?.let { (application as MioTrenoApp).daAprire.value = it }
    }

    companion object {
        const val APRI = "it.miotreno.app.APRI"
        const val APRI_IN_VIAGGIO = "inViaggio"
        const val APRI_MATTINO = "mattino"

        /** Le schermate che una notifica può aprire col loro nome. */
        val APRIBILI = setOf(APRI_MATTINO, "avvisi", "lavori", "abbonamento", "bonus", "spese730", "indennizzo", "sveglia", "allinea", "agenda", "cambioOrario")

        /** Seguite dall'id della tratta, o da «codice|nome» della stazione. */
        const val APRI_TRATTA = "tratta:"
        const val APRI_RITORNO = "ritorno:"
        const val APRI_STAZIONE = "stazione:"

        /** Dal widget: «Le tue partenze» su quella tratta (vuoto = la prima). */
        const val APRI_PARTENZE = "partenze:"

        /** Il treno di oggi con quel numero, dal promemoria di un viaggio. */
        const val APRI_TRENO = "treno:"

        /** «codice|nome|codice|nome|numero»: da dove, a dove e il treno che seguivi. */
        const val APRI_PIANO_B = "pianoB:"
    }
}

/** Un file di Mio Treno non arriva a tanto. */
internal const val MASSIMO_FILE = 4_000_000

/** Al massimo [quanti] byte: un file più grande non è di Mio Treno. */
internal fun java.io.InputStream.leggiFinoA(quanti: Int): ByteArray {
    val fuori = java.io.ByteArrayOutputStream()
    val pezzo = ByteArray(16_384)
    while (fuori.size() < quanti) {
        val letti = read(pezzo)
        if (letti < 0) break
        fuori.write(pezzo, 0, letti)
    }
    return fuori.toByteArray()
}
