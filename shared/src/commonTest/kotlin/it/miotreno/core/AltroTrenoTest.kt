package it.miotreno.core

import it.miotreno.core.fonti.InterpreteViaggiaTreno
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.Tappa
import it.miotreno.core.modello.NomiTreni
import it.miotreno.core.schermate.SchedaPianoB
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tratte.AltroTreno
import it.miotreno.core.tratte.PianoB
import it.miotreno.core.tratte.ProssimoTreno
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Su un altro treno si propone di salire solo se il biglietto lo permette. */
class AltroTrenoTest {
    private fun ms(ora: Int, minuto: Int) = OraRoma.aEpoch(2026, 12, 29, ora, minuto)

    private fun tappa(sigla: String, numero: Int = 1, parte: Long = ms(16, 0), arriva: Long = ms(17, 0)) =
        Tappa("Roma Termini", "Napoli Centrale", parte, arriva, OraRoma.oraMinuti(parte), OraRoma.oraMinuti(arriva), sigla, NomiTreni.lungo(sigla), numero)

    private fun treno(sigla: String, numero: Int, parte: Long, arriva: Long, ritardo: Int? = 0, soppresso: Boolean = false) = ProssimoTreno(
        soluzione = tappa(sigla, numero, parte, arriva).let { Soluzione(it.origine, it.destinazione, parte, arriva, it.partenza, it.arrivo, "", listOf(it), null, "") },
        ritardo = ritardo, soppresso = soppresso, binario = null,
    )

    private fun vale(mia: String, vararg altre: String) = AltroTreno.vale(listOf(AltroTreno.tappa(mia)), altre.map { AltroTreno.tappa(it) })

    @Test
    fun ognunoSuiTreniDellaSuaImpresa() {
        assertTrue(vale("FR 9535", "FR"))
        assertTrue(vale("FR", "IC"))
        assertTrue(vale("FR", "REG"))
        assertFalse(vale("FR", "ITA"))
        assertTrue(vale("ITA", "ITA"))
        assertFalse(vale("ITA", "FR"))
        assertFalse(vale("ITA", "REG"))
        assertTrue(vale("REG", "RV"))
        assertFalse(vale("REG", "FR"))
        assertFalse(vale("RV", "IC"))
        assertFalse(vale("REG", "REG", "ITA"))
        assertFalse(vale("REG", "EAV"))
        assertTrue(vale("EAV", "EAV"))
        assertFalse(vale("EAV", "REG"))
        assertTrue(vale("TGV", "TGV"))
        assertFalse(vale("TGV", "FR"))
    }

    @Test
    fun unFrecciarossaInRitardoSiAspettaFinoAUnOra() {
        val altro = treno("FR", 9641, ms(16, 7), ms(18, 20))
        fun piano(ritardo: Int?, soppresso: Boolean = false, dopo: ProssimoTreno = altro) = PianoB.cerca(listOf(treno("FR", 9321, ms(16, 5), ms(18, 0), ritardo, soppresso), dopo))
        assertNull(piano(35))
        assertNull(piano(59))
        assertEquals(9641, piano(60)?.alternativa?.soluzione?.tratte?.first()?.numero)
        assertEquals(9641, piano(null, soppresso = true)?.alternativa?.soluzione?.tratte?.first()?.numero)
        assertTrue(assertNotNull(piano(null, soppresso = true)).messaggio.endsWith("Il biglietto vale solo per il tuo treno: prima di salire su un altro chiedi al personale o in biglietteria."))
        // Un Italo non è un'alternativa a un Frecciarossa.
        assertNull(piano(null, soppresso = true, dopo = treno("ITA", 9985, ms(16, 15), ms(18, 10))))
        assertNull(SchedaPianoB.invito(listOf(treno("FR", 9321, ms(16, 5), ms(18, 0), 35), altro)))
        assertNotNull(SchedaPianoB.invito(listOf(treno("REG", 3214, ms(16, 5), ms(18, 0), 35), altro)))
    }

