package it.miotreno.core.citta

import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.Stazione
import it.miotreno.core.orario.AccessoStazione
import it.miotreno.core.orario.NodoOrario
import it.miotreno.core.orario.Orario
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tratte.ProssimiTreni
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlin.concurrent.Volatile

/** Un pezzo di viaggio in città dentro una [Soluzione]: a piedi, con un mezzo, o da fare con le mappe. */
@Serializable
data class TrattoUrbano(
    val tipo: TipoTratto,
    /** Il mezzo: [modo] è il posto in [ModoUrbano]; [linea] «B», [intero] «Marconi Express». */
    val modo: Int = 0,
    val linea: String = "",
    val intero: String = "",
    val verso: String = "",
    val azienda: String = "",
    val colore: Int? = null,
    val da: String,
    val a: String,
    val partenzaMs: Long,
    val arrivoMs: Long,
    val fermate: Int = 0,
    val metri: Int = 0,
    val latitudineDa: Double = 0.0,
    val longitudineDa: Double = 0.0,
    val latitudineA: Double = 0.0,
    val longitudineA: Double = 0.0,
    /** L'orario di quel giorno non è ancora pubblicato: vale quello di un giorno uguale. */
    val indicativo: Boolean = false,
)

/** MAPPE: troppo lontano per andarci a piedi e senza orari dei mezzi. */
@Serializable
enum class TipoTratto { PIEDI, MEZZO, MAPPE }

/** Due stazioni fra cui cercare i treni, con quelli già trovati sul telefono. */
class CoppiaPorta(val da: Stazione, val a: Stazione, val partenzaMs: Long, val soluzioni: List<Soluzione>)

/**
 * «Porta a porta»: da un indirizzo a un altro (o a una stazione) con metro, tram e bus fino al treno e dopo. Il calcolo è
 * tutto sul telefono, con gli orari che le aziende di trasporto pubblicano ([RetiUrbane]) e quello dei treni.
 */
object PortaAPorta {
    /** Le reti delle città: le mette l'app all'avvio. */
    @Volatile
    var reti: RetiUrbane? = null

    /** Una ricerca alla volta: le reti tengono in memoria gli orari del giorno. */
    private val blocco = Mutex()

    /** Da dove o per dove: un indirizzo con la sua città, o una stazione. */
    private class Porta(val stazione: Stazione, val punto: Punto?, val citta: CercaUrbana?) {
        val luogo: Boolean get() = Luogo.vale(stazione.codice)
    }

    private suspend fun porta(s: Stazione, o: Orario): Porta {
        val p = Luogo.punto(s.codice) ?: o.nodo(s.codice)?.let { o.nodi[it].punto }
        return Porta(s, p, p?.let { reti?.per(it) })
    }

    private val NodoOrario.punto: Punto get() = Punto(latitudine, longitudine)

    /** Il giorno (dal 1970-01-01) e i minuti di un istante, in Italia. */
    private fun orologio(ms: Long): Pair<Int, Int> = OraRoma.daEpoch(ms).let { OraRoma.giorniDaData(it.anno, it.mese, it.giorno).toInt() to it.ora * 60 + it.minuto }

