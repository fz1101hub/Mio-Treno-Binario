package it.miotreno.app.ui

import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.unit.em
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.Placeholder
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import it.miotreno.core.testi.TestoRitardo

/**
 * I colori della tavola «Stile Binario 2.0» (pagina M3 del progetto grafico). Lo schema scuro viene
 * dal sistema di design di Binario 2.0, che lo ricava dalle stesse tinte.
 */
@Immutable
data class Palette(
    val sfondo: Color,
    val superficie: Color,
    val testo: Color,
    val testo2: Color,
    val bordo: Color,
    val divisore: Color,
    val trattino: Color,
    val marchio: Color,
    val testoMarchio: Color,
    val primario: Color,
    val suPrimario: Color,
    val selezione: Color,
    val suSelezione: Color,
    val tonale: Color,
    val suTonale: Color,
    val chip: Color,
    val suChip: Color,
    val barra: Color,
    val linea: Color,
    val ok: Color,
    val avviso: Color,
    val suAvviso: Color,
    val avvisoSfondo: Color,
    val avvisoBordo: Color,
    val errore: Color,
    val erroreSfondo: Color,
    val erroreBordo: Color,
    val erroreTesto: Color,
    val reggeSfondo: Color,
    val reggeBordo: Color,
    val neutroSfondo: Color,
)

val PaletteChiara = Palette(
    sfondo = Color(0xFFF4F7F6),
    superficie = Color(0xFFFCFCFC),
    testo = Color(0xFF17241F),
    testo2 = Color(0xFF3F5249),
    bordo = Color(0xFF74857D),
    divisore = Color(0xFFE1E8E4),
    trattino = Color(0xFFC9D6CF),
    marchio = Color(0xFF003A28),
    testoMarchio = Color(0xFF003A28),
    primario = Color(0xFF00703E),
    suPrimario = Color(0xFFFFFFFF),
    selezione = Color(0xFF004A33),
    suSelezione = Color(0xFFFFFFFF),
    tonale = Color(0xFFD8F4EA),
    suTonale = Color(0xFF00513A),
    chip = Color(0xFFE2EEEA),
    suChip = Color(0xFF1A2E26),
    barra = Color(0xFFEAF1ED),
    linea = Color(0xFF12785A),
    ok = Color(0xFF00703E),
    avviso = Color(0xFF8F4F14),
    suAvviso = Color(0xFFFFFFFF),
    avvisoSfondo = Color(0xFFFFF1E2),
    avvisoBordo = Color(0xFFE2B48A),
    errore = Color(0xFFB3261E),
    erroreSfondo = Color(0xFFFDE7E4),
    erroreBordo = Color(0xFFF2B8B2),
    erroreTesto = Color(0xFF8C1D18),
    reggeSfondo = Color(0xFFEAF6F0),
    reggeBordo = Color(0xFFC7E6D6),
    neutroSfondo = Color(0xFFEEF3F0),
)

val PaletteScura = Palette(
    sfondo = Color(0xFF0B1511),
    superficie = Color(0xFF14221C),
    testo = Color(0xFFDDE5E1),
    testo2 = Color(0xFFB9C9C1),
    bordo = Color(0xFF8A9A92),
    divisore = Color(0xFF233630),
    trattino = Color(0xFF2E4038),
    marchio = Color(0xFF1E4A3A),
    testoMarchio = Color(0xFF8FE3C0),
    primario = Color(0xFF7FDBB5),
    suPrimario = Color(0xFF003826),
    selezione = Color(0xFF7FDBB5),
    suSelezione = Color(0xFF0A1F17),
    tonale = Color(0xFF1E4A3A),
    suTonale = Color(0xFFC9F2E1),
    chip = Color(0xFF233630),
    suChip = Color(0xFFDDE5E1),
    barra = Color(0xFF101D18),
    linea = Color(0xFF6FD3A8),
    ok = Color(0xFF7FDBB5),
    avviso = Color(0xFFFFC489),
    suAvviso = Color(0xFF2A1A05),
    avvisoSfondo = Color(0xFF3A2A14),
    avvisoBordo = Color(0xFF7A5A30),
    errore = Color(0xFFFFB4AB),
    erroreSfondo = Color(0xFF4A1A16),
    erroreBordo = Color(0xFF7A2E28),
    erroreTesto = Color(0xFFFFDAD6),
    reggeSfondo = Color(0xFF16302A),
    reggeBordo = Color(0xFF2A4A3E),
    neutroSfondo = Color(0xFF1A2823),
)

