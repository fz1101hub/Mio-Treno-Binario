package it.miotreno.core

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import it.miotreno.core.abbonamento.Abbonamento
import it.miotreno.core.abbonamento.BonusAbbonamento
import it.miotreno.core.abbonamento.TipoAbbonamento
import it.miotreno.core.agenda.LettoreBiglietto
import it.miotreno.core.dati.DatiUtente
import it.miotreno.core.fonti.ErroreFonte
import it.miotreno.core.fonti.Scioperi
import it.miotreno.core.fonti.Sciopero
import it.miotreno.core.fonti.Tappa
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.funzioni.Funzione
import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.Fermata
import it.miotreno.core.modello.Stazione
import it.miotreno.core.regole.IndennizzoTreno
import it.miotreno.core.ricerca.Dettato
import it.miotreno.core.seguito.AvvisiProgrammati
import it.miotreno.core.seguito.ControlloAvvisi
import it.miotreno.core.seguito.OpzioniSegui
import it.miotreno.core.seguito.Seguito
import it.miotreno.core.seguito.TipoAvvisoSeguito
import it.miotreno.core.sincro.ArchivioInMemoria
import it.miotreno.core.sincro.Registro
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import it.miotreno.core.viaggi.Viaggio
import it.miotreno.core.vicino.ArrivoInStazione
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** I casi trovati dalla revisione indipendente del 25 dicembre 2026. */
class RevisioneTest {
    private val minuto = 60_000L

    @AfterTest
    fun inItaliano() {
        Testi.lingua = Lingua.IT
    }

    @Test
    fun laPrimaTrattaRestaQuellaDiSempre() {
        val dati = DatiUtente(Registro(ArchivioInMemoria(), "a"))
        val casa = dati.aggiungiTratta(Stazione("S08415", "ROMA OSTIENSE"), Stazione("S08217", "ROMA TIBURTINA"))
        val vacanza = dati.aggiungiTratta(Stazione("S11119", "BARI CENTRALE"), Stazione("S11465", "LECCE"))
        val terza = dati.aggiungiTratta(Stazione("S07104", "ANCONA"), Stazione("S05043", "BOLOGNA CENTRALE"))
        assertEquals(listOf(casa.id, terza.id, vacanza.id), dati.tratte().map { it.id })
        dati.mettiPerPrima(vacanza.id)
        assertEquals(vacanza.id, dati.tratte().first().id)
        dati.togliTratta(vacanza.id)
        assertEquals(2, dati.tratte().size)
        val prima = dati.tratte().first().id
        dati.aggiungiTratta(Stazione("S00001", "AAA"), Stazione("S00002", "BBB"))
        assertEquals(prima, dati.tratte().first().id)
    }

    @Test
    fun gliIndirizziRestanoSuQuestoTelefono() {
        val registro = Registro(ArchivioInMemoria(), "a")
        val dati = DatiUtente(registro)
        dati.usaLuogo(it.miotreno.core.citta.Luogo.stazione("Via Ostiense 100, Roma", 41.8655, 12.4790))
        assertEquals(1, dati.luoghiRecenti().size)
        assertFalse("Ostiense" in registro.esporta())
        assertFalse("Ostiense" in registro.esportaFile())
    }

    private fun fermata(nome: String, arriva: Long?, parte: Long?, arrivato: Long? = null, partito: Long? = null) =
        Fermata("S-$nome", nome, "F", arriva, parte, arrivato, partito, 0, null, null, false)

    private fun andamento(numero: Int, categoria: String, giornoMs: Long, vararg fermate: Fermata) = Andamento(
        numero, categoria, fermate.first().nome, fermate.last().nome, 0, soppresso = false, variato = false, arrivato = fermate.last().arrivoRealeMs != null,
        nonPartito = fermate.none { it.passata }, ultimoRilevamentoLuogo = null, ultimoRilevamentoMs = null, fermate = fermate.toList(),
        codiceOrigine = "S-X", dataPartenzaMs = giornoMs,
    )

    private fun tappa(da: String, a: String, parte: Long, arriva: Long, sigla: String, numero: Int) =
        Tappa(da, a, parte, arriva, "", "", sigla, "", numero)

