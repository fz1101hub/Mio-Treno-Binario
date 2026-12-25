package it.miotreno.app.registro

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import it.miotreno.app.MioTrenoApp
import it.miotreno.app.promemoria.SveglieInesatte
import it.miotreno.core.puntualita.GiornoTreno
import it.miotreno.core.puntualita.RegistroPreferiti
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/**
 * «Registra i miei preferiti» (tavola M3-Puntualita): ogni sera verso le 23:40 guarda com'è andata la corsa di oggi
 * di ogni treno preferito e la scrive in un file sul telefono. Si tiene un anno; si cancella dalla schermata.
 */
object ControlloRegistro {
    const val NOME = "registro"
    private const val FILE = "registro_preferiti.tsv"

    private fun file(context: Context) = File(context.filesDir, FILE)

    fun leggi(context: Context): List<GiornoTreno> =
        runCatching { RegistroPreferiti.leggi(file(context).readText()) }.getOrDefault(emptyList())

    /** Aggiunge i giorni di un file di «Esporta tutti i dati»; vero se ce n'erano di nuovi. */
    fun unisciFile(context: Context, testo: String): Boolean {
        val insieme = RegistroPreferiti.unisciFile(testo, leggi(context), adessoMs()) ?: return false
        file(context).writeText(RegistroPreferiti.scrivi(insieme))
        return true
    }

    fun cancellaTutto(context: Context) {
        file(context).delete()
    }

    private fun intento(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, 3, Intent(context, RicevitoreRegistro::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun programma(context: Context) {
        SveglieInesatte.metti(context, NOME, prossimo(adessoMs()), intento(context))
    }

    /** Aprendo l'app la sera: se la sveglia delle 23:40 non arriva (telefono spento), qualcosa di oggi c'è già. */
    suspend fun controllaAllApertura(context: Context) {
        if (OraRoma.daEpoch(adessoMs()).ora >= 12) controlla(context)
    }

    fun annulla(context: Context) {
        SveglieInesatte.togli(context, NOME, intento(context))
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
        val nuovi = withTimeoutOrNull(8_000) { withContext(Dispatchers.IO) { RegistroPreferiti.diStasera(app.viaggiaTreno, treni, adesso) } }.orEmpty()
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
        SveglieInesatte.arrivata(context, ControlloRegistro.NOME)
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
