package it.miotreno.app.auto

import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.fonti.TabelloneCompleto
import android.content.Intent
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.model.Action
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarText
import androidx.car.app.model.ForegroundCarColorSpan
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.validation.HostValidator
import androidx.lifecycle.lifecycleScope
import android.text.SpannableString
import android.text.Spanned
import it.miotreno.app.BuildConfig
import it.miotreno.app.MioTrenoApp
import it.miotreno.core.modello.RigaTabellone
import it.miotreno.core.modello.Stazione
import it.miotreno.core.modello.TipoTabellone
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Android Auto (categoria POI): le stazioni preferite e, toccandone una, le prossime partenze con
 * ritardo e binario. Pensato per chi va in stazione in macchina: solo liste, niente da digitare.
 */
class ServizioAuto : CarAppService() {
    override fun createHostValidator(): HostValidator =
        if (BuildConfig.DEBUG) {
            HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
        } else {
            HostValidator.Builder(applicationContext)
                .addAllowedHosts(androidx.car.app.R.array.hosts_allowlist_sample)
                .build()
        }

    override fun onCreateSession(): Session = object : Session() {
        override fun onCreateScreen(intent: Intent): Screen {
            Testi.lingua = Lingua.daCodice(Locale.getDefault().language)
            return SchermoStazioni(carContext)
        }
    }
}

private val CarContext.app: MioTrenoApp get() = applicationContext as MioTrenoApp

/** Le stazioni preferite (e l'ultima aperta, se non è tra le preferite). */
class SchermoStazioni(contesto: CarContext) : Screen(contesto) {
    override fun onGetTemplate(): Template {
        val dati = carContext.app.dati
        val stazioni = (dati.stazioniPreferite() + listOfNotNull(dati.ultimaStazione)).distinctBy { it.codice }
        val elenco = ItemList.Builder()
        if (stazioni.isEmpty()) {
            elenco.setNoItemsMessage(Testi.t(Chiave.NESSUNA_PREFERITA))
        }
        stazioni.take(6).forEach { s ->
            elenco.addItem(
                Row.Builder()
                    .setTitle(s.nomeBello)
                    .setBrowsable(true)
                    .setOnClickListener { screenManager.push(SchermoPartenze(carContext, s)) }
                    .build(),
            )
        }
        return ListTemplate.Builder()
            .setTitle(Testi.t(Chiave.APP_NOME))
            .setHeaderAction(Action.APP_ICON)
            .setSingleList(elenco.build())
            .build()
    }
}

/** Le prossime partenze di una stazione, aggiornate ogni minuto finché lo schermo è aperto. */
class SchermoPartenze(contesto: CarContext, private val stazione: Stazione) : Screen(contesto) {
    private var righe: List<RigaTabellone>? = null
    private var errore = false

    init {
        lifecycleScope.launch {
            while (true) {
                try {
                    righe = TabelloneCompleto.carica(carContext.app.viaggiaTreno, carContext.app.monitorRfi, TipoTabellone.PARTENZE, stazione, adessoMs())
                    errore = false
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (righe == null) errore = true
                }
                invalidate()
                delay(60_000)
            }
        }
    }

    override fun onGetTemplate(): Template {
        val modello = ListTemplate.Builder()
            .setTitle(stazione.nomeBello)
            .setHeaderAction(Action.BACK)
        val elenco = righe
        if (elenco == null && !errore) return modello.setLoading(true).build()
        val lista = ItemList.Builder()
        if (elenco.isNullOrEmpty()) {
            lista.setNoItemsMessage(Testi.t(if (errore) Chiave.ERRORE_RETE else Chiave.NESSUN_TRENO))
        } else {
            elenco.take(6).forEach { riga -> lista.addItem(riga(riga)) }
        }
        return modello.setSingleList(lista.build()).build()
    }

    private fun riga(r: RigaTabellone): Row {
        val (testoRitardo, colore) = when {
            r.soppresso -> Testi.t(Chiave.SOPPRESSO) to CarColor.RED
            r.ritardo <= 0 -> Testi.t(Chiave.IN_ORARIO) to CarColor.GREEN
            r.ritardo < 10 -> Testi.t(Chiave.RITARDO_MINUTI, r.ritardo.toString()) to CarColor.YELLOW
            else -> Testi.t(Chiave.RITARDO_MINUTI, r.ritardo.toString()) to CarColor.RED
        }
        val titolo = SpannableString("${r.orario}  $testoRitardo  ${r.luogoBello}")
        val inizio = r.orario.length + 2
        titolo.setSpan(ForegroundCarColorSpan.create(colore), inizio, inizio + testoRitardo.length, Spanned.SPAN_INCLUSIVE_EXCLUSIVE)
        val dettaglio = listOfNotNull(r.sigla, r.binario?.let { Testi.t(Chiave.BINARIO, it) }).joinToString(" · ")
        return Row.Builder()
            .setTitle(CarText.create(titolo))
            .addText(dettaglio)
            .build()
    }
}
