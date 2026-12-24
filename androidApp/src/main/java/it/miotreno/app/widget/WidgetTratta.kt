package it.miotreno.app.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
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
import androidx.glance.text.TextAlign
import androidx.glance.text.TextDecoration
import androidx.glance.text.TextStyle
import it.miotreno.app.MainActivity
import it.miotreno.app.MioTrenoApp
import it.miotreno.core.schermate.CorsaBreve
import it.miotreno.core.schermate.GravitaRitardo
import it.miotreno.core.schermate.OpzioniWidget
import it.miotreno.core.schermate.PaginaPolso
import it.miotreno.core.schermate.SchedaWidget
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

/** Quanti treni si scaricano: un widget alto ne mostra di più. */
private const val MASSIMO = 4

/** Un aggiornamento chiesto mentre il widget è già attivo: cambia il numero e il contenuto si ricarica. */
private val giro = MutableStateFlow(0L)

/** Le scelte dei widget, sul telefono: ogni widget ha le sue, quelli nuovi partono da quelle della schermata (id 0). */
object ScelteWidget {
    const val MODELLO = 0

    private fun preferenze(context: Context) = context.getSharedPreferences("widget_tratta", Context.MODE_PRIVATE)

    fun leggi(context: Context, id: Int): OpzioniWidget {
        val p = preferenze(context)
        return OpzioniWidget.decodifica(p.getString(id.toString(), null)) ?: OpzioniWidget.decodifica(p.getString(MODELLO.toString(), null)) ?: OpzioniWidget()
    }

    fun scrivi(context: Context, id: Int, o: OpzioniWidget) {
        preferenze(context).edit().putString(id.toString(), o.codifica()).apply()
    }

    fun togli(context: Context, id: Int) {
        preferenze(context).edit().remove(id.toString()).apply()
    }
}

/**
 * «Widget della tratta» come nella tavola M3-Widget: ora, treno, binario e ritardo dei prossimi treni. Nelle ore dei
 * pendolari si aggiorna ogni quarto d'ora; un tocco sull'ora in alto lo aggiorna, uno sui treni apre le Partenze.
 */
class WidgetTratta : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val primo = giro.value
        val idWidget = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val iniziale = Dati.carica(context, idWidget)
        provideContent {
            val adesso by giro.collectAsState()
            var dati by remember { mutableStateOf(iniziale) }
            LaunchedEffect(adesso) { if (adesso != primo) dati = Dati.carica(context, idWidget).oppure(dati) }
            ContenutoTratta(dati)
        }
    }

    companion object {
        /** Da chiamare quando cambiano le tratte o le scelte del widget. */
        suspend fun aggiorna(context: Context) {
            giro.update { it + 1 }
            runCatching { WidgetTratta().updateAll(context) }
        }

        /** Come [aggiorna], uscendo dalla schermata delle scelte. */
        fun aggiornaDopo(context: Context) {
            CoroutineScope(Dispatchers.Default).launch { aggiorna(context.applicationContext) }
        }
    }
}

private class Dati(val pagina: PaginaPolso, val opzioni: OpzioniWidget, val trattaId: String?, val quando: Long) {
    /** Senza rete restano i treni di [prima] che devono ancora partire, con l'ora in cui sono stati letti. */
    fun oppure(prima: Dati): Dati {
        if (!pagina.errore || pagina.titolo != prima.pagina.titolo) return this
        val restano = prima.pagina.corse.filter { it.quandoMs > quando - 60_000L }
        return if (restano.isEmpty()) this else Dati(PaginaPolso(pagina.titolo, restano, false), opzioni, trattaId, prima.quando)
    }

