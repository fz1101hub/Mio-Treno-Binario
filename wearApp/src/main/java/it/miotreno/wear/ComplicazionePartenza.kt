package it.miotreno.wear

import android.app.PendingIntent
import android.content.Intent
import androidx.wear.watchface.complications.data.ColorRamp
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import it.miotreno.core.schermate.CorsaBreve
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi

/**
 * La complicazione della tavola M3-Orologio: l'orario del prossimo treno con il ritardo, dentro un anello che si colora
 * come il ritardo (verde, arancione, rosso). Nei quadranti senza anelli resta il testo, corto o lungo.
 */
class ComplicazionePartenza : SuspendingComplicationDataSourceService() {
    override fun getPreviewData(type: ComplicationType): ComplicationData? = dati(type, ESEMPIO)

    /** Senza rete null: resta il treno di prima, invece di «nessun treno». */
    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        val pagina = prossimiAlPolso(application as MioTrenoWear, 1)
        return if (pagina.errore) null else dati(request.complicationType, pagina.corse.firstOrNull())
    }

    private fun testo(s: String) = PlainComplicationText.Builder(s).build()

    private fun dati(tipo: ComplicationType, c: CorsaBreve?): ComplicationData? {
        val ora = c?.ora ?: "–"
        val ritardo = c?.ritardoTesto?.ifEmpty { null } ?: c?.sigla ?: Testi.t(Chiave.APP_NOME).take(7)
        val descrizione = testo(listOfNotNull(Testi.t(Chiave.PROSSIMI_TRENI), c?.ora, c?.luogo, c?.ritardoTesto).joinToString(" "))
        val apri = PendingIntent.getActivity(
            this, 1, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return when (tipo) {
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(testo(ora), descrizione)
                .setTitle(testo(ritardo)).setTapAction(apri).build()
            ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(
                testo(if (c == null) Testi.t(Chiave.NESSUN_TRENO) else listOf("$ora ${c.luogo}", ritardo).joinToString(" · ")), descrizione,
            ).apply { c?.binario?.let { setTitle(testo(Testi.t(Chiave.BINARIO, it))) } }.setTapAction(apri).build()
            ComplicationType.RANGED_VALUE -> {
                val colore = c?.gravita?.argb ?: 0xFFB9C9C1.toInt()
                RangedValueComplicationData.Builder(value = 1f, min = 0f, max = 1f, contentDescription = descrizione)
                    .setText(testo(ora)).setTitle(testo(ritardo)).setColorRamp(ColorRamp(intArrayOf(colore, colore), interpolated = false))
                    .setTapAction(apri).build()
            }
            else -> null
        }
    }

    private companion object {
        val ESEMPIO = CorsaBreve(
            "esempio", "17:40", "Frecciarossa 9518", "FR 9518", "Torino P. Nuova", "12", null, binarioConfermato = true, ritardo = 5, soppresso = false, quandoMs = 0L,
        )
    }
}
