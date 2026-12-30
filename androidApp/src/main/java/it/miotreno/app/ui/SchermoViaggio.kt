package it.miotreno.app.ui

import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import it.miotreno.core.citta.RischioStrada
import it.miotreno.core.schermate.ConsiglioPosto
import it.miotreno.core.schermate.FinestrinoPronto
import it.miotreno.core.schermate.RigaUrbana
import it.miotreno.core.schermate.RischioVista
import it.miotreno.core.schermate.SchedaFinestrino
import it.miotreno.core.schermate.SchedaUrbana
import it.miotreno.core.schermate.StradaUrbana
import it.miotreno.core.schermate.ViaggioConCambio
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import it.miotreno.app.MioTrenoApp
import it.miotreno.core.modello.Andamento
import it.miotreno.core.agenda.Agenda
import it.miotreno.core.citta.TipoTratto
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.risultati.Risultati
import it.miotreno.core.risultati.SoluzioneViva
import it.miotreno.core.risultati.StatoCoincidenza
import it.miotreno.core.seguito.TrenoSeguito
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.delay

class AzioniViaggio(
    val onIndietro: () -> Unit = {},
    val onCondividi: () -> Unit = {},
    val onSeLaPerdi: (Int) -> Unit = {},
    val onPoi: () -> Unit = {},
    val onSegui: () -> Unit = {},
    val onSalva: () -> Unit = {},
    /** Un pezzo di strada in città, nelle mappe. */
    val onStrada: (RigaUrbana) -> Unit = {},
    /** Il mezzo in ritardo fa rischiare il treno: si prende l'altra strada, o lo si aspetta lo stesso. */
    val onCambiaStrada: () -> Unit = {},
    val onAspetta: () -> Unit = {},
    /** «Dal finestrino» del treno i. */
    val onFinestrino: (Int) -> Unit = {},
)

