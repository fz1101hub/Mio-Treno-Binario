package it.miotreno.app

import android.content.Context
import it.miotreno.core.sempre.SceltaSempre
import it.miotreno.core.tempo.OraRoma
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class ChiaroScuro { SISTEMA, CHIARO, SCURO }

/**
 * Le impostazioni «Solo su questo dispositivo» della tavola M3-Impostazioni: non si sincronizzano, restano nelle
 * preferenze del telefono.
 */
class ImpostazioniLocali(context: Context) {
    private val preferenze = context.getSharedPreferences("impostazioni_locali", Context.MODE_PRIVATE)

    private val _chiaroScuro = MutableStateFlow(
        ChiaroScuro.entries.firstOrNull { it.name == preferenze.getString(CHIARO_SCURO, null) } ?: ChiaroScuro.SISTEMA,
    )
    val chiaroScuro: StateFlow<ChiaroScuro> get() = _chiaroScuro

    fun impostaChiaroScuro(valore: ChiaroScuro) {
        preferenze.edit().putString(CHIARO_SCURO, valore.name).apply()
        _chiaroScuro.value = valore
    }

    /** «Come arrivo in stazione»: Google Maps, o la app di mappe che sceglie Android. */
    var googleMaps: Boolean
        get() = preferenze.getBoolean(GOOGLE_MAPS, true)
        set(valore) = preferenze.edit().putBoolean(GOOGLE_MAPS, valore).apply()

    /** Lavori sulle tue tratte, «Avvisami prima di»: 1, 3 o 7 giorni. */
    var lavoriGiorniPrima: Int
        get() = preferenze.getInt("lavori_giorni_prima", 3)
        set(valore) = preferenze.edit().putInt("lavori_giorni_prima", valore).apply()

    /** Puntualità, «Registra i miei preferiti»: spento al primo avvio. */
    var registraPreferiti: Boolean
        get() = preferenze.getBoolean("registra_preferiti", false)
        set(valore) = preferenze.edit().putBoolean("registra_preferiti", valore).apply()

    /** Puntualità, «Aggiungi le statistiche di Binario». */
    var statisticheBinario: Boolean
        get() = preferenze.getBoolean("statistiche_binario", true)
        set(valore) = preferenze.edit().putBoolean("statistiche_binario", valore).apply()

    /** «Il treno di sempre»: i treni preferiti da guardare prima che partano, e in quali giorni. Nessuno al primo avvio. */
    var sempre: SceltaSempre
        get() = SceltaSempre.da(preferenze.getString("sempre", null))
        set(valore) = preferenze.edit().putString("sempre", valore.testo()).apply()

    /** Quello che «Il treno di sempre» ha già detto oggi. */
    var sempreDetti: String?
        get() = preferenze.getString("sempre_detti", null)
        set(valore) = preferenze.edit().putString("sempre_detti", valore).apply()

    /** «Avvisi su questo dispositivo». */
    var avvisi: Boolean
        get() = preferenze.getBoolean(AVVISI, true)
        set(valore) = preferenze.edit().putBoolean(AVVISI, valore).apply()

    /** «Ore di silenzio»: dalle 22 alle 7 niente suoni, tranne la sveglia di fermata. */
    var silenzio: Boolean
        get() = preferenze.getBoolean(SILENZIO, true)
        set(valore) = preferenze.edit().putBoolean(SILENZIO, valore).apply()

    /** Come appena installata. */
    fun azzera() {
        preferenze.edit().clear().apply()
        _chiaroScuro.value = ChiaroScuro.SISTEMA
    }

    /** Adesso è nelle ore di silenzio (e sono accese). */
    fun inSilenzio(adessoMs: Long): Boolean {
        if (!silenzio) return false
        val ora = OraRoma.daEpoch(adessoMs).ora
        return ora >= INIZIO_SILENZIO || ora < FINE_SILENZIO
    }

    companion object {
        private const val CHIARO_SCURO = "chiaroScuro"
        private const val GOOGLE_MAPS = "googleMaps"
        private const val AVVISI = "avvisi"
        private const val SILENZIO = "silenzio"
        const val INIZIO_SILENZIO = 22
        const val FINE_SILENZIO = 7
    }
}
