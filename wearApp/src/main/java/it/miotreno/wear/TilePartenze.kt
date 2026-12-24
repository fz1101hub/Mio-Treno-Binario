package it.miotreno.wear

import androidx.concurrent.futures.SuspendToFutureAdapter
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.ListenableFuture
import it.miotreno.core.schermate.CorsaBreve
import it.miotreno.core.schermate.PaginaPolso
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.Dispatchers

/**
 * Il riquadro della tavola M3-Orologio: scorrendo dal quadrante, le prossime due partenze della tratta con ritardo e
 * binario, e «Segui» per ricevere gli avvisi. Tocca per aprire l'app.
 */
class TilePartenze : TileService() {
    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> =
        SuspendToFutureAdapter.launchFuture(Dispatchers.Main) {
            val pagina = prossimiAlPolso(application as MioTrenoWear, 2)
            TileBuilders.Tile.Builder()
                .setResourcesVersion(VERSIONE_RISORSE)
                .setFreshnessIntervalMillis(5 * 60 * 1000L)
                .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(layout(pagina)))
                .build()
        }

    override fun onTileResourcesRequest(
        requestParams: RequestBuilders.ResourcesRequest,
    ): ListenableFuture<ResourceBuilders.Resources> =
        SuspendToFutureAdapter.launchFuture(Dispatchers.Main) {
            ResourceBuilders.Resources.Builder().setVersion(VERSIONE_RISORSE).build()
        }

    private fun layout(pagina: PaginaPolso): LayoutElementBuilders.LayoutElement {
        val titolo = pagina.titolo
        val colonna = LayoutElementBuilders.Column.Builder()
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .addContent(testo((titolo ?: Testi.t(Chiave.APP_NOME)).uppercase(), 12f, MENTA, grassetto = true))
            .addContent(spazio(4f))
        when {
            titolo == null -> colonna.addContent(testo(Testi.t(Chiave.APRI_PREFERITI), 12f, BIANCO, righe = 4))
            pagina.errore -> colonna.addContent(testo(Testi.t(Chiave.ERRORE_RETE), 12f, BIANCO, righe = 3))
            pagina.corse.isEmpty() -> colonna.addContent(testo(Testi.t(Chiave.NESSUN_TRENO), 12f, BIANCO, righe = 3))
            else -> {
                prima(colonna, pagina.corse.first())
                pagina.corse.getOrNull(1)?.let { dopo ->
                    colonna.addContent(spazio(5f))
                    colonna.addContent(linea())
                    colonna.addContent(spazio(5f))
                    colonna.addContent(
                        riga(
                            testo("${dopo.ora} ${dopo.sigla} ", 13f, BIANCO),
                            testo(dopo.ritardoTesto, 13f, dopo.gravita.argb, grassetto = true),
                        ),
                    )
                }
                // «Segui» solo con una tratta salvata: con una stazione non si sa dove scendi.
                if ((application as MioTrenoWear).dati.tratte().isNotEmpty()) {
                    colonna.addContent(spazio(8f))
                    colonna.addContent(pulsanteSegui())
                }
            }
        }
        return LayoutElementBuilders.Box.Builder()
            .setWidth(DimensionBuilders.expand())
            .setHeight(DimensionBuilders.expand())
            .setModifiers(ModifiersBuilders.Modifiers.Builder().setClickable(tocco("apri", segui = false)).build())
            .addContent(colonna.build())
            .build()
    }

    private fun prima(colonna: LayoutElementBuilders.Column.Builder, c: CorsaBreve) {
        colonna.addContent(
            riga(testo(c.ora, 32f, BIANCO, grassetto = true), larghezza(6f), testo(c.ritardoTesto, 20f, c.gravita.argb, grassetto = true)),
        )
        colonna.addContent(testo(c.sotto, 14f, GRIGIO))
    }

    private fun pulsanteSegui(): LayoutElementBuilders.LayoutElement =
        LayoutElementBuilders.Box.Builder()
            .setHeight(DimensionBuilders.dp(32f))
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setClickable(tocco("segui", segui = true))
                    .setBackground(
                        ModifiersBuilders.Background.Builder().setColor(argb(VERDE))
                            .setCorner(ModifiersBuilders.Corner.Builder().setRadius(DimensionBuilders.dp(16f)).build()).build(),
                    )
                    .setPadding(ModifiersBuilders.Padding.Builder().setStart(DimensionBuilders.dp(18f)).setEnd(DimensionBuilders.dp(18f)).build())
                    .build(),
            )
            .addContent(testo(Testi.t(Chiave.POLSO_SEGUI), 13f, BIANCO, grassetto = true))
            .build()

    private fun tocco(id: String, segui: Boolean): ModifiersBuilders.Clickable {
        val attivita = ActionBuilders.AndroidActivity.Builder().setPackageName(packageName).setClassName(MainActivity::class.java.name)
        if (segui) attivita.addKeyToExtraMapping(MainActivity.SEGUI, ActionBuilders.booleanExtra(true))
        return ModifiersBuilders.Clickable.Builder()
            .setId(id)
            .setOnClick(ActionBuilders.LaunchAction.Builder().setAndroidActivity(attivita.build()).build())
            .build()
    }

    private fun riga(vararg elementi: LayoutElementBuilders.LayoutElement): LayoutElementBuilders.LayoutElement {
        val r = LayoutElementBuilders.Row.Builder().setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
        elementi.forEach { r.addContent(it) }
        return r.build()
    }

    private fun testo(contenuto: String, dimensione: Float, colore: Int, grassetto: Boolean = false, righe: Int = 1) =
        LayoutElementBuilders.Text.Builder()
            .setText(contenuto)
            .setMaxLines(righe)
            .setFontStyle(
                LayoutElementBuilders.FontStyle.Builder()
                    .setSize(DimensionBuilders.sp(dimensione))
                    .setColor(argb(colore))
                    .setWeight(if (grassetto) LayoutElementBuilders.FONT_WEIGHT_BOLD else LayoutElementBuilders.FONT_WEIGHT_NORMAL)
                    .build(),
            )
            .build()

    private fun linea() = LayoutElementBuilders.Box.Builder()
        .setWidth(DimensionBuilders.dp(110f)).setHeight(DimensionBuilders.dp(1f))
        .setModifiers(
            ModifiersBuilders.Modifiers.Builder().setBackground(ModifiersBuilders.Background.Builder().setColor(argb(0xFF3A4742.toInt())).build()).build(),
        )
        .build()

    private fun spazio(altezza: Float) =
        LayoutElementBuilders.Spacer.Builder().setHeight(DimensionBuilders.dp(altezza)).build()

    private fun larghezza(valore: Float) =
        LayoutElementBuilders.Spacer.Builder().setWidth(DimensionBuilders.dp(valore)).build()

    private companion object {
        const val VERSIONE_RISORSE = "2"
        const val BIANCO = 0xFFFFFFFF.toInt()
        const val GRIGIO = 0xFFC9D6CF.toInt()
        const val MENTA = 0xFF7EE2B0.toInt()
        const val VERDE = 0xFF1E5A44.toInt()
    }
}
