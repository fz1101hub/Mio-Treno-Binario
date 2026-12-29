package it.miotreno.core

import it.miotreno.core.dati.DatiUtente
import it.miotreno.core.fonti.InterpreteViaggiaTreno
import it.miotreno.core.seguito.ControlloAvvisi
import it.miotreno.core.seguito.OpzioniSegui
import it.miotreno.core.seguito.Seguito
import it.miotreno.core.seguito.TipoAvvisoSeguito
import it.miotreno.core.seguito.TipoFermataViaggio
import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.Fermata
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.seguito.TrattoSeguente
import it.miotreno.core.sincro.ArchivioInMemoria
import it.miotreno.core.sincro.Registro
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import it.miotreno.core.tempo.OraRoma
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
        // Arrivato: per un'ora «In viaggio» lo mostra ancora, poi no; «Fatto» lo toglie subito.
        val ora = 1796233440000L
        dati.viaggioFinito(t, ora)
        assertNull(dati.trenoSeguito(ora))
        assertEquals(t, dati.appenaFinito(ora + 59 * 60_000L))
        assertNull(dati.appenaFinito(ora + 61 * 60_000L))
        dati.smettiDiSeguire()
        assertNull(dati.appenaFinito(ora + 60_000L))
        assertNull(dati.trenoSeguito(1796230000000))
    }

    /** Fermata del treno di prova: minuto di partenza dalle 17:00, se è passata, binario previsto ed effettivo. */
    private fun fermata(nome: String, minuto: Int, passata: Boolean = false, previsto: String? = null, effettivo: String? = null, soppressa: Boolean = false): Fermata {
        val ms = BASE + minuto * 60_000L
        return Fermata("S-$nome", nome, "F", ms, ms, if (passata) ms else null, if (passata) ms else null, 0, previsto, effettivo, soppressa)
    }

    private fun treno(ritardo: Int, vararg fermate: Fermata) = Andamento(
        3214, "REG", fermate.first().nome, fermate.last().nome, ritardo, soppresso = false, variato = false, arrivato = false,
        nonPartito = fermate.none { it.passata }, ultimoRilevamentoLuogo = null, ultimoRilevamentoMs = null, fermate = fermate.toList(),
        codiceOrigine = "S-A", dataPartenzaMs = BASE,
    )

    private val soloCambiamenti = OpzioniSegui(primaDellaPartenza = false, uscire = false, sveglia = false)

    @Test
    fun laCoincidenzaContaAncheIlRitardoDelTrenoDopo() {
        val f = arrayOf(fermata("A", 0), fermata("B", 30))
        val dopo = it.miotreno.core.seguito.TrattoSeguente(2027, "REG 2027", BASE + 38 * 60_000L, "S-B", null)
        val t = Seguito.daAndamento(treno(0, *f)).copy(opzioni = soloCambiamenti.copy(ritardo = false, coincidenza = true), seguenti = listOf(dopo))
        val c = ControlloAvvisi(t)
        assertEquals(0, c.controlla(treno(0, *f), t, BASE - 60_000L).size) // otto minuti, come previsto
        assertEquals(0, c.controlla(treno(6, *f), t, BASE - 60_000L, 10).size) // il secondo ritarda di più: si prende
        assertEquals(1, c.controlla(treno(6, *f), t, BASE - 60_000L, 0).size)
        assertEquals(0, c.controlla(treno(6, *f), t, BASE - 60_000L, 0).size)
    }

    @Test
    fun chiVuoleVentiMinutiLoSaPrimaSeIlCambioSiAccorcia() {
        val f = arrayOf(fermata("A", 0), fermata("B", 30))
        fun quanti(cambio: Int, dopoMinuti: Int, ritardo: Int): Int {
            it.miotreno.core.citta.PortaAPorta.preferenze = { it.miotreno.core.preferenze.PreferenzeViaggio(cambio = cambio) }
            try {
                val dopo = it.miotreno.core.seguito.TrattoSeguente(2027, "REG 2027", BASE + (30 + dopoMinuti) * 60_000L, "S-B", null)
                val t = Seguito.daAndamento(treno(0, *f)).copy(opzioni = soloCambiamenti.copy(ritardo = false, coincidenza = true), seguenti = listOf(dopo))
                return ControlloAvvisi(t).controlla(treno(ritardo, *f), t, BASE - 60_000L, 0).size
            } finally {
                it.miotreno.core.citta.PortaAPorta.preferenze = null
            }
        }
        assertEquals(0, quanti(10, 30, 15))
        assertEquals(1, quanti(20, 30, 15))
        // Dodici minuti nell'orario: si sapeva già, senza ritardo non si dice niente.
        assertEquals(0, quanti(20, 12, 0))
        assertEquals(1, quanti(20, 12, 2))
    }

    @Test
    fun ilRitardoAvvisaDaCinqueMinutiEPoiOgniCinque() {
        val f = arrayOf(fermata("A", 0), fermata("B", 30), fermata("C", 60))
        val t = Seguito.daAndamento(treno(3, *f)).copy(opzioni = soloCambiamenti)
        val c = ControlloAvvisi(t)
        fun quanti(ritardo: Int) = c.controlla(treno(ritardo, *f), t, BASE - 3_600_000L).size
        assertEquals(0, quanti(3)) // il primo fa da base
        assertEquals(0, quanti(4))
        assertEquals(1, quanti(5))
        assertEquals(0, quanti(9))
        assertEquals(0, quanti(8)) // un minuto in meno e poi in più non è un avviso nuovo
        assertEquals(0, quanti(9))
        assertEquals(1, quanti(10))
        assertEquals(0, quanti(2)) // ha recuperato: si riparte
        assertEquals(1, quanti(6))
    }

    @Test
    fun ilBinarioSiGuardaDoveSaliEPoiDoveScendi() {
        val t = Seguito.daAndamento(treno(0, fermata("A", 0), fermata("B", 30), fermata("C", 60), fermata("D", 90)))
            .copy(sali = "S-C", scendi = "S-D", opzioni = soloCambiamenti)
        val c = ControlloAvvisi(t)
        fun avvisi(a: Boolean, b: String?, binC: String?, passataC: Boolean = false, binD: String? = null) = c.controlla(
            treno(0, fermata("A", 0, a), fermata("B", 30, previsto = "1", effettivo = b), fermata("C", 60, passataC, "3", binC), fermata("D", 90, previsto = "2", effettivo = binD)),
            t, BASE - 3_600_000L,
        )
        assertTrue(avvisi(false, null, null).isEmpty())
        // Cambia a B, dove non sali: non interessa.
        assertTrue(avvisi(false, "9", null).isEmpty())
        // Cambia dove sali, quando il treno è ancora lontano.
        val cambio = avvisi(true, "9", "5")
        assertEquals(listOf(TipoAvvisoSeguito.BINARIO), cambio.map { it.tipo })
        assertTrue(cambio[0].testo.contains("5") && cambio[0].testo.contains("3"))
        // A bordo si guarda dove scendi: la prima volta è solo la base.
        assertTrue(avvisi(true, "9", "5", passataC = true).isEmpty())
        assertEquals(1, avvisi(true, "9", "5", passataC = true, binD = "7").size)
    }

    @Test
    fun quandoEsceIlBinarioSiDiceUnaVoltaSola() {
        val t = Seguito.daAndamento(treno(0, fermata("A", 0), fermata("B", 30))).copy(sali = "S-A", scendi = "S-B", opzioni = soloCambiamenti)
        val c = ControlloAvvisi(t)
        fun avvisi(previsto: String?, effettivo: String?, passata: Boolean = false) =
            c.controlla(treno(0, fermata("A", 0, passata, previsto, effettivo), fermata("B", 30)), t, BASE - 600_000L)
        assertTrue(avvisi(null, null).isEmpty())
        val esce = avvisi(null, "8")
        assertEquals(listOf(TipoAvvisoSeguito.BINARIO), esce.map { it.tipo })
        assertTrue(esce[0].titolo.endsWith("· binario 8"), esce[0].titolo)
        assertEquals("Da A il tuo treno parte dal binario 8", esce[0].testo)
        assertTrue(avvisi(null, "8").isEmpty())
        // Una lettura senza binario non lo fa uscire due volte.
        assertTrue(avvisi(null, null).isEmpty())
        assertTrue(avvisi(null, "8").isEmpty())
        val cambia = avvisi(null, "9")
        assertTrue(cambia.single().testo.contains("9") && cambia.single().testo.contains("8"))
        // Da un treno che aveva già il binario non arriva niente: lo si vede nella schermata.
        val gia = ControlloAvvisi(t)
        assertTrue(gia.controlla(treno(0, fermata("A", 0, false, "3", null), fermata("B", 30)), t, BASE - 600_000L).isEmpty())
        assertTrue(gia.controlla(treno(0, fermata("A", 0, false, "3", "3"), fermata("B", 30)), t, BASE - 600_000L).isEmpty())
    }

    @Test
    fun unBinarioChePrimaMancavaNonEUnCambio() {
        val t = Seguito.daAndamento(treno(0, fermata("A", 0), fermata("B", 30))).copy(sali = "S-A", scendi = "S-B", opzioni = soloCambiamenti)
        val c = ControlloAvvisi(t)
        fun avvisi(passata: Boolean, a: String?, b: String?) =
            c.controlla(treno(0, fermata("A", 0, passata, effettivo = a), fermata("B", 30, effettivo = b)), t, BASE - 60_000L)
        assertTrue(avvisi(false, "3", null).isEmpty())
        assertTrue(avvisi(true, "3", null).isEmpty())
        assertTrue(avvisi(true, "3", "1").isEmpty())
        assertTrue(avvisi(true, "3", null).isEmpty())
        assertEquals(1, avvisi(true, "3", "2").size)
    }

    @Test
    fun laFermataSaltataSiDiceSubito() {
        val a = treno(0, fermata("A", 0, true), fermata("B", 30), fermata("C", 60, soppressa = true), fermata("D", 90, soppressa = true))
        val t = Seguito.daAndamento(a).copy(sali = "S-A", scendi = "S-D")
        val c = ControlloAvvisi(t)
        val avvisi = c.controlla(a, t, BASE + 60_000L)
        assertEquals(listOf(TipoAvvisoSeguito.FERMATA), avvisi.map { it.tipo })
        assertTrue(avvisi[0].titolo.endsWith("D"))
        assertTrue(c.controlla(a, t, BASE + 120_000L).isEmpty())
        // La sveglia suona per B, l'ultima dove il treno ferma davvero.
        val sveglia = c.controlla(a, t, BASE + 26 * 60_000L)
        assertEquals(listOf(TipoAvvisoSeguito.SVEGLIA), sveglia.map { it.tipo })
        assertTrue(sveglia[0].titolo.contains("B"))
        assertEquals("B", Seguito.statoViaggio(t, a).scendi)
    }

    @Test
    fun laMemoriaSopravviveAllaRipartenza() {
        val f = arrayOf(fermata("A", 0, previsto = "1"), fermata("B", 30))
        val t = Seguito.daAndamento(treno(0, *f)).copy(opzioni = OpzioniSegui(sveglia = false))
        val c = ControlloAvvisi(t)
        assertEquals(listOf(TipoAvvisoSeguito.PARTENZA), c.controlla(treno(0, *f), t, BASE - 5 * 60_000L).map { it.tipo })
        val ripreso = ControlloAvvisi.da(c.salva(), t)
        // Non risuona quello già dato, e il cambio di binario avvenuto intanto si dice.
        val dopo = ripreso.controlla(treno(0, fermata("A", 0, previsto = "1", effettivo = "4"), fermata("B", 30)), t, BASE - 4 * 60_000L)
        assertEquals(listOf(TipoAvvisoSeguito.BINARIO), dopo.map { it.tipo })
        // Un altro treno riparte da zero, come un testo rovinato.
        assertFalse(ControlloAvvisi.da(c.salva(), t.copy(numero = 1)).diTreno(t))
        assertTrue(ControlloAvvisi.da("{rotto", t).diTreno(t))
    }

    @Test
    fun scesoOFinito() {
        val aBordo = treno(0, fermata("A", 0, true), fermata("B", 30), fermata("C", 60))
        val sceso = treno(20, fermata("A", 0, true), fermata("B", 30, true), fermata("C", 60))
        val t = Seguito.daAndamento(aBordo).copy(sali = "S-A", scendi = "S-B")
        assertFalse(Seguito.finito(t, aBordo, BASE + 60_000L))
        assertTrue(Seguito.finito(t, sceso, BASE + 31 * 60_000L))
        // Del ritardo che cresce dopo che sei sceso non si avvisa.
        val c = ControlloAvvisi(t)
        c.controlla(aBordo, t, BASE + 60_000L)
        assertTrue(c.controlla(sceso, t, BASE + 31 * 60_000L).isEmpty())
        // Con un altro treno da prendere si va avanti.
        val conCambio = t.copy(seguenti = listOf(TrattoSeguente(7, "REG 7", BASE + 40 * 60_000L, "S-B", null)))
        assertFalse(Seguito.finito(conCambio, sceso, BASE + 31 * 60_000L))
        // Il primo treno è al capolinea e il secondo ancora non si trova (rete assente): si aspetta, ma non per sempre.
        val alCapolinea = treno(0, fermata("A", 0, true), fermata("B", 30, true))
        assertFalse(Seguito.finito(conCambio, alCapolinea, BASE + 45 * 60_000L))
        assertTrue(Seguito.finito(conCambio, alCapolinea, BASE + 71 * 60_000L))
        assertEquals(7, Seguito.trenoDopo(conCambio, sceso)?.numero)
        // ViaggiaTreno non ha segnato B, ma il treno è a C: B è superata.
        assertTrue(Seguito.sceso(treno(0, fermata("A", 0, true), fermata("B", 30), fermata("C", 60, true), fermata("D", 90)), t))
    }

    @Test
    fun conMoltoRitardoSiSegueAncora() {
        val f = arrayOf(fermata("A", 0, true), fermata("B", 60))
        val t = Seguito.daAndamento(treno(5, *f))
        assertNull(Seguito.prolunga(t, treno(10, *f)))
        val piu = Seguito.prolunga(t, treno(125, *f))!!
        assertEquals(BASE + (60 + 125) * 60_000L + Seguito.MARGINE_MS, piu.fineMs)
    }

    @Test
    fun avvisiDellOra() {
        val a = InterpreteViaggiaTreno.andamento(testo)!!
        // Roma Tuscolana è soppressa: dopo Roma Ostiense (dove sali) c'è Orte, alle 1796233200000 + 4 min.
        val treno = Seguito.daAndamento(a).copy(
            sali = "S08415", scendi = "S08400", attesoA = "S08400",
            opzioni = OpzioniSegui(arrivoA = true, anticipoArrivo = 10),
        )
        val controllo = ControlloAvvisi(treno)
        assertTrue(controllo.controlla(a, treno, 1796232000000).isEmpty())
        // 10 minuti prima dell'arrivo a Orte, una volta sola.
        val arrivo = controllo.controlla(a, treno, 1796232900000)
        assertEquals(listOf(TipoAvvisoSeguito.ARRIVO), arrivo.map { it.tipo })
        assertTrue(arrivo[0].titolo.contains("Orte"))
        assertTrue(controllo.controlla(a, treno, 1796232950000).isEmpty())
        // Sveglia 5 minuti prima di Orte (ritardo incluso).
        val sveglia = controllo.controlla(a, treno, 1796233200000)
        assertEquals(listOf(TipoAvvisoSeguito.SVEGLIA), sveglia.map { it.tipo })
        assertTrue(sveglia[0].titolo.contains("4 minuti"))
        // Salito a Fiumicino, il treno ha lasciato la fermata prima di Orte: suona solo se manca poco.
        val daFiumicino = treno.copy(sali = "S08410", opzioni = OpzioniSegui())
        assertTrue(ControlloAvvisi(daFiumicino).controlla(a, daFiumicino, 1796230000000).isEmpty())
        val presto = ControlloAvvisi(daFiumicino).controlla(a, daFiumicino, 1796233440000 - 10 * 60_000L)
        assertEquals(listOf(TipoAvvisoSeguito.SVEGLIA), presto.map { it.tipo })
        assertTrue(presto[0].titolo.contains("10 minuti"))
    }

    @Test
    fun partenzaUscitaECoincidenza() {
        val a = InterpreteViaggiaTreno.andamento(testo.replace("\"actualFermataType\":3", "\"actualFermataType\":0"))!!
        // Sali a Roma Tuscolana (non ancora passata): parte alle 1796229500000 + 4 min.
        val partenza = 1796229500000 + 4 * 60_000
        val treno = Seguito.daAndamento(a).copy(sali = "S08409", minutiAPiedi = 15, opzioni = OpzioniSegui(sveglia = false))
        val controllo = ControlloAvvisi(treno)
        val uscire = controllo.controlla(a, treno, partenza - 16 * 60_000)
        assertEquals(listOf(TipoAvvisoSeguito.USCIRE), uscire.map { it.tipo })
        assertTrue(uscire[0].testo.contains("15"))
        val parte = controllo.controlla(a, treno, partenza - 9 * 60_000)
        assertEquals(listOf(TipoAvvisoSeguito.PARTENZA), parte.map { it.tipo })
        assertTrue(parte[0].testo.contains("Roma Tuscolana"))

        // Cambio a Orte: 8 minuti previsti, il ritardo di 4 ne lascia 4.
        val conCambio = Seguito.daAndamento(a).copy(
            scendi = "S08400",
            seguenti = listOf(TrattoSeguente(2027, "REG 2027", 1796233200000 + 8 * 60_000, "S08400", null)),
            opzioni = OpzioniSegui(coincidenza = true, sveglia = false),
        )
        val c = ControlloAvvisi(conCambio).controlla(a, conCambio, 1796230000000)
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
        assertTrue(Seguito.finito(Seguito.daAndamento(a), a, BASE))
    }

    private companion object {
        /** Martedì 1 dicembre 2026, 17:00. */
        const val BASE = 1_796_140_800_000L
    }

    @Test
    fun ilMessaggioPerChiTiAspetta() {
        Testi.lingua = Lingua.IT
        val f = arrayOf(fermata("A", 0, passata = true), fermata("B", 30), fermata("C", 60))
        val t = Seguito.daAndamento(treno(0, *f)).copy(scendi = "S-B")
        // In orario non c'è niente da dire; con dodici minuti si dice quando arrivi dove scendi, non al capolinea.
        assertNull(Seguito.messaggio(t, treno(4, *f)))
        val m = Seguito.messaggio(t, treno(12, *f))!!
        assertTrue("REG 3214" in m && "12 min" in m && OraRoma.oraMinuti(BASE + 42 * 60_000L) in m, m)
        // Già sceso: non serve più.
        assertNull(Seguito.messaggio(t, treno(12, fermata("A", 0, true), fermata("B", 30, true), fermata("C", 60))))
        assertTrue("soppresso" in Seguito.messaggio(t, treno(0, *f).copy(soppresso = true))!!)
    }
}
