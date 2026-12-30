package it.miotreno.core.tratte

import it.miotreno.core.linee.Linee
import it.miotreno.core.fonti.colTreno
import it.miotreno.core.tempo.partenzaPrevista
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import it.miotreno.core.modello.NomiTreni
import it.miotreno.core.modello.Fermata
import it.miotreno.core.modello.Andamento
import it.miotreno.core.fonti.Tappa
import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.modello.Stazione
import it.miotreno.core.orario.AccessoStazione
import it.miotreno.core.orario.Orario
import it.miotreno.core.orario.SoluzionePorta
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

/** Quale capo della tratta è casa. */
enum class CasaLavoro {
    /** Si parte da casa: «Casa → Lavoro». */
    ANDATA,

    /** Si torna: «Lavoro → Casa». */
    RITORNO;

    fun girato(): CasaLavoro = if (this == ANDATA) RITORNO else ANDATA
}

/** Una tratta salvata, es. Casa → Lavoro. Si sincronizza con gli altri dispositivi. */
@Serializable
data class Tratta(
    val id: String,
    val da: Stazione,
    val a: Stazione,
    /** La tratta fra casa e lavoro (la segna DatiUtente.tratteDa); null per le altre. */
    val casaLavoro: CasaLavoro? = null,
) {
    constructor(id: String, da: Stazione, a: Stazione) : this(id, da, a, null)

    /** "Roma Ostiense → Roma Tiburtina". */
    val nome: String get() = "${da.nomeBello} → ${a.nomeBello}"

    /** Il nome corto delle tavole: "Casa → Lavoro", "Roma → Torino", "Ostiense → Trastevere". */
    val nomeBreve: String get() = when (casaLavoro) {
        CasaLavoro.ANDATA -> "${Testi.t(Chiave.CASA)} → ${Testi.t(Chiave.LAVORO)}"
        CasaLavoro.RITORNO -> "${Testi.t(Chiave.LAVORO)} → ${Testi.t(Chiave.CASA)}"
        null -> NomiStazioni.tratta(da.nomeBello, a.nomeBello)
    }

    /** La stessa tratta al contrario (per il ritorno). */
    fun ritorno(): Tratta = Tratta("$id-ritorno", a, da, casaLavoro?.girato())

    /** Il verso cambiato a mano in Partenze. */
    fun girata(): Tratta = Tratta("$id-girata", a, da, casaLavoro?.girato())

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
@Serializable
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

    /** L'orario intero, per i treni di cui la fonte dà solo i ritardi (quelli francesi); null se non c'è. Può leggere un file: mai dal main. */
    val orario: Orario? get() = null

    /** I tracciati veri delle linee, con gallerie e panorami; null se non ci sono. Come [orario]: mai dal main. */
    val linee: Linee? get() = null

    /** «Porta a porta»: i treni da più stazioni a più stazioni (vedi Pianificatore.soluzioniPorta). */
    fun soluzioniPorta(da: List<AccessoStazione>, a: List<AccessoStazione>, partenzaMs: Long, quante: Int): List<SoluzionePorta> = emptyList()
}

object ProssimiTreni {
    /** Lo mettono le app all'avvio; senza (widget dell'iPhone, orologi) resta solo lefrecce.it. */
    @Volatile
    var calcolo: CalcoloSulTelefono? = null

    /**
     * Le prossime soluzioni della tratta, con ritardo e binario del primo treno. Come in Pianifica: quelle di
     * lefrecce.it più quelle dell'orario sul telefono (Italo, ferrovie regionali); se lefrecce.it non risponde
     * bastano le seconde. Prima di tutte, i treni che dovevano già essere partiti ma sono in ritardo: si possono
     * ancora prendere.
     */
    @Throws(Exception::class)
    suspend fun cerca(
        leFrecce: LeFrecce,
        viaggiaTreno: ViaggiaTreno,
        tratta: Tratta,
        quanti: Int,
    ): List<ProssimoTreno> = cercaDalle(leFrecce, viaggiaTreno, tratta, quanti, adessoMs())

    /** Lo stesso, dai treni che si possono prendere da [adesso] in poi: chi deve ancora arrivare alla stazione non prende quelli di prima. */
    internal suspend fun cercaDalle(leFrecce: LeFrecce, viaggiaTreno: ViaggiaTreno, tratta: Tratta, quanti: Int, adesso: Long): List<ProssimoTreno> = coroutineScope {
        val calcolate = async(Dispatchers.Default) {
            calcolo?.soluzioni(tratta.da.codice, tratta.a.codice, adesso).orEmpty()
        }
        val inRitardo = async { ritardatari(viaggiaTreno, tratta, adesso) }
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
        val prossimi = soluzioni.map { s -> async { prossimo(viaggiaTreno, tratta, s) } }
        // Con ViaggiaTreno lento quelli in ritardo si saltano: non devono far aspettare gli altri.
        val tardi = withTimeoutOrNull(4_000L) { inRitardo.await() } ?: emptyList<ProssimoTreno>().also { inRitardo.cancel() }
        if (soluzioni.isEmpty() && tardi.isEmpty()) errore?.let { throw it }
        conRitardatari(prossimi.awaitAll(), tardi, quanti)
    }