val LocalPalette = staticCompositionLocalOf { PaletteChiara }

/** La palette del tema in uso. */
val colori: Palette
    @Composable
    @ReadOnlyComposable
    get() = LocalPalette.current

/** Uno stile di testo con le misure delle tavole (px delle tavole = dp/sp). */
fun stile(
    dimensione: Int,
    peso: FontWeight = FontWeight.Normal,
    colore: Color = Color.Unspecified,
    spaziatura: Float = 0f,
    cifreUguali: Boolean = false,
    barrato: Boolean = false,
): TextStyle = TextStyle(
    fontSize = dimensione.sp,
    fontWeight = peso,
    color = colore,
    letterSpacing = spaziatura.sp,
    fontFeatureSettings = if (cifreUguali) "tnum" else null,
    textDecoration = if (barrato) TextDecoration.LineThrough else null,
)

/** Colore del ritardo: verde in orario, arancione fino a 9 minuti, rosso da 10; grigio se è «di solito». */
fun coloreRitardo(p: Palette, minuti: Int, storico: Boolean = false): Color = when {
    storico -> p.testo2
    minuti <= 0 -> p.ok
    minuti >= 10 -> p.errore
    else -> p.avviso
}

/** "+5′", "0′" o "−2′" se è in anticipo. */
fun numeroRitardo(minuti: Int): String = TestoRitardo.numero(minuti)

/** Testata con il marchio, sulle tre sezioni: logo, MIO TRENO e la campanella di avvisi e scioperi. */
@Composable
fun TestataMarchio(avvisiNuovi: Boolean, onAvvisi: () -> Unit, scioperi: Int = 0, prima: @Composable () -> Unit = {}) {
    val p = colori
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 16.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(30.dp).background(p.marchio, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icone.TrenoLogo, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
        }
        Text(
            Testi.t(Chiave.APP_NOME).uppercase(),
            style = stile(14, FontWeight.Bold, p.testoMarchio, spaziatura = 1.5f),
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        prima()
        val descrizione = Testi.t(Chiave.AVVISI_SCIOPERI) + when {
            scioperi == 1 -> ": " + Testi.t(Chiave.UNO_SCIOPERO_IN_ARRIVO)
            scioperi > 1 -> ": " + Testi.t(Chiave.SCIOPERI_IN_ARRIVO, scioperi.toString())
            else -> ""
        }
        PulsanteIcona(Icone.Campanella, descrizione, onAvvisi, tinta = p.testo2) {
            if (avvisiNuovi) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 10.dp).size(8.dp)
                        .background(p.errore, CircleShape),
                )
            }
        }
    }
}

/** Testata delle schermate interne: indietro, titolo, sottotitolo e azioni a destra. */
@Composable
fun TestataIndietro(
    titolo: String,
    onIndietro: () -> Unit,
    sottotitolo: String? = null,
    altezza: Dp = 64.dp,
    azioni: @Composable RowScope.() -> Unit = {},
) {
    val p = colori
    Row(
        Modifier.fillMaxWidth().heightIn(min = altezza).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        PulsanteIcona(Icone.Indietro, Testi.t(Chiave.INDIETRO), onIndietro, tinta = p.testo)
        Column(Modifier.weight(1f)) {
            Text(
                titolo,
                style = stile(20, FontWeight.Medium, p.testo),
                maxLines = righe(1),
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            if (sottotitolo != null) TestoTratta(sottotitolo, stile(13, colore = p.testo2))
        }
        azioni()
    }
}

/** Pulsante tondo da 48 dp con un'icona da 22. */
@Composable
fun PulsanteIcona(
    icona: ImageVector,
    descrizione: String,
    onClick: () -> Unit,
    tinta: Color = colori.testo,
    sfondo: Color = Color.Transparent,
    dimensioneIcona: Dp = 22.dp,
    modifier: Modifier = Modifier,
    extra: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit = {},
) {
    Box(
        modifier.size(48.dp).clip(CircleShape).background(sfondo)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = descrizione },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icona, contentDescription = null, tint = tinta, modifier = Modifier.size(dimensioneIcona))
        extra()
    }
}

/** Una voce della barra in basso. */
data class VoceSezione(val titolo: String, val icona: ImageVector)

