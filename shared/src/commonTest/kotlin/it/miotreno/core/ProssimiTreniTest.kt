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
