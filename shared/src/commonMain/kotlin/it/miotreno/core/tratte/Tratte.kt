package it.miotreno.core.tratte

import it.miotreno.core.fonti.ErroreFonte
import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.modello.Stazione
import it.miotreno.core.orario.UnisciSoluzioni
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.Serializable
import kotlin.concurrent.Volatile

/** Una tratta salvata, es. Casa → Lavoro. Si sincronizza con gli altri dispositivi. */
@Serializable
data class Tratta(
    val id: String,
    val da: Stazione,
    val a: Stazione,
) {
    /** "Roma Ostiense → Roma Tiburtina". */
    val nome: String get() = "${da.nomeBello} → ${a.nomeBello}"

    /** Il nome corto delle tavole: "Roma → Torino", "Ostiense → Trastevere". */
    val nomeBreve: String get() = NomiStazioni.tratta(da.nomeBello, a.nomeBello)

    /** La stessa tratta al contrario (per il ritorno). */
    fun ritorno(): Tratta = Tratta("$id-ritorno", a, da)

    /** Il verso giusto per l'ora: la mattina l'andata, dalle 13 il ritorno (casa → lavoro, lavoro → casa). */
    fun versoDelMomento(adessoMs: Long): Tratta = if (OraRoma.daEpoch(adessoMs).ora >= ORA_RITORNO) ritorno() else this

    /** Come [versoDelMomento], ma solo se l'impostazione «Dalle 13 mostra il ritorno» è accesa. */
    fun versoDelMomento(adessoMs: Long, girare: Boolean): Tratta = if (girare) versoDelMomento(adessoMs) else this

    companion object {
        const val ORA_RITORNO = 13

        /** L'id della tratta salvata da cui viene [id], anche se è stata girata per il ritorno. */
        fun idSalvata(id: String): String = id.removeSuffix("-girata").removeSuffix("-ritorno")
    }
}

/** Una soluzione della tratta con il ritardo attuale del primo treno, se si conosce. */
data class ProssimoTreno(
    val soluzione: Soluzione,
    /** null = ViaggiaTreno non lo sa (treno non ancora partito o non trovato). */
    val ritardo: Int?,
    val soppresso: Boolean,
    val binario: String?,
    /** Il binario di prima, se quello effettivo è diverso dal programmato. */
    val binarioPrima: String? = null,
    /** Il binario è quello effettivo (confermato), non solo il programmato. */
    val binarioConfermato: Boolean = false,
    /** Codice ViaggiaTreno della stazione di partenza, per le statistiche. */
    val codiceStazione: String? = null,
)

/** I viaggi calcolati con l'orario sul telefono: servono per i treni che lefrecce.it non vende. */
interface CalcoloSulTelefono {
    /** Le soluzioni da [da] ad [a] (codici delle stazioni) da [partenzaMs] in poi; vuota se l'orario non le ha. */
    fun soluzioni(da: String, a: String, partenzaMs: Long): List<Soluzione>
}

object ProssimiTreni {
    /** Lo mettono le app all'avvio; senza (widget dell'iPhone, orologi) resta solo lefrecce.it. */
    @Volatile
    var calcolo: CalcoloSulTelefono? = null

    /**
     * Le prossime soluzioni della tratta, con ritardo e binario del primo treno. Come in Pianifica: quelle di
     * lefrecce.it più quelle dell'orario sul telefono (Italo, ferrovie regionali); se lefrecce.it non risponde
     * bastano le seconde.
     */
    @Throws(Exception::class)
    suspend fun cerca(
        leFrecce: LeFrecce,
        viaggiaTreno: ViaggiaTreno,
        tratta: Tratta,
        quanti: Int,
    ): List<ProssimoTreno> = coroutineScope {
        val adesso = adessoMs()
        val calcolate = async(Dispatchers.Default) {
            calcolo?.soluzioni(tratta.da.codice, tratta.a.codice, adesso).orEmpty()
        }
        var errore: Exception? = null
        val vendute = try {
            dalSito(leFrecce, tratta, adesso)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errore = e
            emptyList()
        }
        val soluzioni = unisci(vendute, calcolate.await()).take(quanti)
        if (soluzioni.isEmpty()) errore?.let { throw it }
        soluzioni.map { s -> async { prossimo(viaggiaTreno, tratta, s, adesso) } }.awaitAll()
    }

