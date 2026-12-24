package it.miotreno.core

import it.miotreno.core.agenda.LettoreBiglietto
import it.miotreno.core.agenda.ViaggioInProgramma
import it.miotreno.core.dati.DatiUtente
import it.miotreno.core.fonti.InterpreteSvizzera
import it.miotreno.core.fonti.Sciopero
import it.miotreno.core.schermate.SchedaAgenda
import it.miotreno.core.schermate.SchedaEstero
import it.miotreno.core.sincro.ArchivioInMemoria
import it.miotreno.core.sincro.Registro
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class AgendaTest {
    private fun ms(g: Int, ora: Int, minuto: Int) = OraRoma.aEpoch(2026, 12, g, ora, minuto)

    /** Mercoledì 2 dicembre 2026, 17:28. */
    private val adesso = ms(2, 17, 28)

    @BeforeTest
    fun italiano() {
        Testi.lingua = Lingua.daCodice("it")
    }

    private fun leggi(testo: String) = LettoreBiglietto.leggi(testo, adesso)

    @Test
    fun laRigaDellaTavola() {
        val v = assertNotNull(leggi("Frecciarossa 9530 · ven 04/12/2026 · Roma Termini 08:10 → Firenze S.M.N. 09:46 · carrozza 5 posto 7A"))
        assertEquals("FR 9530", v.treno)
        assertEquals(ms(4, 8, 10), v.partenzaMs)
        assertEquals(ms(4, 9, 46), v.arrivoMs)
        assertEquals("Roma Termini", v.da)
        assertEquals("Firenze S.M.N.", v.a)
        assertEquals("Trovato: Frecciarossa 9530, venerdì 4 dicembre, 8:10 → 9:46", SchedaAgenda.trovato(v))
    }

    @Test
    fun laMailInRighe() {
        val v = assertNotNull(
            leggi(
                """
                Gentile cliente, grazie per l'acquisto del 01/12/2026. Importo: 49.90 €
                Treno: Regionale Veloce 2027
                Data: 6 dicembre 2026
                Partenza: Milano Centrale 18:15
                Arrivo: Torino Porta Nuova 20:10
                Codice biglietto (PNR): AB12CD
                """.trimIndent(),
            ),
        )
        assertEquals("RV 2027", v.treno)
        assertEquals(ms(6, 18, 15), v.partenzaMs)
        assertEquals(ms(6, 20, 10), v.arrivoMs)
        assertEquals("Milano Centrale", v.da)
        assertEquals("Torino Porta Nuova", v.a)
    }

    @Test
    fun ingleseItaloEdErrori() {
        val v = assertNotNull(leggi("Your trip: Italo 9983 on 5 December 2026 from Torino Porta Susa to Napoli Centrale, departure 23:40 arrival 05:10"))
        assertEquals("ITALO 9983", v.treno)
        assertEquals(ms(5, 23, 40), v.partenzaMs)
        assertEquals(ms(6, 5, 10), v.arrivoMs)
        assertEquals("Torino Porta Susa", v.da)
        assertEquals("Napoli Centrale", v.a)
        // Senza anno: il prossimo 3 gennaio è dell'anno dopo.
        assertEquals(OraRoma.aEpoch(2027, 1, 3, 7, 5), leggi("IC 510 del 3 gennaio, parte alle 7:05")?.partenzaMs)
        assertEquals(ms(3, 9, 0), leggi("treno 9604 domani alle 9:00, Frecciarossa")?.partenzaMs)
        assertEquals("FR", leggi("treno 9604 domani alle 9:00, Frecciarossa")?.sigla)
        assertNull(leggi("Ci vediamo domani alle 9:00"))
        assertNull(leggi("Frecciarossa 9530"))
        assertNull(leggi("Frecciarossa 9530 del 4 dicembre"))
        assertNull(leggi("Frecciarossa 9530 del 31/02/2027 alle 9:00"))
    }

    @Test
    fun salvataggioEGruppi() {
        val dati = DatiUtente(Registro(ArchivioInMemoria(), "prova"))
        val fr = assertNotNull(leggi("Frecciarossa 9530 · ven 04/12/2026 · Roma Termini 08:10 → Firenze S.M.N. 09:46"))
        val ritorno = ViaggioInProgramma("FR", 9545, "Firenze S.M.N.", "Roma Termini", ms(6, 18, 15), ms(6, 19, 51), 30)
        dati.salvaViaggio(ritorno, adesso)
        dati.salvaViaggio(fr, adesso)
        assertEquals(listOf(fr, ritorno), dati.viaggiInProgramma(adesso))
        assertEquals("2 viaggi · il prossimo venerdì 4 dicembre", SchedaAgenda.sotto(dati.viaggiInProgramma(adesso), adesso))

        val sciopero = Sciopero("Sciopero nazionale", "", null, ms(3, 21, 0), ms(4, 21, 0), null)
        val gruppi = SchedaAgenda.gruppi(dati.viaggiInProgramma(adesso), listOf(sciopero), true, adesso)
        assertEquals(listOf("Venerdì 4 dicembre", "Domenica 6 dicembre"), gruppi.map { it.giorno })
        assertEquals("Sciopero dalle 21 di giovedì alle 21 di venerdì", gruppi[0].scioperoTitolo)
        assertEquals(
            "Le fasce 6–9 e 18–21 valgono per i regionali: per il FR 9530 conta l'elenco dei treni garantiti. Te lo ricordo mercoledì alle 18.",
            gruppi[0].scioperoTesto,
        )
        assertNull(gruppi[1].scioperoTitolo)
        assertEquals("Promemoria 1 ora prima", gruppi[0].viaggi[0].promemoria)
        assertEquals("Promemoria 30 minuti prima", gruppi[1].viaggi[0].promemoria)
        assertEquals(ms(6, 17, 45), ritorno.promemoriaMs(adesso))
        assertNull(ritorno.conPromemoria(0).promemoriaMs(adesso))

        // Un viaggio finito sparisce, e dopo un giorno si toglie anche dai dati.
        assertEquals(listOf(ritorno), dati.viaggiInProgramma(ms(4, 10, 0)))
        dati.salvaViaggio(ritorno.conPromemoria(120), ms(6, 10, 0))
        assertEquals(1, dati.registro.stato.chiavi(DatiUtente.AGENDA).size)
        dati.togliViaggio(ritorno.id)
        assertEquals("Nessuno: aggiungi un biglietto già comprato", SchedaAgenda.sotto(dati.viaggiInProgramma(adesso), adesso))
    }

    @Test
    fun ilTabelloneSvizzero() {
        val t = assertNotNull(
            InterpreteSvizzera.tabellone(
                """
                {"station":{"id":"8505300","name":"Lugano"},"stationboard":[
                 {"stop":{"departure":"2026-12-02T17:32:00+0100","departureTimestamp":${ms(2, 17, 32) / 1000},"delay":4,"platform":"3","prognosis":{"platform":null}},
                  "category":"EC","number":"317","to":"Milano Centrale","passList":[{"arrivalTimestamp":null},{"arrivalTimestamp":${ms(2, 18, 45) / 1000}}]},
                 {"stop":{"departureTimestamp":${ms(2, 17, 38) / 1000},"delay":null,"platform":"1","prognosis":{"platform":"2!"}},
                  "category":"S","number":"10","to":"Chiasso","passList":[]},
                 {"stop":{"departureTimestamp":${ms(2, 17, 10) / 1000},"delay":0,"platform":"1"},"category":"IC","number":"2","to":"Zürich HB"},
                 {"stop":{"delay":0},"category":"IC","number":"2","to":"senza orario"}]}
                """.trimIndent(),
            ),
        )
        assertEquals("Lugano", t.stazione)
        assertEquals(3, t.partenze.size)
        val righe = SchedaEstero.righe(t, adesso)
        assertEquals(2, righe.size) // quello delle 17:10 è già partito
        assertEquals("EuroCity 317 · arriva alle 18:45", righe[0].treno)
        assertEquals(4, righe[0].ritardo)
        assertNull(righe[0].binarioPrima)
        assertEquals("S10", righe[1].treno)
        assertEquals("2", righe[1].binario)
        assertEquals("1", righe[1].binarioPrima)
        assertNull(InterpreteSvizzera.tabellone("{}"))
        assertNull(InterpreteSvizzera.tabellone("<html>"))
    }

    @Test
    fun orariConIPuntiNonSonoUnaData() {
        val v = leggi("Regionale 3214 del 04/12/2026 Roma Ostiense 10.30-12.45 Viterbo")!!
        assertEquals(ms(4, 10, 30), v.partenzaMs)
        assertEquals(ms(4, 12, 45), v.arrivoMs)
        assertEquals(true, v.arrivoNoto)
    }

    @Test
    fun senzaLArrivoNonSiInventa() {
        assertEquals(false, leggi("Frecciarossa 9530 04/12/2026 partenza ore 8:10")!!.arrivoNoto)
    }

    @Test
    fun righeVuoteAMontagne() {
        val v = leggi("Frecciarossa 9530 04/12/2026 Roma Termini" + "\n".repeat(2_000) + "08:10" + " ".repeat(2_000) + "Firenze S.M.N. 09:46")!!
        assertEquals(ms(4, 9, 46), v.arrivoMs)
    }
}
