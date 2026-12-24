package it.miotreno.core.schermate

import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.preferenze.TipoPreferenza
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.Tratta
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

// «Widget della tratta», uguale su Android e iPhone.

/** Le scelte di un widget. Partenza: la prima tratta salvata, con il binario e tutti i treni. */
@Serializable
data class OpzioniWidget(
    /** «Torino», davanti alla tratta; vuoto = solo la tratta. */
    val titolo: String = "",
    /** null = la prima tratta salvata. */
    val trattaId: String? = null,
    val binario: Boolean = true,
    /** «Dalle 13 mostra il ritorno»; null = come in Impostazioni. */
    val ritorno: Boolean? = null,
    val nascosti: Set<TipoPreferenza> = emptySet(),
) {
    fun codifica(): String = Json.encodeToString(this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun decodifica(testo: String?): OpzioniWidget? = testo?.let { t -> runCatching { json.decodeFromString<OpzioniWidget>(t) }.getOrNull() }
    }
}

/** Una pillola di «Nascondi». */
data class VoceNascondi(val tipo: TipoPreferenza, val nome: String)

object SchedaWidget {
    private const val QUARTO = 15 * 60_000L

    /** Le ore in cui il widget si aggiorna ogni quarto d'ora, dal lunedì al venerdì: 6:30–9:30 e 17:00–20:00. */
    private val FASCE = listOf(390 to 570, 1020 to 1200)

    fun nascondibili(): List<VoceNascondi> = listOf(
        VoceNascondi(TipoPreferenza.REGIONALI, Testi.t(Chiave.FILTRO_REGIONALI)), VoceNascondi(TipoPreferenza.BUS, Testi.t(Chiave.WIDGET_BUS)),
        VoceNascondi(TipoPreferenza.ITALO, Testi.t(Chiave.FILTRO_ITALO)), VoceNascondi(TipoPreferenza.NOTTE, Testi.t(Chiave.TIPO_NOTTE)),
    )

    fun tratta(o: OpzioniWidget, tratte: List<Tratta>): Tratta? = tratte.firstOrNull { it.id == o.trattaId } ?: tratte.firstOrNull()

    /** La tratta nel verso di adesso. [girare]: la scelta generale «Dalle 13 mostra il ritorno». */
    fun verso(o: OpzioniWidget, tratte: List<Tratta>, girare: Boolean, adessoMs: Long): Tratta? =
        tratta(o, tratte)?.versoDelMomento(adessoMs, o.ritorno ?: girare)

    /** «Torino · Roma T. → Torino P.N.». */
    fun intestazione(o: OpzioniWidget, tratta: Tratta?): String? {
        val nome = tratta?.nomeBreve ?: return null
        return if (o.titolo.isBlank()) nome else "${o.titolo.trim()} · $nome"
    }

    /** I prossimi [quanti] treni del widget. Senza rete [PaginaPolso.errore]; senza tratte salvate il titolo è null. */
    @Throws(CancellationException::class)
    suspend fun pagina(
        leFrecce: LeFrecce, viaggiaTreno: ViaggiaTreno, o: OpzioniWidget, tratte: List<Tratta>, girare: Boolean, quanti: Int, adessoMs: Long,
    ): PaginaPolso {
        val verso = verso(o, tratte, girare, adessoMs)
        val titolo = intestazione(o, verso)
        if (verso == null) return PaginaPolso(null, emptyList(), false)
        return try {
            PaginaPolso(titolo, Polso.treni(leFrecce, viaggiaTreno, verso, quanti, o.nascosti).map { Polso.corsa(it) }, false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PaginaPolso(titolo, emptyList(), true)
        }
    }

    /** Il prossimo quarto d'ora in cui il widget si aggiorna da solo. */
    fun prossimoAggiornamentoMs(adessoMs: Long): Long {
        var ms = (adessoMs / QUARTO + 1) * QUARTO
        // Al massimo si salta un fine settimana: 4 giorni di quarti d'ora bastano.
        repeat(4 * 96) {
            val d = OraRoma.daEpoch(ms)
            val minuti = d.ora * 60 + d.minuto
            if (d.giornoSettimana <= 5 && FASCE.any { (da, a) -> minuti in da..a }) return ms
            ms += QUARTO
        }
        return ms
    }
}