    /**
     * Le coppie di stazioni da cercare per andare da [da] ad [a] uscendo da [partenzaMs] in poi, al massimo due; vuota se non
     * c'è l'orario sul telefono.
     */
    suspend fun coppie(da: Stazione, a: Stazione, partenzaMs: Long): List<CoppiaPorta> = suTelefono { o ->
        val calcolo = ProssimiTreni.calcolo ?: return@suTelefono emptyList()
        val x = porta(da, o)
        val y = porta(a, o)
        // La stazione dove si va non è una di quelle da cui partire: la metro fino a lì è un'altra strada ([inCitta]).
        val accessi = accessi(x, o, partenzaMs, avanti = true).filter { it.codice != a.codice }
        // Da dove si scende alla porta: quanto ci vuole si guarda all'ora in cui più o meno si arriva.
        val uscite = accessi(y, o, partenzaMs + ARRIVO_FRA_MS, avanti = false).filter { it.codice != da.codice }
        if (accessi.isEmpty() || uscite.isEmpty()) return@suTelefono emptyList()
        val trovate = calcolo.soluzioniPorta(accessi, uscite, partenzaMs, QUANTE)
        val gruppi = trovate.groupBy { it.da to it.a }.entries.sortedBy { (_, s) -> s.minOf { it.soluzione.arrivoMs } - s.size * 5 * MINUTO }.take(MASSIMO_COPPIE)
        fun stazione(codice: String, porta: Porta) = if (!porta.luogo) porta.stazione else Stazione(codice, o.nodi[o.nodo(codice)!!].nome)
        if (gruppi.isNotEmpty()) gruppi.map { (chiave, s) ->
            val minuti = accessi.first { it.codice == chiave.first }.minuti
            CoppiaPorta(stazione(chiave.first, x), stazione(chiave.second, y), partenzaMs + minuti * MINUTO, s.map { it.soluzione })
        } else {
            // Nessun treno nell'orario sul telefono (un giorno troppo lontano): le due stazioni più comode, per lefrecce.it.
            val prima = accessi.firstOrNull { ViaggiaTreno.conosce(it.codice) }
            val ultima = uscite.firstOrNull { ViaggiaTreno.conosce(it.codice) }
            if (prima == null || ultima == null || prima.codice == ultima.codice) emptyList()
            else listOf(CoppiaPorta(stazione(prima.codice, x), stazione(ultima.codice, y), partenzaMs + prima.minuti * MINUTO, emptyList()))
        }
    }.orEmpty()

    /** Le stazioni che si raggiungono da una porta, dalla più vicina in minuti; per una stazione solo lei. */
    private fun accessi(p: Porta, o: Orario, ms: Long, avanti: Boolean): List<AccessoStazione> {
        if (!p.luogo) return if (o.nodo(p.stazione.codice) != null) listOf(AccessoStazione(p.stazione.codice, 0)) else emptyList()
        val punto = p.punto ?: return emptyList()
        val vicini = o.nodi.filter { it.codice.isNotEmpty() }.map { it to ReteUrbana.metri(punto, it.punto) }.filter { it.second <= LONTANO_METRI }
        val (giorno, minuti) = orologio(ms)
        val tempi = p.citta?.minutiPer(punto, vicini.map { it.first.punto }, giorno, minuti, avanti)
        val trovati = vicini.mapIndexedNotNull { i, (n, metri) ->
            val conMezzi = tempi?.get(i)?.takeIf { it >= 0 }
            val aPiedi = if (metri <= PIEDI_METRI) ReteUrbana.minutiAPiedi(metri) else null
            listOfNotNull(conMezzi, aPiedi).minOrNull()?.takeIf { it <= MASSIMO_MINUTI }?.let { AccessoStazione(n.codice, it + margine(n)) }
        }
        // Senza mezzi e troppo lontano per camminare: le stazioni più vicine, da raggiungere con le mappe.
        return trovati.ifEmpty { vicini.sortedBy { it.second }.take(3).map { (n, m) -> AccessoStazione(n.codice, (m / 400).toInt() + 5) } }
            .sortedBy { it.minuti }.take(MASSIMO_ACCESSI)
    }

    /** I minuti per trovare il binario, o per uscire: di più nei grandi nodi. */
    private fun margine(n: NodoOrario): Int = if (n.cambio >= 10) 5 else 3

