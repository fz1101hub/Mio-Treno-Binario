package it.miotreno.app.widget

import it.miotreno.app.LinguaApp
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.Json
import kotlinx.serialization.Serializable
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.action.ActionParameters
import androidx.glance.LocalContext
import android.content.Intent
import it.miotreno.core.fonti.TabelloneCompleto
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import it.miotreno.app.MainActivity
import it.miotreno.app.MioTrenoApp
import it.miotreno.core.modello.RigaTabellone
import it.miotreno.core.modello.Stazione
import it.miotreno.core.modello.TipoTabellone
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import it.miotreno.core.testi.TestoRitardo
import kotlinx.coroutines.CancellationException

/**
 * Widget "Prossime partenze": la stazione aperta per ultima (o la prima preferita) con i prossimi
 * tre treni, ritardo prima di tutto e binario. Si aggiorna ogni 30 minuti, ogni volta che si apre l'app e toccando l'ora
 * in alto. Senza rete restano gli ultimi treni letti che devono ancora partire, con l'ora in cui sono stati letti.
 */
class WidgetPartenze : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val primo = giro.value
        val iniziale = carica(context)
        provideContent {
            // Con il widget già attivo Glance non richiama questa funzione: è il giro nuovo che fa ricaricare i treni.
            val adesso by giro.collectAsState()
            var dati by remember { mutableStateOf(iniziale) }
            LaunchedEffect(adesso) { if (adesso != primo) dati = carica(context) }
            GlanceTheme {
                Contenuto(dati.stazione, dati.righe, dati.errore, dati.quando)
            }
        }
    }

    private class Dati(val stazione: Stazione?, val righe: List<RigaTabellone>, val errore: Boolean, val quando: Long)

    private suspend fun carica(context: Context): Dati {
        LinguaApp.applica(context)
        val app = context.applicationContext as MioTrenoApp
        val stazione = app.dati.ultimaStazione ?: app.dati.stazioniPreferite().firstOrNull()
        var errore = false
        var quando = adessoMs()
        val righe: List<RigaTabellone> = if (stazione == null) {
            emptyList()
        } else {
            try {
                TabelloneCompleto.carica(app.viaggiaTreno, app.monitorRfi, TipoTabellone.PARTENZE, stazione, adessoMs())
                    .also { UltimePartenze.scrivi(context, UltimePartenze(stazione.codice, quando, it.take(12))) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val ultime = UltimePartenze.leggi(context, stazione.codice, quando)
                errore = ultime == null
                ultime?.let { quando = it.quandoMs }
                ultime?.righe.orEmpty()
            }
        }.filter { it.soppresso || it.previstoMs > adessoMs() - 60_000L }.take(3)
        return Dati(stazione, righe, errore, quando)
    }

    companion object {
        /** Un aggiornamento chiesto mentre il widget è già attivo. */
        private val giro = MutableStateFlow(0L)

        /** Da chiamare quando cambia la stazione: aggiorna tutti i widget sul telefono. */
        suspend fun aggiorna(context: Context) {
            giro.update { it + 1 }
            runCatching { WidgetPartenze().updateAll(context) }
        }
    }
}

/** L'ultimo tabellone letto bene, in un file della cache: serve quando manca la rete. */
@Serializable
private data class UltimePartenze(val stazione: String, val quandoMs: Long, val righe: List<RigaTabellone>) {
    companion object {
        private const val MASSIMO_MS = 3 * 3_600_000L

        private fun file(context: Context) = File(context.cacheDir, "widget-partenze.json")

        fun scrivi(context: Context, u: UltimePartenze) {
            runCatching { file(context).writeText(Json.encodeToString(serializer(), u)) }
        }

        fun leggi(context: Context, stazione: String, adesso: Long): UltimePartenze? =
            runCatching { Json.decodeFromString(serializer(), file(context).readText()) }.getOrNull()
                ?.takeIf { it.stazione == stazione && adesso - it.quandoMs < MASSIMO_MS }
    }
}

/** Il tocco sull'ora: si aggiorna subito. */
class AggiornaWidgetPartenze : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) = WidgetPartenze.aggiorna(context)
}

class RicevitoreWidgetPartenze : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WidgetPartenze()
}

@Composable
private fun Contenuto(stazione: Stazione?, righe: List<RigaTabellone>, errore: Boolean, quando: Long) {
    // Il tocco apre il tabellone di questa stazione.
    val apri = Intent(LocalContext.current, MainActivity::class.java).setAction(Intent.ACTION_VIEW)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        .apply { if (stazione != null) putExtra(MainActivity.APRI, MainActivity.APRI_STAZIONE + stazione.codice + "|" + stazione.nome) }
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(20.dp)
            .padding(12.dp)
            .clickable(actionStartActivity(apri)),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = GlanceModifier.fillMaxWidth()) {
            Text(
                stazione?.nomeBello ?: Testi.t(Chiave.APP_NOME),
                maxLines = 1,
                style = TextStyle(fontWeight = FontWeight.Bold, fontSize = 14.sp, color = GlanceTheme.colors.onSurface),
                modifier = GlanceModifier.defaultWeight(),
            )
            Text(
                "↻ " + OraRoma.oraMinuti(quando),
                style = TextStyle(fontSize = 12.sp, color = GlanceTheme.colors.onSurfaceVariant),
                modifier = GlanceModifier.padding(start = 10.dp, top = 4.dp, bottom = 4.dp).clickable(actionRunCallback<AggiornaWidgetPartenze>()),
            )
        }
        Spacer(GlanceModifier.height(6.dp))
        when {
            stazione == null -> Testo(Testi.t(Chiave.NESSUNA_PREFERITA))
            errore -> Testo(Testi.t(Chiave.ERRORE_RETE))
            righe.isEmpty() -> Testo(Testi.t(Chiave.NESSUN_TRENO))
            else -> righe.forEach { RigaWidget(it) }
        }
    }
}

@Composable
private fun Testo(testo: String) {
    Text(testo, style = TextStyle(fontSize = 12.sp, color = GlanceTheme.colors.onSurfaceVariant))
}

@Composable
private fun RigaWidget(riga: RigaTabellone) {
    val (ritardo, colore) = when {
        riga.soppresso -> Testi.t(Chiave.SOPPRESSO) to Rosso
        riga.ritardo <= 0 -> TestoRitardo.numero(riga.ritardo) to Verde
        riga.ritardo < 10 -> Testi.t(Chiave.RITARDO_MINUTI, riga.ritardo.toString()) to Arancione
        else -> Testi.t(Chiave.RITARDO_MINUTI, riga.ritardo.toString()) to Rosso
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = GlanceModifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(riga.orario, style = TextStyle(fontWeight = FontWeight.Bold, fontSize = 15.sp, color = GlanceTheme.colors.onSurface))
        Spacer(GlanceModifier.width(6.dp))
        Text(ritardo, style = TextStyle(fontWeight = FontWeight.Bold, fontSize = 13.sp, color = colore))
        Spacer(GlanceModifier.width(8.dp))
        Text(
            riga.luogoBello,
            maxLines = 1,
            style = TextStyle(fontSize = 13.sp, color = GlanceTheme.colors.onSurface),
            modifier = GlanceModifier.defaultWeight(),
        )
        Text(
            riga.binario?.let { Testi.t(Chiave.BINARIO, it) } ?: "",
            style = TextStyle(fontSize = 12.sp, color = if (riga.binarioCambiato) Arancione else GlanceTheme.colors.onSurfaceVariant),
        )
    }
}
