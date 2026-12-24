package it.miotreno.app.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import it.miotreno.app.MioTrenoApp
import it.miotreno.app.ui.SchermataWidget
import it.miotreno.app.ui.TemaMioTreno
import it.miotreno.app.ui.colori

/** Le scelte di un widget già sulla Home: si apre tenendolo premuto (o quando lo si aggiunge). */
class AttivitaWidget : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val esito = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        // Uscendo senza cambiare niente il widget resta com'è.
        setResult(Activity.RESULT_OK, esito)
        enableEdgeToEdge()
        val app = application as MioTrenoApp
        setContent {
            val chiaroScuro by app.locali.chiaroScuro.collectAsState()
            TemaMioTreno(chiaroScuro) {
                Box(Modifier.fillMaxSize().background(colori.sfondo).safeDrawingPadding()) {
                    SchermataWidget(app, id, onIndietro = { finish() })
                }
            }
        }
    }
}
