package it.miotreno.core

import it.miotreno.core.dati.DatiUtente
import it.miotreno.core.linee.FermataLinea
import it.miotreno.core.linee.Finestrino
import it.miotreno.core.linee.GenereLuogo
import it.miotreno.core.linee.Linee
import it.miotreno.core.linee.Sole
import it.miotreno.core.linee.Uscita
import it.miotreno.core.linee.Uscite
import it.miotreno.core.schermate.FinestrinoPronto
import it.miotreno.core.schermate.SchedaFinestrino
import it.miotreno.core.schermate.SchedaItalia
import it.miotreno.core.schermate.TipoRigaFinestrino
import it.miotreno.core.sincro.ArchivioInMemoria
import it.miotreno.core.sincro.Registro
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import it.miotreno.core.viaggi.Viaggio
import kotlin.math.abs
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Un file delle linee piccolo, scritto come lo scrive tools/linee/costruisci_linee.py. */
internal class ScriviLinee {
    private val b = ArrayList<Byte>()
    private fun u8(v: Int) { b += v.toByte() }
    private fun i32(v: Int) { for (s in 0..3) u8(v shr (8 * s)) }
    private fun n(v: Int) { var x = v; while (x >= 128) { u8(x and 127 or 128); x = x shr 7 }; u8(x) }
    private fun z(v: Int) = n(if (v >= 0) v * 2 else -v * 2 - 1)
    private fun testo(s: String) = s.encodeToByteArray().let { n(it.size); it.forEach { x -> b += x } }

    class Tratto(
        val da: Int, val a: Int, val punti: List<Pair<Double, Double>>, val direzione: Int, val gallerie: List<Pair<Int, Int>> = emptyList(),
        /** inizio, lunghezza (centinaia di metri), luogo, destra. */
        val viste: List<List<Int>> = emptyList(), val direzioneArrivo: Int = direzione, val veloce: Double = 1.0,
    )

    fun file(luoghi: List<Triple<GenereLuogo, Int, String>>, stazioni: Map<String, List<Int>>, tratti: List<Tratto>): ByteArray {
        "MTL1".forEach { u8(it.code) }
        i32(20_800)
        n(luoghi.size)
        for ((g, i, nome) in luoghi) { u8(g.ordinal); u8(i); i32(4_300_000); i32(1_200_000); if (nome.isEmpty()) u8(0) else { u8(1); u8(0); testo(nome) } }
        n(stazioni.size)
        for ((c, nodi) in stazioni) { testo(c); n(nodi.size); nodi.forEach(::n) }
        n(tratti.size)
        for (t in tratti) {
            val metri = t.punti.zipWithNext().sumOf { (x, y) -> Linee.km(x.first, x.second, y.first, y.second) * 1000 }.toInt()
            n(t.da); n(t.a); n(metri); n((metri * 0.36).toInt()); n((metri * 0.36 * t.veloce).toInt()); u8(t.direzione); u8(t.direzioneArrivo)
            val p = t.punti.map { (it.first * 1e5).toInt() to (it.second * 1e5).toInt() }
            n(p.size); i32(p[0].first); i32(p[0].second)
            p.zipWithNext().forEach { (x, y) -> z(y.first - x.first); z(y.second - x.second) }
            n(t.gallerie.size)
            var fine = 0
            for ((i, l) in t.gallerie) { z(i / 10 - fine); n(l / 10); fine = (i + l) / 10 }
            n(t.viste.size)
            for ((i, l, k, d) in t.viste) { n(i); n(l); n(k * 2 + d) }
            n((metri + 999) / 1000)
            repeat((metri + 999) / 1000) { u8(0) }
        }
        return b.toByteArray()
    }
}

/**
 * Una linea dritta verso est, da Alfa a Beta (40 km), con il lago a destra e una galleria; da Beta il treno riparte al contrario per Gamma, più a nord-ovest.
 * Una seconda strada più lunga fra Alfa e Beta è solo per i treni veloci.
 */
