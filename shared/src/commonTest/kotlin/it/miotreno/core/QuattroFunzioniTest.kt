package it.miotreno.core

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import it.miotreno.core.citta.PortaAPorta
import it.miotreno.core.dati.TrenoPreferito
import it.miotreno.core.fonti.ErroreFonte
import it.miotreno.core.fonti.Italo
import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.Tappa
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.Fermata
import it.miotreno.core.modello.Stazione
import it.miotreno.core.preferenze.PreferenzeViaggio
import it.miotreno.core.ricerca.Dettato
import it.miotreno.core.risultati.Risultati
import it.miotreno.core.risultati.SoluzioneViva
import it.miotreno.core.risultati.StatoCoincidenza
import it.miotreno.core.risultati.TempoCambio
import it.miotreno.core.schermate.PassandoPer
import it.miotreno.core.schermate.Preferiti
import it.miotreno.core.schermate.RicercaSoluzioni
import it.miotreno.core.schermate.SostaViaggio
import it.miotreno.core.schermate.righeSalvate
import it.miotreno.core.schermate.schedaDa
import it.miotreno.core.sempre.SceltaSempre
import it.miotreno.core.sempre.TrenoDiSempre
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.CalcoloSulTelefono
import it.miotreno.core.tratte.ProssimiTreni
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class QuattroFunzioniTest {
    @AfterTest
    fun comePrima() {
        PortaAPorta.preferenze = null
        ProssimiTreni.calcolo = null
        Testi.lingua = Lingua.IT
    }

    // Martedì 29 dicembre 2026; il 1° gennaio è venerdì.
    private fun ms(ora: Int, minuto: Int, giorno: Int = 29) = OraRoma.aEpoch(2026, 12, giorno, ora, minuto)

    private fun tappa(n: Int, da: String, a: String, parte: Long, arriva: Long, sigla: String = "REG") =
        Tappa(da, a, parte, arriva, OraRoma.oraMinuti(parte), OraRoma.oraMinuti(arriva), sigla, "Regionale", n)

    private fun viaggio(vararg t: Tappa, prezzo: Int? = null) = Soluzione(
        t.first().origine, t.last().destinazione, t.first().partenzaMs, t.last().arrivoMs, t.first().partenza, t.last().arrivo, "", t.toList(), prezzo, "SALEABLE",
    )

    // --- Quanto serve per cambiare treno ---

    @Test
    fun chiVuolePiuTempoVedeARischioIlCambioStretto() {
        val s = viaggio(tappa(1, "A", "B", ms(8, 0), ms(9, 0)), tappa(2, "B", "C", ms(9, 12), ms(10, 0)))
        fun stato(cambio: Int?): StatoCoincidenza {
            PortaAPorta.preferenze = cambio?.let { { PreferenzeViaggio(cambio = it) } }
            val tratti = s.tratte.map { Risultati.tratto(it, null, false, null) }
            return Risultati.coincidenze(s, tratti).single().stato
        }
        assertEquals(StatoCoincidenza.ORARIO, stato(null))
        assertEquals(StatoCoincidenza.ORARIO, stato(5))
        assertEquals(StatoCoincidenza.RISCHIO, stato(15))
        PortaAPorta.preferenze = { PreferenzeViaggio(cambio = 20) }
        val avviso = righeSalvate(listOf(s)).single().avviso
        assertEquals("Arrivi alle 9:00: restano 12 min, ne servono 20", avviso?.sotto)
    }

    @Test
    fun conDieciMinutiValeAncheIlCambioStrettoDellOrario() {
        assertEquals(6, TempoCambio.servono(6, 10))
        assertEquals(5, TempoCambio.servono(6, 5))
        assertEquals(10, TempoCambio.servono(40, 10))
        assertEquals(15, TempoCambio.servono(6, 15))
    }

    // --- Il treno di sempre ---

    private val roma = Stazione("S08409", "ROMA TERMINI")
    private val latina = Stazione("S08500", "LATINA")
    private val mio = TrenoPreferito(12345, "REG 12345", "17:40", roma, latina)

    private fun fermata(s: Stazione, parte: Long, passata: Boolean = false, soppressa: Boolean = false) =
        Fermata(s.codice, s.nome, "F", parte, parte, if (passata) parte else null, if (passata) parte else null, 0, null, null, soppressa)

    private fun andamento(ritardo: Int, soppresso: Boolean = false, partito: Boolean = false, noto: Boolean = true, saltata: Boolean = false) = Andamento(
        12345, "REG", roma.nome, latina.nome, ritardo, soppresso, variato = false, arrivato = false, nonPartito = !partito,
        ultimoRilevamentoLuogo = null, ultimoRilevamentoMs = if (noto) ms(17, 0) else null,
        fermate = listOf(fermata(roma, ms(17, 40), partito, saltata), fermata(latina, ms(18, 20))), codiceOrigine = roma.codice, dataPartenzaMs = ms(0, 0),
    )

    @Test
    fun siGuardaMezzOraPrimaEPoiDodiciMinutiPrima() {
        val scelta = SceltaSempre(setOf(12345))
        val p = listOf(mio)
        assertEquals(ms(17, 10), TrenoDiSempre.prossimoMs(p, scelta, ms(9, 0)))
        assertEquals(ms(17, 28), TrenoDiSempre.prossimoMs(p, scelta, ms(17, 10)))
        assertEquals(ms(17, 10, 30), TrenoDiSempre.prossimoMs(p, scelta, ms(17, 30)))
        // Giovedì 31 sera: venerdì è Capodanno e conta come domenica, sabato e domenica non sono scelti; si va a lunedì 4.
        assertEquals(OraRoma.aEpoch(2027, 1, 4, 17, 10), TrenoDiSempre.prossimoMs(p, scelta, ms(18, 0, 31)))
        assertNull(TrenoDiSempre.prossimoMs(p, SceltaSempre(), ms(9, 0)))
        assertNull(TrenoDiSempre.prossimoMs(p, SceltaSempre(setOf(12345), emptySet()), ms(9, 0)))
        assertEquals(listOf(mio), TrenoDiSempre.daGuardare(p, scelta, ms(17, 10)))
        assertEquals(emptyList(), TrenoDiSempre.daGuardare(p, scelta, ms(16, 0)))
        assertEquals(emptyList(), TrenoDiSempre.daGuardare(p, scelta, ms(17, 45)))
        // Il controllo di iPhone può arrivare un po' prima.
        assertEquals(listOf(mio), TrenoDiSempre.daGuardare(p, scelta, ms(17, 5)))
    }

    @Test
    fun siScriveSoloSeCEUnProblema() {
        fun p(a: Andamento?) = TrenoDiSempre.problema(a, mio, ms(17, 10))
        assertNull(p(andamento(0)))
        assertNull(p(andamento(4)))
        assertNull(p(andamento(-2)))
        val ritardo = assertNotNull(p(andamento(18)))
        assertEquals("Regionale 12345 · +18′", ritardo.titolo)
        assertEquals("Il tuo treno delle 17:40 da Roma Termini parte alle 17:58.", ritardo.testo)
        assertEquals(ms(18, 38), ritardo.arrivoMs)
        assertEquals("Il tuo treno delle 17:40 da Roma Termini oggi è soppresso.", p(andamento(0, soppresso = true))?.testo)
        assertEquals("Il tuo treno delle 17:40 da Roma Termini oggi non ferma alla tua stazione.", p(andamento(0, saltata = true))?.testo)
        assertEquals("Il tuo treno delle 17:40 da Roma Termini oggi non risulta in viaggio.", p(null)?.testo)
        // L'alta velocità a Bologna ferma in una stazione con un altro codice: non vuol dire che è già partita.
        fun av(da: Stazione) = andamento(14, partito = true).copy(fermate = listOf(fermata(Stazione("S02593", "VENEZIA S.LUCIA"), ms(15, 40), passata = true), fermata(da, ms(17, 40)), fermata(latina, ms(18, 20))))
        assertEquals("Il tuo treno delle 17:40 da Roma Termini parte alle 17:54.", p(av(Stazione("S99999", "ROMA AV")))?.testo)
        assertEquals("Il tuo treno delle 17:40 da Roma Termini parte alle 17:54.", p(av(Stazione("S99999", "ROMA AV")).let { x -> x.copy(fermate = x.fermate.filter { it.codice != "S99999" }) })?.testo)
        // Già partito: non serve più.
        assertNull(p(andamento(18, partito = true)))
    }

    /** Italo risponde «vuoto» anche per un treno che parte fra due ore: non vuol dire che oggi non circola. */
    @Test
    fun unItaloNonAncoraPartitoNonENonCircola() = runTest {
        withContext(Dispatchers.Default) {
            val vuoto = HttpClient(MockEngine { respond("""{"IsEmpty":true}""") })
            val vt = ViaggiaTreno(vuoto, Italo(vuoto))
            val italo = TrenoPreferito(9969, "ITA 9969", "7:52", roma, latina)
            assertTrue(runCatching { Preferiti.andamento(vt, italo) }.exceptionOrNull() is ErroreFonte)
        }
    }

    /** Il treno di sempre è soppresso, e anche quello dopo: si propone il terzo, che ViaggiaTreno dà in viaggio. */
    @Test
    fun seIlTuoNonCESiProponeIlPrimoCheCEDavvero() = runTest {
        withContext(Dispatchers.Default) {
            val adesso = adessoMs() / 60_000L * 60_000L
            // A cavallo di mezzanotte «oggi» cambia durante la prova.
            if (OraRoma.daEpoch(adesso).ora !in 2..20) return@withContext
            val mezzanotte = OraRoma.mezzanotte(adesso)
            fun parte(n: Int) = adesso + when (n) { 100 -> 30; 101 -> 20; 102 -> 40; else -> 55 } * 60_000L
            // 100 il mio, soppresso; 101 non ferma dove si sale; 102 soppresso; 103 circola con sette minuti di ritardo.
            fun treno(n: Int) = """{"numeroTreno":$n,"categoria":"REG","tipoTreno":"${if (n == 100 || n == 102) "ST" else "PG"}","ritardo":${if (n == 103) 7 else 0},"nonPartito":${n != 103},
                "idOrigine":"S00001","dataPartenzaTreno":$mezzanotte,"fermate":[
                {"id":"S08409","stazione":"ROMA TERMINI","tipoFermata":"P","partenza_teorica":${parte(n)},"actualFermataType":${if (n == 101) 3 else 1}},
                {"id":"S08500","stazione":"LATINA","tipoFermata":"A","arrivo_teorico":${parte(n) + 40 * 60_000L},"actualFermataType":1}]}"""
            val vt = ViaggiaTreno(HttpClient(MockEngine { r ->
                val pezzi = r.url.encodedPath.split('/')
                when {
                    "cercaNumeroTreno" in r.url.encodedPath -> respond("${pezzi.last()} - ROMA|${pezzi.last()}-S00001-$mezzanotte")
                    "andamentoTreno" in r.url.encodedPath -> respond(treno(pezzi[pezzi.size - 2].toInt()))
                    else -> respondError(HttpStatusCode.NotFound)
                }
            }))
            ProssimiTreni.calcolo = object : CalcoloSulTelefono {
                override fun soluzioni(da: String, a: String, partenzaMs: Long) = listOf(101, 100, 102, 103).map { viaggio(tappa(it, "Roma Termini", "Latina", parte(it), parte(it) + 40 * 60_000L)) }
            }
            val t = TrenoPreferito(100, "REG 100", OraRoma.oraMinuti(parte(100)), roma, latina)
            val scelta = SceltaSempre(setOf(100), (1..7).toSet())
            suspend fun guarda(detti: String?) = TrenoDiSempre.controlla(vt, LeFrecce(HttpClient(MockEngine { respondError(HttpStatusCode.NotFound) })), listOf(t), scelta, null, detti, adesso)
            val esito = guarda(null)
            assertEquals(
                "Il tuo treno delle ${OraRoma.oraMinuti(parte(100))} da Roma Termini oggi è soppresso. Puoi prendere quello delle ${OraRoma.oraMinuti(parte(103))}, Regionale 103. Con il biglietto digitale cambia prima l'orario, entro le ${OraRoma.oraMinuti(parte(100))}.",
                esito.avvisi.single().testo,
            )
            // Detto una volta, basta.
            assertTrue(guarda(esito.detti).avvisi.isEmpty())
        }
    }

    @Test
    fun laSceltaSiSalvaESiRilegge() {
        val s = SceltaSempre().conTreno(12345, true).commutaGiorno(1).commutaGiorno(6)
        assertEquals(setOf(2, 3, 4, 5, 6), s.giorni)
        assertEquals(s, SceltaSempre.da(s.testo()))
        assertEquals(SceltaSempre(), SceltaSempre.da(null))
        assertEquals(SceltaSempre(), SceltaSempre.da("rotto"))
        assertFalse(s.conTreno(12345, false).attiva)
    }

    // --- Passando per ---

    private val prime = listOf(
        viaggio(tappa(10, "Roma Termini", "Bologna Centrale", ms(8, 0), ms(10, 0)), prezzo = 3000),
        viaggio(tappa(11, "Roma Termini", "Bologna Centrale", ms(8, 30), ms(10, 30)), prezzo = 3500),
        viaggio(tappa(12, "Roma Termini", "Bologna Centrale", ms(9, 30), ms(11, 30)), prezzo = 2000),
    )
    private val seconde = listOf(
        viaggio(tappa(20, "Bologna Centrale", "Milano Centrale", ms(10, 5), ms(11, 10)), prezzo = 1500),
        viaggio(tappa(21, "Bologna Centrale", "Milano Centrale", ms(12, 0), ms(13, 0)), prezzo = 1500),
        viaggio(tappa(22, "Bologna Centrale", "Piacenza", ms(12, 40), ms(13, 40)), tappa(23, "Piacenza", "Milano Centrale", ms(13, 55), ms(14, 40))),
    )

    @Test
    fun unOraABolognaEPoiMilano() {
        val s = PassandoPer.combina(prime, seconde, 60)
        // Il 10 e l'11 portano tutti e due al 21: resta quello che parte più tardi. Il 12 arriva alle 11:30: prende il 22.
        assertEquals(listOf(listOf(11, 21), listOf(12, 22, 23)), s.map { v -> v.tratte.map { it.numero } })
        val v = s[0]
        assertEquals(1, v.sosta)
        assertEquals(0, v.cambi)
        assertTrue(v.aTratti)
        assertEquals(5000, v.prezzoCentesimi)
        assertEquals("8:30" to "13:00", v.partenza to v.arrivo)
        assertEquals(1, s[1].cambi)
        assertNull(s[1].prezzoCentesimi)
        val righe = righeSalvate(s)
        assertEquals("1 tappa", righe[0].cambi)
        assertEquals("1 tappa · 1 cambio", righe[1].cambi)
        assertEquals("1h 30m a Bologna", righe[0].nota)
        assertNull(righe[0].avviso)
    }

    @Test
    fun laTappaNonEUnaCoincidenza() {
        val s = PassandoPer.combina(prime, seconde, 60)[0]
        fun scheda(ritardo: Int?) = s.tratte.mapIndexed { i, t -> Risultati.tratto(t, null, false, null).copy(ritardoArrivo = ritardo.takeIf { i == 0 }) }
            .let { schedaDa(SoluzioneViva(s, it, Risultati.coincidenze(s, it)), false) }
        val fascia = assertNotNull(scheda(null).tratti[1].cambio)
        assertEquals("Ti fermi a Bologna Centrale · 1h 30m", fascia.titolo)
        assertEquals("Dalle 10:30 alle 12:00 · servono due biglietti", fascia.sotto)
        assertEquals(StatoCoincidenza.ORARIO, fascia.stato)
        assertEquals("Ti fermi a Bologna Centrale · 5 min", scheda(85).tratti[1].cambio?.titolo)
        assertEquals(StatoCoincidenza.PERSA, scheda(100).tratti[1].cambio?.stato)
    }

    @Test
    fun soloDiPassaggioLoStessoTrenoVaAvanti() {
        val dopo = seconde + viaggio(tappa(11, "Bologna Centrale", "Milano Centrale", ms(10, 33), ms(11, 40)))
        val s = PassandoPer.combina(prime, dopo.sortedBy { it.partenzaMs }, 0)
        val diretto = s.first { it.tratte.first().numero == 11 }
        assertEquals(1, diretto.tratte.size)
        assertEquals("8:30" to "11:40", diretto.partenza to diretto.arrivo)
        assertEquals("Milano Centrale", diretto.tratte.single().destinazione)
        assertFalse(diretto.aTratti)
        // Cinque minuti a Bologna non bastano per il 20: il 10 aspetta quello delle 10:33.
        assertTrue(s.none { v -> v.tratte.any { it.numero == 20 } })
        assertNull(diretto.sosta)
        // Il biglietto è uno: il prezzo è quello del viaggio intero, se si vende.
        assertNull(diretto.prezzoCentesimi)
        val intero = viaggio(tappa(11, "Roma Termini", "Milano Centrale", ms(8, 30), ms(11, 40)), prezzo = 4900)
        assertEquals(4900, PassandoPer.conPrezzi(s, listOf(intero)).first { it.tratte.first().numero == 11 }.prezzoCentesimi)
    }

    @Test
    fun unViaggioPiuLentoEPiuScomodoNonServe() {
        val lento = viaggio(tappa(14, "Roma Termini", "Orte", ms(8, 20), ms(9, 0)), tappa(15, "Orte", "Bologna Centrale", ms(9, 20), ms(13, 0)))
        val dopo = seconde + viaggio(tappa(25, "Bologna Centrale", "Milano Centrale", ms(14, 0), ms(15, 0)))
        assertTrue(PassandoPer.combina(prime + lento, dopo, 60).none { it.tratte[0].numero == 14 })
    }

    @Test
    fun unaSostaCheDiventaUnaNotteNonEQuelloCheHaiChiesto() {
        val tardi = prime + viaggio(tappa(13, "Roma Termini", "Bologna Centrale", ms(20, 0), ms(22, 30)))
        val domani = seconde + viaggio(tappa(24, "Bologna Centrale", "Milano Centrale", ms(6, 0, 30), ms(7, 0, 30)))
        assertTrue(PassandoPer.combina(tardi, domani, 60).none { it.tratte[0].numero == 13 })
        // Se non c'è altro si mostra comunque.
        assertEquals(1, PassandoPer.combina(tardi.takeLast(1), domani, 60).size)
    }

    /** Un treno ogni venti minuti fino a Bologna (due ore) e ogni quarto d'ora da Bologna a Milano (un'ora): otto per volta, dal telefono. */
    @Test
    fun laRicercaTrovaTuttiETiraAvanti() = runTest {
        withContext(Dispatchers.Default) {
            val inizio = ms(8, 0, 30)
            var chieste = 0
            ProssimiTreni.calcolo = object : CalcoloSulTelefono {
                override fun soluzioni(da: String, a: String, partenzaMs: Long): List<Soluzione> {
                    chieste++
                    val prima = a == "S05043"
                    val (ogni, dura) = if (prima) 20 to 120 else 15 to 60
                    return (0 until 60).map { i -> inizio + i * ogni * 60_000L }.filter { it >= partenzaMs }.take(8).map { parte ->
                        val i = ((parte - inizio) / 60_000L / ogni).toInt()
                        if (prima) viaggio(tappa(100 + i, "Roma Termini", "Bologna Centrale", parte, parte + dura * 60_000L))
                        else viaggio(tappa(200 + i, "Bologna Centrale", "Milano Centrale", parte, parte + dura * 60_000L))
                    }
                }
            }
            val giu = MockEngine { respondError(HttpStatusCode.InternalServerError) }
            val r = RicercaSoluzioni(LeFrecce(HttpClient(giu)), ViaggiaTreno(HttpClient(giu)))
            val bologna = SostaViaggio(Stazione("S05043", "BOLOGNA CENTRALE"), 60)
            val milano = Stazione("S01700", "MILANO CENTRALE")
            assertTrue(r.cercaVia(roma, bologna, milano, inizio, null))
            // Arrivi alle 10:00, 10:20 … 12:20: un'ora dopo c'è sempre un treno entro un quarto d'ora.
            assertEquals((0 until 8).map { inizio + it * 20 * 60_000L }, r.soluzioni.map { it.soluzione.partenzaMs })
            assertTrue(r.soluzioni.all { v -> (v.soluzione.tratte[1].partenzaMs - v.soluzione.tratte[0].arrivoMs) / 60_000L in 60..74 && v.soluzione.sosta == 1 })
            assertTrue(chieste <= 10, "$chieste ricerche")
            assertNull(r.entroMs)
            r.altre(emptyList(), null)
            assertEquals((0 until 16).map { inizio + it * 20 * 60_000L }, r.soluzioni.map { it.soluzione.partenzaMs })
            // Cercando senza tappa si torna ai viaggi normali.
            r.cerca(roma, milano, inizio, listOf(viaggio(tappa(1, "Roma Termini", "Milano Centrale", inizio, inizio + 3_600_000L))), null)
            assertEquals(1, r.soluzioni.size)
            r.altre(emptyList(), null)
            assertEquals(1, r.soluzioni.size)
        }
    }

    @Test
    fun laTappaSiPuoDire() {
        fun d(frase: String) = Dettato.interpreta(frase, 2, 12)
        d("da Roma a Milano passando per Bologna domani alle 8").let {
            assertEquals(listOf("Roma", "Milano", "Bologna"), listOf(it.da, it.a, it.via))
            assertEquals(0, it.sosta)
            assertEquals(8 to 0, it.ora)
            assertEquals(1, it.giorno)
        }
        d("da Roma a Milano fermandomi tre ore a Bologna").let { assertEquals(listOf("Roma", "Milano", "Bologna", 180), listOf(it.da, it.a, it.via, it.sosta)) }
        d("con una tappa a Firenze da Roma a Milano").let { assertEquals(listOf("Roma", "Milano", "Firenze", 60), listOf(it.da, it.a, it.via, it.sosta)) }
        d("da Roma con una sosta di 2 ore a Firenze a Milano alle 9").let { assertEquals(listOf("Roma", "Milano", "Firenze", 120, 9 to 0), listOf(it.da, it.a, it.via, it.sosta, it.ora)) }
        d("da Napoli a Venezia passando da Francavilla al Mare per un'ora").let { assertEquals(listOf("Napoli", "Venezia", "Francavilla al Mare", 60), listOf(it.da, it.a, it.via, it.sosta)) }
        // In italiano «via» è una strada.
        d("da via Ostiense 100 a Milano").let { assertEquals(listOf("via Ostiense 100", "Milano", null), listOf(it.da, it.a, it.via)) }
        assertNull(d("da Roma a Milano alle 8").via)
        Testi.lingua = Lingua.EN
        d("from Rome to Milan via Bologna at 9").let { assertEquals(listOf("Rome", "Milan", "Bologna", 0, 9 to 0), listOf(it.da, it.a, it.via, it.sosta, it.ora)) }
        d("from Rome to Milan stopping for 2 hours in Bologna").let { assertEquals(listOf("Rome", "Milan", "Bologna", 120), listOf(it.da, it.a, it.via, it.sosta)) }
        d("from via Ostiense 100 to Milan").let { assertNull(it.via) }
        Testi.lingua = Lingua.DE
        d("von Rom nach Mailand über Bologna um 9 Uhr").let { assertEquals(listOf("Rom", "Mailand", "Bologna"), listOf(it.da, it.a, it.via)) }
        Testi.lingua = Lingua.FR
        d("de Rome à Milan avec une étape à Bologne").let { assertEquals(listOf("Rome", "Milan", "Bologne", 60), listOf(it.da, it.a, it.via, it.sosta)) }
    }
}