    /** Quelle di lefrecce.it più i treni diretti che non vende; tutte quelle calcolate se lefrecce.it non ne ha. */
    internal fun unisci(vendute: List<Soluzione>, calcolate: List<Soluzione>): List<Soluzione> =
        UnisciSoluzioni.unisci(vendute, if (vendute.isEmpty()) calcolate else calcolate.filter { it.cambi == 0 })

    private suspend fun dalSito(leFrecce: LeFrecce, tratta: Tratta, adesso: Long): List<Soluzione> = coroutineScope {
        // Le stazioni che ViaggiaTreno non conosce (ferrovie regionali) lefrecce.it non le vende.
        if (!tratta.da.codice.startsWith("S") || !tratta.a.codice.startsWith("S")) return@coroutineScope emptyList()
        val idDa = async { leFrecce.idDi(tratta.da) }
        val idA = async { leFrecce.idDi(tratta.a) }
        val da = idDa.await() ?: return@coroutineScope emptyList()
        val a = idA.await() ?: return@coroutineScope emptyList()
        leFrecce.soluzioni(da, a, adesso)
    }

    private suspend fun prossimo(viaggiaTreno: ViaggiaTreno, tratta: Tratta, s: Soluzione, adesso: Long): ProssimoTreno {
        val andamento = try {
            s.tratte.firstOrNull()?.let { viaggiaTreno.andamentoDellaTappa(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        val fermata = andamento?.fermate?.firstOrNull { f -> LeFrecce.somiglianza(f.nome, tratta.da.nome) > 0.85 }
        // La sera i prossimi treni sono quelli di domani: ritardi e soppressioni di oggi non li riguardano.
        val vivo = andamento?.takeIf { OraRoma.stessoGiorno(s.partenzaMs, adesso) }
        val effettivo = if (vivo == null) null else fermata?.binarioEffettivo
        val programmato = fermata?.binarioProgrammato
        return ProssimoTreno(
            soluzione = s,
            ritardo = vivo?.let { if (it.nonPartito && it.ritardo == 0) null else it.ritardo },
            soppresso = vivo != null && (vivo.soppresso || fermata?.soppressa == true),
            binario = effettivo ?: programmato,
            binarioPrima = programmato?.takeIf { effettivo != null && effettivo != it },
            binarioConfermato = effettivo != null,
            codiceStazione = fermata?.codice ?: tratta.da.codice,
        )
    }
}

/** Funzione «Piano B»: se il primo treno salta o ha molto ritardo, quale prendere invece. */
data class PianoB(
    /** Il treno che ha il problema. */
    val problema: ProssimoTreno,
    /** Il treno da prendere al suo posto. */
    val alternativa: ProssimoTreno,
) {
    /** Il consiglio in una frase, nella lingua dell'app. */
    val messaggio: String
        get() {
            val treno = alternativa.soluzione.tratte.firstOrNull()?.nomeTreno ?: ""
            return if (problema.soppresso) {
                Testi.t(Chiave.ALTERNATIVA_SOPPRESSO, problema.soluzione.partenza, alternativa.soluzione.partenza, treno)
            } else {
                Testi.t(
                    Chiave.ALTERNATIVA_RITARDO,
                    problema.soluzione.partenza,
                    (problema.ritardo ?: 0).toString(),
                    alternativa.soluzione.partenza,
                    treno,
                )
            }
        }

    companion object {
        /** Da quanti minuti di ritardo si propone un'alternativa. */
        const val SOGLIA_MINUTI = 30

        /**
         * Guarda il primo treno della lista: se è soppresso, propone il primo successivo regolare; se ha
         * almeno [SOGLIA_MINUTI] di ritardo, propone un successivo solo se arriva davvero prima.
         */
        fun cerca(treni: List<ProssimoTreno>): PianoB? {
            val primo = treni.firstOrNull() ?: return null
            val ritardoPrimo = primo.ritardo ?: 0
            if (!primo.soppresso && ritardoPrimo < SOGLIA_MINUTI) return null
            val arrivoPrimo = if (primo.soppresso) Long.MAX_VALUE else primo.soluzione.arrivoMs + ritardoPrimo * 60_000L
            val alternativa = treni.drop(1).firstOrNull { t ->
                !t.soppresso && t.soluzione.arrivoMs + (t.ritardo ?: 0) * 60_000L < arrivoPrimo
            } ?: return null
            return PianoB(primo, alternativa)
        }
    }
}
