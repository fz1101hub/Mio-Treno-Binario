package it.miotreno.wear

import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi

/** Complicazione per il quadrante: orario del prossimo treno e, sopra, il ritardo. */
class ComplicazionePartenza : SuspendingComplicationDataSourceService() {
    override fun getPreviewData(type: ComplicationType): ComplicationData? =
        if (type == ComplicationType.SHORT_TEXT) dati("17:40", "+5′") else null

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        if (request.complicationType != ComplicationType.SHORT_TEXT) return null
        val prossimi = Prossimi.carica(application as MioTrenoWear, 1)
        val riga = prossimi.righe.firstOrNull() ?: return dati("–", Testi.t(Chiave.APP_NOME).take(7))
        return dati(riga.orario, ritardoBreve(riga))
    }

    private fun dati(orario: String, ritardo: String): ComplicationData =
        ShortTextComplicationData.Builder(
            PlainComplicationText.Builder(orario).build(),
            PlainComplicationText.Builder(Testi.t(Chiave.PROSSIMI_TRENI) + " " + orario + " " + ritardo).build(),
        )
            .setTitle(PlainComplicationText.Builder(ritardo).build())
            .build()
}