    @Test
    fun fraDueTreniConLoStessoNumeroQuelloGiusto() {
        val giorno = OraRoma.aEpoch(2026, 12, 14, 0, 0)
        fun ore(h: Int, m: Int) = OraRoma.aEpoch(2026, 12, 14, h, m)
        val intercity = andamento(716, "IC", giorno, fermata("BARI CENTRALE", null, ore(7, 40)), fermata("BARLETTA", ore(8, 16), ore(8, 18)), fermata("NAPOLI CENTRALE", ore(12, 0), null))
        val suburbano = andamento(716, "S", giorno, fermata("CAMNAGO LENTATE", null, ore(7, 38)), fermata("SEVESO", ore(7, 43), ore(7, 44)), fermata("MILANO CADORNA", ore(8, 14), null))
        val mia = tappa("Bari Centrale", "Barletta", ore(7, 40), ore(8, 16), "IC", 716)
        assertFalse(ViaggiaTreno.corrisponde(suburbano, mia))
        assertEquals("IC", ViaggiaTreno.scegli(listOf(suburbano, intercity), mia)?.categoria)
        assertEquals("S", ViaggiaTreno.scegliAlle(listOf(intercity, suburbano), Stazione("S-SEVESO", "SEVESO"), "7:44")?.categoria)
        // Il treno di oggi vale per il binario di domani, ma il suo ritardo no.
        val domani = tappa("Bari Centrale", "Barletta", ore(7, 40) + 86_400_000L, ore(8, 16) + 86_400_000L, "IC", 716)
        assertTrue(ViaggiaTreno.corrisponde(intercity, domani))
        assertFalse(ViaggiaTreno.diQuestaCorsa(intercity, domani))
        assertTrue(ViaggiaTreno.diQuestaCorsa(intercity, mia))
    }

    @Test
    fun ilTrenoFermoAlBinarioSiPuoAncoraPrendere() {
        val giorno = OraRoma.aEpoch(2026, 12, 14, 0, 0)
        fun ore(h: Int, m: Int) = OraRoma.aEpoch(2026, 12, 14, h, m)
        val a = andamento(
            9544, "FR", giorno, fermata("NAPOLI CENTRALE", null, ore(8, 30), partito = ore(8, 30)),
            fermata("ROMA TERMINI", ore(9, 48), ore(10, 0), arrivato = ore(9, 48)), fermata("FIRENZE S.M.N.", ore(11, 30), null),
        )
        val t = Seguito.daAndamento(a).copy(sali = "S-ROMA TERMINI", scendi = "S-FIRENZE S.M.N.", minutiAPiedi = 5, opzioni = OpzioniSegui())
        assertFalse(Seguito.salito(a, t, ore(9, 50)))
        val controllo = ControlloAvvisi(t)
        assertEquals(setOf(TipoAvvisoSeguito.PARTENZA), controllo.controlla(a, t, ore(9, 50)).map { it.tipo }.toSet())
        assertEquals(setOf(TipoAvvisoSeguito.USCIRE), controllo.controlla(a, t, ore(9, 53)).map { it.tipo }.toSet())
        assertTrue(AvvisiProgrammati.per(a, t, ore(9, 49)).any { it.id == AvvisiProgrammati.PARTENZA })
        // Se ViaggiaTreno non segna la partenza, qualche minuto dopo l'ora vale come partito: la sveglia per scendere deve suonare.
        assertTrue(Seguito.salito(a, t, ore(10, 10)))
        assertEquals(setOf(TipoAvvisoSeguito.SVEGLIA), controllo.controlla(a, t, ore(11, 26)).map { it.tipo }.toSet())
    }

    @Test
    fun unaPaginaDiAccessoNonEUnCalendario() = runTest {
        val scioperi = Scioperi(HttpClient(MockEngine { respond("<html><body>Accedi al Wi-Fi</body></html>") }))
        assertFailsWith<ErroreFonte> { scioperi.ferroviari() }
        val vuoto = Scioperi(HttpClient(MockEngine { respond("<?xml version=\"1.0\"?><rss version=\"2.0\"><channel></channel></rss>") }))
        assertTrue(vuoto.ferroviari().isEmpty())
    }

    @Test
    fun nazionaleSoloSeLoE() {
        fun s(testo: String) = Sciopero("Sciopero", testo, null, 0L, 0L, 0L).nazionale
        assertTrue(s("Settore: ferroviario. Rilevanza: Nazionale"))
        assertFalse(s("Segreterie nazionali Filt. Rilevanza: Regionale Lombardia"))
        assertFalse(s("Aeroporto internazionale di Fiumicino"))
        assertTrue(s("Sciopero nazionale del personale"))
    }

