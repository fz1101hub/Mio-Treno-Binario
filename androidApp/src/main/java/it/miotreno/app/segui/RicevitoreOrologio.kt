package it.miotreno.app.segui

import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService
import it.miotreno.app.MioTrenoApp
import it.miotreno.core.tempo.adessoMs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

/** «Segui» toccato sull'orologio Wear OS: il telefono unisce i dati e comincia a seguire quel treno. */
class RicevitoreOrologio : WearableListenerService() {
    override fun onDataChanged(eventi: DataEventBuffer) {
        val app = applicationContext as MioTrenoApp
        for (evento in eventi) {
            if (evento.type != DataEvent.TYPE_CHANGED || evento.dataItem.uri.path != PERCORSO) continue
            val json = DataMapItem.fromDataItem(evento.dataItem).dataMap.getString("json") ?: continue
            // Questo servizio gira su un thread suo: i dati si cambiano solo da quello principale, come quando li tocca l'utente.
            runBlocking {
                withContext(Dispatchers.Main) {
                    val prima = app.dati.trenoSeguito(adessoMs())
                    app.dati.registro.unisciDa(json)
                    val dopo = app.dati.trenoSeguito(adessoMs())
                    if (dopo != null && dopo != prima) ServizioSegui.programmaDaLontano(this@RicevitoreOrologio, dopo)
                }
            }
        }
    }

    private companion object {
        const val PERCORSO = "/dall-orologio"
    }
}