    /**
     * I viaggi interi: a ogni treno di [treni] (con la sua coppia) si aggiungono la strada fino alla stazione, uscendo il più
     * tardi possibile, e quella dopo. Restano quelli in cui si fa in tempo uscendo da [partenzaMs].
     */
    suspend fun completa(da: Stazione, a: Stazione, partenzaMs: Long, treni: List<Pair<CoppiaPorta, Soluzione>>): List<Soluzione> = suTelefono { o ->
        val x = porta(da, o)
        val y = porta(a, o)
        treni.mapNotNull { (coppia, s) ->
            val prima = if (!x.luogo) emptyList() else finoA(x, coppia.da, o, s.partenzaMs) ?: return@mapNotNull null
            val dopo = if (!y.luogo) emptyList() else dopo(y, coppia.a, o, s.arrivoMs) ?: return@mapNotNull null
            // Con le mappe non si sa quanto ci vuole: valgono gli orari del treno.
            val parte = prima.firstOrNull()?.takeIf { it.tipo != TipoTratto.MAPPE }?.partenzaMs ?: s.partenzaMs
            val arriva = dopo.lastOrNull()?.takeIf { it.tipo != TipoTratto.MAPPE }?.arrivoMs ?: s.arrivoMs
            if (parte < partenzaMs - MINUTO) null else intera(s, da, a, parte, arriva, prima, dopo)
        }.distinctBy { s -> s.tratte.map { it.numero to it.partenzaMs } }.sortedBy { it.partenzaMs }
    } ?: treni.map { it.second }

    private fun intera(s: Soluzione, da: Stazione, a: Stazione, parte: Long, arriva: Long, prima: List<TrattoUrbano>, dopo: List<TrattoUrbano>): Soluzione {
        val minuti = ((arriva - parte) / MINUTO).toInt()
        return s.copy(
            origine = if (prima.isEmpty()) s.origine else da.nomeBello, destinazione = if (dopo.isEmpty()) s.destinazione else a.nomeBello,
            partenzaMs = parte, arrivoMs = arriva, partenza = OraRoma.oraMinuti(parte), arrivo = OraRoma.oraMinuti(arriva),
            durata = if (minuti >= 60) "${minuti / 60}h ${minuti % 60}min" else "${minuti}min", prima = prima, dopo = dopo,
            // La camminata fra le due stazioni d'arrivo è già nella strada dopo.
            tratte = if (dopo.isEmpty()) s.tratte else s.tratte.mapIndexed { i, t -> if (i == s.tratte.lastIndex) t.copy(piediDopoMinuti = null) else t },
        )
    }

    /** Dalla porta alla stazione, in tempo per un treno che parte a [ms]; null se non si può. */
    private fun finoA(p: Porta, stazione: Stazione, o: Orario, ms: Long): List<TrattoUrbano>? {
        val n = o.nodo(stazione.codice)?.let { o.nodi[it] } ?: return null
        val punto = p.punto ?: return null
        val (giorno, minuti) = orologio(ms - margine(n) * MINUTO)
        val v = p.citta?.arriva(punto, n.punto, giorno, minuti)
        val base = ms - margine(n) * MINUTO - minuti * MINUTO
        return v?.let { tratti(it, base, "", stazione.nomeBello) } ?: senzaMezzi(punto, n.punto, "", stazione.nomeBello, ms - margine(n) * MINUTO, avanti = false)
    }

    /** Dalla stazione alla porta, scendendo a [ms]. */
    private fun dopo(p: Porta, stazione: Stazione, o: Orario, ms: Long): List<TrattoUrbano>? {
        val n = o.nodo(stazione.codice)?.let { o.nodi[it] } ?: return null
        val punto = p.punto ?: return null
        val (giorno, minuti) = orologio(ms + margine(n) * MINUTO)
        val v = p.citta?.parti(n.punto, punto, giorno, minuti)
        val base = ms + margine(n) * MINUTO - minuti * MINUTO
        return v?.let { tratti(it, base, stazione.nomeBello, "") } ?: senzaMezzi(n.punto, punto, stazione.nomeBello, "", ms + margine(n) * MINUTO, avanti = true)
    }

    private fun senzaMezzi(da: Punto, a: Punto, nomeDa: String, nomeA: String, ms: Long, avanti: Boolean): List<TrattoUrbano> {
        val d = ReteUrbana.metri(da, a)
        val aPiedi = d <= PIEDI_METRI
        val durata = if (aPiedi) ReteUrbana.minutiAPiedi(d) * MINUTO else 0L
        val parte = if (avanti) ms else ms - durata
        return listOf(
            TrattoUrbano(
                if (aPiedi) TipoTratto.PIEDI else TipoTratto.MAPPE, da = nomeDa, a = nomeA, partenzaMs = parte, arrivoMs = parte + durata, metri = ReteUrbana.strada(d),
                latitudineDa = da.latitudine, longitudineDa = da.longitudine, latitudineA = a.latitudine, longitudineA = a.longitudine,
            ),
        )
    }

