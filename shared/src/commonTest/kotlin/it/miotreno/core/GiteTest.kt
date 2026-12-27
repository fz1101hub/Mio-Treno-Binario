package it.miotreno.core

import it.miotreno.core.gita.Gite
import it.miotreno.core.gita.SceltaGita
import it.miotreno.core.modello.Stazione
import it.miotreno.core.preferenze.TipoPreferenza
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import it.miotreno.core.schermate.SchedaGite
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GiteTest {
    private val giorno = OraRoma.giorniDaData(2026, 12, 29).toInt()
    private val termini = Stazione("S08409", "ROMA TERMINI")

    @Test
    fun soloSeSiTorna() {
        // Nell'orario di prova c'è solo l'andata Termini–Milano: senza un treno per tornare non è una meta.
        assertTrue(Gite.cerca(treniDiProva(giorno), SceltaGita(termini, giorno, 7 * 60, 24 * 60, 240)).isEmpty())
    }

    @Test
    fun andataERitornoDiretti() {
        // Termini 8:00 → Civitavecchia 9:00, e indietro 12:10, 18:30 e 21:40. I regionali fermano a Ostiense, troppo vicina.
        val o = treniDiProva(
            giorno, listOf(StazioneDiProva("S08500", "Civitavecchia", 42.0910, 11.7960, 5)),
            listOf(
                CorsaDiProva("REG", 1, listOf(0 to 480, 2 to 490, 5 to 540)), CorsaDiProva("REG", 2, listOf(5 to 730, 2 to 780, 0 to 790)),
                CorsaDiProva("IC", 3, listOf(5 to 1110, 0 to 1150)), CorsaDiProva("REG", 4, listOf(5 to 1300, 2 to 1350, 0 to 1360)),
            ),
        )
        val m = Gite.cerca(o, SceltaGita(termini, giorno, 7 * 60, 22 * 60, 90)).single()
        assertEquals("Civitavecchia", m.stazione.nomeBello)
        assertEquals(listOf("8:00", "9:00", "18:30", "19:10"), listOf(m.andata.parteMs, m.andata.arrivaMs, m.ritorno.parteMs, m.ritorno.arrivaMs).map(OraRoma::oraMinuti))
        assertEquals(60, m.minuti)
        assertEquals(1, m.peso) // ci ferma un Intercity
        // Senza gli Intercity e con il rientro entro mezzanotte l'ultimo è quello delle 21:40; entro le 14, quello delle 12:10.
        assertEquals("21:40", OraRoma.oraMinuti(Gite.cerca(o, SceltaGita(termini, giorno, 7 * 60, 24 * 60, 90, setOf(TipoPreferenza.INTERCITY))).single().ritorno.parteMs))
        assertEquals(3 * 60 + 10, Gite.cerca(o, SceltaGita(termini, giorno, 7 * 60, 14 * 60, 90)).single().permanenza)
        assertTrue(Gite.cerca(o, SceltaGita(termini, giorno, 7 * 60, 22 * 60, 30)).isEmpty())
        // Pianifica si apre con l'andata dal primo treno e il ritorno da un'ora prima dell'ultimo.
        val apri = SchedaGite.apri(termini, 2, m)
        assertEquals(listOf(2, 8, 0, 2, 17, 30), listOf(apri.giorno, apri.ora, apri.minuto, apri.ritorno.giorno, apri.ritorno.ora, apri.ritorno.minuto))
    }

    @Test
    fun iGiorniDaScegliere() {
        Testi.lingua = Lingua.IT
        val mattina = OraRoma.aEpoch(2026, 12, 27, 9, 0)
        assertEquals(listOf("Oggi", "Domani", "mar 29", "mer 30"), SchedaGite.giorni(mattina).take(4).map { it.nome })
        assertEquals("Domani", SchedaGite.giorni(mattina + 8 * 3_600_000L).first().nome)
        assertEquals(listOf("1h", "1h 30m", "2h", "3h"), SchedaGite.durate().map { it.nome })
    }
}
