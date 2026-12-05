package it.miotreno.core

import it.miotreno.core.abbonamento.Abbonamento
import it.miotreno.core.abbonamento.BonusAbbonamento
import it.miotreno.core.abbonamento.Spese730
import it.miotreno.core.abbonamento.TipoAbbonamento
import it.miotreno.core.dati.DatiUtente
import it.miotreno.core.modello.Stazione
import it.miotreno.core.sincro.ArchivioInMemoria
import it.miotreno.core.sincro.Registro
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AbbonamentoTest {
    private val adesso = 1796229000000 // 2 dicembre 2026, 17:30
    private val da = Stazione("S08415", "ROMA OSTIENSE")
    private val a = Stazione("S08217", "ROMA TIBURTINA")

    @Test
    fun scadenze() {
        val mensile = Abbonamento.nuovo(TipoAbbonamento.MENSILE, da, a, adesso, 3500)
        assertEquals(1796166000000, mensile.inizioMs)
        assertEquals(1798671600000, mensile.scadenzaMs) // 31 dicembre
        assertEquals(29, mensile.giorniAllaScadenza(adesso))
        val annuale = Abbonamento.nuovo(TipoAbbonamento.ANNUALE, da, a, adesso, 30000)
        assertEquals(1827615600000, annuale.scadenzaMs) // 1 dicembre 2027
        val settimanale = Abbonamento.nuovo(TipoAbbonamento.SETTIMANALE, da, a, adesso, null)
        assertEquals(1796684400000, settimanale.scadenzaMs) // 8 dicembre
        assertTrue(settimanale.valido(1796684400000 + 23 * 3_600_000L))
        assertFalse(settimanale.valido(1796684400000 + 25 * 3_600_000L))
        assertEquals(-1, settimanale.giorniAllaScadenza(1796684400000 + 30 * 3_600_000L))
    }

    @Test
    fun testi() {
        Testi.lingua = Lingua.IT
        val mensile = Abbonamento.nuovo(TipoAbbonamento.MENSILE, da, a, adesso, 3500)
        assertEquals("Scade tra 29 giorni", mensile.stato(adesso))
        assertEquals("Valido fino al 31/12/2026", mensile.validoFino)
        assertEquals("Roma Ostiense ↔ Roma Tiburtina", mensile.nome)
        // promemoria 7 giorni prima, alle 9: 24 dicembre 2026
        assertEquals(1798099200000, mensile.istantePromemoria(7))
    }

    @Test
    fun spese730() {
        Testi.lingua = Lingua.IT
        val dati = DatiUtente(Registro(ArchivioInMemoria(), "a"))
        dati.salvaAbbonamento(Abbonamento.nuovo(TipoAbbonamento.ANNUALE, da, a, adesso, 30000))
        dati.salvaAbbonamento(Abbonamento.nuovo(TipoAbbonamento.MENSILE, da, a, adesso - 40 * 86_400_000L, null))
        assertEquals(2, dati.abbonamenti().size)
        assertEquals(30000, dati.abbonamentoAttuale(adesso)?.prezzoCentesimi)
        assertEquals(4750, Spese730.detrazione(Spese730.totale(dati.abbonamenti(), 2026)))
        assertEquals("2026: spesi 300,00 €, detrazione 47,50 €", Spese730.riassunto(dati.abbonamenti(), 2026))
        assertEquals(1, Spese730.senzaPrezzo(dati.abbonamenti(), 2026))
        assertEquals(0, dati.anticipoRinnovo)
        assertEquals(null, dati.prossimoPromemoriaRinnovo(adesso))
        dati.anticipoRinnovo = 3
        assertEquals(3, dati.anticipoRinnovo)
        // l'annuale scade il 1° dicembre 2027: promemoria il 28 novembre 2027 alle 9
        val quando = dati.prossimoPromemoriaRinnovo(adesso)
        assertEquals(1827388800000, quando)
        assertEquals(null, dati.abbonamentoDaRinnovare(adesso))
        assertEquals(30000, dati.abbonamentoDaRinnovare(quando!!)?.prezzoCentesimi)
    }

    @Test
    fun bonus() {
        Testi.lingua = Lingua.IT
        fun v(giorno: Int, ritardo: Int, soppresso: Boolean = false) = it.miotreno.core.viaggi.Viaggio(
            "v$giorno-$ritardo", "REG 3216", "REG", "Roma Ostiense", "Roma Tiburtina",
            it.miotreno.core.tempo.OraRoma.aEpoch(2026, 11, giorno, 8, 27), ritardo, soppresso,
        )
        val mensile = Abbonamento.nuovo(TipoAbbonamento.MENSILE, da, a, 1793487600000, 3500) // 1 novembre
        val annuale = Abbonamento.nuovo(TipoAbbonamento.ANNUALE, da, a, 1793487600000, 30000)
        val pochi = listOf(v(2, 20), v(3, 0))
        assertFalse(BonusAbbonamento.mese(pochi, mensile, 2026, 11).stimabile)
        val viaggi = (2..19).map { v(it, 3) } + v(20, 16) + v(23, 0, soppresso = true)
        val e = BonusAbbonamento.mese(viaggi, mensile, 2026, 11)
        assertEquals(20, e.viaggi)
        assertEquals(2, e.disservizi)
        assertTrue(e.spetta)
        assertEquals(350, e.importoCentesimi)
        assertEquals(250, BonusAbbonamento.mese(viaggi, annuale, 2026, 11).importoCentesimi)
        assertEquals("Probabilmente ti spetta il 10%: circa 3,50 €", BonusAbbonamento.verdetto(e))
        assertEquals("novembre: 2 viaggi su 20 con più di 15 minuti di ritardo o soppressi (10%)", BonusAbbonamento.descrizione(e))
        val sotto = BonusAbbonamento.mese(viaggi.drop(1).dropLast(1) + v(24, 2) + v(25, 2), mensile, 2026, 11)
        assertFalse(sotto.spetta)
    }

    @Test
    fun bonusSulPeriodo() {
        fun v(giorno: Int, ritardo: Int, soppresso: Boolean = false) = it.miotreno.core.viaggi.Viaggio(
            "v$giorno-$ritardo", "REG 3216", "REG", "Roma Ostiense", "Roma Tiburtina",
            it.miotreno.core.tempo.OraRoma.aEpoch(2026, 11, giorno, 8, 27), ritardo, soppresso,
        )
        val annuale = Abbonamento.nuovo(TipoAbbonamento.ANNUALE, da, a, 1793487600000, 25000) // dal 1 novembre 2026
        val viaggi = (2..19).map { v(it, 3) } + v(20, 16) + v(23, 0, soppresso = true)
        val e = BonusAbbonamento.periodo(viaggi, annuale)
        assertEquals(20, e.viaggi)
        assertEquals(100, e.millesimi)
        assertTrue(e.spetta)
        assertEquals(2500, e.importoCentesimi)
        // Un anno: da novembre a ottobre (13 mesi se la scadenza cade a inizio novembre).
        assertTrue(e.mesi.size in 12..13)
        assertEquals(2, e.mesi.first().disservizi)
        assertTrue(e.chiedibileDaMs > annuale.scadenzaMs)
    }
}
