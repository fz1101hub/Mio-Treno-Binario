package it.miotreno.app.registro

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import it.miotreno.app.MioTrenoApp
import it.miotreno.core.puntualita.GiornoTreno
import it.miotreno.core.puntualita.RegistroPreferiti
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/**
 * «Registra i miei preferiti» (tavola M3-Puntualita): ogni sera verso le 23:40 guarda com'è andata la corsa di oggi
 * di ogni treno preferito e la scrive in un file sul telefono. Si tiene un anno; si cancella dalla schermata.
 */
object ControlloRegistro {
    private const val FILE = "registro_preferiti.tsv"

    private fun file(context: Context) = File(context.filesDir, FILE)

    fun leggi(context: Context): List<GiornoTreno> =
        runCatching { RegistroPreferiti.leggi(file(context).readText()) }.getOrDefault(emptyList())

    fun cancellaTutto(context: Context) {
        file(context).delete()
    }

    private fun intento(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, 3, Intent(context, RicevitoreRegistro::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun programma(context: Context) {
        val allarmi = context.getSystemService(AlarmManager::class.java) ?: return
        allarmi.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, prossimo(adessoMs()), intento(context))
    }

    fun annulla(context: Context) {
        context.getSystemService(AlarmManager::class.java)?.cancel(intento(context))
    }

    /** Le 23:40 di oggi, o di domani se sono passate. */
    private fun prossimo(adessoMs: Long): Long {
        val d = OraRoma.daEpoch(adessoMs)
        val oggi = OraRoma.aEpoch(d.anno, d.mese, d.giorno, 23, 40)
        if (oggi > adessoMs + 60_000L) return oggi
        val domani = OraRoma.daEpoch(oggi + 86_400_000L + 3_600_000L)
        return OraRoma.aEpoch(domani.anno, domani.mese, domani.giorno, 23, 40)
    }

    /** Il controllo della sera: al massimo 8 secondi, i treni in parallelo. */
    suspend fun controlla(context: Context) {
        val app = context.applicationContext as MioTrenoApp
        if (!app.locali.registraPreferiti) return
        val adesso = adessoMs()
        val treni = app.dati.treniPreferiti()
        if (treni.isEmpty()) return
        val nuovi = withTimeoutOrNull(8_000) {
            withContext(Dispatchers.IO) {
                treni.map { t ->
                    async {
                        runCatching { app.viaggiaTreno.andamentoDiOggi(t.numero) }.getOrNull()
                            ?.let { RegistroPreferiti.daAndamento(it, t, adesso) }
                    }
                }.awaitAll().filterNotNull()
            }
        }.orEmpty()
        if (nuovi.isEmpty()) return
        withContext(Dispatchers.IO) {
            val tutto = RegistroPreferiti.aggiungi(leggi(context), nuovi, adesso)
            file(context).writeText(RegistroPreferiti.scrivi(tutto))
        }
    }
}

/** La sveglia delle 23:40 e il riavvio del telefono (che cancella le sveglie). */
class RicevitoreRegistro : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as MioTrenoApp
        if (!app.locali.registraPreferiti) return
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            ControlloRegistro.programma(context)
            return
        }
        val inAttesa = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Main).launch {
            try {
                ControlloRegistro.controlla(context)
            } finally {
                ControlloRegistro.programma(context)
                inAttesa.finish()
            }
        }
    }
}