/** La barra in basso delle tavole: tre sezioni, pillola menta sotto l'icona scelta. */
@Composable
fun BarraSezioni(voci: List<VoceSezione>, scelta: Int, onScegli: (Int) -> Unit) {
    val p = colori
    Row(
        Modifier.fillMaxWidth().background(p.barra).navigationBarsPadding().heightIn(min = 80.dp).height(IntrinsicSize.Min)
            .padding(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 16.dp)
            .selectableGroup()
            .semantics { contentDescription = Testi.t(Chiave.SEZIONI) },
    ) {
        voci.forEachIndexed { i, voce ->
            val scelto = i == scelta
            Column(
                Modifier.weight(1f).fillMaxHeight()
                    .selectable(selected = scelto, role = Role.Tab, onClick = { onScegli(i) }),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    Modifier.size(width = 64.dp, height = 32.dp)
                        .background(if (scelto) p.tonale else Color.Transparent, RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(voce.icona, contentDescription = null, tint = if (scelto) p.suTonale else p.testo2, modifier = Modifier.size(22.dp))
                }
                Text(
                    voce.titolo,
                    style = stile(12, if (scelto) FontWeight.Bold else FontWeight.Medium, if (scelto) p.testo else p.testo2),
                    maxLines = 1,
                )
            }
        }
    }
}

/** Scelta a segmenti da 40 dp (Viaggio / Treno / Stazione, Partenze / Arrivi). */
@Composable
fun Segmentato(voci: List<String>, scelta: Int, descrizione: String, onScegli: (Int) -> Unit, modifier: Modifier = Modifier) {
    val p = colori
    Row(
        modifier.fillMaxWidth().heightIn(min = 40.dp).height(IntrinsicSize.Min).background(p.chip, RoundedCornerShape(20.dp)).padding(3.dp)
            .selectableGroup().semantics { contentDescription = descrizione },
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        voci.forEachIndexed { i, voce ->
            val scelto = i == scelta
            Box(
                Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(17.dp))
                    .background(if (scelto) p.selezione else Color.Transparent)
                    .selectable(selected = scelto, role = Role.Tab, onClick = { onScegli(i) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(voce, style = stile(14, FontWeight.Medium, if (scelto) p.suSelezione else p.suChip), maxLines = 1)
            }
        }
    }
}

/** Campo con contorno da 56 dp: etichetta piccola sopra, valore sotto, icona a sinistra e azione a destra. */
@Composable
fun CampoStazione(
    etichetta: String,
    valore: String?,
    segnaposto: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    azione: (@Composable () -> Unit)? = null,
) {
    val p = colori
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp)).background(p.superficie)
            .border(1.dp, p.bordo, RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 12.dp, end = if (azione != null) 4.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icone.Stazione, contentDescription = null, tint = p.testo2, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f)) {
            Text(etichetta, style = stile(12, colore = p.testo2))
            Text(
                valore ?: segnaposto,
                style = stile(16, colore = if (valore == null) p.testo2 else p.testo),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        azione?.invoke()
    }
}

/** Campo a tendina da 56 dp (Data, Ora). */
@Composable
fun CampoTendina(etichetta: String, valore: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val p = colori
    Row(
        modifier.heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp)).background(p.superficie)
            .border(1.dp, p.bordo, RoundedCornerShape(12.dp))
            .clickable(role = Role.DropdownList, onClick = onClick)
            .padding(start = 14.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(etichetta, style = stile(12, colore = p.testo2))
            Text(valore, style = stile(16, colore = p.testo), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icone.Giu, contentDescription = null, tint = p.testo2, modifier = Modifier.size(20.dp))
    }
}