    companion object {
        suspend fun carica(context: Context, id: Int): Dati {
            Testi.lingua = Lingua.daCodice(Locale.getDefault().language)
            val app = context.applicationContext as MioTrenoApp
            val o = ScelteWidget.leggi(context, id)
            val tratte = app.dati.tratte()
            val adesso = adessoMs()
            val pagina = withTimeoutOrNull(25_000) {
                SchedaWidget.pagina(app.leFrecce, app.viaggiaTreno, o, tratte, app.dati.ritornoDalle13, MASSIMO, adesso)
            } ?: PaginaPolso(SchedaWidget.intestazione(o, SchedaWidget.verso(o, tratte, app.dati.ritornoDalle13, adesso)), emptyList(), true)
            return Dati(pagina, o, SchedaWidget.tratta(o, tratte)?.id, adesso)
        }
    }
}

/** Il tocco sull'ora: si aggiorna subito. */
class AggiornaWidgetTratta : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) = WidgetTratta.aggiorna(context)
}

class RicevitoreWidgetTratta : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WidgetTratta()

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        OrologioWidget.programma(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        appWidgetIds.forEach { ScelteWidget.togli(context, it) }
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        OrologioWidget.annulla(context)
    }
}

/** Dal lunedì al venerdì 6:30–9:30 e 17:00–20:00, ogni 15 minuti (sveglie inesatte: nessun permesso speciale). */
object OrologioWidget {
    private fun intento(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, 9, Intent(context, RicevitoreOrologioWidget::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun programma(context: Context) {
        val allarmi = context.getSystemService(AlarmManager::class.java) ?: return
        // RTC senza «WAKEUP»: a schermo spento il widget non serve, si aggiorna appena il telefono si sveglia.
        allarmi.set(AlarmManager.RTC, SchedaWidget.prossimoAggiornamentoMs(adessoMs()), intento(context))
    }

    fun annulla(context: Context) {
        context.getSystemService(AlarmManager::class.java)?.cancel(intento(context))
    }
}

class RicevitoreOrologioWidget : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val presenti = AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, RicevitoreWidgetTratta::class.java))
        if (presenti.isEmpty()) return
        OrologioWidget.programma(context)
        val attesa = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                WidgetTratta.aggiorna(context.applicationContext)
            } finally {
                attesa.finish()
            }
        }
    }
}

private val Fondo = ColorProvider(day = Color(0xFFFCFCFC), night = Color(0xFF1A211E))
private val TestoForte = ColorProvider(day = Color(0xFF17241F), night = Color(0xFFE6EFEA))
private val TestoPiano = ColorProvider(day = Color(0xFF3F5249), night = Color(0xFFB4C4BC))
private val Linea = ColorProvider(day = Color(0xFFE1E8E4), night = Color(0xFF2E3833))
internal val Verde = ColorProvider(day = Color(0xFF00703E), night = Color(0xFF7FDBB5))
internal val Arancione = ColorProvider(day = Color(0xFF8F4F14), night = Color(0xFFFFB86B))
internal val Rosso = ColorProvider(day = Color(0xFFB3261E), night = Color(0xFFFFB4AB))
private val BinarioFondo = ColorProvider(day = Color(0xFFD8F4EA), night = Color(0xFF0F3B2B))
private val BinarioTesto = ColorProvider(day = Color(0xFF00513A), night = Color(0xFF7EE2B0))
private val CambiatoFondo = ColorProvider(day = Color(0xFFFFF1E2), night = Color(0xFF4A2A0A))
private val PrevistoFondo = ColorProvider(day = Color(0xFF74857D), night = Color(0xFF8A9B93))

