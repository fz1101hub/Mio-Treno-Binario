package it.miotreno.core

import it.miotreno.core.fonti.InterpreteViaggiaTreno
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.modello.TipoTabellone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InterpreteTest {
    @Test
    fun stazioni() {
        val s = InterpreteViaggiaTreno.stazioni("ROMA TERMINI|S08409\nROMA OSTIENSE|S08415\n\nriga storta\nROMA TERMINI|S08409")
        assertEquals(2, s.size)
        assertEquals("S08409", s[0].codice)
        assertEquals("Roma Termini", s[0].nomeBello)
    }

    @Test
    fun nomiBelli() {
        assertEquals("Torino Porta Nuova", NomiStazioni.bello("TORINO PORTA NUOVA"))
        assertEquals("Reggio di Calabria Centrale", NomiStazioni.bello("REGGIO DI CALABRIA CENTRALE"))
        assertEquals("Bologna C.Le AV", NomiStazioni.bello("BOLOGNA C.LE AV"))
        assertEquals("Sant'Ilario D'Enza", NomiStazioni.bello("SANT'ILARIO D'ENZA"))
    }

    private val partenze = """
        [
          {"numeroTreno":3214,"categoria":"REG","categoriaDescrizione":"REG","compNumeroTreno":"REG 3214",
           "origine":"FIUMICINO AEROPORTO","codOrigine":"S08410","destinazione":"ORTE",
           "orarioPartenza":1796229600000,"compOrarioPartenza":"17:40","ritardo":3,
           "binarioProgrammatoPartenzaDescrizione":"5 ","binarioEffettivoPartenzaDescrizione":"7",
           "inStazione":false,"nonPartito":false,"provvedimento":0,"dataPartenzaTreno":1796166000000,"circolante":true},
          {"numeroTreno":"9524","categoria":"FR","compNumeroTreno":"FR 9524","destinazione":"MILANO CENTRALE",
           "orarioPartenza":1796231280000,"compOrarioPartenza":"18:08","ritardo":null,
           "binarioProgrammatoPartenzaDescrizione":"2","binarioEffettivoPartenzaDescrizione":null,
           "provvedimento":1,"codOrigine":"S08409","dataPartenzaTreno":1796166000000},
          {"numeroTreno":null},
          "rumore"
        ]
    """.trimIndent()

    @Test
    fun tabellonePartenze() {
        val righe = InterpreteViaggiaTreno.tabellone(partenze, TipoTabellone.PARTENZE)
        assertEquals(2, righe.size)
        val r = righe[0]
        assertEquals(3214, r.numero)
        assertEquals("REG 3214", r.sigla)
        assertEquals("Orte", r.luogoBello)
        assertEquals(3, r.ritardo)
        assertEquals("5", r.binarioProgrammato)
        assertEquals("7", r.binario)
        assertTrue(r.binarioCambiato)
        assertFalse(r.soppresso)
        assertEquals(1796229600000 + 3 * 60_000, r.previstoMs)
        val fr = righe[1]
        assertEquals(9524, fr.numero)
        assertEquals(0, fr.ritardo)
        assertTrue(fr.soppresso)
        assertEquals("2", fr.binario)
        assertFalse(fr.binarioCambiato)
    }

    @Test
    fun tabelloneVuotoOStorto() {
        assertTrue(InterpreteViaggiaTreno.tabellone("", TipoTabellone.ARRIVI).isEmpty())
        assertTrue(InterpreteViaggiaTreno.tabellone("<html>errore</html>", TipoTabellone.ARRIVI).isEmpty())
        assertTrue(InterpreteViaggiaTreno.tabellone("{}", TipoTabellone.ARRIVI).isEmpty())
    }

    @Test
    fun corseTrovate() {
        val c = InterpreteViaggiaTreno.corseTrovate(
            "3214 - FIUMICINO AEROPORTO - 02/12/26|3214-S08410-1796166000000\n" +
                "3214 - ROMA TERMINI - 02/12/26|3214-S08409-1796166000000\nniente",
        )
        assertEquals(2, c.size)
        assertEquals("S08410", c[0].codiceOrigine)
        assertEquals(1796166000000, c[0].dataPartenzaMs)
        assertEquals("3214 - FIUMICINO AEROPORTO - 02/12/26", c[0].descrizione)
    }

    @Test
    fun andamento() {
        val testo = """
            {"numeroTreno":3214,"categoria":"REG","origine":"FIUMICINO AEROPORTO","destinazione":"ORTE",
             "ritardo":4,"tipoTreno":"PG","provvedimento":0,"arrivato":false,"nonPartito":false,
             "stazioneUltimoRilevamento":"ROMA OSTIENSE","oraUltimoRilevamento":1796229300000,
             "fermate":[
               {"id":"S08410","stazione":"FIUMICINO AEROPORTO","tipoFermata":"P","programmata":1796227200000,
                "partenza_teorica":1796227200000,"partenzaReale":1796227380000,"ritardo":3,
                "binarioProgrammatoPartenzaDescrizione":"1","actualFermataType":1},
               {"id":"S08415","stazione":"ROMA OSTIENSE","tipoFermata":"F","arrivo_teorico":1796229000000,
                "partenza_teorica":1796229060000,"arrivoReale":1796229240000,"partenzaReale":null,"ritardo":4,
                "binarioProgrammatoArrivoDescrizione":"5","binarioEffettivoArrivoDescrizione":"7","actualFermataType":1},
               {"id":"S08409","stazione":"ROMA TUSCOLANA","tipoFermata":"F","partenza_teorica":1796229500000,
                "ritardo":0,"actualFermataType":3},
               {"id":"S08400","stazione":"ORTE","tipoFermata":"A","arrivo_teorico":1796233200000,"ritardo":0,"actualFermataType":0}
             ]}
        """.trimIndent()
        val a = InterpreteViaggiaTreno.andamento(testo)!!
        assertEquals(3214, a.numero)
        assertEquals(4, a.ritardo)
        assertFalse(a.soppresso)
        assertEquals("Fiumicino Aeroporto", a.origineBella)
        assertEquals(4, a.fermate.size)
        assertTrue(a.fermate[0].passata)
        assertEquals("7", a.fermate[1].binario)
        assertTrue(a.fermate[2].soppressa)
        assertEquals("ORTE", a.prossimaFermata?.nome)
        assertEquals(1796233200000, a.fermate[3].orarioProgrammatoMs)
        assertNull(InterpreteViaggiaTreno.andamento("null"))
    }

    @Test
    fun andamentoSoppresso() {
        val a = InterpreteViaggiaTreno.andamento("""{"numeroTreno":3218,"tipoTreno":"ST","fermate":[]}""")!!
        assertTrue(a.soppresso)
    }

    @Test
    fun elencoStazioniConCoordinate() {
        val json = """[{"codReg":5,"codStazione":"S08409","lat":41.900636,"lon":12.501139,"localita":{"nomeLungo":"ROMA TERMINI","nomeBreve":"Roma Termini","id":"S08409"},"nomeCitta":"Roma"},
            {"codReg":5,"codStazione":"S08415","lat":0,"lon":0,"localita":{"nomeLungo":"SENZA POSIZIONE"}},
            {"codReg":5,"codStazione":"S08217","lat":41.872,"lon":12.484,"localita":{"nomeLungo":"ROMA OSTIENSE"}}]"""
        val elenco = InterpreteViaggiaTreno.elencoStazioni(json)
        assertEquals(listOf("S08409", "S08217"), elenco.map { it.first.codice })
        assertEquals("ROMA TERMINI", elenco.first().first.nome)
        assertEquals(41.900636, elenco.first().second.lat)
    }
}
