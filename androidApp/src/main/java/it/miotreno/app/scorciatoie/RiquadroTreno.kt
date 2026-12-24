package it.miotreno.app.scorciatoie

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import it.miotreno.app.MainActivity
import it.miotreno.app.R
import it.miotreno.app.app
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import it.miotreno.core.voce.Assistente
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

/**
 * Tavola M3-ControlliRapidi: il prossimo treno della prima tratta nelle Impostazioni rapide («Casa → Lavoro»,
 * «8:15 · bin. 7 · +3′»); dopo le 13 il ritorno. Un tocco apre Il tuo mattino.
 */
class RiquadroTreno : TileService() {
    private val ambito = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var lavoro: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        Testi.lingua = Lingua.daCodice(Locale.getDefault().language)
        val salvata = app.dati.tratte().firstOrNull()
        if (salvata == null) {
            mostra(Testi.t(Chiave.APP_NOME), Testi.t(Chiave.PROSSIMI_TRENI), attivo = false)
            return
        }
        val tratta = salvata.versoDelMomento(adessoMs(), app.dati.ritornoDalle13)
        // Mentre arrivano i dati resta l'ultimo stato, se è recente.
        val ultimo = ultimoStato?.takeIf { it.first == tratta.id && adessoMs() - it.third < 3 * 60_000L }
        mostra(tratta.nomeBreve, ultimo?.second ?: "…", attivo = true)
        lavoro?.cancel()
        lavoro = ambito.launch {
            val risposta = withTimeoutOrNull(12_000) {
                Assistente(app.leFrecce, app.viaggiaTreno, app.calendarioScioperi).prossimo(tratta, null)
            }
            val stato = if (risposta?.titolo != null) risposta.breve else "–"
            if (risposta?.titolo != null) ultimoStato = Triple(tratta.id, stato, adessoMs())
            mostra(tratta.nomeBreve, stato, attivo = true)
        }
    }

    override fun onStopListening() {
        lavoro?.cancel()
        super.onStopListening()
    }

    override fun onDestroy() {
        ambito.cancel()
        super.onDestroy()
    }

    private fun mostra(nome: String, stato: String, attivo: Boolean) {
        val riquadro = qsTile ?: return
        riquadro.icon = Icon.createWithResource(this, R.drawable.ic_notifica)
        riquadro.state = if (attivo) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        // Prima di Android 10 non c'è la seconda riga: l'ora e il binario vanno nel nome.
        if (Build.VERSION.SDK_INT >= 29) {
            riquadro.label = nome
            riquadro.subtitle = stato
        } else {
            riquadro.label = if (attivo) stato else nome
        }
        riquadro.contentDescription = "$nome, $stato"
        riquadro.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        super.onClick()
        val intento = Intent(this, MainActivity::class.java)
            .putExtra(MainActivity.APRI, MainActivity.APRI_MATTINO)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 41, intento, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intento)
        }
    }

    companion object {
        /** Tratta, stato e quando: evita il «…» se si riaprono subito le Impostazioni rapide. */
        private var ultimoStato: Triple<String, String, Long>? = null

        fun componente(context: android.content.Context) = ComponentName(context, RiquadroTreno::class.java)
    }
}
