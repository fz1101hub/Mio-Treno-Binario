package it.miotreno.core.linee

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Dov'è il sole: [altezza] sull'orizzonte e [azimut] da nord in senso orario, in gradi. */
data class PosizioneSole(val altezza: Double, val azimut: Double)

/** Le formule dell'Astronomical Almanac per posizioni approssimate (un centesimo di grado): bastano l'ora e il posto, niente rete. */
object Sole {
    fun posizione(ms: Long, latitudine: Double, longitudine: Double): PosizioneSole {
        val g = ms / 86_400_000.0 + 2440587.5 - 2451545.0
        val anomalia = rad(357.528 + 0.9856003 * g)
        val media = 280.460 + 0.9856474 * g
        val eclittica = rad(media + 1.915 * sin(anomalia) + 0.020 * sin(2 * anomalia))
        val obliquita = rad(23.439 - 0.0000004 * g)
        val ascensione = atan2(cos(obliquita) * sin(eclittica), cos(eclittica))
        val declinazione = asin(sin(obliquita) * sin(eclittica))
        val siderale = rad((280.46061837 + 360.98564736629 * g).mod(360.0) + longitudine)
        val orario = siderale - ascensione
        val la = rad(latitudine)
        val alto = asin(sin(la) * sin(declinazione) + cos(la) * cos(declinazione) * cos(orario))
        val azimut = atan2(-sin(orario) * cos(declinazione), sin(declinazione) * cos(la) - cos(declinazione) * sin(la) * cos(orario))
        return PosizioneSole(alto * 180 / PI, (azimut * 180 / PI).mod(360.0))
    }

    private fun rad(g: Double) = g * PI / 180
}