    /** Un treno in ritardo entra nell'elenco se parte prima dell'ultimo di [prossimi]: altrimenti conviene quello dopo. */
    internal fun conRitardatari(prossimi: List<ProssimoTreno>, tardi: List<ProssimoTreno>, quanti: Int): List<ProssimoTreno> {
        val numeri = prossimi.mapNotNull { it.soluzione.tratte.firstOrNull()?.numero }.toSet()
        val limite = if (prossimi.size < quanti) Long.MAX_VALUE else prossimi.last().soluzione.partenzaMs
        val utili = tardi.filter { t -> t.soluzione.tratte.first().numero !in numeri && prevista(t) <= limite }
        // Ognuno al suo posto secondo la partenza vera: un treno puntuale fra dieci minuti viene prima di uno che parte fra
        // quaranta. I prossimi restano in ordine d'orario: il Piano B guarda il primo, anche se è in ritardo.
        val lista = prossimi.toMutableList()
        for (t in utili.sortedBy { prevista(it) }) lista.add(lista.indexOfFirst { prevista(it) > prevista(t) }.let { if (it < 0) lista.size else it }, t)
        return lista.take(quanti)
    }

    /** Quando parte davvero; un treno soppresso resta alla sua ora. */
    private fun prevista(t: ProssimoTreno): Long = partenzaPrevista(t.soluzione.partenzaMs, if (t.soppresso) 0 else t.ritardo)

