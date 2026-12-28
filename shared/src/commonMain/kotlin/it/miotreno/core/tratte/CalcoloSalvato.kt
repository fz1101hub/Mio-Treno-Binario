package it.miotreno.core.tratte

import it.miotreno.core.fonti.Francia
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.Tappa
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.NomiTreni
import it.miotreno.core.orario.CorsaOrario
import it.miotreno.core.orario.FermataOrario
import it.miotreno.core.orario.Orario
import it.miotreno.core.orario.Pianificatore
import it.miotreno.core.seguito.TrenoSeguito
import it.miotreno.core.tempo.OraRoma

/**
 * I viaggi delle tratte salvate, che l'app calcola e lascia a chi non può aprire l'orario intero: i widget dell'iPhone e
 * gli orologi. Finiti quelli (l'app non si apre da qualche giorno) non ne dà più.
 *
 * Il testo è fatto per pesare poco (una ventina di byte per treno): numeri in base 36, minuti invece di millisecondi, i
 * nomi scritti una volta sola.
 * ```
 * MT1
 * nome ⇥ nome ⇥ …
 * R codice partenza|codice arrivo ⇥ nome della partenza ⇥ nome dell'arrivo     (i nomi sono posti nella riga sopra)
 * minuti dalla partenza prima;treno;treno                                       treno = scarto,durata,sigla,numero,da,a,piedi prima,piedi dopo
 *                                                                               («-0» invece di «0»: il treno c'è anche su lefrecce.it)
 * C sigla ⇥ numero ⇥ pack ⇥ giorno ⇥ codice,nome,arrivo,partenza;…             (la corsa intera di un treno seguito)
 * ```
 */
class CalcoloSalvato(testo: String?) : CalcoloSulTelefono {
    private class Rotta(val da: String, val a: String, val righe: MutableList<String> = mutableListOf())

    private val nomi: List<String>
    private val rotte = HashMap<String, Rotta>()
    private val corse = ArrayList<CorsaOrario>()

    init {
        val righe = testo.orEmpty().split('\n')
        nomi = if (righe.first() == FORMATO) righe.getOrNull(1).orEmpty().split('\t') else emptyList()
        // Un file rovinato a metà non deve fermare il widget: vale quello che si è letto fin lì.
        if (nomi.isNotEmpty()) runCatching {
            var rotta: Rotta? = null
            for (r in righe.drop(2)) when {
                r.isEmpty() -> Unit
                r[0] == 'R' -> r.drop(1).split('\t').let { (chiave, da, a) -> rotta = Rotta(nomi[n(da)], nomi[n(a)]).also { rotte[chiave] = it } }
                r[0] == 'C' -> corse += corsa(r.drop(1))
                else -> rotta?.righe?.add(r)
            }
        }
    }

    override fun soluzioni(da: String, a: String, partenzaMs: Long): List<Soluzione> {
        val rotta = rotte[chiave(da, a)] ?: return emptyList()
        val fuori = ArrayList<Soluzione>()
        runCatching {
            var minuto = 0
            for (r in rotta.righe) {
                val pezzi = r.split(';')
                minuto += n(pezzi[0])
                if (minuto * MINUTO < partenzaMs) continue
                fuori += soluzione(rotta, minuto, pezzi.drop(1))
                if (fuori.size == QUANTE) break
            }
        }
        return fuori
    }

    /** Il treno [numero] di oggi con tutte le fermate, se è fra quelli lasciati (il treno seguito). */
    fun corsa(numero: Int, adessoMs: Long): CorsaOrario? =
        corse.firstOrNull { it.numero == numero && (it.fermate.last().arrivoMs ?: 0L) > adessoMs - 2 * 60 * MINUTO && it.giornoMs <= adessoMs }

    private fun soluzione(rotta: Rotta, minuto: Int, treni: List<String>): Soluzione {
        val tappe = treni.map { t ->
            val c = t.split(',')
            fun numero(i: Int): Int? = c.getOrNull(i)?.takeIf { it.isNotEmpty() }?.let { n(it) }
            val parte = (minuto + n(c[0])) * MINUTO
            val arriva = parte + n(c[1]) * MINUTO
            val sigla = nomi[n(c[2])]
            Tappa(
                origine = numero(4)?.let { nomi[it] } ?: rotta.da, destinazione = numero(5)?.let { nomi[it] } ?: rotta.a,
                partenzaMs = parte, arrivoMs = arriva, partenza = OraRoma.oraMinuti(parte), arrivo = OraRoma.oraMinuti(arriva),
                sigla = sigla, categoria = NomiTreni.lungo(sigla), numero = numero(3), piediPrimaMinuti = numero(6), piediDopoMinuti = numero(7), suLefrecce = c[0] == SU_LEFRECCE,
            )
        }
        val parte = minuto * MINUTO
        return viaggio(rotta.da, rotta.a, parte, tappe.last().arrivoMs + (tappe.last().piediDopoMinuti ?: 0) * MINUTO, tappe)
    }

    private fun corsa(riga: String): CorsaOrario {
        val (sigla, numero, pack, giorno, fermate) = riga.split('\t')
        val giornoMs = n(giorno) * MINUTO
        fun quando(s: String): Long? = if (s.isEmpty()) null else giornoMs + n(s) * MINUTO
        return CorsaOrario(
            nomi[n(sigla)], n(numero), pack, giornoMs,
            fermate.split(';').map { f -> f.split(',').let { (codice, nome, arrivo, partenza) -> FermataOrario(codice, nomi[n(nome)], quando(arrivo), quando(partenza)) } },
        )
    }

