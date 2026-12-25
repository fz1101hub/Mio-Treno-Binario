package it.miotreno.wear

import android.app.Application
import android.content.ComponentName
import android.content.Context
import androidx.wear.tiles.TileService
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import com.google.android.gms.tasks.Task
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import it.miotreno.core.dati.DatiUtente
import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.schermate.Polso
import it.miotreno.core.seguito.TrenoSeguito
import it.miotreno.core.sincro.Archivio
import it.miotreno.core.sincro.Registro
import it.miotreno.core.sincro.StatoSincronizzato
import it.miotreno.core.tratte.CalcoloSalvato
import it.miotreno.core.tratte.ProssimiTreni
import it.miotreno.core.tratte.ProssimoTreno
import it.miotreno.core.tratte.Tratta
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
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
        usaViaggi()
        // Appena installata: il telefono ha già lasciato i dati e non li rimanda finché non cambiano.
        Wearable.getDataClient(this).dataItems.addOnSuccessListener { elementi ->
            for (e in elementi) runCatching { ricevi(e.uri.path, DataMapItem.fromDataItem(e).dataMap) }
            elementi.release()
        }
    }

    /** I dati arrivati dal telefono; vero se era roba per noi. Dal thread principale, come quando li tocca l'utente. */
    fun ricevi(percorso: String?, mappa: DataMap): Boolean {
        when (percorso) {
            "/registro" -> dati.registro.unisciDa(mappa.getString("json") ?: return false)
            "/viaggi" -> salvaViaggi(mappa.getString("testo") ?: return false)
            else -> return false
        }
        // Tile e complicazione mostrano la tratta o la stazione appena arrivate.
        TileService.getUpdater(this).requestUpdate(TilePartenze::class.java)
        ComplicationDataSourceUpdateRequester.create(this, ComponentName(this, ComplicazionePartenza::class.java)).requestUpdateAll()
        return true
    }

    private val fileViaggi by lazy { ArchivioFile(File(filesDir, "viaggi.txt")) }

    /** I viaggi delle tue tratte che il telefono ha già calcolato: Italo, ferrovie regionali, treni francesi. */
    private fun usaViaggi() {
        ProssimiTreni.calcolo = CalcoloSalvato(fileViaggi.leggi())
    }

    fun salvaViaggi(testo: String) {
        fileViaggi.scrivi(testo)
        usaViaggi()
    }

    /**
     * I prossimi treni di [tratta]. Quelli con i ritardi in un flusso pesante (i francesi) li cerca il telefono, che risponde
     * con meno di 2 KB; se non è vicino o non risponde, l'orologio fa da solo.
     */
    suspend fun treni(tratta: Tratta, quanti: Int): List<ProssimoTreno> =
        dalTelefono(tratta, quanti) ?: Polso.treni(leFrecce, viaggiaTreno, tratta, quanti)

    suspend fun dalTelefono(tratta: Tratta, quanti: Int): List<ProssimoTreno>? {
        val serve = withContext(Dispatchers.Default) { Polso.serveIlTelefono(tratta, System.currentTimeMillis()) }
        if (!serve) return null
        val risposta = withTimeoutOrNull(ATTESA_TELEFONO_MS) {
            try {
                val telefono = Wearable.getNodeClient(this@MioTrenoWear).connectedNodes.esito()?.firstOrNull { it.isNearby } ?: return@withTimeoutOrNull null
                Wearable.getMessageClient(this@MioTrenoWear).sendRequest(telefono.id, PERCORSO_TRENI, Polso.domanda(tratta, quanti).toByteArray()).esito()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
        }
        return Polso.daRisposta(risposta?.decodeToString())
    }

    /** Il risultato di un'operazione di Google Play Services, o null se non riesce. */
    private suspend fun <T> Task<T>.esito(): T? = suspendCancellableCoroutine { c ->
        addOnCompleteListener { t -> if (c.isActive) c.resume(if (t.isSuccessful) t.result else null) }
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

/** La domanda «quali sono i prossimi treni?», a cui il telefono risponde (RicevitoreOrologio). */
const val PERCORSO_TRENI = "/dall-orologio/treni"

/** Il telefono può dover aprire l'app e scaricare i ritardi. */
private const val ATTESA_TELEFONO_MS = 9_000L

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

/** Riceve dal telefono i dati, che unisce a quelli dell'orologio (vince la modifica più recente), e i viaggi delle tratte. */
class RicevitoreDati : WearableListenerService() {
    override fun onDataChanged(eventi: DataEventBuffer) {
        val app = applicationContext as MioTrenoWear
        for (evento in eventi) {
            if (evento.type != DataEvent.TYPE_CHANGED) continue
            val elemento = evento.dataItem
            val mappa = DataMapItem.fromDataItem(elemento).dataMap
            runBlocking { withContext(Dispatchers.Main) { app.ricevi(elemento.uri.path, mappa) } }
        }
    }
}