    private fun tratti(v: ViaggioUrbano, mezzanotteMs: Long, da: String, a: String): List<TrattoUrbano> = v.pezzi.mapIndexed { i, p ->
        val l = p.linea
        TrattoUrbano(
            tipo = if (l == null) TipoTratto.PIEDI else TipoTratto.MEZZO, modo = l?.modo?.ordinal ?: 0, linea = l?.nome.orEmpty(), intero = l?.intero.orEmpty(),
            verso = p.verso, azienda = l?.azienda?.nome.orEmpty(), colore = l?.colore,
            da = if (i == 0 && p.da.isEmpty()) da else p.da, a = if (i == v.pezzi.lastIndex && p.a.isEmpty()) a else p.a,
            partenzaMs = mezzanotteMs + p.parte * MINUTO, arrivoMs = mezzanotteMs + p.arriva * MINUTO, fermate = p.fermate, metri = p.metri,
            latitudineDa = p.puntoDa.latitudine, longitudineDa = p.puntoDa.longitudine, latitudineA = p.puntoA.latitudine, longitudineA = p.puntoA.longitudine,
            indicativo = p.indicativo,
        )
    }

    /**
     * I viaggi solo con i mezzi della città, se [da] e [a] sono nella stessa: i prossimi [quanti] da [partenzaMs]. Sono
     * soluzioni senza treni: tutto il viaggio è in [Soluzione.prima].
     */
    suspend fun inCitta(da: Stazione, a: Stazione, partenzaMs: Long, quanti: Int): List<Soluzione> = suTelefono { o ->
        val x = porta(da, o)
        val y = porta(a, o)
        val citta = x.citta?.takeIf { it === y.citta }
        val dal = x.punto
        val al = y.punto
        if (citta == null || dal == null || al == null) return@suTelefono emptyList()
        val (giorno, minuti) = orologio(partenzaMs)
        val mezzanotte = partenzaMs - minuti * MINUTO - partenzaMs % MINUTO
        val trovati = ArrayList<ViaggioUrbano>()
        var t = minuti
        while (trovati.size < quanti) {
            val v = citta.parti(dal, al, giorno, t) ?: break
            // Dopo due ore non è più «il prossimo»; a piedi basta una volta.
            if (v.parte > minuti + 120 || v.mezzi == 0 && trovati.any { it.mezzi == 0 }) break
            trovati += v
            t = maxOf(t, v.parte) + 1
        }
        trovati.distinctBy { v -> v.pezzi.map { it.linea?.nome to it.parte } }.map { v ->
            val prima = tratti(v, mezzanotte, if (x.luogo) "" else da.nomeBello, if (y.luogo) "" else a.nomeBello)
            intera(Soluzione(da.nome, a.nome, 0, 0, "", "", "", emptyList(), null, STATO_CITTA), da, a, prima.first().partenzaMs, prima.last().arrivoMs, prima, emptyList())
                .copy(origine = da.nomeBello, destinazione = a.nomeBello)
        }
    }.orEmpty()

    /** Ogni conto con l'orario dei treni e le reti, uno alla volta e fuori dal thread dello schermo; null senza orario. */
    private suspend fun <T> suTelefono(conto: suspend (Orario) -> T): T? = withContext(Dispatchers.Default) {
        val o = ProssimiTreni.calcolo?.orario ?: return@withContext null
        blocco.withLock { conto(o) }
    }

    /** [Soluzione.stato] dei viaggi solo con i mezzi della città. */
    const val STATO_CITTA = "CITTA"
    private const val MINUTO = 60_000L
    private const val QUANTE = 8
    private const val MASSIMO_COPPIE = 2
    private const val MASSIMO_ACCESSI = 30
    private const val MASSIMO_MINUTI = 100
    private const val LONTANO_METRI = 35_000.0
    private const val PIEDI_METRI = 2_000.0
    private const val ARRIVO_FRA_MS = 2 * 60 * MINUTO
}