    @Test
    fun leOttoDiSera() {
        fun d(frase: String) = Dettato.interpreta(frase, 5) // detto di venerdì
        assertEquals(20 to 0, d("da Roma a Milano domani alle 8 di sera").ora)
        assertEquals("Milano", d("da Roma a Milano domani alle 8 di sera").a)
        assertEquals(1, d("da Roma a Milano domani alle 8 di sera").giorno)
        assertEquals(20 to 0, d("stasera alle 8 da Roma a Napoli").ora)
        assertEquals(0, d("stasera alle 8 da Roma a Napoli").giorno)
        assertEquals(8 to 30, d("da Milano a Torino alle 8 e mezza").ora)
        assertEquals("Torino", d("da Milano a Torino alle 8 e mezza").a)
        assertEquals(17 to 0, d("da Bologna a Firenze alle 5 del pomeriggio").ora)
        assertEquals("Firenze", d("da Bologna a Firenze alle 5 del pomeriggio").a)
        assertEquals(3, d("da Roma a Milano lunedì alle 9").giorno)
        assertEquals("Milano", d("da Roma a Milano lunedì alle 9").a)
        assertEquals(7, d("da Roma a Milano venerdì").giorno)
        assertEquals(1 to (7 to 0), d("domattina da Orte a Roma").let { it.giorno to it.ora })
        assertEquals(20 to 0, d("from Rome to Milan at 8 pm").ora)
        assertEquals("Milan", d("from Rome to Milan at 8 pm").a)
        assertEquals("Mailand" to (8 to 0), d("von Rom nach Mailand um 8 Uhr").let { it.a to it.ora })
        assertEquals("Milan" to (20 to 0), d("de Rome à Milan à 8 heures du soir").let { it.a to it.ora })
        assertEquals("Milán" to (9 to 0), d("de Roma a Milán a las 9 de la mañana").let { it.a to it.ora })
        assertEquals(12 to 0, d("da Roma a Napoli a mezzogiorno").ora)
        assertEquals(20 to 0, d("da Roma a Napoli alle 20").ora)
    }

    @Test
    fun articoliESingolari() {
        assertEquals("Segui l'Intercity 597", Testi.riempi("Segui il {0} {1}", listOf("Intercity", "597")))
        assertEquals("L'Italo 9974 non circola", Testi.riempi("Il {0} non circola", listOf("Italo 9974")))
        assertEquals("Segui il Frecciarossa 9518", Testi.riempi("Segui il {0}", listOf("Frecciarossa 9518")))
        assertEquals("Scade tra 1 giorno", Testi.t(Chiave.ABBONAMENTO_SCADE_TRA, "1"))
        assertEquals("Scade tra 11 giorni", Testi.t(Chiave.ABBONAMENTO_SCADE_TRA, "11"))
        assertEquals("1 giorno feriale", Testi.t(Chiave.STAT_GIORNI_FERIALI, "1"))
        assertEquals("3 avvisi · 1 nomina le tue stazioni", Testi.t(Chiave.LAVORI_VOCE, "3", "1"))
        for ((lingua, atteso) in listOf(Lingua.EN to "Expires in 1 day", Lingua.FR to "Expire dans 1 jour", Lingua.ES to "Caduca en 1 día", Lingua.DE to "Läuft in 1 Tag ab", Lingua.PT to "Expira daqui a 1 dia")) {
            Testi.lingua = lingua
            assertEquals(atteso, Testi.t(Chiave.ABBONAMENTO_SCADE_TRA, "1"))
        }
    }

    @Test
    fun leDateNelleAltreLingue() {
        val ms = OraRoma.aEpoch(2026, 12, 8, 12, 0)
        fun scritta(l: Lingua): String {
            Testi.lingua = l
            return Formati.giornoEsteso(ms, conAnno = true)
        }
        assertEquals("martedì 8 dicembre 2026", scritta(Lingua.IT))
        assertEquals("martes, 8 de diciembre de 2026", scritta(Lingua.ES))
        assertEquals("Dienstag, 8. Dezember 2026", scritta(Lingua.DE))
        assertEquals("terça-feira, 8 de dezembro de 2026", scritta(Lingua.PT))
    }

