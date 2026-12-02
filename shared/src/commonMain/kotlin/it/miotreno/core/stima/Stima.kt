package it.miotreno.core.stima

import it.miotreno.core.fonti.ErroreFonte
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.Fermata
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CancellationException
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class Posizione(val lat: Double, val lon: Double)

/**
 * Funzione «Stima»: durante il viaggio confronta la posizione del telefono con l'orario del tratto
 * tra l'ultima fermata passata e la prossima. La posizione resta sul telefono: a ViaggiaTreno vanno
 * solo i codici delle due stazioni, per averne le coordinate.
 */
object Stima {
    /** Più lontano di così dal tratto, non sei su quel treno. */
    const val DISTANZA_MASSIMA_KM = 3.0

    fun distanzaKm(a: Posizione, b: Posizione): Double {
        val r = 6371.0
        val dLat = rad(b.lat - a.lat)
        val dLon = rad(b.lon - a.lon)
        val h = sin(dLat / 2) * sin(dLat / 2) + cos(rad(a.lat)) * cos(rad(b.lat)) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * r * asin(sqrt(h))
    }

    private fun rad(g: Double) = g * PI / 180.0

    /** L'ultima fermata passata e la prossima, se il treno è in viaggio tra due fermate. */
    fun tratto(a: Andamento): Pair<Fermata, Fermata>? {
        val fermate = a.fermate.filter { !it.soppressa }
        val prossima = fermate.firstOrNull { !it.passata } ?: return null
        val indice = fermate.indexOf(prossima)
        if (indice <= 0) return null
        return fermate[indice - 1] to prossima
    }

    /**
     * Minuti di ritardo stimati: dove dovresti essere adesso secondo l'orario, rispetto a dove sei.
     * null se sei lontano dal tratto o mancano gli orari.
     */
    fun ritardo(precedente: Fermata, prossima: Fermata, da: Posizione, a: Posizione, tu: Posizione, adessoMs: Long): Int? {
        val partenza = precedente.partenzaProgrammataMs ?: precedente.orarioProgrammatoMs ?: return null
        val arrivo = prossima.arrivoProgrammatoMs ?: prossima.orarioProgrammatoMs ?: return null
        if (arrivo <= partenza) return null
        // Piano locale in km attorno alla fermata precedente (va bene per tratti di qualche decina di km).
        val kx = 111.32 * cos(rad(da.lat))
        val ky = 110.57
        val bx = (a.lon - da.lon) * kx
        val by = (a.lat - da.lat) * ky
        val px = (tu.lon - da.lon) * kx
        val py = (tu.lat - da.lat) * ky
        val lunghezza2 = bx * bx + by * by
        if (lunghezza2 < 0.01) return null
        val f = ((px * bx + py * by) / lunghezza2).coerceIn(0.0, 1.0)
        val dx = px - f * bx
        val dy = py - f * by
        if (sqrt(dx * dx + dy * dy) > DISTANZA_MASSIMA_KM) return null
        val previsto = partenza + (f * (arrivo - partenza)).toLong()
        return ((adessoMs - previsto) / 60_000.0).roundToInt()
    }

    /** Tutto insieme: coordinate delle due fermate da ViaggiaTreno, poi la stima. */
    @Throws(ErroreFonte::class, CancellationException::class)
    suspend fun stima(viaggiaTreno: ViaggiaTreno, a: Andamento, tu: Posizione, adessoMs: Long): Int? {
        val (precedente, prossima) = tratto(a) ?: return null
        val da = viaggiaTreno.posizioneStazione(precedente.codice) ?: return null
        val verso = viaggiaTreno.posizioneStazione(prossima.codice) ?: return null
        return ritardo(precedente, prossima, da, verso, tu, adessoMs)
    }

    /** "Stima dalla tua posizione: circa +8 min" / "…: in orario". */
    fun testo(minuti: Int): String =
        if (minuti > 0) Testi.t(Chiave.STIMA_POSIZIONE, Testi.t(Chiave.RITARDO_MINUTI, minuti.toString())) else Testi.t(Chiave.STIMA_IN_ORARIO)
}
