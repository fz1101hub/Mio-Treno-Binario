package it.miotreno.core

import it.miotreno.core.puntualita.StatistichePuntualita
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class PuntualitaTest {
    private val testo = """
        # binario-punctuality-v1	2026-10-31	2026-11-29	ViaggiaTreno, elaborazione Binario (non ufficiale)
        3214	S08217	REG	21	1	S08217|20|2.6|9,14,17,19,20,20,20,20|0|5|18;S08215|20|3.4|8,12,16,18,19,20,20,20|1|7|12
        3214	S00228	REG	4	0	S00228|4|1.0|3,4,4,4,4,4,4,4|0||0
        9518	S08409	FR	28	0	S08409|28|4.6|12,16,20,24,26,27,28,28|0|12|25;S00219|27|5.4|10,14,18,22,25,26,27,27|0|17|20
    """.trimIndent()

    @Test
    fun leggeIntestazioneETreni() {
        val s = StatistichePuntualita(testo)
        assertEquals("2026-10-31", s.inizio)
        assertEquals("2026-11-29", s.fine)
        assertEquals(3, s.quantiTreni)
        assertEquals(2, s.treni("3214").size)
    }

    @Test
    fun fermataConDiSolito() {
        val s = StatistichePuntualita(testo)
        val (treno, f) = s.fermata(9518, "S00219")!!
        assertEquals("FR", treno.categoria)
        assertEquals(5, f.ritardoSolito)
        assertEquals(18, f.volteInOrario(treno.categoria))
        assertEquals("17", f.binarioSolito)
    }

    @Test
    fun regionaleInOrarioEntro15() {
        val s = StatistichePuntualita(testo)
        val (treno, f) = s.fermata(3214, "S08215")!!
        assertEquals(19, f.volteInOrario(treno.categoria))
        assertEquals(3, f.ritardoSolito)
    }

    @Test
    fun coincidenzaEntroIMinuti() {
        val s = StatistichePuntualita(testo)
        val (_, f) = s.fermata(9518, "S00219")!!
        assertEquals(18, f.entro(8))
        assertEquals(22, f.entro(10))
        assertEquals(0, f.entro(-1))
        assertEquals(27, f.entro(90))
    }

    @Test
    fun pocheRilevazioniNiente() {
        val s = StatistichePuntualita(testo)
        assertNull(s.fermata(3214, "S00228"))
        assertNull(s.fermata(1, "S08409"))
    }

    @Test
    fun formatoSconosciuto() {
        assertFailsWith<IllegalArgumentException> { StatistichePuntualita("# altro\n1\t2") }
    }
}
