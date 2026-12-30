package it.miotreno.core.gita

import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.Tappa
import it.miotreno.core.modello.NomiTreni
import it.miotreno.core.modello.Stazione
import it.miotreno.core.orario.Orario
import it.miotreno.core.preferenze.PreferenzeViaggio
import it.miotreno.core.preferenze.TipoPreferenza
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tratte.CalcoloSalvato

/** Un treno che porta fino al treno comune: «Regionale 4102» dalle 9:05 alle 9:48, e poi si sale in [dove]. */
data class Raggiunge(val treno: TrenoGita, val dove: String, val saleMs: Long)

/** Un treno su cui viaggiare insieme. */
data class TrenoInsieme(
    val nome: String,
    /** Il viaggio di chi usa l'app e quello dell'altra persona, per aprirli. */
    val mio: Soluzione,
    val suo: Soluzione,
    /** Come si raggiunge il treno comune, se non passa dalla propria stazione. */
    val ioRaggiungo: Raggiunge?,
    val altraRaggiunge: Raggiunge?,
    val insiemeDalMs: Long,
    val arrivaMs: Long,
) {
    val minutiInsieme: Int get() = ((arrivaMs - insiemeDalMs) / 60_000L).toInt()
}

/**
 * «Saliamo sullo stesso treno»: due persone partono da due stazioni e vanno nello stesso posto. Si cercano i treni che passano da tutte e due, e quelli
 * che passano da una sola e che l'altra raggiunge con un regionale, con almeno otto minuti per cambiare. Un passaggio dell'orario sul telefono.
 */
object Insieme {
    private class Salita(val corsa: Int, val parte: Int, val arriva: Int)

    fun cerca(o: Orario, giorno: Int, dalle: Int, mia: Stazione, altra: Stazione, dove: Stazione, evitati: Set<TipoPreferenza> = emptySet()): List<TrenoInsieme> {
        val a = o.nodo(mia.codice) ?: return emptyList()
        val b = o.nodo(altra.codice) ?: return emptyList()
        val d = o.nodo(dove.codice) ?: return emptyList()
        if (a == b || a == d || b == d) return emptyList()
        val daA = HashMap<Int, ArrayList<Salita>>()
        val daB = HashMap<Int, ArrayList<Salita>>()
        val comuni = ArrayList<Int>()
        for (k in 0 until o.corse) {
            if (o.bus(k) || !o.attiva(k, giorno) || tipo(o, k) in evitati) continue
            val prima = o.corsaPrima[k]
            val fine = prima + o.corsaFermate[k]
            for ((n, dove) in listOf(a to daA, b to daB)) {
                val i = (prima until fine).firstOrNull { o.fermataNodo[it] == n && o.fermataVincoli[it].toInt() and 1 == 0 } ?: continue
                val parte = o.fermataPartenza[i]
                if (parte < dalle) continue
                // Per arrivare al treno comune bastano i regionali: un altro biglietto con il posto prenotato non serve a nessuno.
                if (tipo(o, k) == TipoPreferenza.REGIONALI) for (j in i + 1 until fine) {
                    // Chi passa già da dove si va, scende lì: non prosegue per tornare indietro con l'altro treno.
                    if (o.fermataNodo[j] == d || o.fermataArrivo[j] - parte > MASSIMO_PRIMA) break
                    if (o.fermataVincoli[j].toInt() and 2 == 0) dove.getOrPut(o.fermataNodo[j]) { ArrayList() } += Salita(k, parte, o.fermataArrivo[j])
                }
            }
            if ((prima until fine).any { o.fermataNodo[it] == d && o.fermataVincoli[it].toInt() and 2 == 0 }) comuni += k
        }
        val trovati = ArrayList<TrenoInsieme>()
        for (k in comuni) {
            val prima = o.corsaPrima[k]
            val fine = prima + o.corsaFermate[k]
            val scende = (prima until fine).last { o.fermataNodo[it] == d && o.fermataVincoli[it].toInt() and 2 == 0 }
            val io = sale(o, k, prima, scende, a, daA, dalle)
            val lei = sale(o, k, prima, scende, b, daB, dalle)
            if (io == null || lei == null || io.second != null && lei.second != null) continue
            val dal = maxOf(o.fermataPartenza[io.first], o.fermataPartenza[lei.first])
            val arriva = o.fermataArrivo[scende]
            // Un quarto d'ora insieme non è viaggiare insieme.
            if (arriva - dal < MINIMO_INSIEME || (arriva - dal) * 4 < arriva - minOf(o.fermataPartenza[io.first], o.fermataPartenza[lei.first])) continue
            trovati += TrenoInsieme(
                nome(o, k), viaggio(o, giorno, k, io, scende), viaggio(o, giorno, k, lei, scende), raggiunge(o, giorno, k, io), raggiunge(o, giorno, k, lei),
                Orario.istante(giorno, dal), Orario.istante(giorno, arriva),
            )
        }
        // Lo stesso treno in due archivi è uno; fra due che partono e arrivano vicini resta quello senza cambi, o il più veloce.
        val unici = trovati.sortedWith(compareBy<TrenoInsieme> { if (it.ioRaggiungo == null && it.altraRaggiunge == null) 0 else 1 }.thenBy { it.mio.durataMinuti + it.suo.durataMinuti })
            .distinctBy { it.nome to it.arrivaMs }
        val tenuti = ArrayList<TrenoInsieme>()
        for (t in unici) {
            val meglio = tenuti.any { x -> x.mio.partenzaMs >= t.mio.partenzaMs && x.suo.partenzaMs >= t.suo.partenzaMs && x.arrivaMs <= t.arrivaMs }
            if (!meglio) tenuti += t
        }
        return tenuti.sortedBy { it.mio.partenzaMs }.take(MASSIMO)
    }

