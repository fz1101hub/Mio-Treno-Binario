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
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.Dispatchers

/**
 * Tile "Prossimi treni": scorrendo dal quadrante, le prossime due partenze della stazione preferita
 * con ritardo e binario. Tocca per aprire l'app.
 */
class TilePartenze : TileService() {
    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> =
        SuspendToFutureAdapter.launchFuture(Dispatchers.Main) {
            val prossimi = Prossimi.carica(application as MioTrenoWear, 2)
            TileBuilders.Tile.Builder()
                .setResourcesVersion(VERSIONE_RISORSE)
                .setFreshnessIntervalMillis(5 * 60 * 1000L)
                .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(layout(prossimi)))
                .build()
        }

    override fun onTileResourcesRequest(
        requestParams: RequestBuilders.ResourcesRequest,
    ): ListenableFuture<ResourceBuilders.Resources> =
        SuspendToFutureAdapter.launchFuture(Dispatchers.Main) {
            ResourceBuilders.Resources.Builder().setVersion(VERSIONE_RISORSE).build()
        }

    private fun layout(prossimi: Prossimi): LayoutElementBuilders.LayoutElement {
        val colonna = LayoutElementBuilders.Column.Builder()
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .addContent(testo(prossimi.stazione?.nomeBello ?: Testi.t(Chiave.APP_NOME), 13f, 0xFF7EE2B0.toInt(), grassetto = true))
        when {
            prossimi.stazione == null -> colonna.addContent(testo(Testi.t(Chiave.APRI_PREFERITI), 12f, BIANCO))
            prossimi.errore -> colonna.addContent(testo(Testi.t(Chiave.ERRORE_RETE), 12f, BIANCO))
            prossimi.righe.isEmpty() -> colonna.addContent(testo(Testi.t(Chiave.NESSUN_TRENO), 12f, BIANCO))
            else -> prossimi.righe.forEachIndexed { i, riga ->
                colonna.addContent(spazio(if (i == 0) 6f else 8f))
                colonna.addContent(
                    LayoutElementBuilders.Row.Builder()
                        .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
                        .addContent(testo(riga.orario, if (i == 0) 24f else 18f, BIANCO, grassetto = true))
                        .addContent(larghezza(6f))
                        .addContent(testo(ritardoBreve(riga), if (i == 0) 18f else 14f, coloreRitardo(riga), grassetto = true))
                        .build(),
                )
                val sotto = listOfNotNull(riga.luogoBello, riga.binario?.let { Testi.t(Chiave.BINARIO, it) }).joinToString(" · ")
                colonna.addContent(testo(sotto, 12f, GRIGIO))
            }
        }
        val apri = ModifiersBuilders.Clickable.Builder()
            .setId("apri")
            .setOnClick(
                ActionBuilders.LaunchAction.Builder()
                    .setAndroidActivity(
                        ActionBuilders.AndroidActivity.Builder()
                            .setPackageName(packageName)
                            .setClassName(MainActivity::class.java.name)
                            .build(),
                    )
                    .build(),
            )
            .build()
        return LayoutElementBuilders.Box.Builder()
            .setWidth(DimensionBuilders.expand())
            .setHeight(DimensionBuilders.expand())
            .setModifiers(ModifiersBuilders.Modifiers.Builder().setClickable(apri).build())
            .addContent(colonna.build())
            .build()
    }

    private fun testo(contenuto: String, dimensione: Float, colore: Int, grassetto: Boolean = false) =
        LayoutElementBuilders.Text.Builder()
            .setText(contenuto)
            .setMaxLines(1)
            .setFontStyle(
                LayoutElementBuilders.FontStyle.Builder()
                    .setSize(DimensionBuilders.sp(dimensione))
                    .setColor(argb(colore))
                    .setWeight(if (grassetto) LayoutElementBuilders.FONT_WEIGHT_BOLD else LayoutElementBuilders.FONT_WEIGHT_NORMAL)
                    .build(),
            )
            .build()

    private fun spazio(altezza: Float) =
        LayoutElementBuilders.Spacer.Builder().setHeight(DimensionBuilders.dp(altezza)).build()

    private fun larghezza(valore: Float) =
        LayoutElementBuilders.Spacer.Builder().setWidth(DimensionBuilders.dp(valore)).build()

    private companion object {
        const val VERSIONE_RISORSE = "1"
        const val BIANCO = 0xFFFFFFFF.toInt()
        const val GRIGIO = 0xFFB9C9C1.toInt()
    }
}
