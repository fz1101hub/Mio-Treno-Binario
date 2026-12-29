package it.miotreno.core.stima

import it.miotreno.core.fonti.Tappa
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.modello.NomiTreni
import it.miotreno.core.orario.Orario
import it.miotreno.core.preferenze.PreferenzeViaggio
import it.miotreno.core.preferenze.TipoPreferenza
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.ProssimiTreni
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Dove si è, letto una volta sola, e quando: in treno mezzo minuto è un chilometro. Con la direzione (gradi dal nord) e la velocità
 * (m/s) se il telefono le sa.
 */
data class Rilevamento(val dove: Posizione, val quandoMs: Long, val precisioneMetri: Double, val direzione: Double?, val velocita: Double?)

/** Un treno su cui si potrebbe essere. */
@Serializable
data class TrenoPossibile(
    val numero: Int,
    /** «Regionale 3214». */
    val nome: String,
    /** «per Milano Centrale». */
    val verso: String,
    /** «fra Pavia e Certosa di Pavia · prossima fermata 17:42». */
    val dove: String,
    val ritardo: Int?,
)

@Serializable
data class EsitoSuCheTreno(
    /** «Sei su questo treno» o «Potresti essere su uno di questi». */
    val titolo: String,
    val treni: List<TrenoPossibile>,
    /** Perché non ce n'è nessuno. */
    val messaggio: String?,
)

/**
 * «Su che treno sono?»: dalla posizione e dall'ora, letta una volta quando si tocca il pulsante. L'orario sul telefono dice quali treni
 * possono essere qui adesso, ViaggiaTreno quale c'è davvero: con il suo ritardo deve trovarsi proprio in questo punto. La
 * posizione non esce dal telefono: si chiedono solo i numeri dei treni.
 */
object SuCheTreno {
    /** Un treno dell'orario che può essere qui: fra le fermate [i] e [i] + 1 della corsa, con [ritardo] minuti se è davvero lui. */
    internal class Candidato(
        val corsa: Int, val giorno: Int, val fermata: Int,
        /** Quanto del tratto è fatto, da 0 a 1. */
        val punto: Double,
        val ritardo: Double,
        /** La distanza dalla linea, rispetto a quella accettabile: da 0 a 1. */
        val lontano: Double,
        /** I chilometri fatti dalla fermata prima e quelli che mancano alla prossima. */
        val fatti: Double,
        val mancano: Double,
    ) {
        val peso: Double get() = lontano * 0.6 + if (ritardo < 0) -ritardo / 3 else ritardo / 15
    }

    /** Quanti si controllano con ViaggiaTreno. */
    private const val DA_CONTROLLARE = 22
    private const val MASSIMO = 4

    /** Più di così un treno in ritardo non lo si cerca. */
    private const val RITARDO_MASSIMO = 150.0
    private const val ANTICIPO_MASSIMO = 4.0

    /** I regionali non superano i 160 all'ora. */
    private const val VELOCE_MS = 47.0
    private const val IN_MOTO_MS = 5.0

    @Throws(Exception::class)
    suspend fun riconosci(viaggiaTreno: ViaggiaTreno, r: Rilevamento): EsitoSuCheTreno {
        val o = withContext(Dispatchers.Default) { ProssimiTreni.calcolo?.orario } ?: return EsitoSuCheTreno("", emptyList(), Testi.t(Chiave.GITA_SENZA_ORARIO))
        val controllati = valuta(viaggiaTreno, o, r).sortedBy { it.voto() }
        if (controllati.isEmpty()) return EsitoSuCheTreno("", emptyList(), Testi.t(Chiave.SU_CHE_TRENO_NESSUNO))
        val sicuro = sicuro(controllati)
        val mostrati = if (sicuro) controllati.take(1) + controllati.drop(1).filter { it.scarto < 2 * SICURO } else controllati
        return EsitoSuCheTreno(
            Testi.t(if (sicuro) Chiave.SU_CHE_TRENO_QUESTO else if (mostrati.size == 1) Chiave.SU_CHE_TRENO_FORSE else Chiave.SU_CHE_TRENO_UNO_DI),
            mostrati.take(MASSIMO).map { treno(o, it.candidato, it.andamento) }, null,
        )
    }

    /**
     * Un treno controllato: [scarto] dice quanto è lontano da dove dovrebbe essere, in rapporto a quello che si può pretendere ([tolleranza], in
     * minuti): fra due fermate a un'ora l'una dall'altra non si sa bene dov'è.
     */
    internal class Valutato(val candidato: Candidato, val andamento: Andamento?, val scarto: Double, val tolleranza: Double) {
        /**
         * Più basso, più probabile. Un treno di cui si sa dov'è al minuto, e che è proprio qui, è più probabile di uno che potrebbe essere
         * qui come venti chilometri più in là: per questo conta anche la tolleranza.
         */
        fun voto(peso: Double = PESO_TOLLERANZA): Double = scarto + peso * ln(tolleranza / TOLLERANZA_MINIMA)
    }

