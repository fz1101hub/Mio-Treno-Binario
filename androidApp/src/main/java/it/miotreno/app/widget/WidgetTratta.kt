package it.miotreno.app.widget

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
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.ProssimiTreni
import it.miotreno.core.tratte.ProssimoTreno
import it.miotreno.core.tratte.Tratta
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

/**
 * Widget "La tua tratta": i prossimi tre treni della prima tratta salvata, con ritardo e binario.
 * La mattina l'andata, dalle 13 il ritorno. Si aggiorna ogni 30 minuti e quando cambiano le tratte.
 */
class WidgetTratta : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Testi.lingua = Lingua.daCodice(Locale.getDefault().language)
        val app = context.applicationContext as MioTrenoApp
        val quando = adessoMs()
        val tratta = app.dati.tratte().firstOrNull()?.versoDelMomento(quando, app.dati.ritornoDalle13)
        var errore = false
        val treni: List<ProssimoTreno> = if (tratta == null) {
            emptyList()
        } else {
            try {
                withTimeoutOrNull(25_000) { ProssimiTreni.cerca(app.leFrecce, app.viaggiaTreno, tratta, 3) }
                    ?: emptyList<ProssimoTreno>().also { errore = true }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errore = true
                emptyList()
            }
        }
        provideContent {
            GlanceTheme {
                ContenutoTratta(tratta, treni, errore, quando)
            }
        }
    }

    companion object {
        /** Da chiamare quando cambiano le tratte salvate. */
        suspend fun aggiorna(context: Context) {
            runCatching { WidgetTratta().updateAll(context) }
        }
    }
}

class RicevitoreWidgetTratta : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WidgetTratta()
}

private val VerdeT = ColorProvider(Color(0xFF00703E))
private val ArancioneT = ColorProvider(Color(0xFF8F4F14))
private val RossoT = ColorProvider(Color(0xFFB3261E))

@Composable
private fun ContenutoTratta(tratta: Tratta?, treni: List<ProssimoTreno>, errore: Boolean, quando: Long) {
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
                tratta?.nome ?: Testi.t(Chiave.APP_NOME),
                maxLines = 1,
                style = TextStyle(fontWeight = FontWeight.Bold, fontSize = 14.sp, color = GlanceTheme.colors.onSurface),
                modifier = GlanceModifier.defaultWeight(),
            )
            Text(OraRoma.oraMinuti(quando), style = TextStyle(fontSize = 12.sp, color = GlanceTheme.colors.onSurfaceVariant))
        }
        Spacer(GlanceModifier.height(6.dp))
        when {
            tratta == null -> TestoTratta(Testi.t(Chiave.NESSUNA_TRATTA))
            errore -> TestoTratta(Testi.t(Chiave.ERRORE_RETE))
            treni.isEmpty() -> TestoTratta(Testi.t(Chiave.NESSUN_TRENO))
            else -> treni.forEach { RigaTratta(it) }
        }
    }
}

@Composable
private fun TestoTratta(testo: String) {
    Text(testo, maxLines = 3, style = TextStyle(fontSize = 12.sp, color = GlanceTheme.colors.onSurfaceVariant))
}

@Composable
private fun RigaTratta(p: ProssimoTreno) {
    val ritardo = p.ritardo
    val (etichetta, colore) = when {
        p.soppresso -> Testi.t(Chiave.SOPPRESSO) to RossoT
        ritardo == null -> "" to VerdeT
        ritardo <= 0 -> "0′" to VerdeT
        ritardo < 10 -> Testi.t(Chiave.RITARDO_MINUTI, ritardo.toString()) to ArancioneT
        else -> Testi.t(Chiave.RITARDO_MINUTI, ritardo.toString()) to RossoT
    }
    val s = p.soluzione
    Row(verticalAlignment = Alignment.CenterVertically, modifier = GlanceModifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(
            "${s.partenza}–${s.arrivo}",
            style = TextStyle(fontWeight = FontWeight.Bold, fontSize = 15.sp, color = GlanceTheme.colors.onSurface),
        )
        Spacer(GlanceModifier.width(6.dp))
        if (etichetta.isNotEmpty()) {
            Text(etichetta, style = TextStyle(fontWeight = FontWeight.Bold, fontSize = 13.sp, color = colore))
            Spacer(GlanceModifier.width(6.dp))
        }
        Text(
            Formati.cambi(s.cambi),
            maxLines = 1,
            style = TextStyle(fontSize = 12.sp, color = GlanceTheme.colors.onSurfaceVariant),
            modifier = GlanceModifier.defaultWeight(),
        )
        Text(
            p.binario?.let { Testi.t(Chiave.BINARIO, it) } ?: "",
            style = TextStyle(fontSize = 12.sp, color = GlanceTheme.colors.onSurfaceVariant),
        )
    }
}
