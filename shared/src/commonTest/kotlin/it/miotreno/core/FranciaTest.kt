package it.miotreno.core

import it.miotreno.core.fonti.Francia
import it.miotreno.core.fonti.InterpreteFrancia
import it.miotreno.core.fonti.RigaMonitor
import it.miotreno.core.modello.Stazione
import it.miotreno.core.orario.Orario
import it.miotreno.core.orario.Pianificatore
import it.miotreno.core.orario.TreniFrancia
import it.miotreno.core.schermate.Polso
import it.miotreno.core.schermate.SchedaFrancia
import it.miotreno.core.seguito.Seguito
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.CalcoloSalvato
import it.miotreno.core.tratte.ProssimiTreni
import it.miotreno.core.tratte.ProssimoTreno
import it.miotreno.core.tratte.Tratta
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** I messaggi GTFS-Realtime scritti a mano, come li manda transport.data.gouv.fr. */
internal class Messaggio {
    private val b = ArrayList<Byte>()

    private fun varint(x: Long) {
        var r = x
        while (true) {
            val c = (r and 0x7F).toInt()
            r = r ushr 7
            if (r == 0L) { b.add(c.toByte()); return }
            b.add((c or 0x80).toByte())
        }
    }

    fun intero(campo: Int, x: Long) = apply { varint((campo shl 3).toLong()); varint(x) }
    fun byte(campo: Int, x: ByteArray) = apply { varint((campo shl 3 or 2).toLong()); varint(x.size.toLong()); x.forEach { b.add(it) } }
    fun testo(campo: Int, x: String) = byte(campo, x.encodeToByteArray())
    fun dentro(campo: Int, m: Messaggio.() -> Unit) = byte(campo, Messaggio().apply(m).tutto())
    fun tutto(): ByteArray = b.toByteArray()
}

class FranciaTest {
    @AfterTest
    fun pulisci() {
        ProssimiTreni.calcolo = null
    }

    private val giorno = OraRoma.giorniDaData(2026, 12, 9).toInt()

    private fun ms(ora: Int, minuto: Int, giornoMese: Int = 9) = OraRoma.aEpoch(2026, 12, giornoMese, ora, minuto)

    private val nodi = listOf(
        "S01700" to "Milano Centrale", "S00035" to "Torino Porta Susa", "S00201" to "Modane", "NC001074" to "Paris Gare de Lyon",
        "S04501" to "Ventimiglia", "NC000551" to "Monaco Monte Carlo", "NC000556" to "Nice Ville", "fr:87757724" to "Grasse", "S00700" to "Nizza Monferrato",
    )

    /** Un orario con un Frecciarossa e un TER per verso, tutti i giorni. */
    private val orario: Orario by lazy {
        val stringhe = ArrayList<String>()
        fun s(x: String): Int = stringhe.indexOf(x).takeIf { it >= 0 } ?: stringhe.size.also { stringhe += x }
        class C(val sigla: String, val numero: Int, val pack: Int, val fermate: List<Pair<Int, Int>>)
        val corse = listOf(
            C("FR", 9292, 0, listOf(0 to 16 * 60 + 25, 1 to 17 * 60 + 20, 2 to 18 * 60 + 50, 3 to 23 * 60 + 33)),
            C("FR", 9287, 0, listOf(3 to 15 * 60 + 26, 2 to 20 * 60, 1 to 21 * 60 + 20, 0 to 22 * 60 + 11)),
            C("TER", 86014, 1, listOf(4 to 17 * 60 + 41, 5 to 18 * 60 + 7, 6 to 18 * 60 + 31, 7 to 19 * 60 + 26)),
            C("TER", 86031, 1, listOf(7 to 6 * 60, 6 to 7 * 60, 5 to 7 * 60 + 25, 4 to 7 * 60 + 51)),
            // Un treno italiano che non c'entra.
            C("REG", 3001, 0, listOf(0 to 600, 1 to 700)),
        )
        nodi.forEach { s(it.first); s(it.second) }
        corse.forEach { s(it.sigla) }
        listOf("trenitalia", "sncf", "").forEach { s(it) }
        val b = ArrayList<Byte>()
        fun u8(x: Int) { b.add(x.toByte()) }
        fun u16(x: Int) { u8(x and 0xFF); u8(x shr 8 and 0xFF) }
        fun i32(x: Int) { u16(x and 0xFFFF); u16(x ushr 16 and 0xFFFF) }
        "MTO2".forEach { u8(it.code) }
        i32(giorno - 1); u16(8)
        i32(stringhe.size)
        stringhe.forEach { x -> val e = x.encodeToByteArray(); u16(e.size); e.forEach { b.add(it) } }
        u16(2)
        for (p in listOf("trenitalia", "sncf")) { i32(s(p)); i32(s(p)); i32(s("")); i32(giorno + 6); u8(0) }
        i32(nodi.size)
        for ((codice, nome) in nodi) { i32(s(codice)); i32(s(nome)); i32(44_000_000); i32(7_500_000); u8(5) }
        i32(1); u16(1); u8(0xFF)
        i32(corse.size)
        var prima = 0
        for (c in corse) { i32(0); u8(c.pack); u8(0); i32(c.numero); i32(s(c.sigla)); i32(s("")); i32(prima); u16(c.fermate.size); prima += c.fermate.size }
        val fermate = corse.flatMap { it.fermate }
        i32(fermate.size)
        fermate.forEach { u16(it.first) }
        fermate.forEach { u16(it.second) }
        fermate.forEach { u16(it.second) }
        fermate.forEach { _ -> u8(0) }
        i32(0)
        Orario.leggi(b.toByteArray())!!
    }

