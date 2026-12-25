package it.miotreno.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Colori del tema "Binario" (Binario 2.0), gli stessi del progetto grafico. */
object Binario {
    val verde = Color(0xFF00703E)
    val verdeScuro = Color(0xFF003A28)
    val testo = Color(0xFF17241F)
    val testoSecondario = Color(0xFF3F5249)
    val sfondo = Color(0xFFFCFCFC)
    val superficie = Color(0xFFE1E8E4)
    val avviso = Color(0xFF8F4F14)
    val avvisoSfondo = Color(0xFFFFF1E2)
    val ok = Color(0xFF00513A)
    val okSfondo = Color(0xFFD8F4EA)
    val errore = Color(0xFFB3261E)
    val erroreSfondo = Color(0xFFFCE8E6)
}

/** Colori di stato (ritardo, soppressione) che il tema di Material non prevede. */
@Immutable
data class ColoriStato(
    val ok: Color,
    val okSfondo: Color,
    val avviso: Color,
    val avvisoSfondo: Color,
    val errore: Color,
    val erroreSfondo: Color,
)

private val statoChiaro = ColoriStato(
    Binario.ok, Binario.okSfondo, Binario.avviso, Binario.avvisoSfondo, Binario.errore, Binario.erroreSfondo,
)
private val statoScuro = ColoriStato(
    Color(0xFF7EE2B0), Color(0xFF0F3B2B), Color(0xFFFFB86B), Color(0xFF4A2A0A), Color(0xFFFFB4AB), Color(0xFF601410),
)

val LocalColoriStato = staticCompositionLocalOf { statoChiaro }

private val chiaro = lightColorScheme(
    primary = Binario.verde,
    onPrimary = Color.White,
    primaryContainer = Binario.okSfondo,
    onPrimaryContainer = Binario.verdeScuro,
    secondary = Binario.testoSecondario,
    onSecondary = Color.White,
    secondaryContainer = Binario.superficie,
    onSecondaryContainer = Binario.testo,
    background = Binario.sfondo,
    onBackground = Binario.testo,
    surface = Binario.sfondo,
    onSurface = Binario.testo,
    surfaceVariant = Binario.superficie,
    onSurfaceVariant = Binario.testoSecondario,
    surfaceContainer = Color(0xFFF1F5F3),
    surfaceContainerHigh = Color(0xFFE9EFEC),
    outline = Color(0xFF74857D),
    error = Binario.errore,
)

private val scuro = darkColorScheme(
    primary = Color(0xFF7EE2B0),
    onPrimary = Color(0xFF003A28),
    primaryContainer = Color(0xFF00513A),
    onPrimaryContainer = Color(0xFFC9F2E1),
    secondary = Color(0xFFB9C9C1),
    background = Color(0xFF0E1512),
    onBackground = Color(0xFFDDE5E1),
    surface = Color(0xFF0E1512),
    onSurface = Color(0xFFDDE5E1),
    surfaceVariant = Color(0xFF2A3631),
    onSurfaceVariant = Color(0xFFB9C9C1),
    surfaceContainer = Color(0xFF17201C),
    surfaceContainerHigh = Color(0xFF1F2925),
    outline = Color(0xFF8A9A92),
    error = Color(0xFFFFB4AB),
)

@Composable
fun temaScuro(chiaroScuro: it.miotreno.app.ChiaroScuro): Boolean = when (chiaroScuro) {
    it.miotreno.app.ChiaroScuro.SISTEMA -> isSystemInDarkTheme()
    it.miotreno.app.ChiaroScuro.CHIARO -> false
    it.miotreno.app.ChiaroScuro.SCURO -> true
}

@Composable
fun TemaMioTreno(chiaroScuro: it.miotreno.app.ChiaroScuro = it.miotreno.app.ChiaroScuro.SISTEMA, contenuto: @Composable () -> Unit) {
    val buio = temaScuro(chiaroScuro)
    val palette = if (buio) PaletteScura else PaletteChiara
    val schema = (if (buio) scuro else chiaro).copy(
        background = palette.sfondo,
        surface = palette.superficie,
        onBackground = palette.testo,
        onSurface = palette.testo,
        onSurfaceVariant = palette.testo2,
        outline = palette.bordo,
        outlineVariant = palette.divisore,
    )
    androidx.compose.runtime.CompositionLocalProvider(
        LocalColoriStato provides if (buio) statoScuro else statoChiaro,
        LocalPalette provides palette,
    ) {
        MaterialTheme(colorScheme = schema, content = contenuto)
    }
}