/** Pillola con contorno da 40 dp (Solo andata, Preferenze). */
@Composable
fun PillolaContorno(modifier: Modifier = Modifier, onClick: (() -> Unit)?, contenuto: @Composable RowScope.() -> Unit) {
    val p = colori
    Row(
        modifier.height(40.dp).clip(RoundedCornerShape(20.dp)).background(p.superficie)
            .border(1.dp, p.bordo, RoundedCornerShape(20.dp))
            .then(if (onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = contenuto,
    )
}

/** Il pallino di una scelta (radio) da 18 dp. */
@Composable
fun Pallino(scelto: Boolean) {
    val p = colori
    Box(
        Modifier.size(18.dp).border(2.dp, if (scelto) p.primario else p.bordo, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (scelto) Box(Modifier.size(9.dp).background(p.primario, CircleShape))
    }
}

/** Il pulsante pieno verde da 48 dp («Cerca soluzioni →»). */
@Composable
fun PulsantePieno(
    testo: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    abilitato: Boolean = true,
    icona: ImageVector? = Icone.Freccia,
) {
    val p = colori
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp))
            .background(if (abilitato) p.primario else p.primario.copy(alpha = 0.38f))
            .clickable(enabled = abilitato, role = Role.Button, onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(testo, style = stile(16, FontWeight.Medium, p.suPrimario))
        if (icona != null) Icon(icona, contentDescription = null, tint = p.suPrimario, modifier = Modifier.size(20.dp))
    }
}

/** Collegamento di testo verde con freccia («Dettagli →»). */
@Composable
fun LinkFreccia(
    testo: String,
    onClick: () -> Unit,
    dimensione: Int = 14,
    dimensioneIcona: Dp = 14.dp,
    descrizione: String? = null,
    altezza: Dp = 48.dp,
) {
    val p = colori
    Row(
        Modifier.heightIn(min = altezza).clip(RoundedCornerShape(altezza / 2))
            .clickable(role = Role.Button, onClick = onClick)
            .then(if (descrizione != null) Modifier.clearAndSetSemantics { contentDescription = descrizione; role = Role.Button } else Modifier)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(testo, style = stile(dimensione, FontWeight.Medium, p.primario))
        Icon(Icone.Freccia, contentDescription = null, tint = p.primario, modifier = Modifier.size(dimensioneIcona))
    }
}

/** La linea verticale tratteggiata che separa la colonna del ritardo. */
@Composable
fun DivisoreTratteggiato(margine: Dp = 10.dp) {
    val c = colori.trattino
    Canvas(Modifier.fillMaxHeight().padding(vertical = margine).width(2.dp)) {
        val x = size.width / 2
        drawLine(
            color = c,
            start = Offset(x, 0f),
            end = Offset(x, size.height),
            strokeWidth = size.width,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())),
        )
    }
}

/** La colonna RITARDO / DI SOLITO con il numero grande e una nota sotto. */
@Composable
fun ColonnaRitardo(
    voce: String,
    numero: String,
    colore: Color,
    modifier: Modifier = Modifier,
    nota: String? = null,
    larghezza: Dp = 84.dp,
    dimensione: Int = 24,
    dimensioneVoce: Int = 11,
    dimensioneNota: Int = 11,
    spazio: Dp = 2.dp,
) {
    val p = colori
    // Con il testo grande di Android la colonna si allarga: «SOPPRESSO» deve starci.
    val scala = LocalDensity.current.fontScale.coerceIn(1f, 1.6f)
    Column(
        modifier.width(larghezza * scala).fillMaxHeight(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spazio, Alignment.CenterVertically),
    ) {
        if (voce.isNotEmpty()) Text(voce, style = stile(dimensioneVoce, FontWeight.Bold, p.testo2, spaziatura = 1f), maxLines = 1)
        val numeroStile = stile(dimensione, FontWeight.Bold, colore, cifreUguali = true)
        Text(numero, style = if (dimensione >= 30) numeroStile.copy(lineHeight = (dimensione * 1.1f).sp) else numeroStile, maxLines = 1)
        if (nota != null) Text(nota, style = stile(dimensioneNota, colore = p.testo2), maxLines = 1)
    }
}

/** «● Dati in tempo reale · aggiornati alle 17:28». */
@Composable
fun PillolaTempoReale(testo: String, modifier: Modifier = Modifier, vivo: Boolean = true) {
    val p = colori
    Row(
        modifier.heightIn(min = 30.dp).background(p.tonale, RoundedCornerShape(15.dp)).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Verde solo se i dati sono davvero dal vivo.
        Box(Modifier.size(8.dp).background(if (vivo) p.linea else p.suTonale.copy(alpha = 0.35f), CircleShape))
        Text(testo, style = stile(12, FontWeight.Medium, p.suTonale), maxLines = righe(1), overflow = TextOverflow.Ellipsis)
    }
}

/** Quante righe per un testo che di solito sta in [n]: con i caratteri grandi una in più, invece dei puntini. */
@Composable
fun righe(n: Int): Int = if (LocalDensity.current.fontScale >= 1.4f) n + 1 else n

