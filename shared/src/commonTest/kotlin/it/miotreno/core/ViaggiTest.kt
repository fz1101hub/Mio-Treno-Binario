package it.miotreno.core

import it.miotreno.core.schermate.Numeri
import it.miotreno.core.sincro.ArchivioInMemoria
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import it.miotreno.core.viaggi.DiarioViaggi
import it.miotreno.core.viaggi.NotaSpese
import it.miotreno.core.viaggi.Statistiche
import it.miotreno.core.viaggi.Viaggio
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ViaggiTest {
    private fun viaggio(numero: Int, giorno: Int, ora: Int, minuto: Int, ritardo: Int, mese: Int = 11, soppresso: Boolean = false): Viaggio {
        val partenza = OraRoma.aEpoch(2026, mese, giorno, ora, minuto)
        return Viaggio("$numero-$giorno-$mese", "REG $numero", "REG", "Roma Ostiense", "Roma Tiburtina", partenza, ritardo, soppresso)
    }

    @Test
    fun settimaneDelMese() {
        // novembre 2026 inizia di domenica: la prima settimana è 2–6
        assertEquals(listOf("2–6", "9–13", "16–20", "23–27", "30"), Statistiche.mese(emptyList(), 2026, 11).etichette)
        // dicembre 2026 inizia di martedì
        assertEquals(listOf("1–4", "7–11", "14–18", "21–25", "28–31"), Statistiche.mese(emptyList(), 2026, 12).etichette)
    }

    @Test
    fun riepilogoDelMese() {
        val viaggi = listOf(
            viaggio(3216, 2, 8, 27, 0), viaggio(3216, 3, 8, 27, 2), viaggio(3216, 4, 8, 27, 0), viaggio(3216, 5, 8, 27, 20),
            viaggio(3218, 2, 7, 57, 11), viaggio(3218, 3, 7, 57, 23), viaggio(3218, 9, 7, 57, 6),
            viaggio(3220, 10, 18, 5, 0, soppresso = true),
            viaggio(3216, 1, 8, 27, 50, mese = 12), // dicembre: non conta
        )
        val r = Statistiche.mese(viaggi, 2026, 11)
        assertEquals(8, r.viaggi)
        assertEquals(5, r.inOrario) // 0, 2, 0, 11, 6 (entro 15); il soppresso no
        assertEquals(1, r.soppressi)
        assertEquals(62, r.minutiPersi)
        assertEquals(listOf(56, 6, 0, 0, 0), r.perPeriodo)
        assertEquals(0, r.periodoPeggiore)
        assertEquals("REG 3216 · 8:27", r.piuAffidabile?.nome)
        assertEquals(3, r.piuAffidabile?.inOrario)
        assertEquals("REG 3218 · 7:57", r.menoAffidabile?.nome)
        assertEquals(13, r.menoAffidabile?.ritardoMedio)
        assertEquals(23, r.ritardoPiuLungo?.ritardo)
        assertEquals(62, r.percentualeInOrario)
        assertEquals(77, r.minutiAViaggioPer10)
        assertNull(Statistiche.mese(emptyList(), 2026, 11).percentualeInOrario)
    }

    @Test
    fun ilMeseAppenaFinitoRestaPerUnaSettimana() {
        val viaggi = listOf(viaggio(3216, 27, 8, 27, 5), viaggio(3216, 1, 8, 27, 50, mese = 12))
        fun mese(giorno: Int) = Numeri.meseDaRaccontare(viaggi, OraRoma.aEpoch(2026, 12, giorno, 9, 0))
        assertEquals(2026 to 11, mese(1))
        assertEquals(2026 to 11, mese(7))
        assertEquals(2026 to 12, mese(8))
        assertEquals(2026 to 12, Numeri.meseDaRaccontare(emptyList(), OraRoma.aEpoch(2026, 12, 1, 9, 0)))
        assertEquals(2026 to 12, Numeri.meseDaRaccontare(viaggi, OraRoma.aEpoch(2027, 1, 3, 9, 0)))
    }

    @Test
    fun aGennaioSiRaccontaLAnnoFinito() {
        Testi.lingua = Lingua.IT
        val viaggi = listOf(viaggio(3216, 27, 8, 27, 5))
        val p = Numeri.anno(viaggi, OraRoma.aEpoch(2027, 1, 3, 9, 0))
        assertEquals(2026, p.anno)
        assertEquals(12, p.mesi.size)
        assertNull(p.sottotitolo)
        assertEquals(2027, Numeri.anno(viaggi, OraRoma.aEpoch(2027, 2, 1, 9, 0)).anno)
        assertEquals(11, Numeri.anno(viaggi, OraRoma.aEpoch(2026, 11, 30, 9, 0)).mesi.size)
    }

    @Test
    fun anno() {
        val viaggi = listOf(viaggio(3216, 2, 8, 27, 5), viaggio(3216, 1, 8, 27, 50, mese = 12))
        val r = Statistiche.anno(viaggi, 2026)
        assertEquals(2, r.viaggi)
        assertEquals(55, r.minutiPersi)
        assertEquals(5, r.perPeriodo[10])
        assertEquals(50, r.perPeriodo[11])
        assertEquals(11, r.periodoPeggiore)
        assertEquals("REG 3216 · 8:27", r.piuPreso?.nome)
    }

    @Test
    fun diario() {
        val archivio = ArchivioInMemoria()
        val diario = DiarioViaggi(archivio)
        diario.aggiungi(viaggio(3216, 2, 8, 27, 0))
        diario.aggiungi(viaggio(3218, 3, 7, 57, 11))
        diario.aggiungi(viaggio(3216, 2, 8, 27, 4)) // stesso viaggio: si aggiorna
        val riaperto = DiarioViaggi(archivio)
        assertEquals(2, riaperto.tutti().size)
        assertEquals("REG 3218", riaperto.tutti().first().sigla)
        assertEquals(4, riaperto.tutti().last().ritardo)
        riaperto.togli(riaperto.tutti().first().id)
        assertEquals(1, DiarioViaggi(archivio).tutti().size)
    }

    @Test
    fun notaSpese() {
        Testi.lingua = Lingua.IT
        val diario = DiarioViaggi(ArchivioInMemoria())
        diario.aggiungi(viaggio(3216, 2, 8, 27, 0))
        diario.aggiungi(viaggio(9518, 3, 17, 50, 4))
        diario.aggiungi(viaggio(3218, 4, 7, 57, 0))
        diario.segnaLavoro("9518-3-11", true, 8990)
        diario.segnaLavoro("3218-4-11", true, null)
        val lavoro = NotaSpese.delMese(diario.tutti(), 2026, 11)
        assertEquals(listOf("REG 9518", "REG 3218"), lavoro.map { it.sigla })
        assertEquals(8990, NotaSpese.totale(lavoro))
        assertEquals(
            "Data;Ora;Treno;Da;A;Prezzo (€)\r\n" +
                "03/11/2026;17:50;REG 9518;Roma Ostiense;Roma Tiburtina;89,90\r\n" +
                "04/11/2026;7:57;REG 3218;Roma Ostiense;Roma Tiburtina;\r\n" +
                ";;;;Totale;89,90\r\n",
            NotaSpese.csv(lavoro),
        )
        assertEquals("mio-treno-lavoro-2026-11.csv", NotaSpese.nomeFile(2026, 11))
    }
}
