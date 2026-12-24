package it.miotreno.core

import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.Tappa
import it.miotreno.core.primoultimo.PrimoUltimo
import it.miotreno.core.tempo.OraRoma
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PrimoUltimoTest {
    private val mezzanotte = OraRoma.aEpoch(2026, 12, 1, 0, 0)

    private fun soluzione(ora: Int, minuto: Int, numero: Int, giorno: Int = 1): Soluzione {
        val p = OraRoma.aEpoch(2026, 12, giorno, ora, minuto)
        val t = Tappa("ROMA TIBURTINA", "ROMA OSTIENSE", p, p + 900_000, "$ora:$minuto", "", "REG", "Regionale", numero)
        return Soluzione("ROMA TIBURTINA", "ROMA OSTIENSE", p, p + 900_000, "$ora:$minuto", "", "15min", listOf(t), null, "SALEABLE")
    }

    @Test
    fun ultimoEPenultimo() {
        val s = listOf(soluzione(22, 42, 2297), soluzione(23, 42, 2299), soluzione(23, 12, 2298), soluzione(5, 38, 2201, giorno = 2))
        val u = PrimoUltimo.ultimi(s, mezzanotte)!!
        assertEquals(2299, u.soluzione.tratte[0].numero)
        assertEquals(2298, u.vicino?.tratte?.get(0)?.numero)
    }

    @Test
    fun dopoMezzanotteEAncoraStasera() {
        val s = listOf(soluzione(0, 20, 2297), soluzione(23, 42, 2299), soluzione(0, 20, 2301, giorno = 2), soluzione(5, 38, 2201, giorno = 2))
        val u = PrimoUltimo.ultimi(s, mezzanotte)!!
        assertEquals(2301, u.soluzione.tratte[0].numero)
        assertEquals(2299, u.vicino?.tratte?.get(0)?.numero)
        assertEquals(2201, PrimoUltimo.primi(s, OraRoma.aEpoch(2026, 12, 2, 0, 0))!!.soluzione.tratte[0].numero)
    }

    @Test
    fun primoESecondo() {
        val domani = OraRoma.aEpoch(2026, 12, 2, 0, 0)
        val s = listOf(soluzione(23, 42, 2299), soluzione(6, 8, 2203, giorno = 2), soluzione(5, 38, 2201, giorno = 2))
        val p = PrimoUltimo.primi(s, domani)!!
        assertEquals(2201, p.soluzione.tratte[0].numero)
        assertEquals(2203, p.vicino?.tratte?.get(0)?.numero)
        assertNull(PrimoUltimo.primi(emptyList(), domani))
    }
}