    private val ter get() = Francia.corsaDiOggi(orario, 86014, ms(17, 0))!!

    /** Il TER 86014 con [ritardo] secondi da Monaco in poi; [data] del viaggio. */
    private fun flusso(ritardo: Long, data: String = "20261209") = Messaggio()
        .dentro(1) { testo(1, "1.0") }
        .dentro(2) {
            testo(1, "a")
            dentro(3) {
                dentro(1) { testo(1, "OCESA86014F5111_F:TER:FR"); testo(2, "17:41:00"); testo(3, data) }
                dentro(2) { dentro(3) { intero(1, 0); intero(2, ms(17, 41) / 1000) }; testo(4, "StopPoint:OCETrain TER-87756403") }
                dentro(2) { dentro(2) { intero(1, ritardo); intero(2, ms(18, 7) / 1000 + ritardo) }; dentro(3) { intero(1, ritardo); intero(2, ms(18, 7) / 1000 + ritardo) } }
                dentro(2) { dentro(2) { intero(1, ritardo); intero(2, ms(18, 31) / 1000 + ritardo) }; intero(5, 1) }
                dentro(2) { dentro(2) { intero(1, ritardo); intero(2, ms(19, 26) / 1000 + ritardo) } }
            }
        }.tutto()

    @Test
    fun iRitardiDiSncfSulTrenoDellOrario() {
        val f = InterpreteFrancia.flusso(flusso(420))
        assertEquals(1, f.corse)
        val a = InterpreteFrancia.andamento(ter, f.corsa(ter), null, ms(17, 50))
        assertEquals(listOf(0, 7, 7, 7), a.fermate.map { it.ritardo })
        assertEquals(7, a.ritardo)
        assertTrue(!a.nonPartito && !a.arrivato && a.variato)
        assertEquals("Ventimiglia", a.ultimoRilevamentoLuogo)
        assertEquals("Monaco Monte Carlo", a.prossimaFermata?.nome)
        assertTrue(a.fermate[2].soppressa)
        assertEquals(Francia.ORIGINE, a.codiceOrigine)
        // Alle 19:40 è arrivato, sette minuti dopo.
        val dopo = InterpreteFrancia.andamento(ter, f.corsa(ter), null, ms(19, 40))
        assertTrue(dopo.arrivato)
        assertEquals(ms(19, 33), dopo.fermate.last().arrivoRealeMs)
        // Un anticipo non è un ritardo; e il treno di domani non è questo.
        assertEquals(0, InterpreteFrancia.andamento(ter, InterpreteFrancia.flusso(flusso(-60)).corsa(ter), null, ms(17, 50)).ritardo)
        assertNull(f.corsa(Francia.corsaDiOggi(orario, 86014, ms(17, 0, 10))!!))
        assertFails { InterpreteFrancia.flusso(flusso(420).dropLast(3).toByteArray()) }
    }

