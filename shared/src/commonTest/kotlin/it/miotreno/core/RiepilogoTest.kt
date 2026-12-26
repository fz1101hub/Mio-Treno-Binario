package it.miotreno.core

import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.Tappa
import it.miotreno.core.modello.Stazione
import it.miotreno.core.riepilogo.Riepilogo
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.ProssimoTreno
import it.miotreno.core.tratte.Tratta
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RiepilogoTest {
    private val mercoledi1730 = 1796229000000

    @Test
    fun prossimoGiornoFeriale() {
        assertEquals(1796279400000, Riepilogo.prossimoMs(mercoledi1730)) // giovedì alle 7:30
        assertEquals(1796193000000, Riepilogo.prossimoMs(1796191200000)) // mercoledì alle 7:00 → stesso giorno
        val venerdi1730 = mercoledi1730 + 2 * 86_400_000L
        assertEquals(1796625000000, Riepilogo.prossimoMs(venerdi1730)) // salta il fine settimana
        assertEquals(
            listOf(1796279400000, 1796365800000, 1796625000000),
            Riepilogo.prossimi(mercoledi1730, 3),
        )
    }

    @Test
    fun testoConTreni() {
        Testi.lingua = Lingua.IT
        val tratta = Tratta("t", Stazione("S08415", "ROMA OSTIENSE"), Stazione("S08217", "ROMA TIBURTINA"))
        fun treno(partenza: String, numero: Int, ritardo: Int?, soppresso: Boolean = false) = ProssimoTreno(
            soluzione = Soluzione(
                "Roma Ostiense", "Roma Tiburtina", 0, 0, partenza, "", "",
                listOf(Tappa("", "", 0, 0, partenza, "", "REG", "Regionale", numero)), null, "",
            ),
            ritardo = ritardo,
            soppresso = soppresso,
            binario = "5",
        )
        val n = Riepilogo.conTreni(tratta, listOf(treno("7:57", 3218, 3), treno("8:12", 3214, 0)))
        assertEquals("Buongiorno · Ostiense → Tiburtina", n.titolo)
        assertEquals("7:57 · Regionale 3218 · +3′ · bin. 5\n8:12 · Regionale 3214 · in orario · bin. 5", n.testo)
        assertTrue(Riepilogo.conTreni(tratta, emptyList()).testo.contains("Nessun treno"))
    }
}
