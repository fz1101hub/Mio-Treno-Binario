package it.miotreno.core.schermate

import it.miotreno.core.citta.Fermate
import it.miotreno.core.citta.ModoUrbano
import it.miotreno.core.citta.RischioStrada
import it.miotreno.core.citta.TipoTratto
import it.miotreno.core.citta.TrattoUrbano
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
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
    /** L'ora dell'orario, da barrare accanto a [parte], e «+3′»: solo se il mezzo dice di essere in ritardo o in anticipo. */
    val barrata: String? = null,
    val ritardo: String? = null,
    /** «In diretta · passa fra 10 min»; «Orario previsto» se solo gli altri mezzi sono in diretta. */
    val stato: String? = null,
    val tono: TonoPassaggio = TonoPassaggio.ORARIO,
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

/** Un modo di arrivare alla stazione: «Metro B», «Esci alle 8:13», «A Termini alle 8:38», «7 min di margine». */
data class SceltaStrada(val titolo: String, val sotto: String, val arrivo: String, val margine: String, val buona: Boolean)

/** L'avviso quando un mezzo in ritardo fa rischiare il treno, con le due strade. */
data class RischioVista(
    val titolo: String,
    val testo: String,
    /** «Per prendere il treno delle 8:45». */
    val sezione: String,
    /** Prima quella che conviene; una sola se non c'è un'alternativa. */
    val scelte: List<SceltaStrada>,
    /** «Cambia strada»: null se non c'è niente di meglio. */
    val pulsante: String?,
    val nota: String,
)

object SchedaUrbana {
    /** Che cosa mostrare di [r]. */
    fun rischio(r: RischioStrada): RischioVista {
        val nome = nome(r.mezzo)
        val stazione = NomiStazioni.bello(r.stazione)
        val treno = OraRoma.oraMinuti(r.trenoMs)
        val previsto = OraRoma.oraMinuti(r.mezzo.previstoMs)
        fun scelta(titolo: String, sotto: String, tratti: List<TrattoUrbano>, margine: Int) = SceltaStrada(
            titolo, sotto, Testi.t(Chiave.RISCHIO_ARRIVO, stazione, OraRoma.oraMinuti(tratti.last().arrivoMs)),
            if (margine > 0) Testi.t(Chiave.RISCHIO_MARGINE, margine.toString()) else Testi.t(Chiave.RISCHIO_PERSO), margine >= BUON_MARGINE,
        )
        val altra = r.altra?.let { l ->
            val primo = l.first()
            val camminata = primo.takeIf { it.tipo == TipoTratto.PIEDI }?.let { nome(it) + if (it.a.isNotEmpty()) " " + Testi.t(Chiave.URBANO_FINO, it.a) else "" }
            scelta(mezzi(l), listOfNotNull(Testi.t(Chiave.URBANO_ESCI, OraRoma.oraMinuti(primo.partenzaMs)), camminata).joinToString(" · "), l, r.margineAltra ?: 0)
        }
        val poi = r.attesa.dropWhile { it.corsa != r.mezzo.corsa }.drop(1).firstOrNull { it.tipo == TipoTratto.MEZZO }
        val attesa = if (r.soppresso) null else scelta(
            Testi.t(Chiave.RISCHIO_ASPETTA, nome),
            listOfNotNull(
                Testi.t(Chiave.RISCHIO_PASSA_ALLE, OraRoma.oraMinuti(r.mezzo.partenzaMs)), poi?.let { Testi.t(Chiave.RISCHIO_POI_DELLE, nome(it), OraRoma.oraMinuti(it.partenzaMs)) },
            ).joinToString(" · "),
            r.attesa, r.margine,
        )
        return RischioVista(
            titolo = if (r.soppresso) Testi.t(Chiave.RISCHIO_SOPPRESSO, nome, previsto) else Testi.t(if (r.mezzo.ritardo == 1) Chiave.RISCHIO_UN_MINUTO else Chiave.RISCHIO_RITARDO, nome, (r.mezzo.ritardo ?: 0).toString()),
            testo = when {
                r.soppresso -> if (altra == null) Testi.t(Chiave.RISCHIO_NESSUNA) else Testi.t(Chiave.RISCHIO_NON_PASSA)
                r.margine > 0 -> Testi.t(Chiave.RISCHIO_SOLO, OraRoma.oraMinuti(r.mezzo.partenzaMs), previsto, stazione, r.margine.toString())
                else -> Testi.t(Chiave.RISCHIO_PERDI, OraRoma.oraMinuti(r.mezzo.partenzaMs), previsto, treno)
            },
            sezione = Testi.t(Chiave.RISCHIO_PER_IL_TRENO, treno),
            scelte = listOfNotNull(altra, attesa),
            pulsante = if (altra == null) null else Testi.t(Chiave.RISCHIO_CAMBIA),
            nota = Testi.t(Chiave.RISCHIO_NOTA),
        )
    }

