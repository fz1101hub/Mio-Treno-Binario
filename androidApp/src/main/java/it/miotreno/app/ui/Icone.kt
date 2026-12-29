package it.miotreno.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Le icone delle tavole «Stile Binario 2.0», copiate dai loro SVG: 24×24, tratto di 2, estremi tondi.
 * Tracciati ricavati dai disegni delle tavole; lo script che li ha generati non è nel repository, si modificano qui.
 */
object Icone {
    val Indietro: ImageVector by lazy { icona("Indietro", "M19 12H5M11 6l-6 6 6 6") }
    val Avanti: ImageVector by lazy { icona("Avanti", "M9 6l6 6-6 6") }
    val Sinistra: ImageVector by lazy { icona("Sinistra", "M15 6l-6 6 6 6") }
    val Treno: ImageVector by lazy { icona("Treno", "M8 3h8a3 3 0 0 1 3 3v8a3 3 0 0 1 -3 3h-8a3 3 0 0 1 -3 -3v-8a3 3 0 0 1 3 -3z", "M5 10h14M9 21l1.5-4M15 21l-1.5-4") }
    val TrenoLogo: ImageVector by lazy { icona("TrenoLogo", "M8 3h8a3 3 0 0 1 3 3v8a3 3 0 0 1 -3 3h-8a3 3 0 0 1 -3 -3v-8a3 3 0 0 1 3 -3z", "M5 10h14M9 21l1.5-4M15 21l-1.5-4M8.5 13.5h.01M15.5 13.5h.01") }
    val Giu: ImageVector by lazy { icona("Giu", "M6 9l6 6 6-6") }
    val Cerca: ImageVector by lazy { icona("Cerca", "M4.5 11a6.5 6.5 0 1 0 13 0a6.5 6.5 0 1 0 -13 0z", "M16 16l4.5 4.5") }
    val Allarme: ImageVector by lazy { icona("Allarme", "M12 3l10 18H2z", "M12 10v5M12 18h.01") }
    val Campanella: ImageVector by lazy { icona("Campanella", "M6 16v-5a6 6 0 0 1 12 0v5l2 2H4zM10 21h4") }
    val Freccia: ImageVector by lazy { icona("Freccia", "M5 12h14M13 6l6 6-6 6") }
    val Persona: ImageVector by lazy { icona("Persona", "M8 8a4 4 0 1 0 8 0a4 4 0 1 0 -8 0z", "M4 21a8 8 0 0 1 16 0") }
    val Stella: ImageVector by lazy { icona("Stella", "M12 3.5l2.6 5.3 5.9.9-4.3 4.1 1 5.8-5.2-2.7-5.2 2.7 1-5.8L3.5 9.7l5.9-.9z") }
    val Percorso: ImageVector by lazy { icona("Percorso", "M3.5 18a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0z", "M15.5 6a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0z", "M8.5 18H15a3 3 0 0 0 0-6H9a3 3 0 0 1 0-6h6.5") }
    val Stazione: ImageVector by lazy { icona("Stazione", "M8.5 7a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0 -7 0z", "M5 21a7 7 0 0 1 14 0") }
    val Esterno: ImageVector by lazy { icona("Esterno", "M14 4h6v6M20 4l-9 9M18 14v5a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h5") }
    val Info: ImageVector by lazy { icona("Info", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0z", "M12 11v5M12 8h.01") }
    val Cuore: ImageVector by lazy { icona("Cuore", "M12 20s-7-4.4-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 10c0 5.6-7 10-7 10z") }
    val Bici: ImageVector by lazy { icona("Bici", "M2 17a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0 -7 0z", "M15 17a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0 -7 0z", "M5.5 17l4-8h6l3 8M9.5 9L8 6H6M15.5 9l-3 8") }
    val Microfono: ImageVector by lazy { icona("Microfono", "M12 3h0a3 3 0 0 1 3 3v5a3 3 0 0 1 -3 3h0a3 3 0 0 1 -3 -3v-5a3 3 0 0 1 3 -3z", "M5 11a7 7 0 0 0 14 0M12 18v3") }
    val Inverti: ImageVector by lazy { icona("Inverti", "M7 4v16M3 8l4-4 4 4M17 20V4M13 16l4 4 4-4") }
    val Sedia: ImageVector by lazy { icona("Sedia", "M10.5 4.5a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0 -3 0z", "M12 7v6h5l2 5M12 10H8M10 13a5 5 0 1 0 5 6") }
    val Segnalibro: ImageVector by lazy { icona("Segnalibro", "M6 3h12v18l-6-4-6 4z") }
    val Condividi: ImageVector by lazy { icona("Condividi", "M3.5 12a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0z", "M15.5 6a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0z", "M15.5 18a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0z", "M8.2 10.8l7.6-3.6M8.2 13.2l7.6 3.6") }
    val Piu: ImageVector by lazy { icona("Piu", "M12 5v14M5 12h14") }
    val Calendario: ImageVector by lazy { icona("Calendario", "M5 5h14a2 2 0 0 1 2 2v12a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-12a2 2 0 0 1 2 -2z", "M3 10h18M8 3v4M16 3v4") }
    val Casa: ImageVector by lazy { icona("Casa", "M3 11l9-7 9 7M5 10v10h14V10") }
    val Spunta: ImageVector by lazy { icona("Spunta", "M5 12l5 5L20 7") }
    val Filtri: ImageVector by lazy { icona("Filtri", "M4 6h16M7 12h10M10 18h4") }
    val Ricarica: ImageVector by lazy { icona("Ricarica", "M20 11a8 8 0 1 0-2.3 5.7M20 4v7h-7") }
    val Aggiorna: ImageVector by lazy { icona("Aggiorna", "M20 12a8 8 0 1 1-2.3-5.7M20 4v5h-5") }
    val Sedile: ImageVector by lazy { icona("Sedile", "M6 4v9h10l2 7M6 13l-1 7M10 9h6") }
    val Mirino: ImageVector by lazy { icona("Mirino", "M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z", "M12 2v3M12 19v3M2 12h3M19 12h3", "M5 12a7 7 0 1 0 14 0a7 7 0 1 0 -14 0z") }
    val Sole: ImageVector by lazy { icona("Sole", "M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z", "M12 2v3M12 19v3M2 12h3M19 12h3M4.9 4.9l2.1 2.1M17 17l2.1 2.1M4.9 19.1L7 17M17 7l2.1-2.1") }
    val Wifi: ImageVector by lazy { icona("Wifi", "M2 9a15 15 0 0 1 20 0M5 12.5a10 10 0 0 1 14 0M8.5 16a5 5 0 0 1 7 0M12 19.5h.01") }
    val Tazza: ImageVector by lazy { icona("Tazza", "M4 9h12v5a5 5 0 0 1-5 5H9a5 5 0 0 1-5-5zM16 11h2a2 2 0 0 1 0 4h-2M8 3v3M12 3v3") }
    val Luogo: ImageVector by lazy { icona("Luogo", "M12 21s-7-6.2-7-11.5a7 7 0 0 1 14 0C19 14.8 12 21 12 21z", "M9.5 9.5a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0z") }
    val Matita: ImageVector by lazy { icona("Matita", "M4 20h4L19 9l-4-4L4 16z") }
    val Cestino: ImageVector by lazy { icona("Cestino", "M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13") }
    val Valigia: ImageVector by lazy { icona("Valigia", "M5 7h14a2 2 0 0 1 2 2v9a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-9a2 2 0 0 1 2 -2z", "M9 7V5a1 1 0 0 1 1-1h4a1 1 0 0 1 1 1v2M3 13h18") }
    val Grafico: ImageVector by lazy { icona("Grafico", "M4 20V10M10 20V4M16 20v-7M22 20H2") }
    val CalendarioNota: ImageVector by lazy { icona("CalendarioNota", "M5 5h14a2 2 0 0 1 2 2v12a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-12a2 2 0 0 1 2 -2z", "M3 10h18M8 3v4M16 3v4M8 15h3") }
    val Avviso: ImageVector by lazy { icona("Avviso", "M12 3l9 16H3z", "M12 10v4M12 17h.01") }
    val Orologio: ImageVector by lazy { icona("Orologio", "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0z", "M12 7.5V12l3 2") }
    val Mondo: ImageVector by lazy { icona("Mondo", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0z", "M3 12h18M12 3a14 14 0 0 1 0 18M12 3a14 14 0 0 0 0 18") }
    val Finestrino: ImageVector by lazy { icona("Finestrino", "M6 4h12a3 3 0 0 1 3 3v10a3 3 0 0 1 -3 3H6a3 3 0 0 1 -3 -3V7a3 3 0 0 1 3 -3z", "M3 15l5-5 4 4 3-3 6 5") }
    val Galleria: ImageVector by lazy { icona("Galleria", "M4 20v-8a8 8 0 0 1 16 0v8", "M8.5 20v-7.5a3.5 3.500 0 0 1 7 0V20", "M2 20h20") }
    val Acqua: ImageVector by lazy { icona("Acqua", "M3 9c3-3 6-3 9 0s6 3 9 0", "M3 16c3-3 6-3 9 0s6 3 9 0") }
    val Monte: ImageVector by lazy { icona("Monte", "M2 19l7-13 4 7 2-3 7 9z") }
    val Castello: ImageVector by lazy { icona("Castello", "M4 20V6h3v2h3V6h4v2h3V6h3v14z", "M10 20v-4a2 2 0 0 1 4 0v4") }
    val Chiudi: ImageVector by lazy { icona("Chiudi", "M6 6l12 12M18 6L6 18") }
    val Scudo: ImageVector by lazy { icona("Scudo", "M12 3l7 3v5c0 4.5-3 8.5-7 10-4-1.5-7-5.5-7-10V6z", "M9 12l2 2 4-4") }
    val Ombrello: ImageVector by lazy { icona("Ombrello", "M3 12a9 9 0 0 1 18 0zM12 12v7a2 2 0 0 1-4 0") }
    val Pedone: ImageVector by lazy { icona("Pedone", "M11 4a2 2 0 1 0 4 0a2 2 0 1 0 -4 0z", "M10 22l2-7-3-3 1-5 4 3 3 1M9 12l-3 3") }
    val Bus: ImageVector by lazy { icona("Bus", "M6 4h12a2 2 0 0 1 2 2v11H4V6a2 2 0 0 1 2-2z", "M4 11h16M7 17v3M17 17v3M8 14h.01M16 14h.01") }
    val Battello: ImageVector by lazy { icona("Battello", "M3 14h18l-2.5 5h-13zM7 14V8h7l3 6M10 8V4") }
    val Sveglia: ImageVector by lazy { icona("Sveglia", "M4 13a8 8 0 1 0 16 0a8 8 0 1 0 -16 0z", "M12 9v4l2 2M5 3L2 6M22 6l-3-3") }
    val Segnaposto: ImageVector by lazy { icona("Segnaposto", "M12 21s-6-5.5-6-11a6 6 0 0 1 12 0c0 5.5-6 11-6 11z", "M10 10a2 2 0 1 0 4 0a2 2 0 1 0 -4 0z") }
    val Biglietto: ImageVector by lazy { icona("Biglietto", "M4 8a2 2 0 0 0 0 4v4h16v-4a2 2 0 0 0 0-4V4H4z", "M12 6v8") }
    val Fumetto: ImageVector by lazy { icona("Fumetto", "M21 12a8 8 0 0 1-11.6 7.1L4 20l1.2-4.4A8 8 0 1 1 21 12z") }
    val Interruttore: ImageVector by lazy { icona("Interruttore", "M9 6h6a6 6 0 0 1 6 6v0a6 6 0 0 1 -6 6h-6a6 6 0 0 1 -6 -6v0a6 6 0 0 1 6 -6z", "M12 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z") }
    val Campanello: ImageVector by lazy { icona("Campanello", "M6 8a6 6 0 0 1 12 0c0 7 3 9 3 9H3s3-2 3-9M10 21h4") }
    val Mattino: ImageVector by lazy { icona("Mattino", "M8 12a4 4 0 1 0 8 0a4 4 0 1 0 -8 0z", "M12 2v2M12 20v2M2 12h2M20 12h2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4") }
    val Orario: ImageVector by lazy { icona("Orario", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0z", "M12 7v5l3 2") }
    val CuorePieno: ImageVector by lazy { icona("CuorePieno", "M12 20s-7-4.4-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 10c0 5.6-7 10-7 10z", pieni = listOf("M12 20s-7-4.4-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 10c0 5.6-7 10-7 10z")) }
    val StellaPieno: ImageVector by lazy { icona("StellaPieno", "M12 3.5l2.6 5.3 5.9.9-4.3 4.1 1 5.8-5.2-2.7-5.2 2.7 1-5.8L3.5 9.7l5.9-.9z", pieni = listOf("M12 3.5l2.6 5.3 5.9.9-4.3 4.1 1 5.8-5.2-2.7-5.2 2.7 1-5.8L3.5 9.7l5.9-.9z")) }
    val SegnalibroPieno: ImageVector by lazy { icona("SegnalibroPieno", "M6 3h12v18l-6-4-6 4z", pieni = listOf("M6 3h12v18l-6-4-6 4z")) }

    private fun icona(nome: String, vararg tratti: String, pieni: List<String> = emptyList()): ImageVector =
        ImageVector.Builder(name = nome, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            .apply {
                for (d in tratti) {
                    addPath(
                        pathData = addPathNodes(d),
                        stroke = SolidColor(Color.Black),
                        strokeLineWidth = 2f,
                        strokeLineCap = StrokeCap.Round,
                        strokeLineJoin = StrokeJoin.Round,
                    )
                }
                for (d in pieni) addPath(pathData = addPathNodes(d), fill = SolidColor(Color.Black))
            }
            .build()
}
