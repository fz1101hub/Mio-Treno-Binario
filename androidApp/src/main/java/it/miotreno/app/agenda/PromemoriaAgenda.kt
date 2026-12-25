package it.miotreno.app.agenda

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import it.miotreno.app.MainActivity
import it.miotreno.app.MioTrenoApp
import it.miotreno.app.promemoria.Promemoria
import it.miotreno.app.promemoria.SveglieInesatte
import it.miotreno.core.agenda.ViaggioInProgramma
import it.miotreno.core.schermate.SchedaAgenda
import it.miotreno.core.schermate.trovaFermata
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

/** I promemoria dei viaggi in programma: una sveglia per il prossimo (esatta, se Android lo permette); poi quello dopo. */
object PromemoriaAgenda {
    const val NOME = "agenda"
    private const val PREFERENZE = "agenda"
    private const val FATTI = "fatti"

    private fun intento(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, 13, Intent(context, RicevitoreAgenda::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun aggiorna(context: Context, viaggi: List<ViaggioInProgramma>) {
        val quando = viaggi.mapNotNull { it.promemoriaMs(adessoMs()) }.minOrNull()
        if (quando == null) SveglieInesatte.nessuna(context, NOME, intento(context))
        else SveglieInesatte.metti(context, NOME, quando, intento(context))
    }

    /** Con i minuti: cambiando «2 ore prima» in «30 minuti prima» il promemoria arriva di nuovo. */
    private fun nome(v: ViaggioInProgramma) = v.id + "|" + v.promemoria

    /** I viaggi il cui promemoria è appena passato (la sveglia può arrivare un po' dopo), una volta sola ciascuno. */
    fun daRicordare(context: Context, viaggi: List<ViaggioInProgramma>, adessoMs: Long): List<ViaggioInProgramma> {
        val preferenze = context.getSharedPreferences(PREFERENZE, Context.MODE_PRIVATE)
        val fatti = preferenze.getStringSet(FATTI, null).orEmpty()
        val nuovi = viaggi.filter { v ->
            v.promemoria > 0 && v.partenzaMs > adessoMs && v.partenzaMs - v.promemoria * 60_000L <= adessoMs + 60_000L && nome(v) !in fatti
        }
        if (nuovi.isNotEmpty()) preferenze.edit().putStringSet(FATTI, (fatti.filter { id -> viaggi.any { nome(it) == id } } + nuovi.map(::nome)).toSet()).apply()
        return nuovi
    }
}

class RicevitoreAgenda : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as MioTrenoApp
        val adesso = adessoMs()
        val viaggi = app.dati.viaggiInProgramma(adesso)
        // Alla riaccensione del telefono si recupera quello scaduto mentre era spento.
        val adessoTocca = PromemoriaAgenda.daRicordare(context, viaggi, adesso)
        SveglieInesatte.arrivata(context, PromemoriaAgenda.NOME)
        PromemoriaAgenda.aggiorna(context, viaggi)
        if (adessoTocca.isEmpty()) return
        Testi.lingua = Lingua.daCodice(Locale.getDefault().language)
        val attesa = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                for (v in adessoTocca) {
                    // Con la rete, anche il ritardo e il binario di adesso.
                    val trovati = withTimeoutOrNull(8_000) { runCatching { app.viaggiaTreno.andamentiPerSigla(v.sigla, v.numero) }.getOrNull() }.orEmpty()
                    val a = trovati.firstOrNull { x -> x.fermate.any { it.partenzaProgrammataMs == v.partenzaMs } } ?: trovati.firstOrNull()
                    val sali = a?.fermate?.let { f -> f.getOrNull(trovaFermata(f, v.da)) }
                    Promemoria.mostra(
                        context, 700 + (v.numero % 300), SchedaAgenda.notificaTitolo(v),
                        SchedaAgenda.notificaTesto(v, a?.takeIf { !it.nonPartito || it.ritardo > 0 }?.ritardo, sali?.binario), MainActivity.APRI_TRENO + v.numero,
                        silenziosa = app.locali.inSilenzio(adesso),
                    )
                }
            } finally {
                attesa.finish()
            }
        }
    }
}
