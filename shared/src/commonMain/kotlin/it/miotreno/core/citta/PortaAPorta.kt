package it.miotreno.core.citta

import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.Stazione
import it.miotreno.core.orario.AccessoStazione
import it.miotreno.core.orario.NodoOrario
import it.miotreno.core.orario.Orario
import it.miotreno.core.preferenze.PreferenzeViaggio
import it.miotreno.core.preferenze.TipoPreferenza
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.tratte.ProssimiTreni
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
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
    /** I minuti di ritardo, già contati nelle ore, quando il mezzo dice dov'è; null se si sa solo l'orario. */
    val ritardo: Int? = null,
    /** Chi dà il ritardo: «Roma Mobilità». */
    val fonte: String? = null,
    /** Quale corsa è, per guardarla di nuovo in diretta. */
    val corsa: CorsaUrbana? = null,
) {
    /** L'ora dell'orario, senza il ritardo. */
    val previstoMs: Long get() = partenzaMs - (ritardo ?: 0) * 60_000L

    /** I minuti, anche con le mappe: lì una stima, per confrontare i viaggi. */
    val minutiStimati: Int get() = if (tipo == TipoTratto.MAPPE) metri / 333 + 5 else ((arrivoMs - partenzaMs) / 60_000L).toInt()
}

/** Una corsa in un pacchetto: vale solo finché il pacchetto è quello che comincia il giorno [pacco]. */
@Serializable
data class CorsaUrbana(val pacco: Int, val profilo: Int, val partenza: Int, val postoDa: Int, val postoA: Int)

/** MAPPE: troppo lontano per andarci a piedi e senza orari dei mezzi. */
@Serializable
enum class TipoTratto { PIEDI, MEZZO, MAPPE }

/** Il viaggio con le ore vere dei mezzi e, se così si rischia il treno, che cosa si può fare. */
class StradaViva(val soluzione: Soluzione, val rischio: RischioStrada?)