    companion object {
        private const val FORMATO = "MT1"
        private const val SU_LEFRECCE = "-0"
        private const val MINUTO = 60_000L
        private const val QUANTE = 10

        private const val MASSIMO_TRATTE = 4
        private const val ORE = 72
        private const val PER_VERSO = 150

        fun chiave(da: String, a: String) = "$da|$a"

        private fun n(s: String): Int = s.toInt(36)
        private fun b(x: Int): String = x.toString(36)

        internal fun viaggio(da: String, a: String, parteMs: Long, arrivaMs: Long, tappe: List<Tappa>): Soluzione {
            val minuti = ((arrivaMs - parteMs) / MINUTO).toInt()
            return Soluzione(
                da, a, parteMs, arrivaMs, OraRoma.oraMinuti(parteMs), OraRoma.oraMinuti(arrivaMs),
                if (minuti >= 60) "${minuti / 60}h ${minuti % 60}min" else "${minuti}min", tappe, null, Pianificatore.STATO,
            )
        }

        /**
         * Il testo con i viaggi dei prossimi tre giorni sulle prime [tratte], nei due versi, e con la corsa del treno
         * [seguito] se è francese. I treni diretti si leggono in un passaggio dell'orario; il calcolo con i cambi, molto più
         * lento, si fa solo per le stazioni che lefrecce.it non vende e che di diretti ne hanno pochi.
         */
        fun prepara(orario: Orario, pianificatore: Pianificatore, tratte: List<Tratta>, seguito: TrenoSeguito?, adessoMs: Long): String {
            val viaggi = LinkedHashMap<Pair<String, String>, List<Soluzione>>()
            for (t in tratte.take(MASSIMO_TRATTE)) for ((da, a) in listOf(t.da.codice to t.a.codice, t.a.codice to t.da.codice)) {
                if (da to a in viaggi) continue
                val fine = adessoMs + ORE * 60 * MINUTO
                val diretti = orario.diretti(da, a, adessoMs, fine)
                val soloQui = !ViaggiaTreno.conosce(da) || !ViaggiaTreno.conosce(a)
                val trovati = if (soloQui && diretti.size < POCHI_DIRETTI) conCambi(pianificatore, da, a, adessoMs, fine) else diretti
                if (trovati.isNotEmpty()) viaggi[da to a] = trovati.take(PER_VERSO)
            }
            val corsa = seguito?.takeIf { it.codiceOrigine == Francia.ORIGINE }?.let { Francia.corsaDiOggi(orario, it.numero, adessoMs) }
            return testo(viaggi, listOfNotNull(corsa))
        }

        /** Meno di otto treni diretti al giorno: chi viaggia lì usa anche i cambi. */
        private const val POCHI_DIRETTI = 8 * ORE / 24

        private fun conCambi(p: Pianificatore, da: String, a: String, adessoMs: Long, fineMs: Long): List<Soluzione> {
            val trovati = ArrayList<Soluzione>()
            var inizio = adessoMs
            while (inizio < fineMs && trovati.size < PER_VERSO / 2) {
                val pezzo = p.soluzioni(da, a, inizio, quante = 8)
                trovati += pezzo
                inizio = pezzo.lastOrNull()?.let { it.partenzaMs + MINUTO } ?: (inizio + 12 * 60 * MINUTO)
            }
            return trovati.filter { it.partenzaMs <= fineMs }
        }

        /** [viaggi]: per ogni coppia di codici le soluzioni in ordine di partenza. */
        fun testo(viaggi: Map<Pair<String, String>, List<Soluzione>>, corse: List<CorsaOrario>): String {
            val nomi = LinkedHashMap<String, Int>()
            fun nome(s: String): String = b(nomi.getOrPut(s.replace('\t', ' ').replace('\n', ' ')) { nomi.size })
            val corpo = StringBuilder()
            for ((rotta, soluzioni) in viaggi) {
                val prima = soluzioni.firstOrNull() ?: continue
                corpo.append('R').append(chiave(rotta.first, rotta.second)).append('\t').append(nome(prima.origine)).append('\t').append(nome(prima.destinazione)).append('\n')
                var minuto = 0
                for (s in soluzioni) {
                    val parte = (s.partenzaMs / MINUTO).toInt()
                    corpo.append(b(parte - minuto))
                    minuto = parte
                    for (t in s.tratte) {
                        val sale = (t.partenzaMs / MINUTO).toInt()
                        val campi = listOf(
                            if (t.suLefrecce && s.tratte.size == 1 && sale == parte) SU_LEFRECCE else b(sale - parte), b((t.arrivoMs / MINUTO).toInt() - sale), nome(t.sigla), t.numero?.let { b(it) }.orEmpty(),
                            if (t.origine == prima.origine) "" else nome(t.origine), if (t.destinazione == prima.destinazione) "" else nome(t.destinazione),
                            t.piediPrimaMinuti?.let { b(it) }.orEmpty(), t.piediDopoMinuti?.let { b(it) }.orEmpty(),
                        )
                        corpo.append(';').append(campi.dropLastWhile { it.isEmpty() }.joinToString(","))
                    }
                    corpo.append('\n')
                }
            }
            for (c in corse) {
                fun quando(ms: Long?) = ms?.let { b(((it - c.giornoMs) / MINUTO).toInt()) }.orEmpty()
                corpo.append('C').append(listOf(nome(c.sigla), b(c.numero), c.pack, b((c.giornoMs / MINUTO).toInt())).joinToString("\t")).append('\t')
                    .append(c.fermate.joinToString(";") { f -> listOf(f.codice, nome(f.nome), quando(f.arrivoMs), quando(f.partenzaMs)).joinToString(",") }).append('\n')
            }
            return FORMATO + "\n" + nomi.keys.joinToString("\t") + "\n" + corpo
        }
    }
}
