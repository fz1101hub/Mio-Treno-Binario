package it.miotreno.core

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import it.miotreno.core.fonti.InterpreteLeFrecce
import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.modello.Stazione
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LeFrecceTest {
    @Test
    fun istanti() {
        assertEquals(1796229600000, InterpreteLeFrecce.istante("2026-12-02T17:40:00.000+01:00"))
        assertEquals(1796229600000, InterpreteLeFrecce.istante("2026-12-02T16:40:00Z"))
        assertEquals(1796229600000, InterpreteLeFrecce.istante("2026-12-02T17:40")) // senza fuso: ora italiana
        assertEquals(1784095200000, InterpreteLeFrecce.istante("2026-07-15T08:00:00.000+02:00"))
        assertNull(InterpreteLeFrecce.istante("ieri"))
        assertEquals("17:40", InterpreteLeFrecce.oraDa("2026-12-02T17:40:00.000+01:00"))
        assertEquals("8:05", InterpreteLeFrecce.oraDa("2026-12-03T08:05:00.000+01:00"))
    }

    private val risposta = """
        {"searchId":"x","solutions":[
          {"solution":{"id":"b","origin":"Roma Termini","destination":"Torino Porta Nuova",
            "departureTime":"2026-12-02T18:20:00.000+01:00","arrivalTime":"2026-12-02T23:40:00.000+01:00",
            "duration":"5h 20min","status":"SALEABLE",
            "trains":[{"name":"9524","acronym":"FR","trainCategory":"Frecciarossa"},{"name":"2031","acronym":"RV"}],
            "price":{"currency":"€","amount":59.9},
            "nodes":[
              {"origin":"Roma Termini","destination":"Milano Centrale","departureTime":"2026-12-02T18:20:00.000+01:00",
               "arrivalTime":"2026-12-02T21:30:00.000+01:00","train":{"name":"9524","acronym":"FR","trainCategory":"Frecciarossa"}},
              {"origin":"Milano Centrale","destination":"Torino Porta Nuova","departureTime":"2026-12-02T21:55:00.000+01:00",
               "arrivalTime":"2026-12-02T23:40:00.000+01:00","train":{"name":"2031","acronym":"RV","trainCategory":"Regionale Veloce"}}
            ]}},
          {"solution":{"id":"a","origin":"Roma Termini","destination":"Torino Porta Nuova",
            "departureTime":"2026-12-02T17:40:00.000+01:00","arrivalTime":"2026-12-02T22:05:00.000+01:00",
            "duration":"4h 25min","status":"SALEABLE",
            "trains":[{"name":"9518","acronym":"FR","trainCategory":"Frecciarossa"}]}},
          {"solution":{"id":"rotta"}},
          {"altro":1}
        ]}
    """.trimIndent()

    @Test
    fun soluzioni() {
        val s = InterpreteLeFrecce.soluzioni(risposta)
        assertEquals(2, s.size)
        val prima = s[0] // ordinate per partenza
        assertEquals("17:40", prima.partenza)
        assertEquals(0, prima.cambi)
        assertEquals("FR 9518", prima.tratte.single().nomeTreno)
        assertEquals(265, prima.durataMinuti)
        assertNull(prima.prezzoCentesimi)
        val seconda = s[1]
        assertEquals(1, seconda.cambi)
        assertEquals(5990, seconda.prezzoCentesimi)
        assertEquals("Milano Centrale", seconda.tratte[0].destinazione)
        assertEquals(2031, seconda.tratte[1].numero)
        assertEquals("RV 2031", seconda.tratte[1].nomeTreno)
        assertTrue(InterpreteLeFrecce.soluzioni("{}").isEmpty())
        assertTrue(InterpreteLeFrecce.soluzioni("<html>").isEmpty())
    }

    @Test
    fun localita() {
        val l = InterpreteLeFrecce.localita(
            """[{"id":830008409,"name":"Roma Termini","multistation":false},{"id":830008349,"name":"Roma ( Tutte Le Stazioni )","multistation":true},{"name":"senza id"}]""",
        )
        assertEquals(2, l.size)
        assertTrue(l[1].multistazione)
    }

    @Test
    fun idDaCodiceEVerifica() = runTest {
        assertEquals(830008409L, LeFrecce.idDaCodice("S08409"))
        assertNull(LeFrecce.idDaCodice("X123"))
        val motore = MockEngine {
            respond("""[{"id":830008409,"name":"Roma Termini","multistation":false}]""", HttpStatusCode.OK)
        }
        val lf = LeFrecce(HttpClient(motore))
        assertEquals(830008409L, lf.idDi(Stazione("S08409", "ROMA TERMINI")))
        // codice sconosciuto a lefrecce: vale il nome più simile
        assertEquals(830008409L, lf.idDi(Stazione("S99999", "ROMA TERMINI")))
        // Senza codice (una fermata piccola) il nome deve essere quello: «Roma Termini» non è «Roma Trastevere».
        assertEquals(830008409L, lf.idDi(Stazione("NC000001", "Roma Termini")))
        assertNull(lf.idDi(Stazione("NC000002", "Roma Trastevere")))
        assertTrue(LeFrecce.somiglianza("ROMA TERMINI", "Roma Termini") > 0.99)
    }

    @Test
    fun formati() {
        Testi.lingua = Lingua.IT
        assertEquals("3 h 10 min", Formati.durata(190))
        assertEquals("45 min", Formati.durata(45))
        assertEquals("Diretto", Formati.cambi(0))
        assertEquals("2 cambi", Formati.cambi(2))
        assertEquals("19,90\u00A0€", Formati.euro(1990))
        assertEquals("4,05\u00A0€", Formati.euro(405))
        Testi.lingua = Lingua.EN
        assertEquals("€19.90", Formati.euro(1990))
        Testi.lingua = Lingua.IT
    }

    @Test
    fun gliAccentiNonContano() {
        assertEquals(1.0, LeFrecce.somiglianza("Forlì", "FORLI'"))
        assertEquals(1.0, LeFrecce.somiglianza("Santhià", "SANTHIA'"))
    }

    /** Come risponde lefrecce fra Ostiense e Tiburtina: i Regionali sono «RE», i mezzi urbani «UB» senza numero. */
    @Test
    fun iRegionaliHannoIlLoroNomeEIMezziUrbaniDaSoliNonSonoPartenze() {
        fun soluzione(parte: String, treno: String) =
            """{"solution":{"id":"x","origin":"Roma Ostiense","destination":"Roma Tiburtina","departureTime":"2026-12-26T$parte:00.000+01:00",
            "arrivalTime":"2026-12-26T09:00:00.000+01:00","duration":"17min","status":"SALEABLE","trains":[$treno],
            "nodes":[{"origin":"Roma Ostiense","destination":"Roma Tiburtina","departureTime":"2026-12-26T$parte:00.000+01:00",
            "arrivalTime":"2026-12-26T09:00:00.000+01:00","train":$treno}]}}"""
        val testo = """{"solutions":[
            ${soluzione("04:54", """{"name":"","acronym":"UB","trainCategory":"Urbano"}""")},
            ${soluzione("06:31", """{"name":"20571","acronym":"RE","trainCategory":"Regionale"}""")},
            ${soluzione("07:01", """{"name":"2600","acronym":"RE","trainCategory":"RegioExpress"}""")}]}"""
        val s = InterpreteLeFrecce.soluzioni(testo)
        assertEquals(listOf("Regionale 20571", "RE 2600"), s.map { it.tratte.single().nomeTreno })
        assertEquals("REG", s.first().tratte.single().sigla)
    }
}
