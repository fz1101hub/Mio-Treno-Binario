package it.miotreno.core

import it.miotreno.core.fonti.CodiciItalo
import it.miotreno.core.fonti.InterpreteItalo
import it.miotreno.core.fonti.Italo
import it.miotreno.core.modello.TipoTabellone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ItaloTest {
    private val adesso = 1796229000000 // mercoledì 2 dicembre 2026, 17:30 a Roma

    private fun stazione(ultimo: String) = """
        {"IsEmpty":false,"LastUpdate":"$ultimo","ListaTreniPartenza":[
          {"Numero":"9919","OraPassaggio":"17:40","DescrizioneLocalita":"Torino Porta Nuova","Binario":"11","Ritardo":"5","Informazioni":""},
          {"Numero":8155,"OraPassaggio":"18:10","DescrizioneLocalita":"Napoli Centrale","NuovoOrario":"18:22","Informazioni":null},
          {"Numero":"9999","OraPassaggio":"18:30","DescrizioneLocalita":"Venezia S. Lucia","Informazioni":"Treno soppresso"},
          {"Numero":"x","OraPassaggio":"18:40"}
        ]}
    """.trimIndent()

    @Test
    fun tabelloneFresco() {
        val righe = InterpreteItalo.tabellone(stazione("17:25"), TipoTabellone.PARTENZE, adesso)
        assertEquals(3, righe.size)
        assertEquals(1796229600000, righe[0].orarioMs)
        assertEquals("17:40", righe[0].orario)
        assertEquals(5, righe[0].ritardo)
        assertEquals("11", righe[0].binario)
        assertEquals("ITALO 9919", righe[0].sigla)
        assertEquals(Italo.ORIGINE, righe[0].codiceOrigine)
        assertEquals(12, righe[1].ritardo) // dal nuovo orario
        assertTrue(righe[2].soppresso)
        assertTrue(InterpreteItalo.tabellone(stazione("17:25"), TipoTabellone.ARRIVI, adesso).isEmpty())
    }

    @Test
    fun ritardoVecchioNonVale() {
        val righe = InterpreteItalo.tabellone(stazione("16:00"), TipoTabellone.PARTENZE, adesso)
        assertEquals(0, righe[0].ritardo)
        assertEquals(0, righe[1].ritardo)
    }

    @Test
    fun treno() {
        val testo = """
            {"IsEmpty":false,"LastUpdate":"17:28","TrainSchedule":{
              "DepartureDate":"/Date(1796220000000)/",
              "Distruption":{"RunningState":"In viaggio","DelayAmount":"6"},
              "StazionePartenza":{"LocationDescription":"Roma Termini","LocationCode":"RMT","StationNumber":"1",
                "EstimatedDepartureTime":"16:00","ActualDepartureTime":"16:02"},
              "StazioniFerme":[{"LocationDescription":"Firenze S. M. Novella","LocationCode":"SMN","StationNumber":"2",
                "EstimatedArrivalTime":"17:20","ActualArrivalTime":"17:26","ActualArrivalPlatform":"8"}],
              "StazioniNonFerme":[
                {"LocationDescription":"Bologna Centrale","LocationCode":"BC_","StationNumber":"3","EstimatedArrivalTime":"17:58"},
                {"LocationDescription":"Milano Centrale","LocationCode":"MC_","StationNumber":"4","EstimatedArrivalTime":"19:05","ActualArrivalPlatform":"14"}
              ]}}
        """.trimIndent()
        val a = InterpreteItalo.andamento(testo, 9919, adesso)!!
        assertEquals("ITALO", a.categoria)
        assertEquals(6, a.ritardo)
        assertEquals("Roma Termini", a.origineBella)
        assertEquals("Milano Centrale", a.destinazioneBella)
        assertEquals(4, a.fermate.size)
        assertTrue(a.fermate[1].passata)
        assertEquals(6, a.fermate[1].ritardo)
        assertEquals("BOLOGNA CENTRALE", a.prossimaFermata?.nome)
        assertFalse(a.arrivato)
        assertFalse(a.nonPartito)
        assertEquals("14", a.fermate[3].binario)
        assertEquals(1796166000000, a.dataPartenzaMs)
        assertEquals(Italo.ORIGINE, a.codiceOrigine)
        assertNull(InterpreteItalo.andamento("""{"IsEmpty":true}""", 1, adesso))
    }

    @Test
    fun codiciEOrari() {
        assertEquals("RMT", CodiciItalo.daViaggiaTreno("S08409"))
        assertEquals("VSG", CodiciItalo.perTabellone("S11774"))
        assertNull(CodiciItalo.daViaggiaTreno("S99999"))
        assertEquals("S08409", CodiciItalo.aViaggiaTreno("RMT"))
        assertEquals("S01700", CodiciItalo.aViaggiaTreno("MC_"))
        assertEquals("S11774", CodiciItalo.aViaggiaTreno("VSG"))
        assertEquals("S11774", CodiciItalo.aViaggiaTreno("SGM"))
        assertEquals(1796220000000, InterpreteItalo.istante("/Date(1796220000000)/", adesso))
        // "00:10" alle 23:50 di ieri sera è domani, non stamattina
        val tardi = 1796251800000 // 2 dicembre 2026, 23:50
        val dopo = InterpreteItalo.vicinoAdAdesso(InterpreteItalo.istante("00:10", tardi), tardi)!!
        assertEquals(20 * 60_000L, dopo - tardi)
    }
}