@Composable
private fun ContenutoTratta(d: Dati) {
    val contesto = LocalContext.current
    val apri = Intent(contesto, MainActivity::class.java).setAction(Intent.ACTION_VIEW).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        .putExtra(MainActivity.APRI, MainActivity.APRI_PARTENZE + d.trattaId.orEmpty())
    val misura = LocalSize.current
    val righe = ((misura.height.value - 46) / 35).toInt().coerceIn(1, MASSIMO)
    Column(GlanceModifier.fillMaxSize().background(Fondo).cornerRadius(22.dp).padding(horizontal = 14.dp, vertical = 10.dp)) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                d.pagina.titolo ?: Testi.t(Chiave.APP_NOME), maxLines = 1,
                style = TextStyle(fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TestoForte),
                modifier = GlanceModifier.defaultWeight().clickable(actionStartActivity(apri)),
            )
            Text(
                "↻ " + OraRoma.oraMinuti(d.quando), style = TextStyle(fontSize = 11.sp, color = TestoPiano),
                modifier = GlanceModifier.padding(start = 10.dp, top = 5.dp, bottom = 5.dp).clickable(actionRunCallback<AggiornaWidgetTratta>()),
            )
        }
        Column(GlanceModifier.fillMaxSize().clickable(actionStartActivity(apri))) {
            val messaggio = when {
                d.pagina.titolo == null -> Testi.t(Chiave.NESSUNA_TRATTA)
                d.pagina.errore -> Testi.t(Chiave.ERRORE_RETE)
                d.pagina.corse.isEmpty() -> Testi.t(Chiave.NESSUN_TRENO)
                else -> null
            }
            if (messaggio != null) {
                Text(messaggio, maxLines = 3, style = TextStyle(fontSize = 13.sp, color = TestoPiano), modifier = GlanceModifier.padding(top = 6.dp))
            } else {
                d.pagina.corse.take(righe).forEach { RigaTratta(it, d.opzioni.binario) }
            }
        }
    }
}

@Composable
private fun RigaTratta(c: CorsaBreve, conBinario: Boolean) {
    val colore = when (c.gravita) {
        GravitaRitardo.MOLTO -> Rosso
        GravitaRitardo.POCO -> Arancione
        else -> Verde
    }
    val binario = c.binario
    val prima = c.binarioPrima
    val barrato = if (c.soppresso) TextDecoration.LineThrough else TextDecoration.None
    Column(GlanceModifier.fillMaxWidth()) {
        Spacer(GlanceModifier.fillMaxWidth().height(1.dp).background(Linea))
        Row(GlanceModifier.fillMaxWidth().height(34.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                c.ora, maxLines = 1, style = TextStyle(fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TestoForte, textDecoration = barrato),
                modifier = GlanceModifier.width(50.dp),
            )
            Text(c.treno, maxLines = 1, style = TextStyle(fontSize = 13.sp, color = TestoPiano), modifier = GlanceModifier.defaultWeight())
            if (conBinario && binario != null) {
                if (prima != null) {
                    Text(prima, style = TextStyle(fontSize = 11.sp, color = TestoPiano, textDecoration = TextDecoration.LineThrough))
                    Spacer(GlanceModifier.width(6.dp))
                }
                when {
                    prima != null -> CasellaBinario(binario, CambiatoFondo, Arancione)
                    c.binarioConfermato -> CasellaBinario(binario, BinarioFondo, BinarioTesto)
                    // Previsto: solo il bordo, fatto con due riquadri uno dentro l'altro.
                    else -> Box(GlanceModifier.background(PrevistoFondo).cornerRadius(6.dp).padding(1.dp)) { CasellaBinario(binario, Fondo, TestoPiano) }
                }
            }
            Text(
                c.ritardoTesto, maxLines = 1,
                style = TextStyle(fontWeight = FontWeight.Bold, fontSize = if (c.soppresso) 12.sp else 15.sp, color = colore, textAlign = TextAlign.End),
                modifier = GlanceModifier.width(if (c.soppresso) 74.dp else 48.dp),
            )
        }
    }
}

@Composable
private fun CasellaBinario(numero: String, fondo: androidx.glance.unit.ColorProvider, testo: androidx.glance.unit.ColorProvider) {
    Box(GlanceModifier.background(fondo).cornerRadius(6.dp).padding(horizontal = 6.dp, vertical = 2.dp), contentAlignment = Alignment.Center) {
        Text(numero, maxLines = 1, style = TextStyle(fontWeight = FontWeight.Bold, fontSize = 12.sp, color = testo))
    }
}
