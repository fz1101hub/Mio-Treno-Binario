package it.miotreno.core

import it.miotreno.core.fonti.Tappa
import it.miotreno.core.gita.Insieme
import it.miotreno.core.modello.NomiTreni
import it.miotreno.core.modello.Stazione
import it.miotreno.core.preferenze.TipoPreferenza
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.AltroTreno
import it.miotreno.core.tratte.Biglietto
import it.miotreno.core.tratte.Tariffa
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** «Saliamo sullo stesso treno» e «Il tuo biglietto». */
class InsiemeTest {
    private val giorno = OraRoma.giorniDaData(2026, 12, 29).toInt()
    private val termini = Stazione("S08409", "ROMA TERMINI")
    private val orvieto = Stazione("S08300", "ORVIETO")
    private val firenze = Stazione("S06421", "FIRENZE S. M. NOVELLA")
    private val altri = listOf(StazioneDiProva("S08300", "Orvieto", 42.72, 12.13, 5), StazioneDiProva("S06421", "Firenze S. M. Novella", 43.776, 11.248, 8), StazioneDiProva("S06900", "Arezzo", 43.46, 11.875, 5))

    @BeforeTest
    fun italiano() { Testi.lingua = Lingua.IT }

    // 0 Termini, 1 Tiburtina, 2 Ostiense, 3 Milano, 4 Cuneo, 5 Orvieto, 6 Firenze, 7 Arezzo
    private fun orario(vararg c: CorsaDiProva) = treniDiProva(giorno, altri, c.toList())

    @Test
    fun loStessoTrenoPassaDaTutteEDue() {
        val o = orario(CorsaDiProva("REG", 10, listOf(0 to 540, 5 to 620, 7 to 690, 6 to 750)), CorsaDiProva("IC", 11, listOf(0 to 600, 5 to 660, 6 to 760)))
        val t = Insieme.cerca(o, giorno, 0, termini, orvieto, firenze)
        assertEquals(listOf("Regionale 10", "Intercity 11"), t.map { it.nome })
        assertEquals("10:20", OraRoma.oraMinuti(t[0].insiemeDalMs))
        assertEquals(130, t[0].minutiInsieme)
        assertNull(t[0].ioRaggiungo)
        assertNull(t[0].altraRaggiunge)
        assertEquals(listOf("Orvieto"), t[0].suo.tratte.map { it.origine })
        assertEquals(1, Insieme.cerca(o, giorno, 0, termini, orvieto, firenze, setOf(TipoPreferenza.INTERCITY)).size)
        assertEquals(listOf("Intercity 11"), Insieme.cerca(o, giorno, 560, termini, orvieto, firenze).map { it.nome })
        assertTrue(Insieme.cerca(o, giorno, 0, termini, termini, firenze).isEmpty())
        // Al contrario non si va.
        assertTrue(Insieme.cerca(o, giorno, 0, firenze, orvieto, termini).isEmpty())
    }

    @Test
    fun unaRaggiungeIlTrenoDellAltra() {
        // La Freccia ferma ad Arezzo e non a Orvieto: chi parte da Orvieto la raggiunge con il regionale delle 9:20.
        val o = orario(CorsaDiProva("FR", 20, listOf(0 to 560, 7 to 640, 6 to 675)), CorsaDiProva("REG", 21, listOf(5 to 560, 7 to 625)), CorsaDiProva("REG", 22, listOf(5 to 570, 7 to 635)))
        val t = Insieme.cerca(o, giorno, 0, termini, orvieto, firenze).single()
        assertEquals("Regionale 21", t.altraRaggiunge?.treno?.nome) // con il 22 mancherebbero cinque minuti per cambiare
        assertEquals("Arezzo", t.altraRaggiunge?.dove)
        assertNull(t.ioRaggiungo)
        assertEquals(35, t.minutiInsieme)
        assertEquals(2, t.suo.tratte.size)
        assertEquals(listOf("Regionale 21"), listOf(Insieme.cerca(o, giorno, 0, orvieto, termini, firenze).single().ioRaggiungo?.treno?.nome))
    }

    private fun tappa(s: String) = Tappa("", "", 0L, 0L, "", "", s, NomiTreni.lungo(s), 1)

    @Test
    fun leRegoleDelBiglietto() {
        val parte = OraRoma.aEpoch(2026, 12, 29, 9, 10)
        fun min(m: Int) = parte + m * 60_000L
        assertEquals(listOf(null, Tariffa.BASE, Tariffa.ECONOMY, Tariffa.SUPER_ECONOMY), Biglietto.scelte("FR 9518").map { it.tariffa })
        assertEquals(listOf(null, Tariffa.FLEX, Tariffa.ITALO_ECONOMY, Tariffa.LOW_COST), Biglietto.scelte("ITA 9950").map { it.tariffa })
        assertEquals(listOf(null, Tariffa.DIGITALE, Tariffa.CARTA, Tariffa.ABBONAMENTO), Biglietto.scelte("REG 3214").map { it.tariffa })
        assertTrue(Biglietto.scelte("EAV 12").isEmpty())
        assertTrue(Biglietto.scelte("TGV 9240").isEmpty())
        assertEquals("Puoi cambiare treno quante volte vuoi fino alle 9:10. Dopo, una volta sola entro le 10:10, in stazione.", Biglietto.regola(Tariffa.BASE, parte))
        assertEquals("Vale solo per questo treno. Puoi cambiare l'ora fino alle 9:10.", Biglietto.regola(Tariffa.DIGITALE, parte))
        assertEquals("Non fai in tempo? Cambia il biglietto entro le 9:07.", Biglietto.promemoria(Tariffa.FLEX, parte, min(-10)))
        assertNull(Biglietto.promemoria(Tariffa.SUPER_ECONOMY, parte, min(-10)))
        assertNull(Biglietto.promemoria(Tariffa.DIGITALE, parte, min(1)))
        assertNull(Biglietto.promemoria(null, parte, min(-10)))
        // Con la Base si cambia anche per mezz'ora di ritardo, fino a un'ora dopo la partenza; con la Super Economy mai.
        val fr = listOf(tappa("FR"))
        assertEquals(30, AltroTreno.soglia(fr, 30, Tariffa.BASE, parte, min(20)))
        assertEquals(60, AltroTreno.soglia(fr, 30, Tariffa.BASE, parte, min(61)))
        assertEquals(60, AltroTreno.soglia(fr, 30, Tariffa.ECONOMY, parte, min(5)))
        assertEquals(60, AltroTreno.soglia(fr, 30, Tariffa.SUPER_ECONOMY, parte, min(-30)))
        assertEquals(60, AltroTreno.soglia(fr, 30, null, parte, min(-30)))
        assertFalse(Biglietto.cambiaDaSolo(Tariffa.LOW_COST, parte, min(-60)))
    }

    @Test
    fun iDirittiDaUnOraInSu() {
        assertTrue(Biglietto.diritti(listOf(tappa("FR")), false, 59, false).isEmpty())
        assertEquals(4, Biglietto.diritti(listOf(tappa("FR")), false, 60, false).size)
        assertTrue(Biglietto.diritti(listOf(tappa("ITA")), true, 0, false).let { it.size == 3 && "060708" in it.last() })
        assertTrue(Biglietto.diritti(listOf(tappa("FR")), false, 125, true).first().contains("50%"))
    }
}