    @Test
    fun ilBinarioDaVentimigliaVieneDalMonitor() {
        val riga = RigaMonitor("SNCF", "TER", 86014, "GRASSE", "17:41", 10, "2", false, false, null)
        val a = InterpreteFrancia.andamento(ter, null, 0 to riga, ms(17, 30))
        assertEquals("2", a.fermate.first().binario)
        assertEquals(10, a.ritardo)
        assertTrue(a.nonPartito)
    }

    /** Com'era davvero il 24 dicembre 2026: per RFI l'86078 è l'87078. */
    @Test
    fun ilNumeroDiRfiPuoEssereUnAltro() {
        fun riga(impresa: String, numero: Int, orario: String) = RigaMonitor(impresa, "REG", numero, "CANNES", orario, null, "3", false, false, null)
        val ventimiglia = ter.fermate.first()
        assertEquals(87014, InterpreteFrancia.nelMonitor(listOf(riga("TRENITALIA", 12299, "17:41"), riga("SNCF", 87014, "17:41")), ter, ventimiglia)?.numero)
        assertEquals(86014, InterpreteFrancia.nelMonitor(listOf(riga("SNCF", 87014, "17:41"), riga("SNCF", 86014, "17:41")), ter, ventimiglia)?.numero)
        assertNull(InterpreteFrancia.nelMonitor(listOf(riga("SNCF", 87016, "18:11")), ter, ventimiglia))
    }

    /** I widget dell'iPhone e gli orologi non hanno l'orario: bastano la salita e la discesa del viaggio. */
    @Test
    fun ilRitardoSenzaLOrarioIntero() {
        val tappa = orario.diretti("S04501", "NC000551", ms(17, 0), ms(18, 0)).single().tratte.single()
        val corsa = Francia.corsaDi(tappa, 86014)
        val viva = InterpreteFrancia.flusso(flusso(420, "20261208")).corsa(corsa)
        // Prima della partenza si sa già che è in orario; poi conta il ritardo a Monaco.
        val prima = InterpreteFrancia.andamento(corsa, viva, null, ms(17, 30))
        assertTrue(prima.nonPartito && prima.ritardoNoto)
        assertEquals(0, prima.ritardo)
        val dopo = InterpreteFrancia.andamento(corsa, viva, null, ms(17, 50))
        assertEquals(listOf("Ventimiglia", "Monaco Monte Carlo"), dopo.fermate.map { it.nome })
        assertEquals(7, dopo.ritardo)
        assertTrue(!InterpreteFrancia.andamento(corsa, null, null, ms(17, 30)).ritardoNoto)
    }

    /** Quello che l'app lascia a widget e orologi: gli stessi viaggi, in poco spazio, e la corsa del treno seguito. */
    @Test
    fun iViaggiDaPortareVia() {
        val monaco = Tratta("m", Stazione("S04501", "Ventimiglia"), Stazione("NC000551", "Monaco Monte Carlo"))
        val torino = Tratta("t", Stazione("S01700", "Milano Centrale"), Stazione("S00035", "Torino Porta Susa"))
        val seguito = Seguito.daAndamento(InterpreteFrancia.andamento(ter, null, null, ms(17, 0)))
        val testo = CalcoloSalvato.prepara(orario, Pianificatore(orario), listOf(monaco, torino), seguito, ms(17, 0))
        val salvato = CalcoloSalvato(testo)
        for ((da, a) in listOf("S04501" to "NC000551", "NC000551" to "S04501", "S01700" to "S00035", "S00035" to "S01700")) {
            val diretti = orario.diretti(da, a, ms(17, 0), ms(17, 0, 12))
            assertTrue(diretti.isNotEmpty(), "$da $a")
            assertEquals(diretti, salvato.soluzioni(da, a, ms(17, 0)))
        }
        assertEquals(listOf(ms(17, 41, 10)), salvato.soluzioni("S04501", "NC000551", ms(18, 0)).map { it.partenzaMs }.take(1))
        assertEquals(ter, salvato.corsa(86014, ms(17, 50)))
        assertNull(salvato.corsa(86031, ms(17, 50)))
        assertTrue(testo.length < 800, "${testo.length}")
    }

