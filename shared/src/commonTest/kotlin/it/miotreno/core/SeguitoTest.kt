package it.miotreno.core

import it.miotreno.core.dati.DatiUtente
import it.miotreno.core.fonti.InterpreteViaggiaTreno
import it.miotreno.core.seguito.Seguito
import it.miotreno.core.sincro.ArchivioInMemoria
import it.miotreno.core.sincro.Registro
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SeguitoTest {
    private val testo = """
        {"numeroTreno":3214,"categoria":"REG","origine":"FIUMICINO AEROPORTO","destinazione":"ORTE",
         "idOrigine":"S08410","dataPartenzaTreno":1796166000000,"ritardo":4,"tipoTreno":"PG","provvedimento":0,
         "fermate":[
           {"id":"S08410","stazione":"FIUMICINO AEROPORTO","tipoFermata":"P","partenza_teorica":1796227200000,
            "partenzaReale":1796227380000,"ritardo":3,"actualFermataType":1},
           {"id":"S08415","stazione":"ROMA OSTIENSE","tipoFermata":"F","arrivo_teorico":1796229000000,
            "partenza_teorica":1796229060000,"arrivoReale":1796229240000,"ritardo":4,"actualFermataType":1},
           {"id":"S08409","stazione":"ROMA TUSCOLANA","tipoFermata":"F","partenza_teorica":1796229500000,"actualFermataType":3},
           {"id":"S08400","stazione":"ORTE","tipoFermata":"A","arrivo_teorico":1796233200000,
            "binarioProgrammatoArrivoDescrizione":"2","actualFermataType":0}
         ]}
    """.trimIndent()

    @Test
    fun riassuntoInViaggio() {
        val a = InterpreteViaggiaTreno.andamento(testo)!!
        assertEquals("S08410", a.codiceOrigine)
        val r = Seguito.riassunto(a, "REG 3214")
        assertEquals("Orte", r.prossima)
        assertEquals("18:44", r.orarioProssima)
        assertEquals("18:44", r.arrivo)
        assertEquals("2", r.binarioArrivo)
        assertEquals(1, r.fermateMancanti)
        assertFalse(r.concluso)
    }

    @Test
    fun seguireEScadere() {
        val a = InterpreteViaggiaTreno.andamento(testo)!!
        val t = Seguito.daAndamento(a)
        assertEquals("REG 3214", t.sigla)
        assertEquals(1796166000000, t.dataPartenzaMs)
        assertEquals(1796233200000 + 4 * 60_000 + Seguito.MARGINE_MS, t.fineMs)
        val dati = DatiUtente(Registro(ArchivioInMemoria(), "a") { 1L })
        dati.segui(t)
        assertEquals(3214, dati.trenoSeguito(1796230000000)?.numero)
        assertNull(dati.trenoSeguito(t.fineMs + 1))
        dati.smettiDiSeguire()
        assertNull(dati.trenoSeguito(1796230000000))
    }

    @Test
    fun avvisiUnaVoltaSola() {
        val base = it.miotreno.core.seguito.Riassunto(
            sigla = "REG 3214", destinazione = "Orte", ritardo = 2, soppresso = false, arrivato = false,
            prossima = "Roma Ostiense", orarioProssima = "17:30", arrivo = "18:42", binarioArrivo = "2",
            fermateMancanti = 5, binarioProssima = "5",
        )
        val controllo = it.miotreno.core.seguito.ControlloAvvisi()
        assertTrue(controllo.controlla(base).isEmpty()) // il primo fa da base
        assertTrue(controllo.controlla(base.copy(ritardo = 6)).isEmpty()) // +4: non basta
        assertEquals(1, controllo.controlla(base.copy(ritardo = 7)).size) // +5 rispetto alla base
        assertTrue(controllo.controlla(base.copy(ritardo = 8)).isEmpty())
        val binario = controllo.controlla(base.copy(ritardo = 8, binarioProssima = "7"))
        assertEquals(1, binario.size)
        assertTrue(binario[0].testo.contains("7"))
        assertTrue(controllo.controlla(base.copy(ritardo = 8, binarioProssima = "7")).isEmpty())
        // fermata nuova con un altro binario: non è un cambio
        assertTrue(controllo.controlla(base.copy(ritardo = 8, prossima = "Roma Tiburtina", binarioProssima = "11")).isEmpty())
        assertEquals(1, controllo.controlla(base.copy(ritardo = 8, prossima = "Roma Tiburtina", binarioProssima = "11", soppresso = true)).size)
        assertTrue(controllo.controlla(base.copy(ritardo = 8, prossima = "Roma Tiburtina", binarioProssima = "11", soppresso = true)).isEmpty())
    }

    @Test
    fun soppressoEConcluso() {
        val a = InterpreteViaggiaTreno.andamento("""{"numeroTreno":3218,"tipoTreno":"ST","fermate":[]}""")!!
        assertTrue(Seguito.riassunto(a, "REG 3218").concluso)
    }
}
