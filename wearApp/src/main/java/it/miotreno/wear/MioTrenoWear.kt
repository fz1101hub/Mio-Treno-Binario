package it.miotreno.wear

import android.app.Application
import android.content.Context
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService
import it.miotreno.core.dati.DatiUtente
import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.sincro.Archivio
import it.miotreno.core.sincro.Registro
import it.miotreno.core.sincro.StatoSincronizzato
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.util.UUID

class MioTrenoWear : Application() {
    lateinit var dati: DatiUtente
        private set
    val viaggiaTreno: ViaggiaTreno by lazy { ViaggiaTreno() }
    val leFrecce: LeFrecce by lazy { LeFrecce() }

    private val _stato = MutableStateFlow(StatoSincronizzato())
    val stato: StateFlow<StatoSincronizzato> get() = _stato

    override fun onCreate() {
        super.onCreate()
        val registro = Registro(ArchivioFile(File(filesDir, "dati.json")), idDispositivo(this))
        dati = DatiUtente(registro)
        registro.osserva { _stato.value = it }
    }

    private fun idDispositivo(context: Context): String {
        val preferenze = context.getSharedPreferences("dispositivo", Context.MODE_PRIVATE)
        preferenze.getString("id", null)?.let { return it }
        val nuovo = "wear-" + UUID.randomUUID().toString().take(8)
        preferenze.edit().putString("id", nuovo).apply()
        return nuovo
    }
}

class ArchivioFile(private val file: File) : Archivio {
    override fun leggi(): String? = if (file.exists()) runCatching { file.readText() }.getOrNull() else null

    override fun scrivi(testo: String) {
        val temporaneo = File(file.parentFile, file.name + ".tmp")
        temporaneo.writeText(testo)
        if (!temporaneo.renameTo(file)) {
            file.writeText(testo)
            temporaneo.delete()
        }
    }
}

/** Riceve i dati dal telefono e li unisce a quelli dell'orologio (vince la modifica più recente). */
class RicevitoreDati : WearableListenerService() {
    override fun onDataChanged(eventi: DataEventBuffer) {
        val app = applicationContext as MioTrenoWear
        for (evento in eventi) {
            if (evento.type != DataEvent.TYPE_CHANGED) continue
            val elemento = evento.dataItem
            if (elemento.uri.path != "/registro") continue
            val json = DataMapItem.fromDataItem(elemento).dataMap.getString("json") ?: continue
            app.dati.registro.unisciDa(json)
        }
    }
}
