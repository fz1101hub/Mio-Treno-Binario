package it.miotreno.core

import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.Stazione
import it.miotreno.core.modello.TipoTabellone
import it.miotreno.core.orario.NodoOrario
import it.miotreno.core.orario.Orario
import it.miotreno.core.orario.Pianificatore
import it.miotreno.core.schermate.ArrivoEntro
import it.miotreno.core.schermate.LineaAdesso
import it.miotreno.core.schermate.RicercaSoluzioni
import it.miotreno.core.schermate.chiaveSoluzione
import it.miotreno.core.stima.Posizione
import it.miotreno.core.stima.Rilevamento
import it.miotreno.core.stima.SuCheTreno
import it.miotreno.core.stima.Tracciati
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.tratte.CalcoloSulTelefono
import it.miotreno.core.tratte.ProssimiTreni
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/** «Arrivo entro», «Su che treno sono?» e «Com'è la linea» con i dati veri di adesso, quando la CI ha l'orario e le fonti rispondono. */
class CinqueVeroTest {
    private val orario = listOf("../androidApp/src/main/assets/orario/orario.bin", "androidApp/src/main/assets/orario/orario.bin")
        .map(::File).firstOrNull { it.exists() }?.let { Orario.leggi(it.readBytes()) }

    @BeforeTest
    fun prima() {
        val o = orario ?: return
        val p = Pianificatore(o)
        ProssimiTreni.calcolo = object : CalcoloSulTelefono {
            override val orario: Orario get() = o
            override fun soluzioni(da: String, a: String, partenzaMs: Long) = p.soluzioni(da, a, partenzaMs, quante = 8)
        }
    }

    @AfterTest
    fun dopo() {
        ProssimiTreni.calcolo = null
    }

    /** L'ultimo che arriva in tempo è lo stesso che si trova sfogliando lefrecce.it dall'inizio della mattina. */
    @Test
    fun arrivoEntro() = runBlocking {
        if (orario == null) return@runBlocking
        val leFrecce = LeFrecce()
        val domani = OraRoma.daEpoch(adessoMs() + 86_400_000L)
        var confronti = 0
        var giusti = 0
        // Un'ora sola per tratta: sono già una trentina di richieste a lefrecce.it.
        for ((nomi, codici, ora) in listOf(
            Triple("PAVIA" to "MILANO CENTRALE", "S01860" to "S01700", 9 to 30), Triple("ROMA TERMINI" to "MILANO CENTRALE", "S08409" to "S01700", 13 to 0),
            Triple("RIMINI" to "BOLOGNA CENTRALE", "S05071" to "S05043", 9 to 30), Triple("ORTE" to "ROMA TERMINI", "S08209" to "S08409", 13 to 0),
        )) {
            val (h, m) = ora
            val entro = OraRoma.aEpoch(domani.anno, domani.mese, domani.giorno, h, m)
            val da = Stazione(codici.first, nomi.first)
            val a = Stazione(codici.second, nomi.second)
            val inizio = System.nanoTime()
            val r = RicercaSoluzioni(leFrecce, ViaggiaTreno())
            val riuscita = runCatching { r.cercaEntro(da, a, entro, null) }.getOrElse { println("${nomi.first}: ${it.message}"); false }
            val secondi = (System.nanoTime() - inizio) / 1e9
            if (!riuscita) continue
            val etichette = ArrivoEntro.etichette(r.soluzioni, entro)
            println("${nomi.first} → ${nomi.second} entro le $h:$m in ${"%.1f".format(secondi)} s: " + r.soluzioni.joinToString(" // ") { v ->
                "${v.soluzione.partenza}–${v.soluzione.arrivo} ${v.soluzione.tratte.joinToString("+") { it.nomeTreno }}" + (etichette[chiaveSoluzione(v.soluzione)]?.let { " [${it.titolo}, ${it.testo}]" } ?: "")
            })
            assertTrue(r.soluzioni.all { it.soluzione.arrivoMs <= entro })
            // A mano: tutte le pagine di lefrecce.it dalle cinque e mezza prima dell'ora.
            val ids = leFrecce.idDi(da)?.let { x -> leFrecce.idDi(a)?.let { x to it } } ?: continue
            val tutte = ArrayList<Soluzione>()
            var ms = entro - (if (nomi.first == "ROMA TERMINI") 330 else 150) * 60_000L
            for (pagina in 0 until 12) {
                val p = runCatching { leFrecce.soluzioni(ids.first, ids.second, ms) }.getOrDefault(emptyList())
                tutte += p
                ms = (p.maxOfOrNull { it.partenzaMs } ?: break) + 60_000L
                if (ms >= entro) break
            }
            val ultimo = tutte.filter { it.arrivoMs <= entro }.maxOfOrNull { it.partenzaMs } ?: continue
            confronti++
            val nostro = r.soluzioni.maxOfOrNull { it.soluzione.partenzaMs } ?: 0L
            if (nostro >= ultimo) giusti++ else println("   lefrecce ne ha uno dopo: ${OraRoma.oraMinuti(ultimo)}, noi ${OraRoma.oraMinuti(nostro)}")
        }
        println("Arrivo entro: $giusti giusti su $confronti")
        assertTrue(giusti == confronti, "l'ultimo treno in tempo non è quello: $giusti su $confronti")
    }

