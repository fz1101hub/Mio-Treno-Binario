package it.miotreno.core

import it.miotreno.core.abbonamento.Abbonamento
import it.miotreno.core.abbonamento.BonusAbbonamento
import it.miotreno.core.abbonamento.Conviene
import it.miotreno.core.abbonamento.Spese730
import it.miotreno.core.abbonamento.TipoAbbonamento
import it.miotreno.core.dati.DatiUtente
import it.miotreno.core.funzioni.Funzione
import it.miotreno.core.modello.Stazione
import it.miotreno.core.schermate.Abbonamenti
import it.miotreno.core.sincro.ArchivioInMemoria
import it.miotreno.core.sincro.Registro
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import it.miotreno.core.viaggi.Viaggio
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

    /** Il 25 ottobre 2026 dura 25 ore: il settimanale che scade quel giorno vale fino a mezzanotte. */
    @Test
    fun valeFinoAMezzanotteAncheColCambioDellOra() {
        val s = Abbonamento.nuovo(TipoAbbonamento.SETTIMANALE, da, a, OraRoma.aEpoch(2026, 10, 19, 8, 0), null)
        assertTrue(s.valido(OraRoma.aEpoch(2026, 10, 25, 23, 30)))
        assertFalse(s.valido(OraRoma.aEpoch(2026, 10, 26, 0, 0)))
    }

    @Test
    fun promemoriaDiIndennizzoE730() {
        Testi.lingua = Lingua.IT
        val dati = DatiUtente(Registro(ArchivioInMemoria(), "a"))
        dati.impostaFunzione(Funzione.BONUS, true)
        dati.impostaFunzione(Funzione.SPESE, true)
        dati.ricordaIndennizzo = true
        dati.ricorda730 = true
        val dicembre = Abbonamento.nuovo(TipoAbbonamento.MENSILE, da, a, adesso, 3500)
        val gennaio = Abbonamento.nuovo(TipoAbbonamento.MENSILE, da, a, OraRoma.aEpoch(2027, 1, 1, 8, 0), 3500).copy(pagatoMs = null)
        fun quando(ms: Long) = Abbonamenti.promemoria(dati, listOf(dicembre, gennaio), ms).map { it.quandoMs }
        // Il giorno dopo la scadenza, anche se quello di gennaio è già valido.
        assertEquals(OraRoma.aEpoch(2027, 1, 1, 9, 0), quando(OraRoma.aEpoch(2027, 1, 1, 7, 0))[0])
        assertEquals(OraRoma.aEpoch(2027, 2, 1, 9, 0), quando(OraRoma.aEpoch(2027, 1, 1, 10, 0))[0])
        // Fino al 30 aprile resta quello delle spese dell'anno prima.
        assertEquals(OraRoma.aEpoch(2027, 4, 30, 9, 0), quando(OraRoma.aEpoch(2027, 2, 1, 10, 0))[1])
        assertEquals(OraRoma.aEpoch(2028, 4, 30, 9, 0), quando(OraRoma.aEpoch(2027, 5, 1, 10, 0))[1])
        dati.impostaFunzione(Funzione.BONUS, false)
        assertEquals(null, quando(adesso)[0])
    }

    @Test
    fun contanoSoloITreniDellAbbonamento() {
        fun v(giorno: Int, categoria: String, da: String, a: String) = it.miotreno.core.viaggi.Viaggio(
            "v$giorno", "$categoria 1", categoria, da, a, OraRoma.aEpoch(2026, 12, giorno, 8, 27), 20, false,
        )
        val mensile = Abbonamento.nuovo(TipoAbbonamento.MENSILE, da, a, adesso, 3500)
        val viaggi = listOf(
            v(2, "REG", "Roma Ostiense", "Roma Tiburtina"), v(3, "REG", "Roma Tiburtina", "Roma Ostiense"), v(4, "REG", "Fiumicino Aeroporto", "Roma Tiburtina"),
            v(7, "FR", "Roma Tiburtina", "Milano Centrale"), v(9, "REG", "Milano Centrale", "Como S. Giovanni"),
        )
        assertEquals(3, BonusAbbonamento.periodo(viaggi, mensile).viaggi)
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

    private fun viaggio(giorniFa: Int, da: String, a: String, categoria: String = "REG", soppresso: Boolean = false) =
        Viaggio("$giorniFa-$da-$categoria", "$categoria 1", categoria, da, a, adesso - giorniFa * 86_400_000L, 0, soppresso)

    @Test
    fun tiConviene() {
        Testi.lingua = Lingua.IT
        val dati = DatiUtente(Registro(ArchivioInMemoria(), "a"))
        fun conto(viaggi: List<Viaggio> = emptyList(), trovato: Int? = null) = Abbonamenti.conto(dati, dati.registro.stato, viaggi, trovato, adesso)
        // Senza abbonamento e senza tratte non c'è niente da confrontare; con una tratta mancano i prezzi.
        assertEquals(null, conto())
        dati.aggiungiTratta(da, a)
        assertEquals(null, conto()?.titolo)
        assertEquals(40, conto()?.viaggi)
        // Il biglietto da lefrecce.it, l'abbonamento scritto da chi usa l'app: 40 × 2,10 = 84 contro 55.
        Abbonamenti.scriviConto(dati, conto()!!, mese = "55")
        val c = conto(trovato = 210)!!
        assertEquals(listOf("2,10", "55,00"), listOf(c.biglietto, c.mese))
        assertTrue(c.conviene)
        assertEquals("L'abbonamento ti conviene", c.titolo)
        assertTrue("84,00" in c.testo!! && "29,00" in c.testo!!, c.testo)
        assertTrue("da 27 viaggi" in c.soglia!!, c.soglia) // 26 × 2,10 = 54,60; 27 × 2,10 = 56,70
        // Con pochi viaggi convengono i biglietti, e il biglietto scritto a mano vince su quello trovato.
        Abbonamenti.scriviConto(dati, c, biglietto = "2", viaggi = 10)
        val d = conto(trovato = 210)!!
        assertFalse(d.conviene)
        assertEquals("Ti convengono i biglietti", d.titolo)
        assertTrue("35,00" in d.testo!!, d.testo)
        // Un prezzo cancellato torna a quello trovato.
        Abbonamenti.scriviConto(dati, d, biglietto = "")
        assertEquals("2,10", conto(trovato = 210)?.biglietto)
    }

    @Test
    fun iViaggiDelMeseVengonoDalDiario() {
        val casa = da.nomeBello
        val lavoro = a.nomeBello
        val diario = listOf(viaggio(1, casa, lavoro), viaggio(2, lavoro, casa), viaggio(3, casa, lavoro, soppresso = true), viaggio(4, casa, "Napoli Centrale"), viaggio(5, casa, lavoro, "FR"), viaggio(40, casa, lavoro))
        assertEquals(2, Conviene.viaggiDelMese(diario, da, a, false, adesso))
        assertEquals(3, Conviene.viaggiDelMese(diario, da, a, true, adesso))
        // Un diario appena cominciato non basta per dirlo.
        assertEquals(null, Conviene.viaggiDelMese(diario.take(5), da, a, false, adesso))
        assertEquals(2500, Conviene.alMese(Abbonamento.nuovo(TipoAbbonamento.ANNUALE, da, a, adesso, 30000)))
    }
}
