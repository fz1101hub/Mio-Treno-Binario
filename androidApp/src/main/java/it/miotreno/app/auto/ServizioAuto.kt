package it.miotreno.app.auto

import androidx.core.content.ContextCompat
import android.content.pm.PackageManager
import android.Manifest
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.fonti.TabelloneCompleto
import android.content.Intent
import android.net.Uri
import android.text.SpannableStringBuilder
import androidx.car.app.CarToast
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarIcon
import androidx.car.app.model.CarLocation
import androidx.car.app.model.Distance
import androidx.car.app.model.DistanceSpan
import androidx.car.app.model.Metadata
import androidx.car.app.model.Place
import androidx.car.app.model.PlaceListMapTemplate
import androidx.car.app.model.PlaceMarker
import androidx.core.graphics.drawable.IconCompat
import it.miotreno.app.R
import it.miotreno.app.posizione.PosizioneTelefono
import it.miotreno.app.segui.ServizioSegui
import it.miotreno.core.schermate.CorsaBreve
import it.miotreno.core.schermate.GravitaRitardo
import it.miotreno.core.schermate.Polso
import it.miotreno.core.stima.Posizione
import it.miotreno.core.stima.Stima
import it.miotreno.core.tratte.Tratta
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
 * Android Auto (categoria POI): le tue stazioni con la mappa e, toccandone una, le prossime partenze con ritardo e
 * binario, «Naviga» e «Segui». Pensato per chi va in stazione in macchina: solo elenchi, niente da digitare.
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

/** Una stazione dell'elenco: dov'è, quanto è lontana e il prossimo treno della tua tratta. */
private class StazioneAuto(val stazione: Stazione, val dove: Posizione?, val km: Double?, val tratta: Tratta?, val destinazione: Boolean, var prossimo: CorsaBreve? = null)

/**
 * «Le tue stazioni» (tavola M3-AndroidAuto): elenco con la mappa accanto, la più vicina in alto, con il prossimo treno
 * della tratta. La posizione si usa solo se è già consentita, e non esce dal telefono.
 */
class SchermoStazioni(contesto: CarContext) : Screen(contesto) {
    private var elenco: List<StazioneAuto>? = null
    private var tu: Posizione? = null

