package it.miotreno.core

import it.miotreno.core.dati.DatiUtente
import it.miotreno.core.fonti.InterpreteViaggiaTreno
import it.miotreno.core.seguito.ControlloAvvisi
import it.miotreno.core.seguito.OpzioniSegui
import it.miotreno.core.seguito.Seguito
import it.miotreno.core.seguito.TipoAvvisoSeguito
import it.miotreno.core.seguito.TipoFermataViaggio
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.seguito.TrattoSeguente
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
    fun avvisiDellOra() {
        val a = InterpreteViaggiaTreno.andamento(testo)!!
        val r = Seguito.riassunto(a, "REG 3214")
        // Roma Tuscolana è soppressa: dopo Roma Ostiense (dove sali) c'è Orte, alle 1796233200000 + 4 min.
        val treno = Seguito.daAndamento(a).copy(
            sali = "S08415", scendi = "S08400", attesoA = "S08400",
            opzioni = OpzioniSegui(arrivoA = true, anticipoArrivo = 10),
        )
        val controllo = ControlloAvvisi()
        assertTrue(controllo.controllaTutto(r, a, treno, 1796232000000).isEmpty())
        // 10 minuti prima dell'arrivo a Orte, una volta sola.
        val arrivo = controllo.controllaTutto(r, a, treno, 1796232900000)
        assertEquals(listOf(TipoAvvisoSeguito.ARRIVO), arrivo.map { it.tipo })
        assertTrue(arrivo[0].titolo.contains("Orte"))
        assertTrue(controllo.controllaTutto(r, a, treno, 1796232950000).isEmpty())
        // Sveglia 5 minuti prima di Orte (ritardo incluso).
        assertEquals(listOf(TipoAvvisoSeguito.SVEGLIA), controllo.controllaTutto(r, a, treno, 1796233200000).map { it.tipo })
        // Salito a Fiumicino: la sveglia suona già alla fermata precedente (Roma Ostiense, passata).
        val daFiumicino = treno.copy(sali = "S08410", opzioni = OpzioniSegui())
        assertEquals(listOf(TipoAvvisoSeguito.SVEGLIA), ControlloAvvisi().controllaTutto(r, a, daFiumicino, 1796230000000).map { it.tipo })
    }

    @Test
    fun partenzaUscitaECoincidenza() {
        val a = InterpreteViaggiaTreno.andamento(testo)!!
        val r = Seguito.riassunto(a, "REG 3214")
        // Sali a Roma Tuscolana (non ancora passata): parte alle 1796229500000 + 4 min.
        val partenza = 1796229500000 + 4 * 60_000
        val treno = Seguito.daAndamento(a).copy(sali = "S08409", minutiAPiedi = 15, opzioni = OpzioniSegui(sveglia = false))
        val controllo = ControlloAvvisi()
        val uscire = controllo.controllaTutto(r, a, treno, partenza - 16 * 60_000)
        assertEquals(listOf(TipoAvvisoSeguito.USCIRE), uscire.map { it.tipo })
        assertTrue(uscire[0].testo.contains("15"))
        val parte = controllo.controllaTutto(r, a, treno, partenza - 9 * 60_000)
        assertEquals(listOf(TipoAvvisoSeguito.PARTENZA), parte.map { it.tipo })
        assertTrue(parte[0].testo.contains("Roma Tuscolana"))

        // Cambio a Orte: 8 minuti previsti, il ritardo di 4 ne lascia 4.
        val conCambio = Seguito.daAndamento(a).copy(
            scendi = "S08400",
            seguenti = listOf(TrattoSeguente(2027, "REG 2027", 1796233200000 + 8 * 60_000, "S08400", null)),
            opzioni = OpzioniSegui(coincidenza = true, sveglia = false),
        )
        val c = ControlloAvvisi().controllaTutto(r, a, conCambio, 1796230000000)
        assertEquals(listOf(TipoAvvisoSeguito.COINCIDENZA), c.map { it.tipo })
        assertTrue(c[0].testo.contains("REG 2027"))
        // Finché non scendi resta il primo treno; sceso a Roma Ostiense (già passata) si passa al seguente.
        assertNull(Seguito.trenoDopo(conCambio, a))
        assertEquals(2027, Seguito.trenoDopo(conCambio.copy(scendi = "S08415"), a)?.numero)
    }

    @Test
    fun inViaggio() {
        val a = InterpreteViaggiaTreno.andamento(testo)!!
        val v = Seguito.statoViaggio(Seguito.daAndamento(a), a)
        // Roma Tuscolana è soppressa: la prossima è Orte, il capolinea.
        assertEquals("Scendi alla prossima", v.titolo)
        assertEquals(listOf(TipoFermataViaggio.PASSATA, TipoFermataViaggio.TUA), v.fermate.map { it.tipo })
        assertEquals("Orte", v.prossima)
        assertTrue(v.arrivo!!.endsWith("binario 2"))
        assertEquals("REG 3214 · +4 min · scendi alla prossima", v.notificaTitolo)
        assertTrue(v.notificaTesto.startsWith("Prossima: Orte"))
        assertTrue(v.notificaTesto.endsWith("bin. 2"))
        // Prima della partenza: «Parte alle…».
        val nonPartito = InterpreteViaggiaTreno.andamento(testo.replace("\"partenzaReale\":1796227380000,", "").replace("\"arrivoReale\":1796229240000,", ""))!!
        assertTrue(Seguito.statoViaggio(Seguito.daAndamento(nonPartito), nonPartito).titolo.startsWith("Parte alle"))
        assertEquals("Bologna C.", NomiStazioni.corto("Bologna Centrale"))
        assertEquals("Torino P. Nuova", NomiStazioni.corto("Torino Porta Nuova"))
    }

    @Test
    fun soppressoEConcluso() {
        val a = InterpreteViaggiaTreno.andamento("""{"numeroTreno":3218,"tipoTreno":"ST","fermate":[]}""")!!
        assertTrue(Seguito.riassunto(a, "REG 3218").concluso)
    }
}