/** Chip di scelta da 32 dp (filtri dei risultati, tipi di treno). */
@Composable
fun ChipScelta(testo: String, scelto: Boolean, onClick: () -> Unit) {
    val p = colori
    Box(
        Modifier.heightIn(min = 32.dp).clip(RoundedCornerShape(16.dp)).background(if (scelto) p.selezione else p.chip)
            .selectable(selected = scelto, role = Role.Checkbox, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(testo, style = stile(14, FontWeight.Medium, if (scelto) p.suSelezione else p.suChip), maxLines = 1)
    }
}

/** Chip tonale da 36 dp (Successivi, Primo e ultimo, Il mio mattino). */
@Composable
fun ChipTonale(testo: String, onClick: () -> Unit) {
    val p = colori
    Box(
        Modifier.heightIn(min = 36.dp).clip(RoundedCornerShape(18.dp)).background(p.tonale)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(testo, style = stile(13, FontWeight.Medium, p.suTonale), maxLines = 1)
    }
}

/** Stato del binario come nelle tavole: confermato (pieno), cambiato (arancione col vecchio barrato), previsto (solo bordo). */
/** Il riquadro piccolo del binario (20 dp), con il vecchio barrato accanto se è cambiato. */
@Composable
fun RiquadroBinarioPiccolo(numero: String, stato: StatoBinario, prima: String? = null) {
    val p = colori
    val (sfondo, bordo, testo) = when (stato) {
        StatoBinario.CONFERMATO -> Triple(p.tonale, p.tonale, p.suTonale)
        StatoBinario.CAMBIATO -> Triple(p.avvisoSfondo, p.avvisoBordo, p.avviso)
        StatoBinario.PREVISTO -> Triple(Color.Transparent, p.bordo, p.testo2)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (!prima.isNullOrEmpty()) Text(prima, style = stile(12, colore = p.testo2, barrato = true))
        Box(
            Modifier.widthIn(min = 26.dp).heightIn(min = 20.dp).background(sfondo, RoundedCornerShape(6.dp))
                .border(1.dp, bordo, RoundedCornerShape(6.dp)).padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(numero, style = stile(12, FontWeight.Bold, testo), maxLines = 1)
        }
    }
}

/** Titolo grande delle sezioni (28 sp, grassetto). */
@Composable
fun TitoloGrande(testo: String, modifier: Modifier = Modifier) {
    Text(
        testo,
        style = stile(28, FontWeight.Bold, colori.testo, spaziatura = -0.3f),
        modifier = modifier.semantics { heading() },
    )
}

/** Titolo di sezione (16 sp, medio) con un collegamento a destra. */
@Composable
fun TitoloSezioneLink(testo: String, link: String? = null, onLink: () -> Unit = {}) {
    val p = colori
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            testo,
            style = stile(16, FontWeight.Medium, p.testo),
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        if (link != null) {
            Text(
                link,
                style = stile(14, FontWeight.Medium, p.primario),
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onLink),
            )
        }
    }
}

/** Elenco a schede unite con 1 dp di divisore, angoli da 16 dp. */
@Composable
fun ElencoUnito(modifier: Modifier = Modifier, contenuto: @Composable () -> Unit) {
    val p = colori
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.divisore)
            .border(1.dp, p.divisore, RoundedCornerShape(16.dp)),
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) { contenuto() }
}

/** Una scheda bianca con bordo chiaro e angoli da 20 dp. */
fun Modifier.scheda(p: Palette, raggio: Dp = 20.dp): Modifier =
    this.clip(RoundedCornerShape(raggio)).background(p.superficie).border(1.dp, p.divisore, RoundedCornerShape(raggio))

/**
 * Il nome di una tratta con la freccia disegnata come nelle tavole («Roma → Torino»): il carattere → dei
 * caratteri di sistema è più piccolo di quello delle tavole.
 */
@Composable
fun TestoTratta(nome: String, stile: TextStyle, modifier: Modifier = Modifier, righe: Int = 1) {
    if (" → " !in nome) {
        Text(nome, style = stile, maxLines = righe, overflow = TextOverflow.Ellipsis, modifier = modifier)
        return
    }
    // La freccia è un'icona dentro il testo: il testo va a capo o si accorcia tutto insieme, come nelle tavole.
    val testo = buildAnnotatedString {
        nome.split(" → ").forEachIndexed { i, parte ->
            if (i > 0) {
                append(" ")
                appendInlineContent(FRECCIA, "→")
                append(" ")
            }
            append(parte)
        }
    }
    val freccia = mapOf(
        FRECCIA to InlineTextContent(Placeholder(0.95.em, 1.em, PlaceholderVerticalAlign.TextCenter)) {
            Icon(Icone.Freccia, contentDescription = null, tint = stile.color, modifier = Modifier.fillMaxSize())
        },
    )
    Text(
        testo, style = stile, maxLines = righe, overflow = TextOverflow.Ellipsis, inlineContent = freccia,
        modifier = modifier.semantics { contentDescription = nome },
    )
}

private const val FRECCIA = "freccia"
