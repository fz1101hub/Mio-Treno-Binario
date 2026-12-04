package it.miotreno.core

import it.miotreno.core.fonti.InterpreteMeteo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MeteoTest {
    // 7:45, 8:00, 8:15, 8:30 ora italiana del 1° dicembre 2026 (UTC+1), come li manda Open-Meteo con timeformat=unixtime.
    private val t0 = 1796107500L

    private fun risposta(pioggia: String) = """
        {"latitude":41.87,"longitude":12.48,"minutely_15_units":{"time":"unixtime"},
         "minutely_15":{"time":[$t0,${t0 + 900},${t0 + 1800},${t0 + 2700}],
           "temperature_2m":[8.6,8.9,9.2,9.4],"precipitation":[$pioggia]}}
    """.trimIndent()

    @Test
    fun pioggiaDalle() {
        val p = InterpreteMeteo.previsione(risposta("0.0,0.0,0.0,0.4"), (t0 + 420) * 1000)!!
        assertEquals(9, p.temperatura)
        assertEquals((t0 + 2700) * 1000, p.pioggiaDaMs)
    }

    @Test
    fun niente() {
        val p = InterpreteMeteo.previsione(risposta("0.0,0.0,0.05,0.0"), (t0 + 420) * 1000)!!
        assertNull(p.pioggiaDaMs)
        assertNull(InterpreteMeteo.previsione("{}", 0))
    }
}