    @Test
    fun abbonamenti() {
        val da = Stazione("S1", "ORTE")
        val a = Stazione("S2", "ROMA TIBURTINA")
        val inizio = OraRoma.aEpoch(2027, 1, 1, 0, 0)
        val annuale = Abbonamento.nuovo(TipoAbbonamento.ANNUALE, da, a, inizio, 30_000).copy(pagatoMs = OraRoma.aEpoch(2026, 12, 28, 10, 0))
        assertEquals(2026, annuale.annoAcquisto)
        // Un mensile da 35 euro: il 10% è sotto i 4 euro e non si paga.
        val mensile = Abbonamento.nuovo(TipoAbbonamento.MENSILE, da, a, inizio, 3_500)
        val viaggi = (1..6).map { g ->
            Viaggio("v$g", "REG ${3200 + g}", "REG", "Orte", "Roma Tiburtina", OraRoma.aEpoch(2027, 1, g + 3, 7, 0), 20, false)
        }
        val esito = BonusAbbonamento.periodo(viaggi, mensile)
        assertTrue(esito.sottoMinimo && !esito.spetta)
        assertTrue(BonusAbbonamento.periodo(viaggi, mensile.copy(prezzoCentesimi = 6_000)).spetta)
        assertEquals(IndennizzoTreno.TRENORD, IndennizzoTreno.link("S"))
        assertEquals(IndennizzoTreno.TRENITALIA, IndennizzoTreno.link("REG"))
    }

    @Test
    fun biglietto() {
        val v = LettoreBiglietto.leggi("Frecciarossa 1000 9530 del 04/12/2026\nRoma Termini 8:10 - Firenze S.M.N. 9:46", OraRoma.aEpoch(2026, 12, 1, 9, 0))
        assertEquals(9530, v?.numero)
        assertNull(LettoreBiglietto.leggi("Ci vediamo alle 1000", OraRoma.aEpoch(2026, 12, 1, 9, 0)))
    }

    @Test
    fun arrivoInStazione() {
        assertTrue(ArrivoInStazione.daControllare(10 * minuto, 0L, aperta = false))
        assertFalse(ArrivoInStazione.daControllare(10 * minuto, 0L, aperta = true))
        assertTrue(ArrivoInStazione.daControllare(15 * minuto, 0L, aperta = true))
    }

    /** Un regionale resta anche se una Freccia parte dopo e arriva prima: costa meno, o c'è l'abbonamento. */
    @Test
    fun iRegionaliRestanoAccantoAlleFrecce() {
        fun viaggio(sigla: String, numero: Int, parte: Int, arriva: Int): it.miotreno.core.fonti.Soluzione {
            val t = Tappa("Milano Centrale", "Torino Porta Nuova", parte * 60_000L, arriva * 60_000L, "", "", sigla, sigla, numero)
            return it.miotreno.core.fonti.Soluzione("casa", "là", parte * 60_000L, arriva * 60_000L, "", "", "${arriva - parte}min", listOf(t), null, "SALEABLE")
        }
        val scelti = it.miotreno.core.citta.PortaAPorta.migliori(listOf(viaggio("RV", 2010, 0, 115), viaggio("FR", 9510, 20, 80), viaggio("RV", 2012, 10, 100), viaggio("FR", 9500, 15, 95)))
        assertEquals(listOf(2012, 9510), scelti.map { it.tratte.last().numero })
    }

    @Test
    fun loStessoNumeroDiUnAltraCitta() {
        val milano = Andamento(
            716, "S", "Camnago", "Milano Cadorna", 12, soppresso = false, variato = false, arrivato = false, nonPartito = false, ultimoRilevamentoLuogo = null,
            ultimoRilevamentoMs = null,
            fermate = listOf(Fermata("S01064", "SEVESO", "F", 1L, 1L, null, null, 0, null, null, false)), codiceOrigine = "S01063", dataPartenzaMs = 1L,
        )
        assertEquals(null, ViaggiaTreno.scegliAlle(listOf(milano), Stazione("S11119", "Bari Centrale"), "7:40"))
        assertEquals(716, ViaggiaTreno.scegliAlle(listOf(milano), Stazione("S01064", "Seveso"), "9:40")?.numero)
    }