    init {
        lifecycleScope.launch {
            elenco = carica()
            invalidate()
            while (true) {
                for (s in elenco.orEmpty()) {
                    val tratta = s.tratta ?: continue
                    try {
                        s.prossimo = Polso.treni(carContext.app.leFrecce, carContext.app.viaggiaTreno, tratta, 1).firstOrNull()?.let { Polso.corsa(it) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // Senza rete resta quello di prima.
                    }
                }
                invalidate()
                delay(60_000)
            }
        }
    }

    private suspend fun carica(): List<StazioneAuto> {
        val app = carContext.app
        val adesso = adessoMs()
        val tratte = app.dati.tratte().map { it.versoDelMomento(adesso, app.dati.ritornoDalle13) }
        val stazioni = (tratte.map { it.da } + app.dati.stazioniPreferite() + tratte.map { it.a } + listOfNotNull(app.dati.ultimaStazione)).distinctBy { it.codice }.take(MASSIMO)
        tu = PosizioneTelefono.attuale(carContext)
        return stazioni.map { s ->
            val dove = try {
                app.viaggiaTreno.posizioneStazione(s.codice)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            StazioneAuto(
                s, dove, tu?.let { t -> dove?.let { Stima.distanzaKm(t, it) } }, tratte.firstOrNull { it.da.codice == s.codice }, tratte.any { it.a.codice == s.codice },
            )
        }.sortedBy { it.km ?: Double.MAX_VALUE }
    }

    override fun onGetTemplate(): Template {
        val stazioni = elenco
        val modello = PlaceListMapTemplate.Builder().setTitle(Testi.t(Chiave.AUTO_STAZIONI)).setHeaderAction(Action.APP_ICON).setCurrentLocationEnabled(precisa())
        if (stazioni == null) return modello.setLoading(true).build()
        val righe = ItemList.Builder()
        if (stazioni.isEmpty()) righe.setNoItemsMessage(Testi.t(Chiave.NESSUNA_PREFERITA))
        stazioni.forEachIndexed { i, s -> righe.addItem(riga(i, s)) }
        return modello.setItemList(righe.build()).build()
    }

    /** Il punto blu sulla mappa vuole la posizione precisa: con quella approssimativa Android Auto darebbe errore. */
    private fun precisa(): Boolean =
        tu != null && ContextCompat.checkSelfPermission(carContext, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun riga(i: Int, s: StazioneAuto): Row {
        val riga = Row.Builder().setTitle(s.stazione.nomeBello).setBrowsable(true).setOnClickListener { screenManager.push(SchermoPartenze(carContext, s.stazione, s.dove, s.tratta)) }
        val testo = SpannableStringBuilder()
        s.km?.let { km ->
            testo.append(" ", DistanceSpan.create(Distance.create(Math.round(km * 10) / 10.0, Distance.UNIT_KILOMETERS_P1)), Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            testo.append(" · ")
        }
        val p = s.prossimo
        when {
            // «Reg 3214 · 8:15 (+3′) · bin. 7», in giallo se ritarda: si capisce anche senza colori.
            p != null -> {
                val treno = listOfNotNull(p.sigla, p.ora + (p.ritardoTesto.takeIf { p.soppresso || (p.ritardo ?: 0) > 0 }?.let { " ($it)" } ?: ""), p.binario?.let { Testi.t(Chiave.BINARIO, it) }).joinToString(" · ")
                val colore = when (p.gravita) {
                    GravitaRitardo.MOLTO -> CarColor.RED
                    GravitaRitardo.POCO -> CarColor.YELLOW
                    else -> CarColor.DEFAULT
                }
                testo.append(treno, ForegroundCarColorSpan.create(colore), Spanned.SPAN_INCLUSIVE_EXCLUSIVE)
            }
            s.destinazione -> testo.append(Testi.t(Chiave.AUTO_DESTINAZIONE))
            else -> testo.append(Testi.t(Chiave.AUTO_PARTENZE))
        }
        riga.addText(testo)
        s.dove?.let { d ->
            val segno = PlaceMarker.Builder().setLabel((i + 1).toString()).setColor(if (i == 0) CarColor.GREEN else CarColor.BLUE).build()
            riga.setMetadata(Metadata.Builder().setPlace(Place.Builder(CarLocation.create(d.lat, d.lon)).setMarker(segno).build()).build())
        }
        return riga.build()
    }

    private companion object {
        /** Android Auto ne mostra sei. */
        const val MASSIMO = 6
    }
}

/**
 * Le prossime partenze di una stazione, aggiornate ogni minuto finché lo schermo è aperto. Android Auto conta come una
 * schermata nuova ogni elenco con titoli diversi, e dopo cinque chiude l'app: il titolo di una riga è solo ora e
 * destinazione (il ritardo sta sotto), e i treni partiti si cambiano al massimo [CAMBI] volte.
 */
class SchermoPartenze(
    contesto: CarContext, private val stazione: Stazione, private val dove: Posizione?, private val tratta: Tratta?,
) : Screen(contesto) {
    private var righe: List<RigaTabellone>? = null
    private var errore = false
    private var cambi = 0

    /** I treni da mostrare: quelli nuovi finché si può, poi gli stessi con il ritardo di adesso. */
    private fun mostra(nuove: List<RigaTabellone>) {
        val adesso = righe
        val prossime = nuove.take(MASSIMO)
        if (adesso == null || adesso.map(::titolo) == prossime.map(::titolo)) {
            righe = prossime
        } else if (cambi < CAMBI) {
            cambi++
            righe = prossime
        } else {
            righe = adesso.map { v -> nuove.firstOrNull { titolo(it) == titolo(v) } ?: v }
        }
    }

    private fun titolo(r: RigaTabellone) = "${r.orario}  ${r.luogoBello}"

    init {
        lifecycleScope.launch {
            while (true) {
                try {
                    mostra(TabelloneCompleto.carica(carContext.app.viaggiaTreno, carContext.app.monitorRfi, TipoTabellone.PARTENZE, stazione, adessoMs()))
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
        azioni()?.let { modello.setActionStrip(it) }
        val elenco = righe
        if (elenco == null && !errore) return modello.setLoading(true).build()
        val lista = ItemList.Builder()
        if (elenco.isNullOrEmpty()) {
            lista.setNoItemsMessage(Testi.t(if (errore) Chiave.ERRORE_RETE else Chiave.NESSUN_TRENO))
        } else {
            elenco.forEach { riga -> lista.addItem(riga(riga)) }
        }
        return modello.setSingleList(lista.build()).build()
    }

    /** «Naviga» apre l'app di mappe dell'auto; «Segui» accende gli avvisi per il prossimo treno della tratta. */
    private fun azioni(): ActionStrip? {
        val azioni = ActionStrip.Builder()
        val dove = dove
        if (dove != null) {
            val icona = CarIcon.Builder(IconCompat.createWithResource(carContext, R.drawable.ic_naviga)).build()
            azioni.addAction(
                Action.Builder().setIcon(icona).setOnClickListener {
                    runCatching { carContext.startCarApp(Intent(CarContext.ACTION_NAVIGATE, Uri.parse("geo:${dove.lat},${dove.lon}"))) }
                }.build(),
            )
        }
        if (tratta != null) azioni.addAction(Action.Builder().setTitle(Testi.t(Chiave.SEGUI)).setOnClickListener(::segui).build())
        return if (dove == null && tratta == null) null else azioni.build()
    }

    private fun segui() {
        val tratta = tratta ?: return
        val app = carContext.app
        lifecycleScope.launch {
            val treno = try {
                Polso.treni(app.leFrecce, app.viaggiaTreno, tratta, 1).firstOrNull()?.let { Polso.daSeguire(app.viaggiaTreno, it, tratta) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (treno != null) {
                app.dati.segui(treno)
                ServizioSegui.programmaDaLontano(carContext, treno)
            }
            val esito = if (treno != null) Testi.t(Chiave.TRENO_SEGUITO) + ": " + treno.sigla else Testi.t(Chiave.TRENO_NON_TROVATO)
            CarToast.makeText(carContext, esito, CarToast.LENGTH_LONG).show()
        }
    }

    private fun riga(r: RigaTabellone): Row {
        val (testoRitardo, colore) = when {
            r.soppresso -> Testi.t(Chiave.SOPPRESSO) to CarColor.RED
            r.ritardo <= 0 -> Testi.t(Chiave.IN_ORARIO) to CarColor.GREEN
            r.ritardo < 10 -> Testi.t(Chiave.RITARDO_MINUTI, r.ritardo.toString()) to CarColor.YELLOW
            else -> Testi.t(Chiave.RITARDO_MINUTI, r.ritardo.toString()) to CarColor.RED
        }
        val dettaglio = SpannableString(listOfNotNull(testoRitardo, r.sigla, r.binario?.let { Testi.t(Chiave.BINARIO, it) }).joinToString(" · "))
        dettaglio.setSpan(ForegroundCarColorSpan.create(colore), 0, testoRitardo.length, Spanned.SPAN_INCLUSIVE_EXCLUSIVE)
        return Row.Builder().setTitle(titolo(r)).addText(CarText.create(dettaglio)).build()
    }

    private companion object {
        const val MASSIMO = 6
        const val CAMBI = 3
    }
}
