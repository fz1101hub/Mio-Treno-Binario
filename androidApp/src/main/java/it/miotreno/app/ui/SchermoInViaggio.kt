package it.miotreno.app.ui

import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.miotreno.app.MioTrenoApp
import it.miotreno.app.posizione.PosizioneTelefono
import it.miotreno.app.segui.ServizioSegui
import it.miotreno.core.funzioni.Funzione
import it.miotreno.core.linee.Uscita
import it.miotreno.core.schermate.AdessoFinestrino
import it.miotreno.core.schermate.ApriPianoB
import it.miotreno.core.schermate.ConsiglioUscita
import it.miotreno.core.schermate.FinestrinoPronto
import it.miotreno.core.schermate.SchedaFinestrino
import it.miotreno.core.schermate.SchedaPianoB
import it.miotreno.core.schermate.testoStima
import it.miotreno.core.seguito.FermataViaggio
import it.miotreno.core.seguito.Seguito
import it.miotreno.core.seguito.StatoViaggio
import it.miotreno.core.seguito.TipoFermataViaggio
import it.miotreno.core.seguito.TrenoSeguito
import it.miotreno.core.stima.Stima
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

class AzioniInViaggio(
    val onIndietro: () -> Unit = {},
    val onInterrompi: () -> Unit = {},
    val onAggiorna: () -> Unit = {},
    val onStima: (Boolean) -> Unit = {},
    val onSveglia: (Boolean) -> Unit = {},
    val onPianoB: () -> Unit = {},
    val onAvvisa: () -> Unit = {},
    val onFinestrino: () -> Unit = {},
    val onUscita: (Uscita) -> Unit = {},
)

