package it.miotreno.app.widget

import it.miotreno.core.fonti.TabelloneCompleto
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.actionStartActivity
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
import androidx.glance.unit.ColorProvider
import it.miotreno.app.MainActivity
import it.miotreno.app.MioTrenoApp
import it.miotreno.core.modello.RigaTabellone
import it.miotreno.core.modello.Stazione
import it.miotreno.core.modello.TipoTabellone
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CancellationException
import java.util.Locale

/**
 * Widget "Prossime partenze": la stazione aperta per ultima (o la prima preferita) con i prossimi
 * tre treni, ritardo prima di tutto e binario. Si aggiorna ogni 30 minuti e ogni volta che si apre l'app.
 */
class WidgetPartenze : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Testi.lingua = Lingua.daCodice(Locale.getDefault().language)
        val app = context.applicationContext as MioTrenoApp
        val stazione = app.dati.ultimaStazione ?: app.dati.stazioniPreferite().firstOrNull()
        var errore = false
        val righe: List<RigaTabellone> = if (stazione == null) {
            emptyList()
        } else {
            try {
                TabelloneCompleto.carica(app.viaggiaTreno, app.monitorRfi, TipoTabellone.PARTENZE, stazione, adessoMs()).take(3)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errore = true
                emptyList()
            }
        }
        val quando = adessoMs()
        provideContent {
            GlanceTheme {
                Contenuto(stazione, righe, errore, quando)
            }
        }
    }

    companion object {
        /** Da chiamare quando cambia la stazione: aggiorna tutti i widget sul telefono. */
        suspend fun aggiorna(context: Context) {
            runCatching { WidgetPartenze().updateAll(context) }
        }
    }
}

class RicevitoreWidgetPartenze : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WidgetPartenze()
}

private val Verde = ColorProvider(Color(0xFF00703E))
private val Arancione = ColorProvider(Color(0xFF8F4F14))
private val Rosso = ColorProvider(Color(0xFFB3261E))

@Composable
private fun Contenuto(stazione: Stazione?, righe: List<RigaTabellone>, errore: Boolean, quando: Long) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(20.dp)
            .padding(12.dp)
            .clickable(actionStartActivity<MainActivity>()),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = GlanceModifier.fillMaxWidth()) {
            Text(
                stazione?.nomeBello ?: Testi.t(Chiave.APP_NOME),
                maxLines = 1,
                style = TextStyle(fontWeight = FontWeight.Bold, fontSize = 14.sp, color = GlanceTheme.colors.onSurface),
                modifier = GlanceModifier.defaultWeight(),
            )
            Text(
                OraRoma.oraMinuti(quando),
                style = TextStyle(fontSize = 12.sp, color = GlanceTheme.colors.onSurfaceVariant),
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
        riga.ritardo <= 0 -> "0′" to Verde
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