/** «Viaggio con cambio» come nella tavola M3-Viaggio; con [urbano] anche la strada fino alla stazione e quella dopo. */
@Composable
fun ContenutoViaggio(
    titolo: String,
    sottotitolo: String,
    tratti: List<TrattoScheda>,
    cambi: List<CambioViaggio>,
    azioni: AzioniViaggio,
    futuro: Boolean = false,
    urbano: StradaUrbana? = null,
    rischio: RischioVista? = null,
    /** Dove sedersi in ogni treno; null dove non si sa. */
    posti: List<ConsiglioPosto?> = emptyList(),
) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(Testi.t(if (urbano == null) Chiave.VIAGGIO_CON_CAMBIO else Chiave.VIAGGIO_PORTA), azioni.onIndietro) {
            PulsanteIcona(Icone.Condividi, Testi.t(Chiave.CONDIVIDI_DESCRIZIONE), azioni.onCondividi, tinta = p.testo)
        }
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                TestoTratta(titolo, stile(20, FontWeight.Bold, p.testo), righe = 2)
                Text(sottotitolo, style = stile(13, colore = p.testo2))
            }
            val treni: @Composable () -> Unit = {
                tratti.forEachIndexed { i, t ->
                    if (i > 0) cambi.getOrNull(i - 1)?.let { RiquadroCambio(it) { azioni.onSeLaPerdi(i - 1) } }
                    Column(Modifier.fillMaxWidth().scheda(p, 20.dp)) { RigaTrattoScheda(t, conLinea = false) }
                    posti.getOrNull(i)?.let { SchedaPosto(it) { azioni.onFinestrino(i) } }
                }
            }
            // Con un'altra strada da scegliere il resto non serve: si rivede dopo la scelta.
            if (rischio?.pulsante == null) SchedaStrada(urbano?.prima.orEmpty(), azioni.onStrada)
            if (rischio == null) treni() else RischioTreno(rischio, azioni.onCambiaStrada, azioni.onAspetta, treni)
            if (rischio?.pulsante != null) return@Column
            SchedaStrada(urbano?.dopo.orEmpty(), azioni.onStrada)
            urbano?.nota?.let { Text("$it.", style = stile(12, colore = p.testo2), modifier = Modifier.padding(horizontal = 2.dp)) }
            // Se la strada dopo il treno c'è già, le mappe non servono.
            if (tratti.isNotEmpty() && urbano?.dopo.isNullOrEmpty()) Column(
                Modifier.fillMaxWidth().scheda(p, 16.dp).clickable(role = Role.Button, onClick = azioni.onPoi)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(Testi.t(Chiave.POI_FINO_DESTINAZIONE), style = stile(12, colore = p.testo2))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icone.Luogo, contentDescription = null, tint = p.testo, modifier = Modifier.size(18.dp))
                    Text(Testi.t(Chiave.POI_GOOGLE_MAPS), style = stile(14, colore = p.testo), modifier = Modifier.weight(1f))
                    Icon(Icone.Esterno, contentDescription = null, tint = p.testo2, modifier = Modifier.size(18.dp))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (tratti.isNotEmpty()) Row(
                    Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(24.dp)).background(p.primario)
                        .clickable(role = Role.Button, onClick = azioni.onSegui),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(Testi.t(if (futuro) Chiave.AGENDA_AGGIUNGI_VIAGGIO else Chiave.SEGUI_IL_VIAGGIO), style = stile(15, FontWeight.Medium, p.suPrimario))
                }
                PulsanteContorno(Testi.t(Chiave.SALVA_ORARIO), null, azioni.onSalva, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun RiquadroCambio(c: CambioViaggio, onSeLaPerdi: () -> Unit) {
    val seLaPerdiOra = c.seLaPerdi
    val p = colori
    val (sfondo, bordo, testo) = when (c.fascia.stato) {
        StatoCoincidenza.REGGE -> Triple(p.reggeSfondo, p.reggeBordo, p.suTonale)
        StatoCoincidenza.RISCHIO -> Triple(p.avvisoSfondo, p.avvisoBordo, p.avviso)
        StatoCoincidenza.PERSA -> Triple(p.erroreSfondo, p.erroreBordo, p.erroreTesto)
        StatoCoincidenza.ORARIO -> Triple(p.neutroSfondo, p.divisore, p.testo2)
    }
    val allarme = c.fascia.stato == StatoCoincidenza.RISCHIO || c.fascia.stato == StatoCoincidenza.PERSA
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(sfondo).border(1.dp, bordo, RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(if (allarme) Icone.Allarme else Icone.Inverti, contentDescription = null, tint = testo, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(c.fascia.titolo, style = stile(14, FontWeight.Bold, testo))
            if (c.fascia.sotto.isNotEmpty()) Text(c.fascia.sotto + ".", style = stile(13, colore = testo))
            if (c.fascia.storico != null) {
                Text(c.fascia.storico + " " + Testi.t(Chiave.STATISTICHE_NON_UFFICIALI) + ".", style = stile(12, colore = testo))
            }
            if (seLaPerdiOra != null) {
                Text(
                    seLaPerdiOra,
                    style = stile(13, FontWeight.Bold, testo).copy(textDecoration = TextDecoration.Underline),
                    modifier = Modifier.padding(top = 4.dp).clip(RoundedCornerShape(4.dp)).clickable(role = Role.Button, onClick = onSeLaPerdi),
                )
            }
        }
    }
}

/**
 * Il viaggio con cambio collegato ai dati: ritardi e coincidenze di adesso (ViaggiaTreno), statistiche di Binario,
 * il treno dopo se la coincidenza salta (lefrecce.it), CO₂, Segui e Salva orario.
 */
@Composable
fun SchermataViaggio(
    app: MioTrenoApp,
    cercata: Soluzione,
    onAlternativa: (Soluzione) -> Unit,
    onAnteprima: (TrenoSeguito) -> Unit,
    onIndietro: () -> Unit,
) {
    val contesto = LocalContext.current
    var viva by remember { mutableStateOf<SoluzioneViva?>(null) }
    var andamenti by remember { mutableStateOf<List<Andamento?>>(emptyList()) }
    var alternative by remember { mutableStateOf<Map<Int, Soluzione>>(emptyMap()) }
    var co2 by remember { mutableStateOf<String?>(null) }
    var rischio by remember { mutableStateOf<RischioStrada?>(null) }
    // Presa un'altra strada fino alla stazione, il viaggio è quello; un mezzo che si vuole aspettare non si ripropone.
    var cambiata by rememberSaveable(stateSaver = ricordo(Soluzione.serializer())) { mutableStateOf<Soluzione?>(null) }
    var aspettata by rememberSaveable { mutableStateOf<Int?>(null) }
    val soluzione = cambiata ?: cercata

    MentreSiVede(soluzione) {
        // Senza ViaggiaTreno o lefrecce.it si vede l'orario della soluzione, o l'ultimo dato avuto.
        while (true) {
            ViaggioConCambio.scarica(app.leFrecce, app.viaggiaTreno, app.puntualita(), soluzione)?.let { d ->
                viva = d.viva
                andamenti = d.andamenti
                alternative = d.alternative
                co2 = d.co2
                rischio = d.rischio
            }
            if (Agenda.futuro(soluzione.partenzaMs, adessoMs())) break
            delay(60_000)
        }
    }

    var finestrini by remember { mutableStateOf<List<FinestrinoPronto?>>(emptyList()) }
    var alFinestrino by rememberSaveable { mutableStateOf<Int?>(null) }
    LaunchedEffect(soluzione, andamenti) { finestrini = soluzione.tratte.mapIndexed { i, t -> SchedaFinestrino.perTappa(t, andamenti.getOrNull(i)) } }
    val viste = remember(finestrini) {
        finestrini.mapIndexed { i, f ->
            val t = soluzione.tratte.getOrNull(i)
            if (f == null || t == null) null
            else SchedaFinestrino.pagina(f, t, app.dati)
        }
    }
    val custode = rememberSaveableStateHolder()
    alFinestrino?.let { viste.getOrNull(it) }?.let { pagina ->
        SopraFinestrino(pagina) { alFinestrino = null }
        return
    }
    val v = viva ?: SoluzioneViva(
        soluzione,
        soluzione.tratte.map { Risultati.tratto(it, null, false, null) },
        emptyList(),
    )
    val scheda = ViaggioConCambio.scheda(v, alternative, co2, app.dati.preferenzeViaggio.bici, adessoMs())
    val primo = andamenti.firstOrNull()
    var richiesta by remember { mutableStateOf<RichiestaSegui?>(null) }
    richiesta?.let { r ->
        FoglioAvvisami(app, r, onChiudi = { richiesta = null }) { t ->
            richiesta = null
            onAnteprima(t)
        }
    }

    val futuro = Agenda.futuro(soluzione.partenzaMs, adessoMs())
    // Tornando da «Dal finestrino» la pagina è dove la si era lasciata.
    custode.SaveableStateProvider("pagina") {
        ContenutoViaggio(
            titolo = scheda.titolo,
            sottotitolo = scheda.sottotitolo,
            tratti = scheda.tratti,
            cambi = scheda.cambi,
            futuro = futuro,
            posti = viste.map { it?.posto },
            urbano = scheda.urbano,
            rischio = rischio?.takeIf { it.mezzo.corsa?.partenza != aspettata }?.let { SchedaUrbana.rischio(it) },
            azioni = AzioniViaggio(
                onIndietro = onIndietro,
                onFinestrino = { alFinestrino = it },
                onCondividi = {
                    val testo = ViaggioConCambio.testoCondivisione(soluzione)
                    val invio = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, testo)
                    runCatching { contesto.startActivity(Intent.createChooser(invio, null)) }
                },
                onSeLaPerdi = { i -> alternative[i]?.let(onAlternativa) },
                onStrada = { r -> apriStrada(contesto, r.puntoDa, r.puntoA, aPiedi = r.tipo == TipoTratto.PIEDI) },
                onCambiaStrada = {
                    rischio?.altra?.let { altra ->
                        cambiata = ViaggioConCambio.conStrada(soluzione, altra)
                        viva = null
                        rischio = null
                    }
                },
                onAspetta = { aspettata = rischio?.mezzo?.corsa?.partenza },
                onPoi = {
                    apriMappe(contesto, NomiStazioni.bello(soluzione.destinazione) + " stazione", Percorso.PARTI_DA)
                },
                onSegui = {
                    if (futuro) {
                        val fatto = Agenda.aggiungi(app.dati, soluzione, adessoMs())
                        Toast.makeText(contesto, Testi.t(if (fatto) Chiave.AGENDA_AGGIUNTO else Chiave.TRENO_NON_TROVATO), Toast.LENGTH_SHORT).show()
                    } else if (primo == null) {
                        Toast.makeText(contesto, Testi.t(Chiave.TRENO_NON_TROVATO), Toast.LENGTH_SHORT).show()
                    } else {
                        // Si segue il primo treno; sceso al cambio, il servizio passa da solo a quello dopo.
                        richiesta = ViaggioConCambio.richiesta(v, primo)
                    }
                },
                onSalva = {
                    app.orari.salvaViaggio(v, adessoMs())
                    Toast.makeText(contesto, Testi.t(Chiave.ORARIO_SALVATO), Toast.LENGTH_SHORT).show()
                },
            ),
        )
    }
}