    @Test
    fun quandoLOrologioChiedeAlTelefono() {
        val monaco = Tratta("m", Stazione("S04501", "Ventimiglia"), Stazione("NC000551", "Monaco Monte Carlo"))
        val ostia = Tratta("o", Stazione("cotral:1", "Roma Porta San Paolo"), Stazione("cotral:2", "Ostia"))
        val treni = CalcoloSalvato(CalcoloSalvato.prepara(orario, Pianificatore(orario), listOf(monaco), null, ms(9, 0)))
        ProssimiTreni.calcolo = treni
        // Il TER delle 17:41: a un'ora dalla partenza il ritardo si sa, la mattina no.
        assertTrue(Polso.serveIlTelefono(monaco, ms(17, 0)))
        assertTrue(!Polso.serveIlTelefono(monaco, ms(9, 30)))
        // Senza viaggi salvati si chiede; per una tratta di ViaggiaTreno fa da solo.
        assertTrue(Polso.serveIlTelefono(ostia, ms(9, 30)))
        assertTrue(!Polso.serveIlTelefono(Tratta("r", Stazione("S08409", "ROMA TERMINI"), Stazione("S01700", "MILANO CENTRALE")), ms(9, 30)))
        // La risposta del telefono torna com'era.
        val s = treni.soluzioni("S04501", "NC000551", ms(17, 0)).first()
        val treno = ProssimoTreno(s, 7, soppresso = false, binario = "3", codiceStazione = "S04501")
        assertEquals(listOf(treno), Polso.daRisposta(kotlinx.serialization.json.Json.encodeToString(listOf(treno))))
        assertNull(Polso.daRisposta(null))
        assertNull(Polso.daRisposta("rotta"))
        assertEquals("+7′", Polso.pagina(monaco, listOf(treno)).corse.single().ritardoTesto)
    }

    /** Trenitalia France usa codici suoi: il treno si riconosce dagli orari. */
    @Test
    fun ilFrecciarossaDaParigiSiTrovaDagliOrari() {
        val fr = Francia.corsaDiOggi(orario, 9287, ms(16, 0))!!
        val dati = Messaggio().dentro(2) {
            dentro(3) {
                dentro(1) { testo(1, "74969") }
                dentro(2) { dentro(3) { intero(1, 600); intero(2, ms(15, 36) / 1000) } }
                dentro(2) { dentro(2) { intero(1, 900); intero(2, ms(20, 15) / 1000) } }
            }
        }.dentro(2) { dentro(3) { dentro(1) { testo(1, "74970") }; dentro(2) { dentro(3) { intero(2, ms(15, 26) / 1000) } } } }.tutto()
        val v = assertNotNull(InterpreteFrancia.flusso(dati).perOrario(fr))
        assertEquals("74969", v.id)
        val a = InterpreteFrancia.andamento(fr, v, null, ms(16, 0))
        assertEquals(listOf(10, 15, 15, 15), a.fermate.map { it.ritardo })
        assertEquals(15, a.ritardo)
        // Com'era davvero il 24 dicembre: l'istante è quello programmato e il ritardo sta a parte.
        val aParte = Messaggio().dentro(2) {
            dentro(3) {
                dentro(1) { testo(1, "75133") }
                dentro(2) { dentro(3) { intero(1, -29); intero(2, ms(15, 26) / 1000) } }
                dentro(2) { dentro(2) { intero(1, 746); intero(2, ms(20, 0) / 1000) } }
            }
        }.tutto()
        val b = InterpreteFrancia.andamento(fr, InterpreteFrancia.flusso(aParte).perOrario(fr), null, ms(16, 0))
        assertEquals(listOf(0, 12, 12, 12), b.fermate.map { it.ritardo })
    }