    /** Dove si sale sulla corsa [k]: dalla propria stazione, o dove si arriva con un regionale. (posto della fermata, come ci si arriva). */
    private fun sale(o: Orario, k: Int, prima: Int, scende: Int, casa: Int, raggiunte: Map<Int, List<Salita>>, dalle: Int): Pair<Int, Salita?>? {
        for (i in prima until scende) if (o.fermataNodo[i] == casa) return if (o.fermataVincoli[i].toInt() and 1 == 0 && o.fermataPartenza[i] >= dalle) i to null else null
        var meglio: Pair<Int, Salita>? = null
        for (i in prima until scende) {
            if (o.fermataVincoli[i].toInt() and 1 != 0) continue
            val parte = o.fermataPartenza[i]
            val s = raggiunte[o.fermataNodo[i]].orEmpty().filter { it.corsa != k && it.arriva + CAMBIO <= parte && parte - it.arriva <= ATTESA }.maxByOrNull { it.parte } ?: continue
            // Si parte da casa il più tardi possibile; a parità si sale prima, per stare insieme di più.
            if (meglio == null || s.parte > meglio.second.parte) meglio = i to s
        }
        return meglio
    }

    private fun raggiunge(o: Orario, giorno: Int, k: Int, s: Pair<Int, Salita?>): Raggiunge? = s.second?.let {
        Raggiunge(TrenoGita(nome(o, it.corsa), Orario.istante(giorno, it.parte), Orario.istante(giorno, it.arriva)), o.nodi[o.fermataNodo[s.first]].nome, Orario.istante(giorno, o.fermataPartenza[s.first]))
    }

    private fun viaggio(o: Orario, giorno: Int, k: Int, s: Pair<Int, Salita?>, scende: Int): Soluzione {
        val primo = s.second?.let { x ->
            val i = (o.corsaPrima[x.corsa] until o.corsaPrima[x.corsa] + o.corsaFermate[x.corsa]).first { o.fermataPartenza[it] == x.parte }
            val j = (i + 1 until o.corsaPrima[x.corsa] + o.corsaFermate[x.corsa]).first { o.fermataNodo[it] == o.fermataNodo[s.first] }
            tappa(o, giorno, x.corsa, i, j)
        }
        val tratte = listOfNotNull(primo, tappa(o, giorno, k, s.first, scende))
        return CalcoloSalvato.viaggio(tratte.first().origine, tratte.last().destinazione, tratte.first().partenzaMs, tratte.last().arrivoMs, tratte)
    }

    private fun tappa(o: Orario, giorno: Int, k: Int, i: Int, j: Int): Tappa {
        val parte = Orario.istante(giorno, o.fermataPartenza[i])
        val arriva = Orario.istante(giorno, o.fermataArrivo[j])
        return Tappa(
            o.nodi[o.fermataNodo[i]].nome, o.nodi[o.fermataNodo[j]].nome, parte, arriva, OraRoma.oraMinuti(parte), OraRoma.oraMinuti(arriva), o.sigla(k), NomiTreni.lungo(o.sigla(k)), o.numero(k),
            indicativo = o.indicativa(k, giorno), suLefrecce = o.packDi(k).suLefrecce,
        )
    }

    private fun nome(o: Orario, k: Int): String = listOfNotNull(NomiTreni.lungo(o.sigla(k)), o.numero(k)?.toString()).joinToString(" ")

    private fun tipo(o: Orario, k: Int): TipoPreferenza = o.sigla(k).let { s -> PreferenzeViaggio.tipoDi(Tappa("", "", 0L, 0L, "", "", s, NomiTreni.lungo(s), null)) }

    private const val CAMBIO = 8
    private const val ATTESA = 50
    private const val MASSIMO_PRIMA = 120
    private const val MINIMO_INSIEME = 20
    private const val MASSIMO = 24
}