    /** I treni diretti della tratta che dovevano già essere partiti e non lo sono: dal tabellone, controllando dove vanno. */
    private suspend fun ritardatari(viaggiaTreno: ViaggiaTreno, tratta: Tratta, adesso: Long): List<ProssimoTreno> = try {
        if (!ViaggiaTreno.conosce(tratta.da.codice)) emptyList() else coroutineScope {
            viaggiaTreno.ancoraDaPartire(tratta.da.codice, adesso).take(MASSIMO_RITARDATARI).map { r ->
                async {
                    runCatching { viaggiaTreno.andamento(r.codiceOrigine, r.numero, r.dataPartenzaMs) }
                        .getOrElse { if (it is CancellationException) throw it else null }
                        ?.takeIf { a -> a.fermate.none { it.codice == tratta.da.codice && it.partenzaRealeMs != null } }
                        ?.let { diretto(it, tratta) }
                }
            }.awaitAll().filterNotNull().filter { !it.soppresso && partenzaPrevista(it.soluzione.partenzaMs, it.ritardo) >= adesso - 60_000L }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        emptyList()
    }

    private const val MASSIMO_RITARDATARI = 8

    /** La corsa [a] da [tratta].da a [tratta].a; null se non ferma in tutte e due, in quest'ordine. */
    fun diretto(a: Andamento, tratta: Tratta): ProssimoTreno? {
        fun posto(s: Stazione): Int = a.fermate.indexOfFirst { it.codice == s.codice }.takeIf { it >= 0 }
            ?: a.fermate.indexOfFirst { LeFrecce.somiglianza(it.nome, s.nome) > 0.85 }
        val i = posto(tratta.da)
        val j = posto(tratta.a)
        return if (i < 0 || j <= i) null else fra(a, a.fermate[i], a.fermate[j])
    }

    /** La corsa [a] dalla fermata [da] alla fermata [fine], come una soluzione senza cambi. */
    fun fra(a: Andamento, da: Fermata, fine: Fermata): ProssimoTreno? {
        val parte = da.partenzaProgrammataMs ?: return null
        val arriva = fine.arrivoProgrammatoMs ?: return null
        val tappa = Tappa(
            origine = da.nome, destinazione = fine.nome, partenzaMs = parte, arrivoMs = arriva, partenza = OraRoma.oraMinuti(parte), arrivo = OraRoma.oraMinuti(arriva),
            sigla = a.categoria, categoria = NomiTreni.lungo(a.categoria), numero = a.numero,
        )
        val effettivo = da.binarioEffettivo
        return ProssimoTreno(
            soluzione = Soluzione(da.nome, fine.nome, parte, arriva, tappa.partenza, tappa.arrivo, "", listOf(tappa), null, ""),
            ritardo = a.ritardo, soppresso = a.soppresso || da.soppressa || fine.soppressa, binario = da.binario,
            binarioPrima = da.binarioProgrammato?.takeIf { effettivo != null && effettivo != it }, binarioConfermato = effettivo != null, codiceStazione = da.codice,
        )
    }

    /** Quelle di lefrecce.it più i treni diretti che non vende; tutte quelle calcolate se lefrecce.it non ne ha. */
    internal fun unisci(vendute: List<Soluzione>, calcolate: List<Soluzione>): List<Soluzione> =
        UnisciSoluzioni.unisci(vendute, if (vendute.isEmpty()) calcolate else calcolate.filter { it.cambi == 0 })

    /**
     * lefrecce.it vende questa stazione: tutte quelle di ViaggiaTreno e, fra quelle che ViaggiaTreno non conosce, dove passano
     * i suoi treni (le fermate piccole di Trenitalia Tper). Le ferrovie regionali no.
     */
    suspend fun venduta(codice: String): Boolean =
        ViaggiaTreno.conosce(codice) || withContext(Dispatchers.Default) { calcolo?.orario?.suLefrecce(codice) == true }

    private suspend fun dalSito(leFrecce: LeFrecce, tratta: Tratta, adesso: Long): List<Soluzione> = coroutineScope {
        if (!venduta(tratta.da.codice) || !venduta(tratta.a.codice)) return@coroutineScope emptyList()
        val idDa = async { leFrecce.idDi(tratta.da) }
        val idA = async { leFrecce.idDi(tratta.a) }
        val da = idDa.await() ?: return@coroutineScope emptyList()
        val a = idA.await() ?: return@coroutineScope emptyList()
        leFrecce.soluzioni(da, a, adesso).colTreno()
    }

    private suspend fun prossimo(viaggiaTreno: ViaggiaTreno, tratta: Tratta, s: Soluzione): ProssimoTreno {
        val andamento = try {
            s.tratte.firstOrNull()?.let { viaggiaTreno.andamentoDellaTappa(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        val fermata = andamento?.fermate?.firstOrNull { f -> LeFrecce.somiglianza(f.nome, tratta.da.nome) > 0.85 }
        // La sera i prossimi treni sono quelli di domani: ritardi e soppressioni di oggi non li riguardano.
        val vivo = andamento?.takeIf { a -> s.tratte.firstOrNull()?.let { ViaggiaTreno.diQuestaCorsa(a, it) } == true }
        val effettivo = if (vivo == null) null else fermata?.binarioEffettivo
        val programmato = fermata?.binarioProgrammato
        return ProssimoTreno(
            soluzione = s,
            ritardo = vivo?.takeIf { it.ritardoNoto }?.ritardo,
            soppresso = vivo != null && (vivo.soppresso || fermata?.soppressa == true || s.tratte.first().let { ViaggiaTreno.salta(vivo, it) }),
            binario = effettivo ?: programmato,
            binarioPrima = programmato?.takeIf { effettivo != null && effettivo != it },
            binarioConfermato = effettivo != null,
            codiceStazione = fermata?.codice?.ifEmpty { null } ?: tratta.da.codice,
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
    /** Il consiglio, e che cosa fare del biglietto, nella lingua dell'app. */
    val messaggio: String
        get() = consiglio + " " + AltroTreno.nota(problema.soluzione.tratte, problema.soluzione.partenzaMs, adessoMs())

    private val consiglio: String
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
        /** Da quanti minuti di ritardo si propone un'alternativa a un regionale; dove il posto è prenotato, un'ora ([AltroTreno]). */
        const val SOGLIA_MINUTI = 30

        /** [treno] è soppresso o così in ritardo che si può prendere un altro treno. */
        fun serve(treno: ProssimoTreno): Boolean = treno.soppresso || (treno.ritardo ?: 0) >= AltroTreno.soglia(treno.soluzione.tratte, SOGLIA_MINUTI)

        /** Si può salire su [altro] al posto di [mio]. */
        fun vale(mio: ProssimoTreno, altro: ProssimoTreno): Boolean = altro.soluzione.tratte.isEmpty() || AltroTreno.vale(mio.soluzione.tratte, altro.soluzione.tratte)

        /**
         * Guarda il primo treno della lista: se è soppresso, propone il primo successivo regolare; se ha molto ritardo ([serve]),
         * propone un successivo solo se arriva davvero prima. Sempre e solo un treno su cui il biglietto permette di salire.
         */
        fun cerca(treni: List<ProssimoTreno>): PianoB? {
            val primo = treni.firstOrNull() ?: return null
            val ritardoPrimo = primo.ritardo ?: 0
            if (!serve(primo)) return null
            val arrivoPrimo = if (primo.soppresso) Long.MAX_VALUE else primo.soluzione.arrivoMs + ritardoPrimo * 60_000L
            val alternativa = treni.drop(1).firstOrNull { t ->
                !t.soppresso && vale(primo, t) && t.soluzione.arrivoMs + (t.ritardo ?: 0) * 60_000L < arrivoPrimo
            } ?: return null
            return PianoB(primo, alternativa)
        }
    }
}