    @Test
    fun lineaAdesso() = runBlocking {
        val viaggiaTreno = ViaggiaTreno()
        for ((nomi, codici) in listOf(
            ("ROMA TERMINI" to "ORTE") to ("S08409" to "S08209"), ("MILANO CENTRALE" to "PAVIA") to ("S01700" to "S01860"), ("BOLOGNA CENTRALE" to "RIMINI") to ("S05043" to "S05071"),
            ("ROMA TERMINI" to "MILANO CENTRALE") to ("S08409" to "S01700"), ("NAPOLI CENTRALE" to "SALERNO") to ("S09218" to "S09818"), ("TORINO PORTA NUOVA" to "ASTI") to ("S00219" to "S00462"),
        )) {
            println("${nomi.first} → ${nomi.second}: " + (LineaAdesso.stato(viaggiaTreno, Stazione(codici.first, nomi.first), Stazione(codici.second, nomi.second), adessoMs())?.let { "${it.testo} (${it.livello})" } ?: "non si sa"))
            // I treni uno per uno, per controllare quello che dice.
            val adesso = adessoMs()
            for (s in orario?.diretti(codici.first, codici.second, adesso - 12 * 3_600_000L, adesso).orEmpty().filter { it.arrivoMs >= adesso - 3_600_000L }.takeLast(5)) {
                val t = s.tratte.first()
                val a = runCatching { ViaggiaTreno.scegli(viaggiaTreno.andamentiPerSigla(t.sigla, t.numero ?: 0), t) }.getOrElse { println("      ${t.nomeTreno}: ${it.message}"); null }
                val f = a?.fermate?.firstOrNull { it.codice == codici.second }
                println("      ${t.nomeTreno} ${s.partenza}–${s.arrivo}: ritardo ${a?.ritardo}, soppresso ${a?.soppresso}, variato ${a?.variato}, non partito ${a?.nonPartito}, visto a ${a?.ultimoRilevamentoLuogo}; lì: arrivo reale ${f?.arrivoRealeMs?.let { OraRoma.oraMinuti(it) }}, soppressa ${f?.soppressa}")
            }
        }
    }