    @Test
    fun gliAvvisiCheCambianoIlViaggio() {
        fun avviso(numeri: List<Int>, causa: Long, effetto: Long?, testo: String, lingua: String = "fr") = Messaggio().dentro(5) {
            dentro(1) { intero(1, ms(0, 0) / 1000); intero(2, ms(23, 59) / 1000) }
            for (n in numeri) dentro(5) { dentro(4) { testo(1, "OCESN${n}F") } }
            intero(6, causa)
            if (effetto != null) intero(7, effetto)
            dentro(10) { dentro(1) { testo(1, testo); testo(2, lingua) } }
        }.tutto()
        val dati = Messaggio()
            .byte(2, avviso(listOf(86014, 86016, 86018), 9, null, "<p>Travaux entre Menton et Monaco.</p>"))
            .byte(2, avviso(listOf(86014), 3, 4, "Bus entre Monaco et Nice"))
            .byte(2, avviso(listOf(86016), 2, 8, "Vélos")).tutto()
        val a = InterpreteFrancia.avvisi(dati, ms(12, 0))
        assertEquals("Bus entre Monaco et Nice", a[86014]?.testo("it"))
        assertEquals("Travaux entre Menton et Monaco", a[86016]?.testo("fr"))
        assertTrue(InterpreteFrancia.avvisi(dati, ms(12, 0, 12)).isEmpty())
    }

    @Test
    fun iTreniCheAttraversanoIlConfine() {
        // Alle 17:10 il Frecciarossa delle 16:25 è ancora in Italia: serve a chi sale a Torino.
        val versoFrancia = TreniFrancia.prossimi(orario, false, ms(17, 10), 1, 2)
        assertEquals(listOf(9292, 86014, 86014), versoFrancia.map { it.corsa.numero })
        assertEquals(listOf(ms(16, 25), ms(17, 41), ms(17, 41, 10)), versoFrancia.map { it.parteMs })
        assertEquals("Modane", versoFrancia.first().primaOltre.nome)
        assertEquals("Monaco Monte Carlo", versoFrancia[1].a.nome)
        val versoItalia = TreniFrancia.prossimi(orario, true, ms(7, 10), 1, 1)
        assertEquals(listOf(9287, 86031), versoItalia.map { it.corsa.numero })
        assertEquals("Torino Porta Susa", versoItalia.first().primaOltre.nome)
        assertEquals("Monaco Monte Carlo" to "Ventimiglia", versoItalia[1].da.nome to versoItalia[1].a.nome)
    }

    @Test
    fun leSchedeDellaTavola() {
        Testi.lingua = Lingua.IT
        val (fr, primo, domani) = TreniFrancia.prossimi(orario, false, ms(17, 10), 1, 2)
        val r = SchedaFrancia.riga(fr, null, false, null, ms(17, 10))
        assertEquals("Frecciarossa 9292", r.treno)
        assertEquals("Milano Centrale 16:25 → Paris Gare de Lyon 23:33", r.tragitto)
        assertEquals("Trenitalia France · prima fermata in Francia: Modane", r.nota)
        assertNull(r.ritardo)
        val a = InterpreteFrancia.andamento(primo.corsa, InterpreteFrancia.flusso(flusso(0)).corsa(primo.corsa), null, ms(17, 10))
        val t = SchedaFrancia.riga(primo, a, true, "Travaux entre Menton et Monaco", ms(17, 10))
        assertEquals("TER 86014", t.treno)
        assertEquals("Ventimiglia 17:41 → Monaco Monte Carlo 18:07", t.tragitto)
        assertEquals("Nice Ville 18:31 · Grasse 19:26", t.nota)
        assertEquals("Avviso SNCF: Travaux entre Menton et Monaco", t.avviso)
        assertEquals(0, t.ritardo)
        assertEquals("TER 86014", t.soluzione.tratte.single().nomeTreno)
        assertTrue(SchedaFrancia.riga(domani, null, false, null, ms(17, 10)).nota.startsWith("Domani · "))
    }

    @Test
    fun leStazioniFrancesiConIlNomeItaliano() {
        assertEquals(setOf("Nice Ville", "Nizza Monferrato"), orario.cercaStazioni("nizza", 5).map { it.nome }.toSet())
        assertEquals(listOf("Paris Gare de Lyon"), orario.cercaStazioni("Parigi", 5).map { it.nome })
        assertEquals(listOf("Ventimiglia"), orario.cercaStazioni("Vintimille", 5).map { it.nome })
        assertEquals(listOf("Nizza Monferrato"), orario.cercaStazioni("nizza monf", 5).map { it.nome })
        // Dopo mezzanotte il treno di ieri è ancora in viaggio; un numero che l'orario non ha no.
        assertNull(Francia.corsaDiOggi(orario, 12345, ms(12, 0)))
        assertEquals(ms(0, 0), Francia.corsaDiOggi(orario, 86014, ms(12, 0))?.giornoMs)
    }
}
