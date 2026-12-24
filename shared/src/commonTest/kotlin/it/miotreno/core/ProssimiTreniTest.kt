package it.miotreno.core

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.Tappa
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.Stazione
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.tratte.CalcoloSulTelefono
import it.miotreno.core.tratte.ProssimiTreni
import it.miotreno.core.tratte.ProssimoTreno
import it.miotreno.core.tratte.Tratta
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

class ProssimiTreniTest {
    private val roma = Stazione("S08409", "ROMA TERMINI")
    private val milano = Stazione("S01700", "MILANO CENTRALE")

    private fun soluzione(minuti: Int, vararg treni: Pair<String, Int>): Soluzione {
        val p = 1_796_143_200_000L + minuti * 60_000L
        val tratte = treni.map { (sigla, numero) -> Tappa("Roma Termini", "Milano Centrale", p, p + 3_600_000L, "", "", sigla, "", numero) }
        return Soluzione("Roma Termini", "Milano Centrale", p, p + 3_600_000L, "", "", "", tratte, null, "")
    }

    @AfterTest
    fun pulisci() {
        ProssimiTreni.calcolo = null
    }

    @Test
    fun aQuelleDelSitoSiAggiungonoIDirettiCheNonVende() {
        val sito = listOf(soluzione(0, "FR" to 9518), soluzione(60, "FR" to 9520))
        val telefono = listOf(soluzione(0, "FR" to 9518), soluzione(10, "IT" to 9984), soluzione(20, "REG" to 1, "REG" to 2))
        assertEquals(listOf(9518, 9984, 9520), ProssimiTreni.unisci(sito, telefono).map { it.tratte.first().numero })
    }

    @Test
    fun senzaIlSitoBastanoQuelleDelTelefono() {
        val telefono = listOf(soluzione(0, "EAV" to 7), soluzione(20, "REG" to 1, "REG" to 2))
        assertEquals(telefono, ProssimiTreni.unisci(emptyList(), telefono))
    }

    private fun prossimo(minuti: Int, numero: Int, ritardo: Int?) =
        ProssimoTreno(soluzione(minuti, "REG" to numero), ritardo, soppresso = false, binario = null)

    @Test
    fun ilTrenoInRitardoSiPrendeAncora() {
        val prossimi = listOf(prossimo(10, 2, 0), prossimo(25, 3, null))
        val tardi = listOf(prossimo(-5, 1, 12), prossimo(-20, 9, 80), prossimo(-5, 3, 6))
        fun numeri(quanti: Int, p: List<ProssimoTreno>) = ProssimiTreni.conRitardatari(p, tardi, quanti).map { it.soluzione.tratte.first().numero }
        // Quello con 80 minuti parte dopo tutti gli altri: non serve. Il 3 c'è già.
        assertEquals(listOf(1, 2), numeri(2, prossimi))
        // Da solo si mostra il primo che parte davvero.
        assertEquals(listOf(1), numeri(1, prossimi.take(1)))
        assertEquals(listOf(2), ProssimiTreni.conRitardatari(prossimi.take(1), listOf(prossimo(-5, 1, 30)), 1).map { it.soluzione.tratte.first().numero })
        // Con posti liberi c'è anche lui.
        assertEquals(listOf(9, 1, 2, 3), numeri(5, prossimi))
    }

    private val giu = MockEngine { respondError(HttpStatusCode.InternalServerError) }

    @Test
    fun seIlSitoNonRispondeValeLOrarioSulTelefono() = runTest {
        ProssimiTreni.calcolo = object : CalcoloSulTelefono {
            override fun soluzioni(da: String, a: String, partenzaMs: Long): List<Soluzione> {
                assertEquals("S08409" to "S01700", da to a)
                assertEquals(true, partenzaMs <= adessoMs())
                return listOf(soluzione(0, "FR" to 9518), soluzione(30, "FR" to 9520))
            }
        }
        val treni = ProssimiTreni.cerca(LeFrecce(HttpClient(giu)), ViaggiaTreno(HttpClient(giu)), Tratta("t", roma, milano), 1)
        assertEquals(listOf(9518), treni.map { it.soluzione.tratte.first().numero })
        assertEquals(null, treni.first().ritardo)
    }

    @Test
    fun senzaSitoESenzaOrarioRestaLErrore() = runTest {
        assertFails { ProssimiTreni.cerca(LeFrecce(HttpClient(giu)), ViaggiaTreno(HttpClient(giu)), Tratta("t", roma, milano), 1) }
    }
}
