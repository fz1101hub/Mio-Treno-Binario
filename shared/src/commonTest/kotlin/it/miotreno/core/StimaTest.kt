package it.miotreno.core

import it.miotreno.core.fonti.InterpreteViaggiaTreno
import it.miotreno.core.modello.Fermata
import it.miotreno.core.stima.Posizione
import it.miotreno.core.stima.Stima
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StimaTest {
    private val dieci = 1796202000000 // 2 dicembre 2026, 10:00
    private val minuto = 60_000L
    private val prima = Fermata("S1", "A", "F", dieci - 2 * minuto, dieci, dieci - minuto, dieci + 3 * minuto, 3, null, null, false)
    private val dopo = Fermata("S2", "B", "F", dieci + 20 * minuto, dieci + 21 * minuto, null, null, 0, null, null, false)
    private val da = Posizione(45.0, 9.0)
    private val a = Posizione(45.0, 9.2)

    @Test
    fun aMetaStrada() {
        // a metà tratto alle 10:18: secondo l'orario ci saresti dovuto essere alle 10:10
        assertEquals(8, Stima.ritardo(prima, dopo, da, a, Posizione(45.0, 9.1), dieci + 18 * minuto))
        // un po' fuori dal binario va ancora bene
        assertEquals(8, Stima.ritardo(prima, dopo, da, a, Posizione(45.01, 9.1), dieci + 18 * minuto))
        // a 11 km: non sei su questo treno
        assertNull(Stima.ritardo(prima, dopo, da, a, Posizione(45.1, 9.1), dieci + 18 * minuto))
    }

    @Test
    fun testoEDistanza() {
        Testi.lingua = Lingua.IT
        assertEquals("Stima dalla tua posizione: circa +8 min", Stima.testo(8))
        assertEquals("Stima dalla tua posizione: in orario", Stima.testo(0))
        val d = Stima.distanzaKm(da, a)
        assertTrue(d > 15.0 && d < 16.5, "$d")
        assertEquals(Posizione(45.486347, 9.204528), InterpreteViaggiaTreno.posizione("""{"codReg":1,"lat":45.486347,"lon":9.204528}"""))
        assertNull(InterpreteViaggiaTreno.posizione("""{"lat":0,"lon":0}"""))
    }
}