    /**
     * Il primo di [ordinati] è lui, senza dubbi: è proprio dove deve essere, e gli altri no, sia contando quanto si sa dove sono sia senza.
     * Dirlo quando non è vero è peggio che mostrarne quattro.
     */
    internal fun sicuro(ordinati: List<Valutato>): Boolean {
        val primo = ordinati.first()
        return primo.scarto < SICURO && listOf(0.0, PESO_TOLLERANZA).all { peso -> ordinati.drop(1).all { it.voto(peso) - primo.voto(peso) > DISTACCO } }
    }

    internal suspend fun valuta(viaggiaTreno: ViaggiaTreno, o: Orario, r: Rilevamento): List<Valutato> {
        val possibili = withContext(Dispatchers.Default) { candidati(o, r) }
        return coroutineScope {
            possibili.take(DA_CONTROLLARE).map { c ->
                async {
                    val a = withTimeoutOrNull(8_000L) {
                        try {
                            tappa(o, c).let { t -> t.numero?.let { n -> ViaggiaTreno.scegli(viaggiaTreno.andamentiPerSigla(t.sigla, n), t) } }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            null
                        }
                    }
                    scarto(o, c, a, r)?.let { Valutato(c, a, it, tolleranza(o, c)) }
                }
            }.awaitAll()
        }.filterNotNull()
    }

    private const val PESO_TOLLERANZA = 0.4
    private const val TOLLERANZA_MINIMA = 3.0

    private fun tolleranza(o: Orario, c: Candidato): Double = TOLLERANZA_MINIMA + 0.2 * (o.fermataArrivo[c.fermata + 1] - o.fermataPartenza[c.fermata])

    private const val SICURO = 1.3
    private const val IN_STAZIONE_KM = 0.7
    private const val DISTACCO = 0.6

    /** I treni dell'orario che adesso possono passare da qui, dal più probabile; uno solo per numero. */
    internal fun candidati(o: Orario, r: Rilevamento): List<Candidato> {
        val oggi = OraRoma.daEpoch(r.quandoMs).let { OraRoma.giorniDaData(it.anno, it.mese, it.giorno) }.toInt()
        val kx = 111.32 * cos(r.dove.lat * PI / 180)
        val ky = 110.57
        val nodi = o.nodi.size
        val x = DoubleArray(nodi) { (o.nodi[it].longitudine - r.dove.lon) * kx }
        val y = DoubleArray(nodi) { (o.nodi[it].latitudine - r.dove.lat) * ky }
        val tracciati = tracciati(o)
        val precisione = (r.precisioneMetri / 1000).coerceIn(0.0, 3.0)
        val inMoto = r.velocita != null && r.velocita > IN_MOTO_MS
        val fuori = HashMap<Int, Candidato>()
        // Dopo mezzanotte girano ancora i treni di ieri.
        for (giorno in listOf(oggi, oggi - 1)) {
            val minuto = (r.quandoMs - Orario.istante(giorno, 0)) / 60_000.0
            for (k in 0 until o.corse) {
                val numero = o.numero(k) ?: continue
                val prima = o.corsaPrima[k]
                val ultima = prima + o.corsaFermate[k] - 1
                if (minuto < o.fermataPartenza[prima] - 10 || minuto > o.fermataArrivo[ultima] + RITARDO_MASSIMO) continue
                if (o.bus(k) || !o.attiva(k, giorno)) continue
                var migliore: Candidato? = null
                for (i in prima until ultima) {
                    val parte = o.fermataPartenza[i]
                    val arriva = o.fermataArrivo[i + 1]
                    if (minuto < parte - ANTICIPO_MASSIMO - 2 || minuto > arriva + RITARDO_MASSIMO) continue
                    val a = o.fermataNodo[i]
                    val b = o.fermataNodo[i + 1]
                    val dx = x[b] - x[a]
                    val dy = y[b] - y[a]
                    val lungo = sqrt(dx * dx + dy * dy)
                    // Da lontano si guarda in fretta; poi, se le fermate sono distanti, dove passano davvero i binari.
                    val largo = 1.5 + precisione + (lungo * 0.25).coerceAtMost(45.0)
                    if (minOf(x[a], x[b]) > largo || maxOf(x[a], x[b]) < -largo || minOf(y[a], y[b]) > largo || maxOf(y[a], y[b]) < -largo) continue
                    val dritto = punto(x[a], y[a], x[b], y[b], precisione)
                    val p = if (lungo <= DRITTO_FINO_A) dritto else {
                        val linee = tracciati.percorsi(a, b)
                        // Le linee veloci corrono accanto a quella di sempre, qualche chilometro più in là, o tagliano dritto.
                        val veloce = veloce(o.sigla(k))
                        val sulla = linee.map { lungo(it, x, y, precisione, if (veloce) 7.0 else 1.0) }.minByOrNull { it.lontano }
                        if (sulla != null && (sulla.lontano <= 1 || !veloce)) sulla else dritto
                    }
                    if (p.lontano > 1) continue
                    val f = if (p.tutti < 0.05) 0.0 else p.fatti / p.tutti
                    val ritardo = minuto - (parte + f * (arriva - parte))
                    if (ritardo < -ANTICIPO_MASSIMO || ritardo > RITARDO_MASSIMO) continue
                    if (inMoto && r.direzione != null && p.tutti > 0.5 && angolo(atan2(p.dx, p.dy) * 180 / PI, r.direzione) > 100) continue
                    val c = Candidato(k, giorno, i, f, ritardo, p.lontano, p.fatti, p.tutti - p.fatti)
                    if (migliore == null || c.peso < migliore.peso) migliore = c
                }
                val c = migliore ?: continue
                if (r.velocita != null && r.velocita > VELOCE_MS && regionale(o.sigla(k))) continue
                if (fuori[numero].let { it == null || c.peso < it.peso }) fuori[numero] = c
            }
        }
        return fuori.values.sortedBy { it.peso }
    }

