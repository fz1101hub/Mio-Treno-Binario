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
    ) {
        val peso: Double get() = lontano * 0.6 + if (ritardo < 0) -ritardo / 3 else ritardo / 15
    }

    /** Quanti si controllano con ViaggiaTreno. */
    private const val DA_CONTROLLARE = 14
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
        val possibili = withContext(Dispatchers.Default) { candidati(o, r) }
        val controllati = coroutineScope {
            possibili.take(DA_CONTROLLARE).map { c ->
                async {
                    val a = withTimeoutOrNull(8_000L) {
                        try {
                            viaggiaTreno.andamentoDellaTappa(tappa(o, c))
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            null
                        }
                    }
                    voto(o, c, a, r)?.let { Triple(c, a, it) }
                }
            }.awaitAll()
        }.filterNotNull().sortedBy { it.third }
        if (controllati.isEmpty()) return EsitoSuCheTreno("", emptyList(), Testi.t(Chiave.SU_CHE_TRENO_NESSUNO))
        val primo = controllati[0]
        val sicuro = primo.third < SICURO && (controllati.size == 1 || controllati[1].third - primo.third > DISTACCO)
        val mostrati = if (sicuro) controllati.take(1) + controllati.drop(1).filter { it.third < 2 * SICURO } else controllati
        return EsitoSuCheTreno(
            Testi.t(if (sicuro) Chiave.SU_CHE_TRENO_QUESTO else Chiave.SU_CHE_TRENO_UNO_DI),
            mostrati.take(MASSIMO).map { (c, a, _) -> treno(o, c, a) }, null,
        )
    }

    private const val SICURO = 1.3
    private const val DISTACCO = 0.6

    /** I treni dell'orario che adesso possono passare da qui, dal più probabile; uno solo per numero. */
    internal fun candidati(o: Orario, r: Rilevamento): List<Candidato> {
        val oggi = OraRoma.daEpoch(r.quandoMs).let { OraRoma.giorniDaData(it.anno, it.mese, it.giorno) }.toInt()
        val kx = 111.32 * cos(r.dove.lat * PI / 180)
        val ky = 110.57
        val nodi = o.nodi.size
        val x = DoubleArray(nodi) { (o.nodi[it].longitudine - r.dove.lon) * kx }
        val y = DoubleArray(nodi) { (o.nodi[it].latitudine - r.dove.lat) * ky }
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
                    // I binari non vanno dritti: più lontane sono le fermate, più la linea si può allontanare dalla retta.
                    val accettabile = 1.0 + (r.precisioneMetri / 1000).coerceIn(0.0, 3.0) + (lungo * 0.12).coerceAtMost(20.0)
                    if (minOf(x[a], x[b]) > accettabile || maxOf(x[a], x[b]) < -accettabile || minOf(y[a], y[b]) > accettabile || maxOf(y[a], y[b]) < -accettabile) continue
                    val f = if (lungo < 0.05) 0.0 else ((-x[a] * dx - y[a] * dy) / (lungo * lungo)).coerceIn(0.0, 1.0)
                    val px = x[a] + f * dx
                    val py = y[a] + f * dy
                    val distanza = sqrt(px * px + py * py)
                    if (distanza > accettabile) continue
                    val ritardo = minuto - (parte + f * (arriva - parte))
                    if (ritardo < -ANTICIPO_MASSIMO || ritardo > RITARDO_MASSIMO) continue
                    if (inMoto && r.direzione != null && lungo > 0.5 && angolo(atan2(dx, dy) * 180 / PI, r.direzione) > 100) continue
                    val c = Candidato(k, giorno, i, f, ritardo, distanza / accettabile)
                    if (migliore == null || c.peso < migliore.peso) migliore = c
                }
                val c = migliore ?: continue
                if (r.velocita != null && r.velocita > VELOCE_MS && regionale(o.sigla(k))) continue
                if (fuori[numero].let { it == null || c.peso < it.peso }) fuori[numero] = c
            }
        }
        return fuori.values.sortedBy { it.peso }
    }

    private fun angolo(a: Double, b: Double): Double = abs(((a - b) % 360 + 540) % 360 - 180)

    private fun regionale(sigla: String): Boolean =
        PreferenzeViaggio.tipoDi(Tappa("", "", 0L, 0L, "", "", sigla, NomiTreni.lungo(sigla), null)) == TipoPreferenza.REGIONALI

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
    private fun voto(o: Orario, c: Candidato, a: Andamento?, r: Rilevamento): Double? {
        val tratto = o.fermataArrivo[c.fermata + 1] - o.fermataPartenza[c.fermata]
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
        val tolleranza = 3 + 0.2 * tratto
        return if (errore > 2 * tolleranza + 5) null else c.lontano * 0.6 + errore / tolleranza
    }

    private fun treno(o: Orario, c: Candidato, a: Andamento?): TrenoPossibile {
        val t = tappa(o, c)
        val ritardo = a?.takeIf { ViaggiaTreno.diQuestaCorsa(it, t) && it.ritardoNoto }?.ritardo
        val da = NomiStazioni.bello(t.origine)
        val verso = NomiStazioni.bello(t.destinazione)
        val dove = when {
            c.punto < 0.03 -> Testi.t(Chiave.SU_CHE_TRENO_A, da)
            c.punto > 0.97 -> Testi.t(Chiave.SU_CHE_TRENO_A, verso)
            else -> Testi.t(Chiave.SU_CHE_TRENO_FRA, da, verso)
        }
        // La prossima fermata, con il ritardo che si sa o quello che si vede da dove si è.
        val minuti = ritardo ?: c.ritardo.roundToInt().coerceAtLeast(0)
        val alle = if (c.punto > 0.97) null else Testi.t(Chiave.SU_CHE_TRENO_PROSSIMA, OraRoma.oraMinuti(t.arrivoMs + minuti * 60_000L))
        return TrenoPossibile(
            numero = o.numero(c.corsa) ?: 0, nome = "${t.categoria} ${t.numero}".trim(),
            verso = Testi.t(Chiave.PER_LUOGO, NomiStazioni.bello(o.nodi[o.fermataNodo[o.corsaPrima[c.corsa] + o.corsaFermate[c.corsa] - 1]].nome)),
            dove = listOfNotNull(dove, alle).joinToString(" · "), ritardo = ritardo,
        )
    }
}
