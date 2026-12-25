package it.miotreno.core.schermate

import it.miotreno.core.citta.ModoUrbano
import it.miotreno.core.citta.TipoTratto
import it.miotreno.core.citta.TrattoUrbano
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi

// La strada in città di «Porta a porta» e di Piano B, uguale su Android e iPhone.

/** Un pezzo di strada: «Metro B verso Rebibbia · da Piramide a Termini · 5 fermate». */
data class RigaUrbana(
    val tipo: TipoTratto,
    /** Il mezzo, per l'icona; a piedi non conta. */
    val modo: ModoUrbano,
    val titolo: String,
    val sotto: String,
    /** «7:58» e «8:09»; null con le mappe, dove il tempo non si sa. */
    val parte: String?,
    val arriva: String?,
    /** Il colore della linea, RGB; null se non ne ha uno. */
    val colore: Int?,
    /** Da dove e fin dove, per aprire le mappe: «41.87,12.48». */
    val puntoDa: String,
    val puntoA: String,
)

/** La strada fino alla stazione e quella dopo il treno. */
data class StradaUrbana(
    val prima: List<RigaUrbana>,
    val dopo: List<RigaUrbana>,
    /** Per l'elenco dei risultati: «Esci alle 7:52 · Metro B + Bus 64», «Poi Bus 64 · sei lì alle 9:10». */
    val brevePrima: String?,
    val breveDopo: String?,
    /** Che orari sono. */
    val nota: String?,
)

object SchedaUrbana {
    fun strada(s: Soluzione): StradaUrbana? {
        if (s.prima.isEmpty() && s.dopo.isEmpty()) return null
        val mezzi = (s.prima + s.dopo).filter { it.tipo == TipoTratto.MEZZO }
        return StradaUrbana(
            prima = s.prima.map { riga(it) },
            dopo = s.dopo.map { riga(it) },
            brevePrima = s.prima.takeIf { it.isNotEmpty() }?.let { t ->
                if (t.first().tipo == TipoTratto.MAPPE) Testi.t(Chiave.URBANO_MAPPE_FINO, t.first().a)
                else Testi.t(Chiave.URBANO_ESCI, OraRoma.oraMinuti(t.first().partenzaMs)) + " · " + mezzi(t)
            },
            breveDopo = s.dopo.takeIf { it.isNotEmpty() }?.let { t ->
                if (t.first().tipo == TipoTratto.MAPPE) Testi.t(Chiave.URBANO_MAPPE_DA, t.first().da)
                else Testi.t(Chiave.URBANO_POI, mezzi(t)) + " · " + Testi.t(Chiave.URBANO_ARRIVI, OraRoma.oraMinuti(t.last().arrivoMs))
            },
            nota = when {
                mezzi.any { it.indicativo } -> Testi.t(Chiave.URBANO_INDICATIVO)
                mezzi.isNotEmpty() -> Testi.t(Chiave.URBANO_PREVISTI)
                else -> null
            },
        )
    }

    /** «Metro B + Bus 64», «A piedi 12 min + Metro B»: le camminate brevi fra un mezzo e l'altro non si dicono. */
    fun mezzi(tratti: List<TrattoUrbano>): String {
        val utili = tratti.filterIndexed { i, t -> t.tipo == TipoTratto.MEZZO || tratti.size == 1 || i == 0 && minuti(t) >= CAMMINATA }
        return utili.ifEmpty { tratti.take(1) }.joinToString(" + ") { nome(it) }
    }

    /** «Metro B», «Marconi Express», «A piedi 4 min». */
    fun nome(t: TrattoUrbano): String = when {
        t.tipo == TipoTratto.PIEDI -> Testi.t(Chiave.URBANO_PIEDI, minuti(t).toString())
        t.tipo == TipoTratto.MAPPE -> if (t.a.isNotEmpty()) Testi.t(Chiave.URBANO_MAPPE_FINO, t.a) else Testi.t(Chiave.URBANO_MAPPE_DA, t.da)
        t.intero.isNotEmpty() -> t.intero
        else -> "${Testi.t(chiave(modo(t)))} ${t.linea}".trim()
    }