internal fun lineeDiProva(): Linee {
    val alfa = 43.0 to 11.0
    val beta = 43.0 to 11.49
    val gamma = 43.05 to 11.1
    return assertNotNull(
        Linee.leggi(
            ScriviLinee().file(
                listOf(Triple(GenereLuogo.MARE, 200, ""), Triple(GenereLuogo.LAGO, 220, "Lago di Prova"), Triple(GenereLuogo.CASTELLO, 130, "Castello di Prova"), Triple(GenereLuogo.CASTELLO, 60, "Torretta")),
                mapOf("ALFA" to listOf(0), "BETA" to listOf(1), "GAMMA" to listOf(2)),
                listOf(
                    ScriviLinee.Tratto(0, 1, listOf(alfa, beta), 0, gallerie = listOf(30_000 to 4_000), viste = listOf(listOf(50, 100, 1, 1), listOf(200, 10, 2, 0), listOf(220, 5, 3, 0))),
                    ScriviLinee.Tratto(1, 2, listOf(beta, gamma), 120),
                    ScriviLinee.Tratto(0, 1, listOf(alfa, 42.9 to 11.25, beta), 0, veloce = 0.4),
                ),
            ),
        ),
    )
}

class LineeTest {
    @BeforeTest
    fun italiano() { Testi.lingua = Lingua.IT }

    private fun ms(ora: Int, minuto: Int = 0, mese: Int = 6) = OraRoma.aEpoch(2026, mese, 21, ora, minuto)
    private fun fermata(c: String, ms: Long) = FermataLinea(c, c.lowercase().replaceFirstChar { it.uppercase() }, ms, ms)

    @Test
    fun ilSoleDoveDeveEssere() {
        // Roma, solstizio d'estate: a mezzogiorno solare (13:12) è a sud a 71,5 gradi; all'alba delle 5:35 è a nord-est.
        val alto = Sole.posizione(ms(13, 12), 41.9, 12.5)
        assertTrue(abs(alto.altezza - 71.5) < 0.6 && abs(alto.azimut - 180) < 3, alto.toString())
        val alba = Sole.posizione(ms(5, 35), 41.9, 12.5)
        assertTrue(abs(alba.altezza) < 1.5 && abs(alba.azimut - 58) < 3, alba.toString())
        // A dicembre alle 17 è già sotto.
        assertTrue(Sole.posizione(ms(17, 0, mese = 12), 41.9, 12.5).altezza < -3)
    }

    @Test
    fun unFileRovinatoNonSiLegge() {
        val giusto = ScriviLinee().file(emptyList(), mapOf("A" to listOf(0)), listOf(ScriviLinee.Tratto(0, 1, listOf(43.0 to 11.0, 43.0 to 11.1), 0)))
        assertNotNull(Linee.leggi(giusto))
        assertNull(Linee.leggi(giusto.copyOf(giusto.size - 1)))
        assertNull(Linee.leggi(giusto.copyOf().also { it[3] = '9'.code.toByte() }))
        assertNull(Linee.leggi(ByteArray(0)))
    }

    @Test
    fun laStradaDipendeDalTreno() {
        val l = lineeDiProva()
        assertEquals(listOf(0), l.percorso("ALFA", "BETA", false)?.passi?.map { it.tratto })
        assertEquals(listOf(2), l.percorso("ALFA", "BETA", true)?.passi?.map { it.tratto })
        assertTrue(assertNotNull(l.percorso("BETA", "ALFA", false)).passi.single().alContrario)
        // Fra Alfa e Gamma ci vorrebbe un'inversione a Beta: senza fermarsi non si fa.
        assertNull(l.percorso("ALFA", "GAMMA", false))
        assertNull(l.percorso("ALFA", "DELTA", false))
        // Un regionale che ci mette meno di quanto permette la linea normale è passato da quella veloce.
        assertEquals(listOf(2), Finestrino.strada(l, "ALFA", "BETA", "RV", 14.0)?.passi?.map { it.tratto })
    }