    /** Fin qui fra una fermata e l'altra la linea si può pensare dritta. */
    private const val DRITTO_FINO_A = 25.0

    /** L'ultimo orario usato, con le strade già cercate. */
    private var ultimi: Pair<Orario, Tracciati>? = null
    private fun tracciati(o: Orario): Tracciati = ultimi?.takeIf { it.first === o }?.second ?: Tracciati(o).also { ultimi = o to it }

    /** Dove si è lungo un tratto: i chilometri fatti su [tutti], verso dove va lì ([dx], [dy]) e quanto si è [lontano], da 0 a 1. */
    private class Posto(val fatti: Double, val tutti: Double, val dx: Double, val dy: Double, val lontano: Double)

    /**
     * Il punto più vicino a qui (0, 0) sulla retta fra due fermate. Più ci si allontana dalle fermate, più la linea può allontanarsi dalla retta;
     * accanto a una stazione si deve essere davvero lì, non in quella dall'altra parte della città. Se è un pezzo di una linea più lunga ([prima] e
     * [dopo] sono gli altri chilometri), lontano dagli estremi se ne accettano [largo] in più.
     */
    private fun punto(ax: Double, ay: Double, bx: Double, by: Double, precisione: Double, prima: Double = 0.0, dopo: Double = 0.0, largo: Double = 0.0): Posto {
        val dx = bx - ax
        val dy = by - ay
        val lungo = sqrt(dx * dx + dy * dy)
        val f = if (lungo < 0.05) 0.0 else ((-ax * dx - ay * dy) / (lungo * lungo)).coerceIn(0.0, 1.0)
        val px = ax + f * dx
        val py = ay + f * dy
        val dalle = minOf(f, 1 - f) * lungo
        val accettabile = 1.0 + precisione + (lungo * 0.05).coerceAtMost(1.5) + minOf((lungo * 0.12).coerceAtMost(20.0), dalle * 0.6) +
            minOf(largo, minOf(prima + f * lungo, dopo + (1 - f) * lungo) * 0.3)
        return Posto(f * lungo, lungo, dx, dy, sqrt(px * px + py * py) / accettabile)
    }

    /** Come [punto], lungo le stazioni di una [linea]. */
    private fun lungo(linea: IntArray, x: DoubleArray, y: DoubleArray, precisione: Double, largo: Double): Posto {
        val tutti = (1 until linea.size).sumOf { i -> hypot(x[linea[i]] - x[linea[i - 1]], y[linea[i]] - y[linea[i - 1]]) }
        var fatti = 0.0
        var migliore: Posto? = null
        for (i in 1 until linea.size) {
            val a = linea[i - 1]
            val b = linea[i]
            val pezzo = hypot(x[b] - x[a], y[b] - y[a])
            val p = punto(x[a], y[a], x[b], y[b], precisione, fatti, tutti - fatti - pezzo, largo)
            if (migliore == null || p.lontano < migliore.lontano) migliore = Posto(fatti + p.fatti, tutti, p.dx, p.dy, p.lontano)
            fatti += pezzo
        }
        return migliore!!
    }