    @Test
    fun tuttiIDatiTornanoSuUnAltroTelefono() {
        val vecchio = DatiUtente(Registro(ArchivioInMemoria(), "a"))
        vecchio.impostaFunzione(Funzione.SVEGLIA, true)
        vecchio.sveglia = vecchio.sveglia.copy(ora = 5, minuto = 45)
        val file = vecchio.registro.esportaTutto(
            it.miotreno.core.viaggi.DiarioViaggi(ArchivioInMemoria()), it.miotreno.core.orari.OrariSalvati(ArchivioInMemoria()), "",
        )
        val nuovo = DatiUtente(Registro(ArchivioInMemoria(), "b"))
        nuovo.registro.unisciDaFile(file)
        assertEquals(true, nuovo.attiva(Funzione.SVEGLIA))
        assertEquals(5 to 45, nuovo.sveglia.ora to nuovo.sveglia.minuto)
        val altro = DatiUtente(Registro(ArchivioInMemoria(), "c"))
        altro.registro.unisciDaFile(vecchio.registro.esportaFile())
        assertEquals(false, altro.attiva(Funzione.SVEGLIA))
    }

    @Test
    fun gliAvvisiNominanoISantiEReggio() {
        fun nomina(testo: String, stazione: String) = it.miotreno.core.fonti.Lavori.nomina(testo, listOf(Stazione("S1", stazione)))
        assertEquals(true, nomina("Linea Ancona – San Benedetto del Tronto", "S. Benedetto del Tronto"))
        assertEquals(true, nomina("Linea Rosarno – Reggio Calabria", "Reggio di Calabria Centrale"))
        assertEquals(true, nomina("Modifiche alla Spezia Centrale", "La Spezia Centrale"))
        assertEquals(false, nomina("Lavori a Novi Ligure", "Vado Ligure"))
        assertEquals(false, nomina("Linea Genova – San Giovanni Valdarno", "Sesto San Giovanni"))
    }

    @Test
    fun casaELavoroHannoIlLoroNome() {
        val ostiense = Stazione("S08415", "ROMA OSTIENSE")
        val tiburtina = Stazione("S08217", "ROMA TIBURTINA")
        val termini = Stazione("S08409", "ROMA TERMINI")
        val dati = DatiUtente(Registro(ArchivioInMemoria(), "a"))
        dati.salvaCasaLavoro(ostiense, tiburtina)
        dati.aggiungiTratta(ostiense, termini)
        dati.aggiungiTratta(tiburtina, ostiense)
        assertEquals(listOf("Casa → Lavoro", "Ostiense → Termini", "Lavoro → Casa"), dati.tratte().map { it.nomeBreve })
        assertEquals("Lavoro → Casa", dati.tratte().first().ritorno().nomeBreve)
        assertEquals("Casa → Lavoro", dati.tratte().first().ritorno().girata().nomeBreve)
        assertEquals("Roma Ostiense → Roma Tiburtina", dati.tratte().first().nome)
        assertEquals("Casa · Roma Ostiense", dati.nomeConLuogo(ostiense))
        assertEquals("Roma Termini", dati.nomeConLuogo(termini))
        assertEquals(ostiense, dati.luogoDetto("Casa"))
        assertEquals(tiburtina, dati.luogoDetto("ufficio"))
        assertEquals(null, dati.luogoDetto("Milano"))
        assertEquals(listOf(ostiense, tiburtina), dati.stazioniPreferite())
        dati.togliTratta(dati.tratte().first().id)
        assertEquals("Roma Ostiense", dati.nomeConLuogo(ostiense))
        assertEquals(setOf("Ostiense → Termini", "Tiburtina → Ostiense"), dati.tratte().map { it.nomeBreve }.toSet())
    }

    @Test
    fun iNumeriNonSiSpezzanoAFineRiga() {
        val nb = '\u00A0'
        it.miotreno.core.testi.Testi.unisciNumeri = true
        try {
            fun r(modello: String, vararg valori: String) = it.miotreno.core.testi.Testi.riempi(modello, valori.toList())
            assertEquals("a piedi 12${nb}min · 8:12", r("a piedi {0} min · {1}", "12", "8:12"))
            assertEquals("Regionale${nb}3214 delle 8:12", r("Regionale {0} delle {1}", "3214", "8:12"))
            assertEquals("1${nb}giorno", r("{0} giorni", "1"))
            assertEquals("alle 8:12 dal binario${nb}5", r("alle {0} dal binario {1}", "8:12", "5"))
        } finally {
            it.miotreno.core.testi.Testi.unisciNumeri = false
        }
    }
}