    @Test
    fun ilLagoADestraEAlRitornoASinistra() {
        val l = lineeDiProva()
        val andata = assertNotNull(Finestrino.calcola(l, "REG", listOf(fermata("ALFA", ms(11)), fermata("BETA", ms(11, 40)))))
        assertEquals(true, andata.latoVista)
        assertEquals("Lago di Prova", andata.destra.cose.first().luogo.nome(Lingua.IT))
        val lago = andata.cose.first { it.luogo.genere == GenereLuogo.LAGO }
        // Dal quinto al quindicesimo chilometro su quaranta.
        assertTrue(lago.inizioMs in ms(11, 5)..ms(11, 7) && lago.fineMs in ms(11, 14)..ms(11, 16), OraRoma.oraMinuti(lago.inizioMs) + " " + OraRoma.oraMinuti(lago.fineMs))
        assertEquals(1, andata.gallerie.size)
        assertTrue(andata.gallerie.single().inizioMs in ms(11, 28)..ms(11, 31))
        // Verso est, la mattina d'estate, il sole è a destra: all'ombra si sta a sinistra.
        assertEquals(false, andata.latoOmbra)
        val ritorno = assertNotNull(Finestrino.calcola(l, "REG", listOf(fermata("BETA", ms(11)), fermata("ALFA", ms(11, 40)))))
        assertEquals(false, ritorno.latoVista)
        assertTrue(ritorno.gallerie.single().inizioMs in ms(11, 5)..ms(11, 8))
    }

    @Test
    fun ripartendoAlContrarioILatiSiScambiano() {
        val l = lineeDiProva()
        val v = assertNotNull(Finestrino.calcola(l, "REG", listOf(fermata("ALFA", ms(11)), FermataLinea("BETA", "Beta", ms(11, 40), ms(11, 50)), fermata("GAMMA", ms(12, 20)))))
        assertEquals(listOf("Beta"), v.inversioni.map { it.stazione })
        assertTrue(v.girato == true && v.completo)
        // Una fermata sconosciuta in mezzo non ferma il calcolo, ma si dice che manca un pezzo.
        assertFalse(assertNotNull(Finestrino.calcola(l, "REG", listOf(fermata("ALFA", ms(11)), fermata("DELTA", ms(11, 20)), fermata("BETA", ms(11, 40))))).completo)
        assertNull(Finestrino.calcola(l, "REG", listOf(fermata("DELTA", ms(11)), fermata("ALFA", ms(12)))))
    }

    private fun pronto(l: Linee, vararg f: FermataLinea) = FinestrinoPronto(assertNotNull(Finestrino.calcola(l, "REG", f.toList())), f.last().codice, f.last().nome, f.first().partenzaMs)

    @Test
    fun laPaginaDelFinestrino() {
        val f = pronto(lineeDiProva(), fermata("ALFA", ms(11)), fermata("BETA", ms(11, 40)))
        val p = SchedaFinestrino.pagina(f, "Regionale 1", "Alfa → Beta", null)
        assertEquals("Siediti a destra", p.posto.titolo)
        assertTrue("Lago di Prova" in p.posto.sotto && "batte il sole" in p.posto.sotto, p.posto.sotto)
        assertTrue(p.posto.ombra.startsWith("A sinistra: il sole sta a destra per"), p.posto.ombra)
        assertEquals(listOf(TipoRigaFinestrino.ACQUA, TipoRigaFinestrino.LUOGO, TipoRigaFinestrino.GALLERIA), p.righe.map { it.tipo })
        assertEquals(listOf("Lago di Prova", "Castello di Prova", "Galleria di 4 km"), p.righe.map { it.titolo })
        assertEquals("a destra, per 10 min", p.righe[0].sotto)
        assertEquals("castello · a sinistra, per 1 min", p.righe[1].sotto)
        assertTrue(p.righe[0].spicca)
    }

    @Test
    fun duranteIlViaggio() {
        val f = pronto(lineeDiProva(), fermata("ALFA", ms(11)), fermata("BETA", ms(11, 40)))
        SchedaFinestrino.adesso(f, ms(11, 2)).let { a ->
            assertEquals("Fra 4 min a destra: Lago di Prova", a.vista)
            assertEquals("Prossima galleria fra 28 min", a.galleria)
        }
        assertEquals("Adesso a destra: Lago di Prova", SchedaFinestrino.adesso(f, ms(11, 10)).vista)
        assertEquals("In galleria ancora per 2 min", SchedaFinestrino.adesso(f, ms(11, 32)).galleria)
        SchedaFinestrino.adesso(f, ms(11, 36)).let { a ->
            assertNull(a.vista)
            assertEquals("Niente più gallerie fino a Beta", a.galleria)
        }
        // Gli avvisi: tre minuti prima, solo i posti belli.
        assertEquals(listOf("Fra 3 min a destra: Lago di Prova", "Fra 3 min a sinistra: Castello di Prova"), SchedaFinestrino.avvisi(f, ms(11)).map { it.titolo(it.quandoMs) })
        assertEquals(1, SchedaFinestrino.avvisi(f, ms(11, 17)).size)
    }

