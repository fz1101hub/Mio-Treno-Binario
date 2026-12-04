package it.miotreno.core

import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.Tappa
import it.miotreno.core.preferenze.PreferenzeViaggio
import it.miotreno.core.preferenze.TipoPreferenza
import kotlin.test.Test
import kotlin.test.assertEquals

class PreferenzeTest {
    private fun soluzione(ora: Long, vararg sigle: String) = Soluzione(
        "Roma", "Torino", ora, ora + 1, "", "", "", sigle.map { Tappa("A", "B", ora, ora + 1, "", "", it, "", 1) }, null, "",
    )

    @Test
    fun toccoGiraTreStati() {
        var p = PreferenzeViaggio()
        assertEquals(PreferenzeViaggio.PREFERITO, p.stato(TipoPreferenza.FRECCE))
        p = p.tocca(TipoPreferenza.FRECCE)
        assertEquals(PreferenzeViaggio.EVITATO, p.stato(TipoPreferenza.FRECCE))
        p = p.tocca(TipoPreferenza.FRECCE)
        assertEquals(PreferenzeViaggio.INDIFFERENTE, p.stato(TipoPreferenza.FRECCE))
        assertEquals(600, p.metriAPiedi)
    }

    @Test
    fun evitatiViaPreferitiPrima() {
        val lista = listOf(soluzione(1, "REG"), soluzione(2, "BUS"), soluzione(3, "FR"), soluzione(4, "IC"))
        val risultato = PreferenzeViaggio.applica(lista, PreferenzeViaggio())
        assertEquals(listOf(3L, 1L, 4L), risultato.map { it.partenzaMs })
    }

    @Test
    fun seTuttiEvitatiRestanoTutti() {
        val lista = listOf(soluzione(1, "BUS"))
        assertEquals(1, PreferenzeViaggio.applica(lista, PreferenzeViaggio()).size)
    }
}