    private fun modo(t: TrattoUrbano): ModoUrbano = ModoUrbano.entries.getOrElse(t.modo) { ModoUrbano.BUS }

    private fun chiave(m: ModoUrbano): Chiave = when (m) {
        ModoUrbano.TRAM -> Chiave.MODO_TRAM
        ModoUrbano.METRO -> Chiave.MODO_METRO
        ModoUrbano.BUS -> Chiave.MODO_BUS
        ModoUrbano.BATTELLO -> Chiave.MODO_BATTELLO
        ModoUrbano.FUNICOLARE -> Chiave.MODO_FUNICOLARE
        ModoUrbano.ASCENSORE -> Chiave.MODO_ASCENSORE
        ModoUrbano.NAVETTA -> Chiave.MODO_NAVETTA
    }

    private fun minuti(t: TrattoUrbano): Int = ((t.arrivoMs - t.partenzaMs) / 60_000L).toInt()

    private fun riga(t: TrattoUrbano): RigaUrbana {
        val km = (t.metri / 100).let { "${it / 10},${it % 10}" }
        return RigaUrbana(
            tipo = t.tipo, modo = modo(t),
            titolo = when (t.tipo) {
                TipoTratto.PIEDI -> nome(t)
                TipoTratto.MEZZO -> if (t.verso.isEmpty()) nome(t) else Testi.t(Chiave.URBANO_VERSO, nome(t), t.verso)
                TipoTratto.MAPPE -> if (t.a.isNotEmpty()) Testi.t(Chiave.URBANO_MAPPE_FINO, t.a) else Testi.t(Chiave.URBANO_MAPPE_DA, t.da)
            },
            sotto = when (t.tipo) {
                TipoTratto.PIEDI -> listOfNotNull(t.a.takeIf { it.isNotEmpty() }?.let { Testi.t(Chiave.URBANO_FINO, it) }, if (t.metri >= 1000) "$km km" else "${t.metri} m").joinToString(" · ")
                TipoTratto.MEZZO -> Testi.t(Chiave.URBANO_TRATTO, t.da, t.a) + " · " +
                    if (t.fermate == 1) Testi.t(Chiave.URBANO_UNA_FERMATA) else Testi.t(Chiave.URBANO_FERMATE, t.fermate.toString())
                TipoTratto.MAPPE -> Testi.t(Chiave.URBANO_MAPPE_NOTA, km)
            },
            parte = if (t.tipo == TipoTratto.MAPPE) null else OraRoma.oraMinuti(t.partenzaMs),
            arriva = if (t.tipo == TipoTratto.MAPPE) null else OraRoma.oraMinuti(t.arrivoMs),
            colore = t.colore,
            puntoDa = "${t.latitudineDa},${t.longitudineDa}", puntoA = "${t.latitudineA},${t.longitudineA}",
        )
    }

    /** Piano B: «Metro B da Piramide · 4 min a piedi» e «Serve un biglietto ATAC». null se si va solo a piedi. */
    internal fun opzione(s: Soluzione): Pair<String, String?>? {
        val mezzi = s.prima.filter { it.tipo == TipoTratto.MEZZO }
        val primo = mezzi.firstOrNull() ?: return null
        val piedi = s.prima.takeWhile { it.tipo == TipoTratto.PIEDI }.sumOf { minuti(it) }
        val aziende = mezzi.map { it.azienda }.filter { it.isNotEmpty() }.distinct()
        val mezzo = Testi.t(Chiave.PIANO_CITTA, mezzi.joinToString(" + ") { nome(it) }, primo.da) + if (piedi > 0) " · " + Testi.t(Chiave.PIANO_PIEDI, piedi.toString()) else ""
        return mezzo to aziende.takeIf { it.isNotEmpty() }?.let { Testi.t(Chiave.URBANO_BIGLIETTO, it.joinToString(" + ")) }
    }

    /** Da quanti minuti una camminata si dice anche nel riassunto. */
    private const val CAMMINATA = 10
}
