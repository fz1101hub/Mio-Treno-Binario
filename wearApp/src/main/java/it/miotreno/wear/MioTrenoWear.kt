package it.miotreno.wear

import android.app.Application
import android.content.ComponentName
import android.content.Context
import androidx.wear.tiles.TileService
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import it.miotreno.core.dati.DatiUtente
import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.seguito.TrenoSeguito
import it.miotreno.core.sincro.Archivio
import it.miotreno.core.sincro.Registro
import it.miotreno.core.sincro.StatoSincronizzato
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.coroutines.resume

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

    /**
     * «Segui» dall'orologio: il treno va al telefono, che lo segue e manda gli avvisi (le sue notifiche arrivano anche al
     * polso). Vero se la consegna è partita.
     */
    suspend fun segui(treno: TrenoSeguito): Boolean {
        dati.segui(treno)
        return try {
            val richiesta = PutDataMapRequest.create(PERCORSO_DALL_OROLOGIO).apply {
                dataMap.putString("json", dati.registro.esporta())
                dataMap.putLong("quando", System.currentTimeMillis())
            }.asPutDataRequest().setUrgent()
            suspendCancellableCoroutine { c ->
                Wearable.getDataClient(this).putDataItem(richiesta)
                    .addOnSuccessListener { if (c.isActive) c.resume(true) }
                    .addOnFailureListener { if (c.isActive) c.resume(false) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
    }

    private fun idDispositivo(context: Context): String {
        val preferenze = context.getSharedPreferences("dispositivo", Context.MODE_PRIVATE)
        preferenze.getString("id", null)?.let { return it }
        val nuovo = "wear-" + UUID.randomUUID().toString().take(8)
        preferenze.edit().putString("id", nuovo).apply()
        return nuovo
    }
}

/** Il percorso dei dati che partono dall'orologio (dal telefono arrivano su «/registro»). */
const val PERCORSO_DALL_OROLOGIO = "/dall-orologio"

class ArchivioFile(private val file: File) : Archivio {
    override fun leggi(): String? = if (file.exists()) runCatching { file.readText() }.getOrNull() else null

    override fun scrivi(testo: String) {
        val temporaneo = File(file.parentFile, file.name + ".tmp")
        FileOutputStream(temporaneo).use { f ->
            f.write(testo.toByteArray())
            f.fd.sync()
        }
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
            // I dati si cambiano solo dal thread principale, come quando li tocca l'utente.
            runBlocking { withContext(Dispatchers.Main) { app.dati.registro.unisciDa(json) } }
            // Tile e complicazione mostrano la tratta o la stazione appena arrivate.
            TileService.getUpdater(this).requestUpdate(TilePartenze::class.java)
            ComplicationDataSourceUpdateRequester.create(this, ComponentName(this, ComplicazionePartenza::class.java)).requestUpdateAll()
        }
    }
}