/** «In viaggio» come nella tavola M3-InViaggio. */
@Composable
fun ContenutoInViaggio(
    v: StatoViaggio,
    stimaAccesa: Boolean,
    stimaTitolo: String,
    stimaSotto: String,
    sveglia: Boolean,
    azioni: AzioniInViaggio,
    /** «Regionale 3214 soppresso»: con «Piano B» acceso, l'invito a vedere le alternative. */
    pianoB: String? = null,
    /** Il treno è in ritardo: il pulsante per avvisare chi aspetta. */
    avvisa: Boolean = false,
    /** Quello che si vede fra poco e la prossima galleria; null se non si sa dove passa il treno. */
    fuori: AdessoFinestrino? = null,
    /** Prima di salire: «Sali in testa». */
    uscita: ConsiglioUscita? = null,
    /** Appena scesi: la stazione di cui chiedere l'uscita, e la risposta già data. */
    chiediUscita: String? = null,
    uscitaSegnata: Uscita? = null,
    /** Arrivato: non si segue più, resta in vista per un'ora. */
    finito: Boolean = false,
    /** Sotto la sveglia: le notifiche sono spente, quindi non suonerebbe. */
    avviso: @Composable () -> Unit = {},
) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        Row(
            Modifier.fillMaxWidth().height(64.dp).padding(start = 4.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            PulsanteIcona(Icone.Indietro, Testi.t(Chiave.INDIETRO), azioni.onIndietro, tinta = p.testo)
            Text(Testi.t(Chiave.IN_VIAGGIO), style = stile(20, FontWeight.Medium, p.testo), modifier = Modifier.weight(1f))
            Box(
                Modifier.height(48.dp).clip(RoundedCornerShape(24.dp)).clickable(role = Role.Button, onClick = azioni.onInterrompi)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(Testi.t(if (finito) Chiave.FATTO else Chiave.INTERROMPI), style = stile(14, FontWeight.Medium, if (finito) p.primario else p.errore))
            }
        }
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).scheda(p, 20.dp)) {
                Column(Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(v.treno, style = stile(13, colore = p.testo2))
                    Text(v.titolo, style = stile(30, FontWeight.Bold, p.testo).copy(lineHeight = 34.5.sp))
                    v.arrivo?.let { Text(it, style = stile(14, colore = p.testo2)) }
                    val prossima = v.prossima
                    if (prossima != null) {
                        Box(Modifier.padding(vertical = 6.dp).fillMaxWidth().height(1.dp).background(p.divisore))
                        Text(Testi.t(Chiave.PROSSIMA_FERMATA_TITOLO), style = stile(13, colore = p.testo2))
                        Text(
                            buildAnnotatedString {
                                val prevista = v.prossimaPrevista
                                if (prevista != null && prevista != v.prossimaProgrammata) {
                                    append(Testi.t(Chiave.LUOGO_ALLE, prossima, "").trimEnd() + " ")
                                    withStyle(SpanStyle(color = p.avviso, fontWeight = FontWeight.Bold)) { append(prevista) }
                                    append(" ")
                                    withStyle(SpanStyle(fontSize = 13.sp, fontWeight = FontWeight.Normal, color = p.testo2, textDecoration = TextDecoration.LineThrough)) {
                                        append(v.prossimaProgrammata ?: "")
                                    }
                                } else {
                                    append(Testi.t(Chiave.LUOGO_ALLE, prossima, v.prossimaProgrammata ?: ""))
                                }
                            },
                            style = stile(16, FontWeight.Medium, p.testo),
                        )
                    }
                }
                DivisoreTratteggiato(14.dp)
                if (v.soppresso) {
                    ColonnaRitardo("", Testi.t(Chiave.SOPPRESSO).uppercase(), p.errore, larghezza = 92.dp, dimensione = 13)
                } else {
                    ColonnaRitardo(
                        Testi.t(Chiave.VOCE_RITARDO), numeroRitardo(v.ritardo), coloreRitardo(p, v.ritardo),
                        larghezza = 92.dp, dimensione = 32, nota = Testi.t(Chiave.UFFICIALE),
                    )
                }
            }
            if (pianoB != null) InvitoPianoB(pianoB, azioni.onPianoB)
            if (chiediUscita != null) DomandaUscita(chiediUscita, uscitaSegnata, azioni.onUscita)
            if (uscita != null) SchedaUscita(uscita)
            if (fuori != null) SchedaAdesso(fuori, azioni.onFinestrino)
            if (avvisa) PulsanteContorno(Testi.t(Chiave.AVVISA_CHI_ASPETTA), Icone.Condividi, azioni.onAvvisa, Modifier.fillMaxWidth())
            if (!v.concluso) {
                RigaScelta(Icone.Segnaposto, stimaTitolo, stimaSotto, stimaAccesa, Testi.t(Chiave.STIMA_TITOLO), tonale = true, onCambia = azioni.onStima)
                RigaScelta(
                    Icone.Sveglia, Testi.t(Chiave.SVEGLIA_PRIMA_DI, v.scendi), Testi.t(Chiave.SVEGLIA_PRIMA_SOTTO), sveglia,
                    Testi.t(Chiave.OPZ_SVEGLIA), tonale = false, onCambia = azioni.onSveglia,
                )
                if (sveglia) avviso()
            }
            if (v.fermate.isNotEmpty()) {
                Column(Modifier.padding(top = 4.dp)) {
                    v.fermate.forEachIndexed { i, f -> RigaFermataViaggio(f, ultima = i == v.fermate.lastIndex) }
                }
            }
            if (!finito) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(Testi.t(Chiave.SCHERMATA_BLOCCO), style = stile(12, colore = p.testo2))
                Row(
                    Modifier.fillMaxWidth().scheda(p, 20.dp).padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(Modifier.size(32.dp).background(p.marchio, RoundedCornerShape(9.dp)), contentAlignment = Alignment.Center) {
                        Icon(Icone.Treno, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(v.notificaTitolo, style = stile(14, FontWeight.Medium, p.testo))
                        Text(v.notificaTesto, style = stile(13, colore = p.testo2))
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            PulsanteTesto(Testi.t(Chiave.AGGIORNA), azioni.onAggiorna)
                            PulsanteTesto(Testi.t(Chiave.INTERROMPI), azioni.onInterrompi)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PulsanteTesto(testo: String, onClick: () -> Unit) {
    Box(
        Modifier.height(40.dp).clip(RoundedCornerShape(20.dp)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(testo, style = stile(14, FontWeight.Medium, colori.primario))
    }
}

@Composable
private fun RigaScelta(
    icona: ImageVector,
    titolo: String,
    sotto: String,
    acceso: Boolean,
    descrizione: String,
    tonale: Boolean,
    onCambia: (Boolean) -> Unit,
) {
    val p = colori
    val forma = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().clip(forma)
            .then(if (tonale) Modifier.background(p.barra) else Modifier.background(p.superficie).border(1.dp, p.divisore, forma))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icona, contentDescription = null, tint = p.suTonale, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(titolo, style = stile(14, FontWeight.Bold, p.testo))
            Text(sotto, style = stile(12, colore = p.testo2))
        }
        Interruttore(acceso, descrizione, onCambia)
    }
}

@Composable
private fun RigaFermataViaggio(f: FermataViaggio, ultima: Boolean) {
    val p = colori
    val passata = f.tipo == TipoFermataViaggio.PASSATA
    val colore = if (passata) p.testo2 else p.testo
    val bordo = if (passata) p.bordo else p.linea
    val pieno = when (f.tipo) {
        TipoFermataViaggio.PASSATA -> p.bordo
        TipoFermataViaggio.TUA, TipoFermataViaggio.PROSSIMA -> p.linea
        TipoFermataViaggio.DOPO -> p.superficie
    }
    val forte = f.tipo == TipoFermataViaggio.TUA || f.tipo == TipoFermataViaggio.PROSSIMA
    Row(Modifier.fillMaxWidth().heightIn(min = 38.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(f.ora, style = stile(14, FontWeight.Bold, colore, cifreUguali = true), modifier = Modifier.widthIn(min = 40.dp), maxLines = 1, softWrap = false)
        Column(Modifier.width(14.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(12.dp).clip(CircleShape).background(bordo).padding(3.dp).clip(CircleShape).background(pieno))
            Box(Modifier.width(2.dp).weight(1f).background(if (ultima) Color.Transparent else bordo))
        }
        Text(
            f.nome,
            style = stile(14, if (forte) FontWeight.Bold else FontWeight.Medium, colore),
            modifier = Modifier.weight(1f).padding(bottom = 6.dp),
        )
        when (f.tipo) {
            TipoFermataViaggio.PROSSIMA -> Text(Testi.t(Chiave.ETICHETTA_PROSSIMA), style = stile(12, FontWeight.Bold, p.avviso))
            TipoFermataViaggio.TUA -> Text(Testi.t(Chiave.SCENDI_QUI), style = stile(12, FontWeight.Bold, p.suTonale))
            else -> {}
        }
    }
}

/**
 * In viaggio collegata ai dati: il treno seguito (o, per l'anteprima, quello che si sta per seguire), aggiornato ogni
 * minuto; la stima dalla posizione e la sveglia si accendono e spengono qui.
 */
@Composable
fun SchermataInViaggio(app: MioTrenoApp, anteprima: TrenoSeguito?, onIndietro: () -> Unit, onPianoB: (ApriPianoB) -> Unit = {}) {
    val contesto = LocalContext.current
    val statoApp by app.stato.collectAsStateWithLifecycle()
    var locale by remember(anteprima) { mutableStateOf(anteprima) }
    val seguito = remember(statoApp) { app.dati.trenoSeguito(adessoMs()) }
    // Appena arrivati resta in vista: com'è andata, e dov'era l'uscita.
    val finito = remember(statoApp) { if (seguito == null) app.dati.appenaFinito(adessoMs()) else null }
    val treno = locale ?: seguito ?: finito
    // In galleria: l'ultimo dato letto da chi segue il treno.
    var andamento by remember(treno?.numero, treno?.dataPartenzaMs) { mutableStateOf(treno?.let(app::ultimoDi)) }
    var errore by remember { mutableStateOf(false) }
    var stima by remember { mutableStateOf<Int?>(null) }
    var giro by remember { mutableIntStateOf(0) }

    MentreSiVede(treno?.numero, treno?.dataPartenzaMs, giro) {
        val t = treno ?: return@MentreSiVede
        while (true) {
            try {
                andamento = Seguito.andamento(app.viaggiaTreno, t)
                errore = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Senza rete resta l'ultimo dato.
                errore = true
            }
            delay(60_000)
        }
    }
    val a = andamento
    LaunchedEffect(a, treno?.opzioni?.stima) {
        stima = null
        if (a == null || treno?.opzioni?.stima != true) return@LaunchedEffect
        try {
            val tu = PosizioneTelefono.attuale(contesto) ?: return@LaunchedEffect
            stima = Stima.stima(app.viaggiaTreno, a, tu, adessoMs())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Lontano dalla linea o senza posizione: niente stima.
        }
    }
    val cambia: (TrenoSeguito) -> Unit = { nuovo ->
        if (locale != null) locale = nuovo else app.dati.segui(nuovo)
    }
    val posizione = rememberPermesso(*PERMESSI_POSIZIONE) { dato ->
        if (dato) treno?.let { cambia(it.copy(opzioni = it.opzioni.copy(stima = true))) }
    }
    val conNotifiche = rememberConNotifiche()

    val interrompi: () -> Unit = {
        if (locale == null) {
            app.dati.smettiDiSeguire()
            ServizioSegui.ferma(contesto)
        }
        onIndietro()
    }
    if (treno == null || a == null) {
        Column(Modifier.fillMaxSize().background(colori.sfondo)) {
            TestataIndietro(Testi.t(Chiave.IN_VIAGGIO), onIndietro, sottotitolo = treno?.let { it.sigla + " → " + it.destinazione })
            when {
                treno == null -> Messaggio(Testi.t(Chiave.NESSUN_TRENO_SEGUITO))
                errore -> {
                    Box(Modifier.weight(1f)) { Messaggio(Testi.t(Chiave.ERRORE_RETE), Testi.t(Chiave.RIPROVA)) { giro++ } }
                    PulsanteContorno(Testi.t(Chiave.INTERROMPI), null, interrompi, Modifier.fillMaxWidth().padding(16.dp))
                }
                else -> Attesa()
            }
        }
        return
    }
    var finestrino by remember(treno.numero, treno.dataPartenzaMs) { mutableStateOf<FinestrinoPronto?>(null) }
    var alFinestrino by rememberSaveable { mutableStateOf(false) }
    val custode = rememberSaveableStateHolder()
    var minuto by remember { mutableIntStateOf(0) }
    LaunchedEffect(a, treno.sali, treno.scendi) { finestrino = SchedaFinestrino.perSeguito(treno, a) ?: finestrino }
    // I minuti che mancano si contano anche fra un aggiornamento e l'altro, e senza rete.
    MentreSiVede(treno.numero) {
        while (true) {
            delay(15_000)
            minuto++
        }
    }
    // Appena scesi si chiede dov'era l'uscita; la risposta resta in vista finché non si chiude la pagina.
    var chiesta by remember(treno.numero, treno.dataPartenzaMs) { mutableStateOf<String?>(null) }
    var segnata by remember(treno.numero, treno.dataPartenzaMs) { mutableStateOf<Uscita?>(null) }
    val f = finestrino
    if (segnata == null && locale == null) chiesta = SchedaFinestrino.chiediUscita(f, treno, a, app.dati)
    if (alFinestrino && f != null) {
        SopraFinestrino(remember(f) { SchedaFinestrino.pagina(f, treno, a, app.dati) }) { alFinestrino = false }
        return
    }
    val v = Seguito.statoViaggio(treno, a)
    val salito = Seguito.salito(a, treno)
    val minuti = stima
    val stimaScritta = testoStima(treno, a, minuti)
    // «Avvisa chi ti aspetta»: il messaggio pronto, quando il treno è in ritardo o soppresso.
    val messaggio = Seguito.messaggio(treno, a)
    // Tornando da «Dal finestrino» la pagina è dove la si era lasciata.
    custode.SaveableStateProvider("pagina") {
        ContenutoInViaggio(
            v = v,
            stimaAccesa = treno.opzioni.stima,
            stimaTitolo = stimaScritta.titolo,
            stimaSotto = stimaScritta.sotto,
            sveglia = treno.opzioni.sveglia,
            azioni = AzioniInViaggio(
                onIndietro = onIndietro,
                onFinestrino = { alFinestrino = true },
                onUscita = { dove ->
                    segnata = dove
                    SchedaFinestrino.segnaUscita(f, treno, a, app.dati, dove)
                },
                onInterrompi = interrompi,
                onAggiorna = { giro++ },
                onStima = { acceso ->
                    if (acceso && !PosizioneTelefono.permesso(contesto)) {
                        posizione()
                    } else {
                        cambia(treno.copy(opzioni = treno.opzioni.copy(stima = acceso)))
                    }
                },
                onSveglia = { acceso ->
                    val nuovo = treno.copy(opzioni = treno.opzioni.copy(sveglia = acceso))
                    if (acceso) conNotifiche { cambia(nuovo) } else cambia(nuovo)
                },
                onPianoB = { SchedaPianoB.indirizzo(treno, a)?.let { SchedaPianoB.daIndirizzo(it) }?.let(onPianoB) },
                onAvvisa = {
                    messaggio?.let { m ->
                        val invio = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, m)
                        runCatching { contesto.startActivity(Intent.createChooser(invio, null)) }
                    }
                },
            ),
            avvisa = messaggio != null,
            fuori = if (f == null || v.concluso) null else remember(f, minuto) { SchedaFinestrino.adesso(f, adessoMs()) },
            uscita = if (salito || v.concluso) null else SchedaFinestrino.consiglio(f, treno, a, app.dati),
            chiediUscita = chiesta,
            uscitaSegnata = segnata,
            finito = locale == null && finito != null,
            pianoB = if (app.dati.attiva(Funzione.PIANO_B)) SchedaPianoB.invito(treno, a) else null,
            avviso = { RiquadroNotificheSpente() },
        )
    }
}