    @Test
    fun valeAncheperItalo() {
        fun piano(ritardo: Int?, soppresso: Boolean, vararg dopo: ProssimoTreno) = PianoB.cerca(listOf(treno("ITA", 9950, ms(16, 5), ms(18, 0), ritardo, soppresso)) + dopo)
        val fr = treno("FR", 9641, ms(16, 7), ms(18, 20))
        val ita = treno("ITA", 9952, ms(17, 5), ms(19, 0))
        assertNull(piano(40, false, fr, treno("ITA", 9954, ms(16, 10), ms(18, 5))))
        assertEquals(9952, piano(null, true, fr, ita)?.alternativa?.soluzione?.tratte?.first()?.numero)
        assertNull(piano(null, true, fr))
        assertEquals(emptyList(), SchedaPianoB.alternative(listOf(treno("ITA", 9950, ms(16, 5), ms(18, 0), null, true), fr)))
    }

    @Test
    fun conUnRegionaleSiSaleSulProssimoRegionale() {
        val fr = treno("FR", 9641, ms(16, 7), ms(17, 0))
        val rv = treno("RV", 3216, ms(16, 27), ms(17, 27))
        assertEquals(3216, PianoB.cerca(listOf(treno("REG", 3214, ms(16, 0), ms(17, 10), 40), fr, rv))?.alternativa?.soluzione?.tratte?.first()?.numero)
        assertEquals("Con il biglietto digitale cambia prima l'orario, entro le 16:00.", AltroTreno.nota(listOf(tappa("REG")), ms(16, 0), ms(15, 40)))
        assertEquals("Il biglietto digitale vale solo per il tuo treno: prima di salire su un altro chiedi al personale.", AltroTreno.nota(listOf(tappa("REG")), ms(16, 0), ms(16, 20)))
    }

    @Test
    fun laCoincidenzaPersaDiceCheBigliettoServe() {
        val fr = Soluzione("", "", ms(17, 7), ms(18, 0), "17:07", "18:00", "", listOf(tappa("FR", 9641)), null, "")
        val rv = fr.copy(tratte = listOf(tappa("RV", 3216)))
        val ita = fr.copy(tratte = listOf(tappa("ITA", 9985)))
        fun persa(prima: String, dopo: String, altro: Soluzione, due: Boolean = false) = AltroTreno.seLaPerdi(tappa(prima), tappa(dopo), due, altro)
        assertEquals("Se la perdi: Frecciarossa 9641 alle 17:07, chiedendo al personale", persa("REG", "FR", fr))
        assertEquals("Se la perdi: Frecciarossa 9641 alle 17:07, con un altro biglietto", persa("ITA", "FR", fr))
        assertEquals("Se la perdi: Frecciarossa 9641 alle 17:07, con un altro biglietto", persa("FR", "FR", fr, due = true))
        assertEquals("Se la perdi: Italo 9985 alle 17:07, con un altro biglietto", persa("REG", "ITA", ita))
        assertEquals("Se la perdi: Regionale veloce 3216 alle 17:07", persa("FR", "REG", rv))
        assertNull(persa("REG", "ITA", fr))
        assertNull(persa("FR", "REG", fr))
    }

    /** ViaggiaTreno lascia vuota la categoria delle Frecce: senza la sigla sembrerebbero regionali. */
    @Test
    fun laSiglaDelleFrecceSiTrovaAncheSeLaCategoriaEVuota() {
        fun categoria(json: String) = InterpreteViaggiaTreno.andamento(json)?.categoria
        assertEquals("FR", categoria("""{"numeroTreno":9539,"categoria":"","categoriaDescrizione":" FR","fermate":[]}"""))
        assertEquals("FR", categoria("""{"numeroTreno":9539,"categoria":"","categoriaDescrizione":null,"compNumeroTreno":"FR 9539","fermate":[]}"""))
        assertEquals("REG", categoria("""{"numeroTreno":3214,"categoria":"REG","compNumeroTreno":"REG 3214","fermate":[]}"""))
        assertEquals("", categoria("""{"numeroTreno":3214,"fermate":[]}"""))
    }
}