    /** I treni in viaggio adesso secondo ViaggiaTreno: messi dove dovrebbero essere, l'app li riconosce? */
    @Test
    fun suCheTreno() = runBlocking {
        val o = orario ?: return@runBlocking
        val viaggiaTreno = ViaggiaTreno()
        var provati = 0
        var primi = 0
        var mostrati = 0
        val conti = sortedMapOf<Double, IntArray>()
        for (stazione in listOf("S05043", "S01700", "S08409", "S06421", "S09218", "S00219", "S02581", "S08209", "S07104", "S11119")) {
            val arrivi = runCatching { viaggiaTreno.tabellone(TipoTabellone.ARRIVI, stazione, adessoMs()) }.getOrElse { println("$stazione: ${it.message}"); emptyList() }
            var qui = 0
            for (riga in arrivi.filter { !it.soppresso && !it.nonPartito }) {
                if (qui == 4) break
                val a = runCatching { viaggiaTreno.andamento(riga.codiceOrigine, riga.numero, riga.dataPartenzaMs) }.getOrNull() ?: continue
                val prossima = a.prossimaFermata ?: continue
                val i = a.fermate.indexOf(prossima)
                val prima = a.fermate.getOrNull(i - 1) ?: continue
                val partita = prima.partenzaRealeMs ?: continue
                val dura = (prossima.arrivoProgrammatoMs ?: continue) - (prima.partenzaProgrammataMs ?: continue)
                val adesso = adessoMs()
                val f = (adesso - partita).toDouble() / dura
                if (dura <= 0 || f !in 0.1..0.9) continue
                val da = o.nodo(prima.codice)?.let { o.nodi[it] } ?: continue
                val verso = o.nodo(prossima.codice)?.let { o.nodi[it] } ?: continue
                // Dove le fermate sono lontane la linea non è dritta: il punto si prende lungo le stazioni in mezzo (l'alta velocità invece taglia).
                val linea = if (a.categoria.isBlank()) null else Tracciati(o).percorsi(o.nodo(prima.codice)!!, o.nodo(prossima.codice)!!).firstOrNull()?.map { o.nodi[it] }?.takeIf { it.size > 2 }
                val dove = lungo(linea ?: listOf(da, verso), f)
                val inizio = System.nanoTime()
                val r = Rilevamento(dove, adesso, 80.0, null, null)
                val e = SuCheTreno.riconosci(viaggiaTreno, r)
                // Quanto conta sapere dov'è un treno al minuto: gli stessi treni ordinati con pesi diversi.
                val valutati = SuCheTreno.valuta(viaggiaTreno, o, r)
                for (peso in PESI) {
                    val ordinati = valutati.sortedBy { it.voto(peso) }
                    if (ordinati.isEmpty()) continue
                    val giusto = o.numero(ordinati[0].candidato.corsa) == a.numero
                    conti.getOrPut(peso) { IntArray(3) }.let {
                        if (giusto) it[0]++
                        if (SuCheTreno.sicuro(ordinati, peso)) if (giusto) it[1]++ else it[2]++
                    }
                }
                val posto = e.treni.indexOfFirst { it.numero == a.numero }
                provati++
                qui++
                if (posto == 0) primi++
                if (posto >= 0) mostrati++
                println(
                    "${a.categoria} ${a.numero} fra ${da.nome} e ${verso.nome}, ritardo ${a.ritardo}: ${if (posto < 0) "NON TROVATO" else "posto ${posto + 1}"} in ${(System.nanoTime() - inizio) / 1_000_000} ms, " +
                        "«${e.titolo}» " + e.treni.joinToString(" // ") { "${it.nome} ${it.verso} ${it.ritardo}" } + (e.messaggio ?: ""),
                )
            }
        }
        conti.forEach { (peso, c) -> println("   peso $peso: ${c[0]} primi, ${c[1]} sicuri e giusti, ${c[2]} sicuri e sbagliati") }
        println("Su che treno sono: $primi primi e $mostrati mostrati su $provati")
        assertTrue(provati < 10 || mostrati * 10 >= provati * 8, "riconosciuti $mostrati treni su $provati")
    }

    private fun lungo(linea: List<NodoOrario>, f: Double): Posizione {
        fun km(x: NodoOrario, y: NodoOrario) = Math.hypot((x.latitudine - y.latitudine) * 110.6, (x.longitudine - y.longitudine) * 82.0)
        var restano = f * linea.zipWithNext { x, y -> km(x, y) }.sum()
        for ((x, y) in linea.zipWithNext()) {
            val pezzo = km(x, y)
            if (restano <= pezzo) return (if (pezzo == 0.0) 0.0 else restano / pezzo).let { Posizione(x.latitudine + it * (y.latitudine - x.latitudine), x.longitudine + it * (y.longitudine - x.longitudine)) }
            restano -= pezzo
        }
        return Posizione(linea.last().latitudine, linea.last().longitudine)
    }

    private companion object {
        val PESI = listOf(0.0, 0.4, 0.7, 1.0, 1.4)
    }
}