    fun strada(s: Soluzione, adessoMs: Long = adessoMs()): StradaUrbana? {
        if (s.prima.isEmpty() && s.dopo.isEmpty()) return null
        val mezzi = (s.prima + s.dopo).filter { it.tipo == TipoTratto.MEZZO }
        val fonti = mezzi.mapNotNull { it.fonte }.distinct()
        return StradaUrbana(
            prima = s.prima.map { riga(it, fonti.isNotEmpty(), adessoMs) },
            dopo = s.dopo.map { riga(it, fonti.isNotEmpty(), adessoMs) },
            brevePrima = s.prima.takeIf { it.isNotEmpty() }?.let { t ->
                if (t.first().tipo == TipoTratto.MAPPE) Testi.t(Chiave.URBANO_MAPPE_FINO, t.first().a)
                else Testi.t(Chiave.URBANO_ESCI, OraRoma.oraMinuti(t.first().partenzaMs)) + " · " + mezzi(t)
            },
            breveDopo = s.dopo.takeIf { it.isNotEmpty() }?.let { t ->
                if (t.first().tipo == TipoTratto.MAPPE) Testi.t(Chiave.URBANO_MAPPE_DA, t.first().da)
                else Testi.t(Chiave.URBANO_POI, mezzi(t)) + " · " + Testi.t(Chiave.URBANO_ARRIVI, OraRoma.oraMinuti(t.last().arrivoMs))
            },
            nota = when {
                fonti.isNotEmpty() -> Testi.t(if (mezzi.all { it.fonte != null }) Chiave.URBANO_IN_DIRETTA else Chiave.URBANO_IN_DIRETTA_ALTRI, fonti.joinToString(", "))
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
        else -> nome(modo(t), t.linea)
    }

    /** «Bus 64»; senza il numero, solo il mezzo. */
    internal fun nome(modo: ModoUrbano, linea: String): String = "${Testi.t(chiave(modo))} $linea".trim()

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

    /** [altriVivi]: nella stessa strada c'è un mezzo in diretta, e degli altri si dice che è solo l'orario. */
    private fun riga(t: TrattoUrbano, altriVivi: Boolean, adessoMs: Long): RigaUrbana {
        val r = t.ritardo
        val fra = ((t.partenzaMs - (adessoMs - adessoMs % 60_000L)) / 60_000L).toInt()
        val km = (t.metri / 100).let { "${it / 10},${it % 10}" }
        return RigaUrbana(
            tipo = t.tipo, modo = modo(t),
            titolo = when (t.tipo) {
                TipoTratto.PIEDI -> nome(t)
                TipoTratto.MEZZO -> if (t.verso.isEmpty()) nome(t) else Testi.t(Chiave.URBANO_VERSO, nome(t), Fermate.pulito(t.verso))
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
            barrata = if (r == null || r == 0) null else OraRoma.oraMinuti(t.previstoMs),
            ritardo = if (r == null || r == 0) null else (if (r > 0) "+" else "−") + kotlin.math.abs(r) + "′",
            stato = when {
                t.tipo != TipoTratto.MEZZO -> null
                r == null -> if (altriVivi) Testi.t(Chiave.URBANO_ORARIO_PREVISTO) else null
                fra in 1..59 -> Testi.t(Chiave.URBANO_DIRETTA) + " · " + Testi.t(Chiave.URBANO_PASSA_FRA, fra.toString())
                else -> Testi.t(Chiave.URBANO_DIRETTA)
            },
            tono = if (r == null) TonoPassaggio.ORARIO else if (r > 0) TonoPassaggio.RITARDO else TonoPassaggio.VIVO,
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

    /** Con questi minuti in stazione si è tranquilli. */
    private const val BUON_MARGINE = 5
}