    @Test
    fun diNotteNonSiVede() {
        val f = pronto(lineeDiProva(), fermata("ALFA", ms(18, 0, 12)), fermata("BETA", ms(18, 40, 12)))
        val p = SchedaFinestrino.pagina(f, "", "", null)
        assertEquals("Viaggi con il buio", p.posto.titolo)
        assertNull(p.posto.destra)
        assertEquals(listOf(TipoRigaFinestrino.GALLERIA), p.righe.map { it.tipo })
        assertEquals(emptyList(), SchedaFinestrino.avvisi(f, ms(18, 0, 12)))
    }

    @Test
    fun lUscitaSiRicordaAncheAlContrario() {
        val dati = DatiUtente(Registro(ArchivioInMemoria(), "a"))
        val u = Uscite(dati)
        assertNull(u.doveSalire("BETA", 0, false))
        u.segna("BETA", Uscita.TESTA, 0)
        assertEquals(Uscita.TESTA, u.doveSalire("BETA", 3, false))
        assertEquals(Uscita.CODA, u.doveSalire("BETA", 130, false)) // arrivando dall'altra parte
        assertEquals(Uscita.CODA, u.doveSalire("BETA", 250, true)) // il treno si gira per strada
        assertEquals(Uscita.TESTA, u.doveSalire("BETA", 130, true))
        // Senza sapere da che parte arriva, o come si gira per strada, testa e coda si potrebbero scambiare: non si dice.
        assertNull(u.doveSalire("BETA", null, false))
        assertNull(u.doveSalire("BETA", 3, null))
        u.segna("GAMMA", Uscita.TESTA, null)
        assertNull(u.doveSalire("GAMMA", 10, false))
        assertEquals(Uscita.TESTA, u.doveSalire("GAMMA", null, false))
        assertTrue(u.daChiedere("GAMMA", 10) && !u.daChiedere("GAMMA", null) && !u.daChiedere("BETA", 3) && u.daChiedere("DELTA", 3))
        u.segna("BETA", Uscita.CENTRO, 0)
        assertEquals(Uscita.CENTRO, u.doveSalire("BETA", 130, false))
        val f = pronto(lineeDiProva(), fermata("ALFA", ms(11)), fermata("BETA", ms(11, 40)))
        assertEquals("Sali al centro", SchedaFinestrino.pagina(f, "", "", u).uscita?.titolo)
    }

    @Test
    fun lItaliaInTreno() {
        val l = lineeDiProva()
        fun v(id: String, vararg fermate: String, anno: Int = 2026, soppresso: Boolean = false) = Viaggio(
            id, "REG 1", "REG", "Alfa", "Beta", OraRoma.aEpoch(anno, 6, 1, 8, 0), 0, soppresso, arrivoMs = OraRoma.aEpoch(anno, 6, 1, 8, 40), fermate = fermate.toList(),
        )
        val p = SchedaItalia.pagina(l, null, listOf(v("1", "ALFA", "BETA"), v("2", "BETA", "ALFA"), v("3", "BETA", "GAMMA", anno = 2025), v("4", "BETA", "GAMMA", soppresso = true)), 2026)
        // Alfa–Beta una volta sola per la mappa, due per i chilometri dell'anno; Beta–Gamma dell'anno prima solo sulla mappa.
        assertEquals(2, p.mappa.linee.count { it.fatta })
        assertEquals(80, p.kmAnno)
        assertTrue(assertNotNull(p.percento).endsWith("% delle linee"))
        assertTrue(p.mappa.linee.all { r -> r.punti.all { it in 0f..p.mappa.alta } })
        val vuota = SchedaItalia.pagina(l, null, emptyList(), 2026)
        assertNull(vuota.percento)
        assertNull(vuota.kmAnno)
        assertEquals("Segui un viaggio fino all'arrivo: le linee che fai si colorano qui.", vuota.nota)
    }
}