    private fun hypot(a: Double, b: Double) = sqrt(a * a + b * b)

    private fun tipo(sigla: String): TipoPreferenza = PreferenzeViaggio.tipoDi(Tappa("", "", 0L, 0L, "", "", sigla, NomiTreni.lungo(sigla), null))
    private fun veloce(sigla: String): Boolean = tipo(sigla).let { it == TipoPreferenza.FRECCE || it == TipoPreferenza.ITALO }

    private fun angolo(a: Double, b: Double): Double = abs(((a - b) % 360 + 540) % 360 - 180)

    private fun regionale(sigla: String): Boolean = tipo(sigla) == TipoPreferenza.REGIONALI

    private fun tappa(o: Orario, c: Candidato): Tappa {
        val parte = Orario.istante(c.giorno, o.fermataPartenza[c.fermata])
        val arriva = Orario.istante(c.giorno, o.fermataArrivo[c.fermata + 1])
        val sigla = o.sigla(c.corsa)
        return Tappa(
            o.nodi[o.fermataNodo[c.fermata]].nome, o.nodi[o.fermataNodo[c.fermata + 1]].nome, parte, arriva, OraRoma.oraMinuti(parte), OraRoma.oraMinuti(arriva),
            sigla, NomiTreni.lungo(sigla), o.numero(c.corsa),
        )
    }

    /** Quanto è improbabile che sia lui (0 = è lui); null se non può essere: soppresso, già arrivato, non partito o da un'altra parte. */
    private fun scarto(o: Orario, c: Candidato, a: Andamento?, r: Rilevamento): Double? {
        val vivo = a?.takeIf { ViaggiaTreno.diQuestaCorsa(it, tappa(o, c)) }
        // Senza notizie resta l'orario: un treno puntuale è più probabile di uno in ritardo.
        if (vivo == null) return if (c.ritardo > 60) null else c.peso + 0.7
        if (vivo.soppresso) return null
        val fermo = r.velocita == null || r.velocita < IN_MOTO_MS
        val ultima = c.fermata + 1 == o.corsaPrima[c.corsa] + o.corsaFermate[c.corsa] - 1
        if (vivo.arrivato && !(ultima && c.punto > 0.9)) return null
        if (vivo.nonPartito) return if (fermo && c.fermata == o.corsaPrima[c.corsa] && c.punto < 0.1) c.peso else null
        // La fermata dopo è già passata: il treno è più avanti.
        val dopo = o.nodi[o.fermataNodo[c.fermata + 1]].codice
        val prossima = vivo.fermate.firstOrNull { it.codice == dopo }
        if (prossima != null && c.punto < 0.85 && vivo.superata(prossima)) return null
        val errore = abs(c.ritardo - vivo.ritardo)
        val tolleranza = tolleranza(o, c)
        return if (errore > 2 * tolleranza + 5) null else c.lontano * 0.6 + errore / tolleranza
    }

    private fun treno(o: Orario, c: Candidato, a: Andamento?): TrenoPossibile {
        val t = tappa(o, c)
        val ritardo = a?.takeIf { ViaggiaTreno.diQuestaCorsa(it, t) && it.ritardoNoto }?.ritardo
        val da = NomiStazioni.bello(t.origine)
        val verso = NomiStazioni.bello(t.destinazione)
        val dove = when {
            c.fatti < IN_STAZIONE_KM -> Testi.t(Chiave.SU_CHE_TRENO_A, da)
            c.mancano < IN_STAZIONE_KM -> Testi.t(Chiave.SU_CHE_TRENO_A, verso)
            else -> Testi.t(Chiave.SU_CHE_TRENO_FRA, da, verso)
        }
        // La prossima fermata, con il ritardo che si sa o quello che si vede da dove si è.
        val minuti = ritardo ?: c.ritardo.roundToInt().coerceAtLeast(0)
        val alle = if (c.mancano < IN_STAZIONE_KM && c.fatti >= IN_STAZIONE_KM) null else Testi.t(Chiave.SU_CHE_TRENO_PROSSIMA, OraRoma.oraMinuti(t.arrivoMs + minuti * 60_000L))
        return TrenoPossibile(
            numero = o.numero(c.corsa) ?: 0, nome = "${t.categoria} ${t.numero}".trim(),
            verso = Testi.t(Chiave.PER_LUOGO, NomiStazioni.bello(o.nodi[o.fermataNodo[o.corsaPrima[c.corsa] + o.corsaFermate[c.corsa] - 1]].nome)),
            dove = listOfNotNull(dove, alle).joinToString(" · "), ritardo = ritardo,
        )
    }
}
