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
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.tratte.CalcoloSulTelefono
import it.miotreno.core.tratte.ProssimiTreni
import it.miotreno.core.tratte.ProssimoTreno
import it.miotreno.core.tratte.Tratta
import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.Fermata
import it.miotreno.core.modello.NomiTreni
import it.miotreno.core.schermate.Polso
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import it.miotreno.core.orario.UnisciSoluzioni
import it.miotreno.core.tratte.CalcoloSalvato
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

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

    @Test
    fun ilTempoRealeVinceSullOrarioSalvato() {
        fun salvata(minuti: Int, numero: Int, piedi: Int? = null) =
            soluzione(minuti, "REG" to numero).let { s -> s.copy(tratte = s.tratte.map { it.copy(suLefrecce = true, piediDopoMinuti = piedi) }) }
        val sito = listOf(soluzione(0, "REG" to 1), soluzione(60, "REG" to 5))
        // Il 2 c'è nell'orario ma lefrecce non lo dà: quel giorno non viaggia. Il 3 arriva in una stazione accanto, e lefrecce a piedi non va.
        // Il 6 parte nell'ultimo minuto dell'elenco, dove la pagina di lefrecce si interrompe.
        val telefono = listOf(salvata(0, 1), salvata(10, 2), salvata(20, 3, piedi = 4), soluzione(30, "IT" to 4), salvata(60, 6), salvata(70, 7))
        assertEquals(listOf(1, 3, 4, 5, 6), UnisciSoluzioni.unisci(sito, telefono).map { it.tratte.first().numero })
        // Se lefrecce non risponde vale tutto l'orario.
        assertEquals(telefono, UnisciSoluzioni.unisci(emptyList(), telefono))
        // Widget e orologi lo sanno anche loro.
        val salvate = CalcoloSalvato(CalcoloSalvato.testo(mapOf(("A" to "B") to telefono), emptyList())).soluzioni("A", "B", 0L)
        assertEquals(telefono.map { it.tratte[0].numero to it.tratte[0].suLefrecce }, salvate.map { it.tratte[0].numero to it.tratte[0].suLefrecce })
        assertEquals(telefono.map { it.partenzaMs to it.arrivoMs }, salvate.map { it.tratte[0].partenzaMs to it.tratte[0].arrivoMs })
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
        assertEquals(listOf(3), numeri(1, prossimi.take(1)))
        assertEquals(listOf(2), ProssimiTreni.conRitardatari(prossimi.take(1), listOf(prossimo(-5, 1, 30)), 1).map { it.soluzione.tratte.first().numero })
        // Con posti liberi c'è anche lui, al suo posto: parte dopo tutti.
        assertEquals(listOf(1, 2, 3, 9), numeri(5, prossimi))
        // Tre treni in grande ritardo non nascondono quello puntuale che parte prima.
        val puntuale = listOf(prossimo(5, 20, 0), prossimo(65, 21, 0))
        val tanti = listOf(prossimo(-30, 10, 70), prossimo(-20, 11, 65), prossimo(-10, 12, 65))
        assertEquals(20, ProssimiTreni.conRitardatari(puntuale, tanti, 3).first().soluzione.tratte.first().numero)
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

    @Test
    fun iViaggiLasciatiAiWidget() {
        val treni = listOf(soluzione(0, "EAV" to 7), soluzione(20, "EAV" to 9, "REG" to 3214), soluzione(40, "EAV" to 11))
        val testo = CalcoloSalvato.testo(mapOf(("eav:1" to "eav:2") to treni), emptyList())
        val salvato = CalcoloSalvato(testo)
        assertEquals(listOf(9, 11), salvato.soluzioni("eav:1", "eav:2", treni[1].partenzaMs).map { it.tratte.first().numero })
        // Torna tutto uguale, cambi e minuti a piedi compresi.
        val conPiedi = treni.mapIndexed { i, s ->
            val tratte = s.tratte.mapIndexed { n, t -> if (i == 0) t.copy(piediPrimaMinuti = 4, piediDopoMinuti = 6) else if (n == 1) t.copy(piediPrimaMinuti = 3) else t }
            CalcoloSalvato.viaggio(s.origine, s.destinazione, s.partenzaMs - if (i == 0) 240_000 else 0, s.arrivoMs + if (i == 0) 360_000 else 0, tratte.map { it.copy(partenza = OraRoma.oraMinuti(it.partenzaMs), arrivo = OraRoma.oraMinuti(it.arrivoMs), categoria = NomiTreni.lungo(it.sigla)) })
        }
        assertEquals(conPiedi, CalcoloSalvato(CalcoloSalvato.testo(mapOf(("eav:1" to "eav:2") to conPiedi), emptyList())).soluzioni("eav:1", "eav:2", 0L))
        // Pesa poco, e un file tagliato a metà non ferma il widget.
        assertTrue(testo.length < 160, testo)
        CalcoloSalvato(testo.dropLast(9)).soluzioni("eav:1", "eav:2", 0L)
        assertEquals(emptyList(), salvato.soluzioni("eav:2", "eav:1", 0L))
        assertEquals(emptyList(), CalcoloSalvato("rovinato").soluzioni("eav:1", "eav:2", 0L))
        assertEquals(emptyList(), CalcoloSalvato(null).soluzioni("eav:1", "eav:2", 0L))
    }

    @Test
    fun senzaOrarioSulTelefonoNonSiDiceNessunTreno() {
        Testi.lingua = Lingua.IT
        val regionale = Tratta("t", Stazione("eav:1", "NAPOLI P. GARIBALDI"), Stazione("eav:2", "SORRENTO"))
        val normale = Tratta("t", roma, milano)
        assertEquals("Nessun treno nelle prossime ore", Polso.vuoto(normale))
        assertEquals("Per i treni di questa tratta apri Mio Treno sul telefono", Polso.vuoto(regionale))
        ProssimiTreni.calcolo = object : CalcoloSulTelefono {
            override fun soluzioni(da: String, a: String, partenzaMs: Long): List<Soluzione> = emptyList()
        }
        assertEquals(Polso.vuoto(normale), Polso.vuoto(regionale))
    }

    /** La corsa di un treno in ritardo diventa una soluzione della tratta solo se ferma in tutte e due le stazioni, nel verso giusto. */
    @Test
    fun unTrenoInRitardoSullaTratta() {
        val p = 1_796_143_200_000L
        fun fermata(codice: String, nome: String, minuti: Int) = Fermata(
            codice, nome, "F", p + minuti * 60_000L, p + minuti * 60_000L, null, null, 0, "4", null, false,
        )
        val a = Andamento(
            9518, "FR", "NAPOLI CENTRALE", "TORINO PORTA NUOVA", 25, false, false, false, false, null, null,
            listOf(fermata("S09218", "NAPOLI CENTRALE", -70), fermata("S08409", "ROMA TERMINI", 0), fermata("S01700", "MILANO CENTRALE", 180)), "S09218", p,
        )
        val treno = ProssimiTreni.diretto(a, Tratta("t", roma, milano))!!
        assertEquals(p to p + 180 * 60_000L, treno.soluzione.partenzaMs to treno.soluzione.arrivoMs)
        assertEquals(25, treno.ritardo)
        assertEquals("4", treno.binario)
        assertEquals(null, ProssimiTreni.diretto(a, Tratta("t", milano, roma)))
        assertEquals(null, ProssimiTreni.diretto(a, Tratta("t", roma, Stazione("S06421", "FIRENZE S.M.N."))))
    }
}