/** Un mezzo in ritardo (o soppresso) che fa arrivare tardi in stazione: [attesa] è la strada aspettandolo, [altra] quella da fare invece. */
class RischioStrada(
    val mezzo: TrattoUrbano,
    val soppresso: Boolean,
    val trenoMs: Long,
    val stazione: String,
    val attesa: List<TrattoUrbano>,
    /** I minuti fra l'arrivo in stazione e il treno: sotto zero lo si perde. */
    val margine: Int,
    val altra: List<TrattoUrbano>?,
    val margineAltra: Int?,
)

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

    /** Le preferenze di viaggio (il passo, quanto si cammina al massimo): le mette l'app all'avvio. */
    @Volatile
    var preferenze: (() -> PreferenzeViaggio)? = null

    internal fun cammino(): Cammino = (preferenze?.invoke() ?: PreferenzeViaggio.predefinite).let { Cammino(it.passo.metriAlMinuto, it.piedi) }

    /** Una ricerca alla volta: le reti tengono in memoria gli orari del giorno. */
    private val blocco = Mutex()

    /** Da dove o per dove: un indirizzo con la sua città, o una stazione. */
    private class Porta(val stazione: Stazione, val punto: Punto?, val citta: CercaUrbana?) {
        val luogo: Boolean get() = Luogo.vale(stazione.codice)
    }

    /**
     * I due estremi. Di una stazione serve la città solo se l'altro è lì vicino: chi va da casa sua a Milano Centrale non deve
     * scaricare gli orari di Milano.
     */
    private suspend fun porte(da: Stazione, a: Stazione, o: Orario, quandoMs: Long): Pair<Porta, Porta> {
        fun punto(s: Stazione) = Luogo.punto(s.codice) ?: o.nodo(s.codice)?.let { o.nodi[it].punto }
        val p = punto(da)
        val q = punto(a)
        val vicini = p != null && q != null && ReteUrbana.metri(p, q) < STESSA_CITTA_METRI
        suspend fun porta(s: Stazione, x: Punto?): Porta =
            Porta(s, x, x?.takeIf { vicini || Luogo.vale(s.codice) }?.let { reti?.per(it) }?.also { it.prepara(quandoMs) })
        return porta(da, p) to porta(a, q)
    }

    /** Il passo di chi cerca e, se si parte adesso, i ritardi veri dei mezzi. */
    private suspend fun CercaUrbana.prepara(quandoMs: Long) {
        cammino = this@PortaAPorta.cammino()
        val adesso = adessoMs()
        diretta = if (quandoMs in adesso - 15 * MINUTO..adesso + DIRETTA_MS) withTimeoutOrNull(ATTESA_DIRETTA_MS) { reti?.diretta?.per(this@prepara) } else null
    }

    private val NodoOrario.punto: Punto get() = Punto(latitudine, longitudine)

    /** Il giorno (dal 1970-01-01) e i minuti di un istante, in Italia. */
    private fun orologio(ms: Long): Pair<Int, Int> = OraRoma.daEpoch(ms).let { OraRoma.giorniDaData(it.anno, it.mese, it.giorno).toInt() to it.ora * 60 + it.minuto }

    /**
     * Le coppie di stazioni da cercare per andare da [da] ad [a] uscendo da [partenzaMs] in poi, due o tre; vuota se non
     * c'è l'orario sul telefono. Di notte la metro è ferma e sarebbero solo quelle a due passi: si guarda anche dalle 5.
     */
    suspend fun coppie(da: Stazione, a: Stazione, partenzaMs: Long): List<CoppiaPorta> {
        val adesso = coppieDalle(da, a, partenzaMs)
        val mattina = mattinaDopo(partenzaMs) ?: return adesso
        return (adesso + coppieDalle(da, a, mattina)).distinctBy { it.da.codice to it.a.codice to (it.partenzaMs >= mattina) }
    }

    /** Le 5 della mattina dopo, se [ms] è di notte (dalle 23 alle 5). */
    private fun mattinaDopo(ms: Long): Long? {
        val d = OraRoma.daEpoch(ms)
        if (d.ora in 5..22) return null
        val giorno = if (d.ora >= 23) OraRoma.daEpoch(OraRoma.mezzanotte(ms) + 26 * 60 * MINUTO) else d
        return OraRoma.aEpoch(giorno.anno, giorno.mese, giorno.giorno, 5, 0)
    }

    private suspend fun coppieDalle(da: Stazione, a: Stazione, partenzaMs: Long): List<CoppiaPorta> = suTelefono { o ->
        val calcolo = ProssimiTreni.calcolo ?: return@suTelefono emptyList()
        val (x, y) = porte(da, a, o, partenzaMs)
        // La stazione dove si va non è una di quelle da cui partire: la metro fino a lì è un'altra strada ([inCitta]).
        val accessi = accessi(x, o, partenzaMs, avanti = true).filter { it.codice != a.codice }
        val comode = piuComode(x, y, o, partenzaMs)
        // Da dove si scende alla porta: quanto ci vuole si guarda all'ora in cui più o meno si arriva.
        val uscite = accessi(y, o, partenzaMs + ARRIVO_FRA_MS, avanti = false).filter { it.codice != da.codice }
        if (accessi.isEmpty() || uscite.isEmpty()) return@suTelefono listOfNotNull(comode)
        val trovate = calcolo.soluzioniPorta(accessi, uscite, partenzaMs, QUANTE)
        val gruppi = trovate.groupBy { it.da to it.a }.entries.sortedBy { (_, s) -> s.minOf { it.soluzione.arrivoMs } - s.size * 5 * MINUTO }.take(MASSIMO_COPPIE)
        if (gruppi.isNotEmpty()) gruppi.map { (chiave, s) ->
            val minuti = accessi.first { it.codice == chiave.first }.minuti
            CoppiaPorta(stazione(chiave.first, x, o), stazione(chiave.second, y, o), partenzaMs + minuti * MINUTO, s.map { it.soluzione })
        }.let { l -> if (comode == null || l.any { it.da.codice == comode.da.codice && it.a.codice == comode.a.codice }) l else l + comode }
        else {
            // Nessun treno nell'orario sul telefono (un giorno troppo lontano): le due stazioni più comode, per lefrecce.it.
            val prima = accessi.firstOrNull { ViaggiaTreno.conosce(it.codice) }
            val ultima = uscite.firstOrNull { ViaggiaTreno.conosce(it.codice) }
            if (comode != null) listOf(comode)
            else if (prima == null || ultima == null || prima.codice == ultima.codice) emptyList()
            else listOf(CoppiaPorta(stazione(prima.codice, x, o), stazione(ultima.codice, y, o), partenzaMs + prima.minuti * MINUTO, emptyList()))
        }
    }.orEmpty()

    private fun stazione(codice: String, porta: Porta, o: Orario): Stazione = if (!porta.luogo) porta.stazione else Stazione(codice, o.nodi[o.nodo(codice)!!].nome)

    /**
     * Dove l'orario sul telefono non è intero, le due stazioni più comode, da chiedere a lefrecce.it insieme alle altre: i regionali
     * dell'Emilia-Romagna (Trenitalia Tper) non sono dati aperti, e da Reggio Emilia a Modena si troverebbero solo le Frecce.
     */
    private fun piuComode(x: Porta, y: Porta, o: Orario, partenzaMs: Long): CoppiaPorta? {
        if (listOf(x, y).none { p -> p.punto?.let(o::incompletoVicino) == true }) return null
        fun comoda(p: Porta, ms: Long, avanti: Boolean) = accessi(p, o, ms, avanti, senzaOrario = true).filter { ViaggiaTreno.conosce(it.codice) }
            .minByOrNull { x -> x.minuti - o.nodi[o.nodo(x.codice)!!].let { if (it.cambio >= 10) CENTRALE_MINUTI else if (it.conTreni) CENTRALE_MINUTI / 2 else 0 } }
        val prima = comoda(x, partenzaMs, true) ?: return null
        val ultima = comoda(y, partenzaMs + ARRIVO_FRA_MS, false) ?: return null
        if (prima.codice == ultima.codice) return null
        return CoppiaPorta(stazione(prima.codice, x, o), stazione(ultima.codice, y, o), partenzaMs + prima.minuti * MINUTO, emptyList())
    }

    /** Le stazioni che si raggiungono da una porta, dalla più vicina in minuti; per una stazione solo lei. [senzaOrario]: anche quelle di cui non si sa l'orario. */
    private fun accessi(p: Porta, o: Orario, ms: Long, avanti: Boolean, senzaOrario: Boolean = false): List<AccessoStazione> {
        if (!p.luogo) return if (o.nodo(p.stazione.codice) != null) listOf(AccessoStazione(p.stazione.codice, 0)) else emptyList()
        val punto = p.punto ?: return emptyList()
        val massimo = piediMassimi()
        val vicini = o.nodi.filter { it.codice.isNotEmpty() && (senzaOrario || it.conTreni) }.map { it to ReteUrbana.metri(punto, it.punto) }.filter { it.second <= LONTANO_METRI }
        val (giorno, minuti) = orologio(ms)
        val tempi = p.citta?.minutiPer(punto, vicini.map { it.first.punto }, giorno, minuti, avanti)
        val trovati = vicini.mapIndexedNotNull { i, (n, metri) ->
            val conMezzi = tempi?.get(i)?.takeIf { it >= 0 }
            val aPiedi = if (metri <= massimo) cammino().minuti(metri) else null
            listOfNotNull(conMezzi, aPiedi).minOrNull()?.takeIf { it <= MASSIMO_MINUTI }?.let { AccessoStazione(n.codice, it + margine(n)) }
        }
        // Dove non ci sono orari dei mezzi, anche le stazioni troppo lontane per camminare, da raggiungere con le mappe: le più
        // vicine e quella grande. Altrimenti una fermatina a due passi nasconde la stazione centrale.
        val conMappe = if (tempi != null && trovati.isNotEmpty()) emptyList() else {
            val lontane = vicini.filter { it.second > massimo }.sortedBy { it.second }
            (lontane.take(3) + listOfNotNull(lontane.firstOrNull { (n, m) -> n.cambio >= 10 && m <= VICINA_METRI })).map { (n, m) -> AccessoStazione(n.codice, conMappe(m) + margine(n)) }
        }
        return (trovati + conMappe).distinctBy { it.codice }.sortedBy { it.minuti }.take(MASSIMO_ACCESSI)
    }

    /** Quanto ci vuole più o meno per [metri] in linea d'aria con le mappe (un bus, un taxi): 20 all'ora più l'attesa. */
    private fun conMappe(metri: Double): Int = (metri * ReteUrbana.GIRO / 333).toInt() + 5

    /**
     * Fin dove si va a piedi dove non ci sono mezzi (di notte, o in un paese): mezz'ora, o il massimo scelto se è di più. Più in là si
     * propongono le mappe: due chilometri con il passo lento sono più di quaranta minuti.
     */
    private fun piediMassimi(): Double = cammino().let { c -> minOf(PIEDI_METRI, maxOf(PIEDI_MINUTI, c.massimoMinuti) * c.metriMinuto / ReteUrbana.GIRO) }

    /** I minuti per trovare il binario, o per uscire: di più nei grandi nodi. */
    private fun margine(n: NodoOrario): Int = if (n.cambio >= 10) 5 else 3

    /**
     * I viaggi interi: a ogni treno di [treni] (con la sua coppia) si aggiungono la strada fino alla stazione, uscendo il più
     * tardi possibile, e quella dopo. Restano quelli in cui si fa in tempo uscendo da [partenzaMs].
     */
    suspend fun completa(da: Stazione, a: Stazione, partenzaMs: Long, treni: List<Pair<CoppiaPorta, Soluzione>>): List<Soluzione> = suTelefono { o ->
        val (x, y) = porte(da, a, o, partenzaMs)
        // Dentro la città Frecce e Italo fanno cinque minuti di strada: sono viaggi che non si comprano.
        val vicini = x.citta != null && x.citta === y.citta && x.punto != null && y.punto != null && ReteUrbana.metri(x.punto, y.punto) < DENTRO_CITTA_METRI
        treni.filter { (_, s) -> !vicini || tipi(s).none { it in VELOCI } }.mapNotNull { (coppia, s) ->
            val prima = if (!x.luogo) emptyList() else finoA(x, coppia.da, o, s.partenzaMs) ?: return@mapNotNull null
            val dopo = if (!y.luogo) emptyList() else dopo(y, coppia.a, o, s.arrivoMs) ?: return@mapNotNull null
            // Con le mappe non si sa quanto ci vuole: valgono gli orari del treno.
            val parte = prima.firstOrNull()?.takeIf { it.tipo != TipoTratto.MAPPE }?.partenzaMs ?: s.partenzaMs
            val arriva = dopo.lastOrNull()?.takeIf { it.tipo != TipoTratto.MAPPE }?.arrivoMs ?: s.arrivoMs
            if (parte < partenzaMs - MINUTO) null else intera(s, da, a, parte, arriva, prima, dopo)
        }.let(::migliori)
    } ?: treni.map { it.second }

    /**
     * Uno solo per ogni ultimo treno (lo stesso Frecciarossa si prende a Termini e a Tiburtina: vale quello che dura meno), e
     * niente viaggi che partono prima e arrivano dopo di un altro. Un regionale resta anche se una Freccia fa meglio: costa meno.
     */
    internal fun migliori(trovati: List<Soluzione>): List<Soluzione> {
        val uno = trovati.groupBy { ultimoTreno(it) }.values.map { stessi -> stessi.minWith(compareBy({ it.durataStimata + 10 * it.cambi }, { it.partenzaMs })) }
        return uno.filter { v ->
            uno.none { w ->
                w !== v && w.partenzaMs >= v.partenzaMs && w.arrivoMs <= v.arrivoMs && w.durataStimata < v.durataStimata && w.cambi <= v.cambi &&
                    (tipi(w) - tipi(v) - TipoPreferenza.REGIONALI).isEmpty()
            }
        }.sortedBy { it.partenzaMs }
    }

    private fun tipi(s: Soluzione): Set<TipoPreferenza?> = s.tratte.map { PreferenzeViaggio.tipoDi(it) }.toSet()

    /** L'ultimo treno di un viaggio, per riconoscerlo da qualunque stazione si parta. */
    internal fun ultimoTreno(s: Soluzione): Any? = s.tratte.lastOrNull()?.let { t -> t.numero?.let { it to t.arrivoMs / GIORNO } ?: (t.sigla to t.arrivoMs) }

    /**
     * Il viaggio [s] con il treno in ritardo di [ritardo] minuti all'arrivo: la strada dopo si rifà da quando si scende davvero,
     * perché la metro delle 12:20 sarà già passata.
     */
    suspend fun conRitardo(s: Soluzione, ritardo: Int): Soluzione {
        val primo = s.dopo.firstOrNull() ?: return s
        val ultimo = s.dopo.last()
        val scende = s.tratte.lastOrNull()?.arrivoMs ?: return s
        if (ritardo <= 0 || primo.tipo == TipoTratto.MAPPE) return s
        return suTelefono {
            val stazione = Punto(primo.latitudineDa, primo.longitudineDa)
            val fine = Punto(ultimo.latitudineA, ultimo.longitudineA)
            val esce = primo.partenzaMs + ritardo * MINUTO
            val citta = reti?.per(fine)?.also { it.prepara(esce) }
            val (giorno, minuti) = orologio(esce)
            val nuova = citta?.parti(stazione, fine, giorno, minuti)?.let { tratti(it, esce - minuti * MINUTO, primo.da, "", citta) }
                ?: senzaMezzi(stazione, fine, primo.da, "", esce, avanti = true)
            val arriva = nuova.last().takeIf { it.tipo != TipoTratto.MAPPE }?.arrivoMs ?: (scende + ritardo * MINUTO)
            val durata = ((arriva - s.partenzaMs) / MINUTO).toInt()
            s.copy(arrivoMs = arriva, arrivo = OraRoma.oraMinuti(arriva), durata = durataBreve(durata), dopo = nuova)
        } ?: s
    }

    private fun durataBreve(minuti: Int): String = if (minuti >= 60) "${minuti / 60}h ${minuti % 60}min" else "${minuti}min"

    private fun intera(s: Soluzione, da: Stazione, a: Stazione, parte: Long, arriva: Long, prima: List<TrattoUrbano>, dopo: List<TrattoUrbano>): Soluzione {
        val minuti = ((arriva - parte) / MINUTO).toInt()
        return s.copy(
            origine = if (prima.isEmpty()) s.origine else da.nomeBello, destinazione = if (dopo.isEmpty()) s.destinazione else a.nomeBello,
            partenzaMs = parte, arrivoMs = arriva, partenza = OraRoma.oraMinuti(parte), arrivo = OraRoma.oraMinuti(arriva),
            durata = durataBreve(minuti), prima = prima, dopo = dopo,
            // La camminata fra le due stazioni d'arrivo è già nella strada dopo.
            tratte = if (dopo.isEmpty()) s.tratte else s.tratte.mapIndexed { i, t -> if (i == s.tratte.lastIndex) t.copy(piediDopoMinuti = null) else t },
        )
    }

    /** Dalla porta alla stazione, in tempo per un treno che parte a [ms]; null se non si può. */
    private fun finoA(p: Porta, stazione: Stazione, o: Orario, ms: Long): List<TrattoUrbano>? {
        val n = o.nodo(stazione.codice)?.let { o.nodi[it] } ?: return null
        val punto = p.punto ?: return null
        val (giorno, minuti) = orologio(ms - margine(n) * MINUTO)
        val v = p.citta?.entro(punto, n.punto, giorno, minuti)
        val base = ms - margine(n) * MINUTO - minuti * MINUTO
        return v?.let { tratti(it, base, "", stazione.nomeBello, p.citta) } ?: senzaMezzi(punto, n.punto, "", stazione.nomeBello, ms - margine(n) * MINUTO, avanti = false)
    }

    /** Dalla stazione alla porta, scendendo a [ms]. */
    private fun dopo(p: Porta, stazione: Stazione, o: Orario, ms: Long): List<TrattoUrbano>? {
        val n = o.nodo(stazione.codice)?.let { o.nodi[it] } ?: return null
        val punto = p.punto ?: return null
        val (giorno, minuti) = orologio(ms + margine(n) * MINUTO)
        val v = p.citta?.parti(n.punto, punto, giorno, minuti)
        val base = ms + margine(n) * MINUTO - minuti * MINUTO
        return v?.let { tratti(it, base, stazione.nomeBello, "", p.citta) } ?: senzaMezzi(n.punto, punto, stazione.nomeBello, "", ms + margine(n) * MINUTO, avanti = true)
    }

    /** Da una stazione, scendendo a [arrivoMs], fino a un indirizzo; null senza l'orario sul telefono. */
    suspend fun daStazione(stazione: Stazione, casa: Stazione, arrivoMs: Long): List<TrattoUrbano>? = suTelefono { o ->
        val (_, y) = porte(stazione, casa, o, arrivoMs)
        dopo(y, stazione, o, arrivoMs)
    }

    /** Di quella città si sanno gli orari dei mezzi? */
    suspend fun conOrari(luogo: Stazione): Boolean = Luogo.punto(luogo.codice)?.let { reti?.per(it) } != null

    private fun senzaMezzi(da: Punto, a: Punto, nomeDa: String, nomeA: String, ms: Long, avanti: Boolean): List<TrattoUrbano> {
        val d = ReteUrbana.metri(da, a)
        val aPiedi = d <= piediMassimi()
        val durata = if (aPiedi) cammino().minuti(d) * MINUTO else 0L
        val parte = if (avanti) ms else ms - durata
        return listOf(
            TrattoUrbano(
                if (aPiedi) TipoTratto.PIEDI else TipoTratto.MAPPE, da = nomeDa, a = nomeA, partenzaMs = parte, arrivoMs = parte + durata, metri = ReteUrbana.strada(d),
                latitudineDa = da.latitudine, longitudineDa = da.longitudine, latitudineA = a.latitudine, longitudineA = a.longitudine,
            ),
        )
    }

    /** [c]: la rete da cui viene [v], per ricordare quale corsa è. */
    private fun tratti(v: ViaggioUrbano, mezzanotteMs: Long, da: String, a: String, c: CercaUrbana): List<TrattoUrbano> = v.pezzi.mapIndexed { i, p ->
        val l = p.linea
        TrattoUrbano(
            tipo = if (l == null) TipoTratto.PIEDI else TipoTratto.MEZZO, modo = l?.modo?.ordinal ?: 0, linea = l?.nome.orEmpty(), intero = l?.intero.orEmpty(),
            verso = p.verso, azienda = l?.azienda?.nome.orEmpty(), colore = l?.colore,
            da = if (i == 0 && p.da.isEmpty()) da else p.da, a = if (i == v.pezzi.lastIndex && p.a.isEmpty()) a else p.a,
            partenzaMs = mezzanotteMs + p.parte * MINUTO, arrivoMs = mezzanotteMs + p.arriva * MINUTO, fermate = p.fermate, metri = p.metri,
            latitudineDa = p.puntoDa.latitudine, longitudineDa = p.puntoDa.longitudine, latitudineA = p.puntoA.latitudine, longitudineA = p.puntoA.longitudine,
            indicativo = p.indicativo, ritardo = p.ritardo, fonte = p.ritardo?.let { c.diretta?.fonti?.firstOrNull() },
            corsa = if (l == null) null else CorsaUrbana(c.rete.primoGiorno, p.profilo, p.partenza, p.postoDa, p.postoA),
        )
    }

    /**
     * I viaggi solo con i mezzi della città, se [da] e [a] sono nella stessa: i prossimi [quanti] da [partenzaMs]. Sono
     * soluzioni senza treni: tutto il viaggio è in [Soluzione.prima].
     */
    suspend fun inCitta(da: Stazione, a: Stazione, partenzaMs: Long, quanti: Int): List<Soluzione> = suTelefono { o ->
        val (x, y) = porte(da, a, o, partenzaMs)
        val citta = x.citta?.takeIf { it === y.citta }
        val dal = x.punto
        val al = y.punto
        if (citta == null || dal == null || al == null) return@suTelefono emptyList()
        val (giorno, minuti) = orologio(partenzaMs)
        val mezzanotte = partenzaMs - minuti * MINUTO - partenzaMs % MINUTO
        val trovati = ArrayList<ViaggioUrbano>()
        var t = minuti
        // Di notte non c'è niente per ore: si propone la prima corsa della mattina.
        val prima = (minuti..minuti + NOTTE step 60).firstNotNullOfOrNull { citta.parti(dal, al, giorno, it) }
        // Fra uno e due chilometri spesso si fa prima a piedi che ad aspettare: si dice, anche oltre il massimo scelto.
        val d = ReteUrbana.metri(dal, al)
        val aPiedi = cammino().minuti(d)
        if (aPiedi <= PASSEGGIATA_MINUTI && (prima == null || prima.mezzi > 0 && minuti + aPiedi + 10 <= prima.arriva)) {
            trovati += ViaggioUrbano(listOf(PezzoUrbano(null, "", "", "", minuti, minuti + aPiedi, 0, ReteUrbana.strada(d), dal, al)))
        }
        if (prima != null && prima.parte > minuti + 120) trovati += prima
        else while (trovati.size < quanti) {
            val v = citta.parti(dal, al, giorno, t) ?: break
            // Dopo due ore non è più «il prossimo»; a piedi basta una volta.
            if (v.parte > minuti + 120 || v.mezzi == 0 && trovati.any { it.mezzi == 0 }) break
            trovati += v
            t = maxOf(t, v.parte) + 1
        }
        trovati.distinctBy { v -> v.pezzi.map { it.linea?.nome to it.parte } }.map { v ->
            val strada = tratti(v, mezzanotte, if (x.luogo) "" else da.nomeBello, if (y.luogo) "" else a.nomeBello, citta)
            intera(Soluzione(da.nome, a.nome, 0, 0, "", "", "", emptyList(), null, STATO_CITTA), da, a, strada.first().partenzaMs, strada.last().arrivoMs, strada, emptyList())
                .copy(origine = da.nomeBello, destinazione = a.nomeBello)
        }
    }.orEmpty()

    /**
     * Il viaggio [s] guardato in diretta: le ore vere dei mezzi, le coincidenze rifatte se si perdono e, se così si rischia il treno,
     * un'altra strada. Va chiamata ogni volta con il viaggio com'era stato trovato. Null se nessun mezzo dice dov'è, o se è presto.
     */
    suspend fun viva(s: Soluzione, adessoMs: Long): StradaViva? {
        val prima = inDiretta(s.prima, adessoMs)
        val dopo = inDiretta(s.dopo, adessoMs)
        if (prima == null && dopo == null) return null
        return withContext(Dispatchers.Default) {
            blocco.withLock {
                val nuovaPrima = prima?.let { (c, d) -> ConDiretta(c, d, adessoMs).segui(s.prima) } ?: s.prima
                val nuovaDopo = dopo?.let { (c, d) -> ConDiretta(c, d, adessoMs).segui(s.dopo) } ?: s.dopo
                val rischio = if (prima == null || s.tratte.isEmpty()) null else ConDiretta(prima.first, prima.second, adessoMs).rischio(s, nuovaPrima)
                val arriva = (if (s.tratte.isEmpty()) nuovaPrima.lastOrNull() else nuovaDopo.lastOrNull()?.takeIf { it.tipo != TipoTratto.MAPPE })?.arrivoMs ?: s.arrivoMs
                StradaViva(
                    s.copy(arrivoMs = arriva, arrivo = OraRoma.oraMinuti(arriva), durata = durataBreve(((arriva - s.partenzaMs) / MINUTO).toInt()), prima = nuovaPrima, dopo = nuovaDopo),
                    rischio,
                )
            }
        }
    }

    /** La città di una strada con i suoi mezzi in diretta, se ce n'è uno che passa fra poco. */
    private suspend fun inDiretta(l: List<TrattoUrbano>, adessoMs: Long): Pair<CercaUrbana, Diretta>? {
        val vicini = l.filter { it.corsa != null && it.partenzaMs in adessoMs - 45 * MINUTO..adessoMs + DIRETTA_MS }
        val primo = vicini.firstOrNull() ?: return null
        val citta = reti?.per(Punto(primo.latitudineDa, primo.longitudineDa))?.takeIf { it.vivi != null && it.rete.primoGiorno == primo.corsa?.pacco } ?: return null
        return reti?.diretta?.per(citta)?.let { citta to it }
    }

    /** Le strade viste con la diretta di una città. */
    private class ConDiretta(private val citta: CercaUrbana, private val diretta: Diretta, private val adessoMs: Long) {
        init {
            citta.cammino = cammino()
            citta.diretta = diretta
        }

        private fun cerca(da: Punto, a: Punto, ms: Long, entro: Boolean = false): List<TrattoUrbano>? {
            val (giorno, minuti) = orologio(ms)
            val v = (if (entro) citta.entro(da, a, giorno, minuti) else citta.parti(da, a, giorno, minuti)) ?: return null
            return tratti(v, ms - ms % MINUTO - minuti * MINUTO, "", "", citta)
        }

        /** [l] con le ore vere; da dove si perde un mezzo la strada si rifà. */
        fun segui(l: List<TrattoUrbano>): List<TrattoUrbano> {
            val fuori = ArrayList<TrattoUrbano>()
            for ((i, t) in l.withIndex()) {
                val prima = fuori.lastOrNull()
                if (t.tipo != TipoTratto.MEZZO) {
                    // Si riparte a piedi quando si scende davvero.
                    fuori += if (prima == null) t else t.copy(partenzaMs = prima.arrivoMs, arrivoMs = prima.arrivoMs + t.arrivoMs - t.partenzaMs)
                    continue
                }
                val vivo = t.corsa?.let { diretta.stato(it.profilo, it.partenza, it.postoDa) }
                val previsto = t.previstoMs
                val arrivo = t.arrivoMs - (t.ritardo ?: 0) * MINUTO
                val scesa = t.corsa?.let { diretta.stato(it.profilo, it.partenza, it.postoA) }
                val nuovo = when {
                    vivo == null -> t.copy(partenzaMs = previsto, arrivoMs = arrivo, ritardo = null, fonte = null)
                    // Già passato: ci si è sopra, e conta quando arriva.
                    vivo.passato -> t.copy(partenzaMs = previsto, arrivoMs = arrivo + (scesa?.ritardo ?: 0) * MINUTO, ritardo = 0, fonte = diretta.fonti.firstOrNull())
                    else -> t.copy(partenzaMs = previsto + vivo.ritardo * MINUTO, arrivoMs = arrivo + (scesa?.ritardo ?: vivo.ritardo) * MINUTO, ritardo = vivo.ritardo, fonte = diretta.fonti.firstOrNull())
                }
                var perso = vivo?.soppresso == true || scesa?.soppresso == true
                if (!perso && prima != null && vivo?.passato != true && prima.arrivoMs > nuovo.partenzaMs) {
                    val passi = prima.arrivoMs - prima.partenzaMs
                    // In anticipo, e non si è ancora usciti: si esce prima.
                    if (i == 1 && prima.tipo == TipoTratto.PIEDI && nuovo.partenzaMs - passi - MINUTO >= adessoMs - MINUTO) {
                        fuori[0] = prima.copy(partenzaMs = nuovo.partenzaMs - passi - MINUTO, arrivoMs = nuovo.partenzaMs - MINUTO)
                    } else perso = true
                }
                if (perso) {
                    val fine = l.last()
                    val nuova = cerca(Punto(t.latitudineDa, t.longitudineDa), Punto(fine.latitudineA, fine.longitudineA), maxOf(prima?.arrivoMs ?: adessoMs, adessoMs)) ?: return l
                    return fuori + nuova.mapIndexed { k, x -> if (k == nuova.lastIndex) x.copy(a = fine.a) else x }.mapIndexed { k, x -> if (k == 0 && x.da.isEmpty()) x.copy(da = t.da) else x }
                }
                fuori += nuovo
            }
            return fuori
        }

        /** Se [strada] (quella di [s] con le ore vere) arriva tardi per il treno, che cosa si può fare. */
        fun rischio(s: Soluzione, strada: List<TrattoUrbano>): RischioStrada? {
            val treno = s.tratte.first().partenzaMs
            fun margine(l: List<TrattoUrbano>) = ((treno - l.last().arrivoMs).floorDiv(MINUTO)).toInt()
            if (strada.isEmpty() || strada.last().tipo == TipoTratto.MAPPE || treno < adessoMs) return null
            val colpevole = s.prima.firstOrNull { t ->
                val v = t.corsa?.let { diretta.stato(it.profilo, it.partenza, it.postoDa) } ?: return@firstOrNull false
                !v.passato && (v.soppresso || v.ritardo > 0)
            } ?: return null
            val v = diretta.stato(colpevole.corsa!!.profilo, colpevole.corsa.partenza, colpevole.corsa.postoDa)!!
            val basta = minOf(margine(s.prima), MARGINE_SICURO)
            if (margine(strada) >= basta) return null
            // Da dove si è adesso: ancora a casa, o già alla fermata.
            val primo = s.prima.first()
            val da = if (adessoMs < primo.partenzaMs + MINUTO) primo else colpevole
            val fine = strada.last().let { Punto(it.latitudineA, it.longitudineA) }
            val inizio = Punto(da.latitudineDa, da.longitudineDa)
            val intempo = cerca(inizio, fine, treno - basta * MINUTO, entro = true)?.takeIf { it.first().partenzaMs >= adessoMs - MINUTO }
            val altra = (intempo ?: cerca(inizio, fine, adessoMs + MINUTO))?.takeIf { x ->
                x.last().arrivoMs < strada.last().arrivoMs && x.none { t -> t.corsa != null && t.corsa.profilo == colpevole.corsa.profilo && t.corsa.partenza == colpevole.corsa.partenza }
            }?.let { l -> l.mapIndexed { k, x -> if (k == l.lastIndex) x.copy(a = s.prima.last().a) else if (k == 0 && x.da.isEmpty()) x.copy(da = da.da) else x } }
            return RischioStrada(
                mezzo = colpevole.copy(partenzaMs = colpevole.previstoMs + v.ritardo * MINUTO, ritardo = v.ritardo), soppresso = v.soppresso, trenoMs = treno,
                stazione = s.tratte.first().origine, attesa = strada, margine = margine(strada), altra = altra, margineAltra = altra?.let(::margine),
            )
        }
    }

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

    /** Quanti minuti in più si fanno volentieri per la stazione grande: ci sono molti più treni. Metà per una dove passano anche quelli nazionali. */
    private const val CENTRALE_MINUTI = 10
    private const val MASSIMO_ACCESSI = 30
    private const val MASSIMO_MINUTI = 100
    private const val LONTANO_METRI = 35_000.0
    private const val PIEDI_METRI = 2_000.0

    private const val PIEDI_MINUTI = 30
    private const val DENTRO_CITTA_METRI = 20_000.0

    /** Oltre questi metri due punti non sono serviti dalla stessa rete, o ci va prima un treno. */
    private const val STESSA_CITTA_METRI = 60_000.0
    private val VELOCI = setOf(TipoPreferenza.FRECCE, TipoPreferenza.ITALO, TipoPreferenza.INTERCITY, TipoPreferenza.NOTTE)

    /** La stazione grande si propone con le mappe se è entro questi metri. */
    private const val VICINA_METRI = 10_000.0

    /** Quanti minuti si propone di fare tutti a piedi, al massimo. */
    private const val PASSEGGIATA_MINUTI = 40
    private const val GIORNO = 86_400_000L

    /** Quanti minuti avanti si cerca la prima corsa. */
    private const val NOTTE = 420
    private const val ARRIVO_FRA_MS = 2 * 60 * MINUTO

    /** I mezzi dicono dove sono quando sono in viaggio: oltre un'ora e un quarto vale l'orario. */
    private const val DIRETTA_MS = 75 * MINUTO
    private const val ATTESA_DIRETTA_MS = 6_000L

    /** Con meno di questi minuti fra l'arrivo in stazione e il treno si avvisa. */
    private const val MARGINE_SICURO = 5
}
