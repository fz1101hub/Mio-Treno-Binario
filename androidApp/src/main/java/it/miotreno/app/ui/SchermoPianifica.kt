@file:OptIn(ExperimentalMaterial3Api::class)

package it.miotreno.app.ui

import androidx.compose.material3.SelectableDates
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.Saver
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.miotreno.app.MioTrenoApp
import it.miotreno.app.posizione.Indirizzi
import it.miotreno.app.posizione.PosizioneTelefono
import it.miotreno.core.citta.Luogo
import it.miotreno.core.fonti.ErroreFonte
import it.miotreno.core.funzioni.Funzione
import it.miotreno.core.modello.Stazione
import it.miotreno.core.ricerca.Dettato
import it.miotreno.core.schermate.ApriGita
import it.miotreno.core.schermate.PassandoPer
import it.miotreno.core.schermate.QuandoTorno
import it.miotreno.core.schermate.RicercaSoluzioni
import it.miotreno.core.schermate.SchedaPianifica
import it.miotreno.core.schermate.SostaViaggio
import it.miotreno.core.schermate.TipoViaggio
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import it.miotreno.core.testi.TestoRitardo
import it.miotreno.core.tratte.ProssimiTreni
import it.miotreno.core.tratte.ProssimoTreno
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Un verso del viaggio: da dove, per dove, il giorno (da oggi) e l'ora scelta (null = adesso); con [entro] è l'ora di arrivo. */
class VersoViaggio(val da: Stazione?, val a: Stazione?, val giorno: Int, val ora: Pair<Int, Int>?, val entro: Boolean = false, val via: SostaViaggio? = null) {
    /** L'istante da cercare. */
    fun quandoMs(): Long = SchedaPianifica.quandoMs(giorno, ora?.first, ora?.second, adessoMs())
}

/** La ricerca in corso nella sezione Pianifica: resta mentre si va avanti e indietro tra le schermate. */
class PianoViaggio {
    var da by mutableStateOf<Stazione?>(null)
    var a by mutableStateOf<Stazione?>(null)

    /** Il giorno scelto, come data: riaprendo l'app dopo mezzanotte «domani» non si sposta avanti. Null = oggi. */
    private var data by mutableStateOf<Int?>(null)

    /** Giorni da oggi: 0 = oggi, 1 = domani… */
    var giorno: Int
        get() = data?.let { (it - oggi()).coerceAtLeast(0) } ?: 0
        set(valore) {
            data = if (valore <= 0) null else oggi() + valore
        }

    /** Ora e minuti scelti; null = adesso. */
    var ora by mutableStateOf<Pair<Int, Int>?>(null)

    /** [ora] è quella entro cui arrivare («Arrivo entro»), non quella di partenza. */
    var entro by mutableStateOf(false)

    /** L'ora scelta; con [entro] un'ora di oggi già passata è di domani. */
    fun scegliOra(scelta: Pair<Int, Int>?, entro: Boolean) {
        ora = scelta
        this.entro = entro && scelta != null
        if (scelta != null && entro) giorno = SchedaPianifica.giornoEntro(giorno, scelta.first, scelta.second, adessoMs())
    }

    /** «Andata e ritorno» invece di «Solo andata». */
    var andataRitorno by mutableStateOf(false)

    /** «Con una tappa»: dove ci si ferma (null = ancora da scegliere) e per quanti minuti. */
    private var conTappa by mutableStateOf(false)
    var tappa by mutableStateOf<Stazione?>(null)
    var sosta by mutableStateOf(SostaViaggio.PREDEFINITI)

    /** La pillola: una sola scelta. Con una tappa si cerca per ora di partenza. */
    var tipo: TipoViaggio
        get() = if (conTappa) TipoViaggio.CON_TAPPA else if (andataRitorno) TipoViaggio.ANDATA_RITORNO else TipoViaggio.SOLO_ANDATA
        set(valore) {
            andataRitorno = valore == TipoViaggio.ANDATA_RITORNO
            conTappa = valore == TipoViaggio.CON_TAPPA
            if (conTappa && entro) scegliOra(null, false)
        }

    /** Si può cercare: ci sono le stazioni che servono. */
    val completo: Boolean get() = da != null && a != null && (!conTappa || tappa != null)

    /** La tappa è una stazione da cui già si parte o si arriva. */
    val tappaUguale: Boolean get() = conTappa && tappa?.codice.let { it != null && (it == da?.codice || it == a?.codice) }

    /** Il giorno e l'ora scelti per il ritorno; null = quelli proposti. */
    var tornaScelto: QuandoTorno?
        get() = torna?.let { (data, q) -> q.copy(giorno = (data - oggi()).coerceAtLeast(0)) }
        set(valore) {
            torna = valore?.let { oggi() + it.giorno to it }
        }
    private var torna by mutableStateOf<Pair<Int, QuandoTorno>?>(null)

    /** Nei risultati di un'andata e ritorno si guarda il ritorno. */
    var alRitorno by mutableStateOf(false)

    /** Quando si torna: mai prima dell'andata; null con «Solo andata». */
    val ritorno: QuandoTorno? get() = if (andataRitorno) SchedaPianifica.ritorno(tornaScelto, giorno, ora?.first, ora?.second, adessoMs()) else null

    /** Il verso da cercare adesso: l'andata, o il ritorno se nei risultati si guarda quello. */
    val verso: VersoViaggio
        get() {
            val r = ritorno
            return if (r != null && alRitorno) VersoViaggio(a, da, r.giorno, r.ora to r.minuto)
            else VersoViaggio(da, a, giorno, ora, entro, tappa?.takeIf { conTappa }?.let { SostaViaggio(it, sosta) })
        }

    fun scambia() {
        val x = da
        da = a
        a = x
    }

    /** Una gita da «Dove vado in giornata»: andata e ritorno nello stesso giorno. */
    fun apri(g: ApriGita) {
        da = g.da
        a = g.a
        giorno = g.giorno
        ora = g.ora to g.minuto
        entro = false
        tipo = TipoViaggio.ANDATA_RITORNO
        alRitorno = false
        tornaScelto = g.ritorno
    }

    /** Da adesso, oggi, solo andata (dalle scorciatoie dell'icona). */
    fun adesso() {
        giorno = 0
        ora = null
        entro = false
        tipo = TipoViaggio.SOLO_ANDATA
        alRitorno = false
    }

    /** «Oggi», «Domani» o «7 dicembre». */
    fun testoGiorno(): String = SchedaPianifica.testoGiorno(giorno, adessoMs())

    /** «Adesso», «8:30» o «Entro le 9:30». */
    fun testoOra(): String = SchedaPianifica.campoOra(ora?.first, ora?.second, entro)

    /** La ricerca del [verso]: tornando dal dettaglio o passando al ritorno i risultati (e quelli dopo) ci sono ancora. */
    fun ricerca(verso: VersoViaggio, nuova: () -> RicercaSoluzioni): RicercaSoluzioni {
        val chiave = listOf(verso.da?.codice, verso.a?.codice, oggi() + verso.giorno, verso.ora, verso.entro, verso.via?.dove?.codice, verso.via?.minuti).joinToString("|")
        val questa = ricerche.remove(chiave) ?: nuova()
        ricerche[chiave] = questa
        while (ricerche.size > 2) ricerche.remove(ricerche.keys.first())
        return questa
    }

    companion object {
        /** Le ultime due: l'andata e il ritorno. Restano anche se Android rifà la schermata (telefono girato, tema, caratteri). */
        private val ricerche = LinkedHashMap<String, RicercaSoluzioni>()

        /** Il giorno di oggi in Italia, contato dal 1970. */
        private fun oggi(): Int = OraRoma.daEpoch(adessoMs()).let { OraRoma.giorniDaData(it.anno, it.mese, it.giorno) }.toInt()

        /** Stazioni, giorno e ora restano anche se Android ricrea la schermata o chiude l'app in background. */
        val Ricordo: Saver<PianoViaggio, Any> = listSaver(
            save = { p ->
                listOf(
                    p.da?.codice.orEmpty(), p.da?.nome.orEmpty(), p.a?.codice.orEmpty(), p.a?.nome.orEmpty(), p.data ?: -1, p.ora?.first ?: -1, p.ora?.second ?: -1,
                    p.andataRitorno, p.alRitorno, p.torna?.first ?: -1, p.torna?.second?.ora ?: 0, p.torna?.second?.minuto ?: 0,
                    p.entro, p.conTappa, p.sosta, p.tappa?.codice.orEmpty(), p.tappa?.nome.orEmpty(),
                )
            },
            restore = { v ->
                PianoViaggio().apply {
                    fun stazione(i: Int) = (v[i] as String).ifEmpty { null }?.let { Stazione(it, v[i + 1] as String) }
                    da = stazione(0)
                    a = stazione(2)
                    data = (v[4] as Int).takeIf { it >= 0 }
                    ora = (v[5] as Int).takeIf { it >= 0 }?.let { it to v[6] as Int }
                    andataRitorno = v[7] as Boolean
                    alRitorno = v[8] as Boolean
                    torna = (v[9] as Int).takeIf { it >= 0 }?.let { it to QuandoTorno(0, v[10] as Int, v[11] as Int) }
                    entro = v[12] as Boolean
                    conTappa = v[13] as Boolean
                    sosta = v[14] as Int
                    tappa = stazione(15)
                }
            },
        )
    }
}

/** Le azioni di Pianifica, tutte facoltative così le anteprime e i test non devono passarle. */
class AzioniPianifica(
    val onAvvisi: () -> Unit = {},
    val onDetta: () -> Unit = {},
    val onTreno: () -> Unit = {},
    val onStazione: () -> Unit = {},
    val onDa: () -> Unit = {},
    val onA: () -> Unit = {},
    val onVicina: () -> Unit = {},
    val onData: () -> Unit = {},
    val onOra: () -> Unit = {},
    val onTipo: (TipoViaggio) -> Unit = {},
    val onTappa: () -> Unit = {},
    val onSosta: (Int) -> Unit = {},
    val onDataRitorno: () -> Unit = {},
    val onOraRitorno: () -> Unit = {},
    val onPreferenze: () -> Unit = {},
    val onCerca: () -> Unit = {},
    val onVediTutte: () -> Unit = {},
    val onTratta: (String) -> Unit = {},
)

/** La schermata Pianifica come nella tavola M3-Pianifica, senza dati né rete: solo quello che si vede. */
@Composable
fun ContenutoPianifica(
    da: String?,
    a: String?,
    data: String,
    ora: String,
    tratte: List<RigaTrattaBreve>,
    avvisiNuovi: Boolean,
    azioni: AzioniPianifica,
    scioperi: Int = 0,
    /** Il giorno e l'ora del ritorno; null = «Solo andata». */
    ritorno: Pair<String, String>? = null,
    /** «Con una tappa»: la stazione (null = da scegliere) e i minuti; null = senza. */
    tappa: Pair<String?, Int>? = null,
) {
    val p = colori
    val tipo = if (tappa != null) TipoViaggio.CON_TAPPA else if (ritorno != null) TipoViaggio.ANDATA_RITORNO else TipoViaggio.SOLO_ANDATA
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataMarchio(avvisiNuovi, azioni.onAvvisi, scioperi)
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TitoloGrande(Testi.t(Chiave.DOVE_ANDIAMO))
                    Text(Testi.t(Chiave.DOVE_ANDIAMO_SOTTO), style = stile(14, colore = p.testo2))
                }
                Column(
                    Modifier.width(64.dp).clip(RoundedCornerShape(18.dp)).background(p.tonale)
                        .clickable(role = Role.Button, onClick = azioni.onDetta)
                        .clearAndSetSemantics {
                            contentDescription = Testi.t(Chiave.DETTA_DESCRIZIONE)
                            role = Role.Button
                        }
                        .padding(top = 8.dp, bottom = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Icon(Icone.Microfono, contentDescription = null, tint = p.suTonale, modifier = Modifier.size(24.dp))
                    Text(Testi.t(Chiave.DETTA), style = stile(12, FontWeight.Medium, p.suTonale))
                }
            }
            Segmentato(
                voci = listOf(Testi.t(Chiave.SEG_VIAGGIO), Testi.t(Chiave.SEG_TRENO), Testi.t(Chiave.SEG_STAZIONE)),
                scelta = 0,
                descrizione = Testi.t(Chiave.CERCA_PER),
                onScegli = {
                    when (it) {
                        1 -> azioni.onTreno()
                        2 -> azioni.onStazione()
                    }
                },
            )
            CampoStazione(
                etichetta = Testi.t(Chiave.PARTENZA_DA),
                valore = da,
                segnaposto = Testi.t(Chiave.SCEGLI_STAZIONE),
                onClick = azioni.onDa,
                azione = { PulsanteIcona(Icone.Mirino, Testi.t(Chiave.USA_STAZIONE_VICINA), azioni.onVicina, tinta = p.primario) },
            )
            CampoStazione(
                etichetta = Testi.t(Chiave.ARRIVO_A),
                valore = a,
                segnaposto = Testi.t(Chiave.SCEGLI_STAZIONE),
                onClick = azioni.onA,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CampoTendina(Testi.t(Chiave.CAMPO_DATA), data, azioni.onData, Modifier.weight(1f))
                CampoTendina(Testi.t(Chiave.CAMPO_ORA), ora, azioni.onOra, Modifier.weight(1f))
            }
            if (ritorno != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CampoTendina(Testi.t(Chiave.RITORNO), ritorno.first, azioni.onDataRitorno, Modifier.weight(1f))
                    CampoTendina(Testi.t(Chiave.RITORNO_ORA), ritorno.second, azioni.onOraRitorno, Modifier.weight(1f))
                }
            }
            if (tappa != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CampoTendina(Testi.t(Chiave.TAPPA_DOVE), tappa.first ?: Testi.t(Chiave.SCEGLI_STAZIONE), azioni.onTappa, Modifier.weight(1.2f))
                    Tendina(PassandoPer.SOSTE, { PassandoPer.testoSosta(it) }, azioni.onSosta, Modifier.weight(1f)) { apri ->
                        CampoTendina(Testi.t(Chiave.TAPPA_QUANTO), PassandoPer.testoSosta(tappa.second), apri, Modifier.fillMaxWidth())
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tendina(TipoViaggio.entries, { it.nome }, azioni.onTipo, Modifier.weight(1f)) { apri ->
                    PillolaContorno(Modifier.fillMaxWidth(), onClick = apri) {
                        Pallino(scelto = true)
                        Text(tipo.nome, style = stile(14, colore = p.testo), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                PillolaContorno(Modifier.weight(1f), onClick = azioni.onPreferenze) {
                    Icon(Icone.Filtri, contentDescription = null, tint = p.testo, modifier = Modifier.size(18.dp))
                    Text(Testi.t(Chiave.PREFERENZE), style = stile(14, colore = p.testo), maxLines = 1)
                }
            }
            PulsantePieno(Testi.t(Chiave.CERCA_SOLUZIONI), azioni.onCerca, abilitato = da != null && a != null && (tappa == null || tappa.first != null))
            if (tratte.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TitoloSezioneLink(Testi.t(Chiave.LE_TUE_TRATTE), Testi.t(Chiave.VEDI_TUTTE), azioni.onVediTutte)
                    ElencoUnito {
                        for (t in tratte) RigaTratta(t) { azioni.onTratta(t.id) }
                    }
                }
            }
        }
    }
}

/** Un campo o una pillola che apre un menu con [voci]. */
@Composable
private fun <T> Tendina(voci: List<T>, nome: (T) -> String, onScegli: (T) -> Unit, modifier: Modifier, contenuto: @Composable (apri: () -> Unit) -> Unit) {
    val p = colori
    var aperta by remember { mutableStateOf(false) }
    Box(modifier) {
        contenuto { aperta = true }
        DropdownMenu(expanded = aperta, onDismissRequest = { aperta = false }, containerColor = p.superficie) {
            for (v in voci) DropdownMenuItem(text = { Text(nome(v), style = stile(15, colore = p.testo)) }, onClick = { aperta = false; onScegli(v) })
        }
    }
}

/** Il ritardo a parole, per TalkBack. */
fun ritardoAParole(minuti: Int?, storico: Boolean, soppresso: Boolean): String = when {
    soppresso -> Testi.t(Chiave.SOPPRESSO)
    minuti == null -> Testi.t(Chiave.RITARDO_SCONOSCIUTO)
    else -> TestoRitardo.aParole(minuti)
}.let { if (storico) Testi.t(Chiave.VOCE_DI_SOLITO).lowercase() + " " + it else it }

@Composable
private fun RigaTratta(t: RigaTrattaBreve, onClick: () -> Unit) {
    val p = colori
    val descrizione = listOf(t.nome, t.sotto, ritardoAParole(t.ritardo, t.storico, t.soppresso))
        .filter { it.isNotEmpty() }.joinToString(", ")
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).height(IntrinsicSize.Min).background(p.superficie)
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = descrizione
                role = Role.Button
            },
    ) {
        Row(
            Modifier.weight(1f).align(Alignment.CenterVertically).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(36.dp).background(p.tonale, CircleShape), contentAlignment = Alignment.Center) {
                Icon(
                    if (t.preferita) Icone.Stella else Icone.Percorso,
                    contentDescription = null,
                    tint = p.suTonale,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                TestoTratta(t.nome, stile(15, FontWeight.Medium, p.testo))
                if (t.sotto.isNotEmpty()) {
                    Text(t.sotto, style = stile(13, colore = p.testo2), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        DivisoreTratteggiato()
        ColonnaRitardoTratta(t.ritardo, t.storico, t.soppresso)
    }
}

/** La colonna del ritardo di una riga: RITARDO +5′, DI SOLITO +3′, SOPPRESSO o un trattino se non si sa. */
@Composable
fun ColonnaRitardoTratta(ritardo: Int?, storico: Boolean, soppresso: Boolean) {
    val p = colori
    when {
        soppresso -> ColonnaRitardo("", Testi.t(Chiave.SOPPRESSO).uppercase(), p.errore, dimensione = 12)
        ritardo == null -> ColonnaRitardo(Testi.t(Chiave.VOCE_RITARDO), "–", p.testo2)
        else -> ColonnaRitardo(
            Testi.t(if (storico) Chiave.VOCE_DI_SOLITO else Chiave.VOCE_RITARDO),
            numeroRitardo(ritardo),
            coloreRitardo(p, ritardo, storico),
        )
    }
}

private enum class Campo { ANDATA, RITORNO }

/** Pianifica collegata ai dati: tratte salvate con il prossimo treno, Detta, stazione vicina, data e ora. */
@Composable
fun SchermataPianifica(
    app: MioTrenoApp,
    piano: PianoViaggio,
    onScegliDa: () -> Unit,
    onScegliA: () -> Unit,
    onScegliTappa: () -> Unit,
    onCerca: () -> Unit,
    onCercaTreno: () -> Unit,
    onStazione: () -> Unit,
    onAvvisi: () -> Unit,
    onPreferenze: () -> Unit,
    onVediTutte: () -> Unit,
    onTratta: (String) -> Unit,
) {
    val contesto = LocalContext.current
    val ambito = rememberCoroutineScope()
    val stato by app.stato.collectAsStateWithLifecycle()
    val tratte = remember(stato) { app.dati.tratteDa(stato) }
    val prossimi = remember { mutableStateMapOf<String, ProssimoTreno?>() }
    // Abbonamento › «Parti dalla tratta dell'abbonamento»: se Pianifica è vuota, propone le sue stazioni.
    LaunchedEffect(Unit) {
        if (piano.da == null && piano.a == null) {
            SchedaPianifica.stazioniAbbonamento(app.dati)?.let { (da, a) ->
                piano.da = da
                piano.a = a
            }
        }
    }
    MentreSiVede(tratte.map { it.id }) {
        while (true) {
            for (t in tratte.take(MASSIMO_TRATTE)) {
                val verso = t.versoDelMomento(adessoMs(), app.dati.ritornoDalle13)
                prossimi[verso.id] = try {
                    ProssimiTreni.cerca(app.leFrecce, app.viaggiaTreno, verso, 1).firstOrNull()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Senza risposta resta quello di prima, finché non è partito.
                    prossimi[verso.id]?.takeIf { it.soluzione.partenzaMs > adessoMs() }
                }
            }
            delay(AGGIORNA_TRATTE_MS)
        }
    }
    val righe = tratte.take(MASSIMO_TRATTE).mapIndexed { i, t ->
        val verso = t.versoDelMomento(adessoMs(), app.dati.ritornoDalle13)
        SchedaPianifica.riga(t, verso, prossimi[verso.id], i == 0)
    }

    val scioperi = scioperiInArrivo(app)
    var mostraData by remember { mutableStateOf<Campo?>(null) }
    var mostraOra by remember { mutableStateOf<Campo?>(null) }

    // Come nella ricerca: prima ViaggiaTreno, poi le stazioni delle ferrovie regionali, dall'orario sul telefono.
    // Con «Porta a porta» accesa va bene anche un indirizzo («da via Ostiense 100 a Milano»).
    suspend fun cercaDettata(nome: String): Stazione? =
        app.dati.luogoDetto(nome) ?: app.viaggiaTreno.cercaStazioni(nome).firstOrNull() ?: app.stazioniDalTelefono(nome, 1).firstOrNull()
            ?: if (app.dati.attiva(Funzione.PORTA)) Indirizzi.cerca(contesto, nome, 1)?.firstOrNull() else null

    // «Detta»: il riconoscimento vocale di Android, poi la frase diventa partenza, arrivo, giorno e ora.
    val dettatura = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { esito ->
        val frase = esito.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() ?: return@rememberLauncherForActivityResult
        val r = Dettato.interpreta(frase)
        r.giorno?.let { piano.giorno = it }
        r.ora?.let { piano.scegliOra(it, r.entro) }
        // Un viaggio detto per intero, senza tappa, non tiene quella di prima.
        if (r.da != null && r.a != null && r.via == null && piano.tipo == TipoViaggio.CON_TAPPA) piano.tipo = TipoViaggio.SOLO_ANDATA
        ambito.launch {
            try {
                fun nonCapita(nome: String) = Toast.makeText(contesto, Testi.t(Chiave.DETTA_NON_CAPITA, nome), Toast.LENGTH_LONG).show()
                if (r.da == null && r.a == null && r.giorno == null && r.ora == null && r.via == null) nonCapita(frase)
                r.da?.let { nome -> cercaDettata(nome)?.let { piano.da = it } ?: nonCapita(nome) }
                r.a?.let { nome -> cercaDettata(nome)?.let { piano.a = it } ?: nonCapita(nome) }
                // Ci si ferma in una stazione, non a un indirizzo; e «entro le 9» con una tappa non si sa cercare.
                r.via?.let { nome ->
                    val dove = if (r.entro) null else cercaDettata(nome)?.takeIf { !Luogo.vale(it.codice) }
                    if (dove == null) nonCapita(nome) else {
                        piano.tipo = TipoViaggio.CON_TAPPA
                        piano.tappa = dove
                        piano.sosta = r.sosta
                    }
                }
            } catch (e: ErroreFonte) {
                Toast.makeText(contesto, Testi.t(Chiave.ERRORE_RETE), Toast.LENGTH_SHORT).show()
            }
        }
    }

    // «Usa la stazione più vicina a te»: la posizione resta sul telefono.
    val cercaVicina: () -> Unit = {
        ambito.launch {
            val tu = PosizioneTelefono.attuale(contesto)
            if (tu == null) {
                Toast.makeText(contesto, Testi.t(Chiave.STIMA_NO_POSIZIONE), Toast.LENGTH_SHORT).show()
            } else {
                try {
                    app.viaggiaTreno.stazionePiuVicina(tu)?.let { piano.da = it }
                } catch (e: ErroreFonte) {
                    Toast.makeText(contesto, Testi.t(Chiave.ERRORE_RETE), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    val permessoPosizione = rememberPermesso(*PERMESSI_POSIZIONE) { dato -> if (dato) cercaVicina() }

    ContenutoPianifica(
        da = piano.da?.nomeBello,
        a = piano.a?.nomeBello,
        data = piano.testoGiorno(),
        ora = piano.testoOra(),
        tratte = righe,
        avvisiNuovi = scioperi > 0,
        scioperi = scioperi,
        tappa = if (piano.tipo == TipoViaggio.CON_TAPPA) piano.tappa?.nomeBello to piano.sosta else null,
        ritorno = piano.ritorno?.let { SchedaPianifica.testoGiorno(it.giorno, adessoMs()) to SchedaPianifica.testoOra(it.ora, it.minuto) },
        azioni = AzioniPianifica(
            onAvvisi = onAvvisi,
            onDetta = {
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_PROMPT, Testi.t(Chiave.DETTA_DESCRIZIONE))
                    // Nella lingua dell'app, che può non essere quella del telefono.
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Testi.lingua.codice)
                runCatching { dettatura.launch(intent) }.onFailure { Toast.makeText(contesto, Testi.t(Chiave.DETTA_ASSENTE), Toast.LENGTH_LONG).show() }
            },
            onTreno = onCercaTreno,
            onStazione = onStazione,
            onDa = onScegliDa,
            onA = onScegliA,
            onVicina = {
                if (PosizioneTelefono.permesso(contesto)) cercaVicina() else permessoPosizione()
            },
            onData = { mostraData = Campo.ANDATA },
            onOra = { mostraOra = Campo.ANDATA },
            onTipo = { piano.tipo = it },
            onTappa = onScegliTappa,
            onSosta = { piano.sosta = it },
            onDataRitorno = { mostraData = Campo.RITORNO },
            onOraRitorno = { mostraOra = Campo.RITORNO },
            onPreferenze = onPreferenze,
            onCerca = {
                piano.alRitorno = false
                if (piano.tappaUguale) Toast.makeText(contesto, Testi.t(Chiave.TAPPA_UGUALE), Toast.LENGTH_LONG).show() else onCerca()
            },
            onVediTutte = onVediTutte,
            onTratta = onTratta,
        ),
    )

    mostraData?.let { campo ->
        val torna = piano.ritorno.takeIf { campo == Campo.RITORNO }
        // Il DatePicker lavora in UTC: si passa la mezzanotte UTC dello stesso giorno di calendario.
        val oggiUtc = OraRoma.daEpoch(adessoMs()).let { OraRoma.giorniDaData(it.anno, it.mese, it.giorno) * 86_400_000L }
        val daOggi = remember(oggiUtc) {
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcTimeMillis >= oggiUtc
            }
        }
        val statoData = rememberDatePickerState(initialSelectedDateMillis = oggiUtc + (torna?.giorno ?: piano.giorno) * 86_400_000L, selectableDates = daOggi)
        DatePickerDialog(
            onDismissRequest = { mostraData = null },
            confirmButton = {
                TextButton(onClick = {
                    statoData.selectedDateMillis?.let { scelta ->
                        val giorno = ((scelta - oggiUtc) / 86_400_000L).toInt().coerceAtLeast(0)
                        if (torna == null) piano.giorno = giorno else piano.tornaScelto = torna.copy(giorno = giorno)
                    }
                    mostraData = null
                }) { Text(Testi.t(Chiave.OK)) }
            },
            dismissButton = { TextButton(onClick = { mostraData = null }) { Text(Testi.t(Chiave.ANNULLA)) } },
        ) {
            DatePicker(state = statoData)
        }
    }

    mostraOra?.let { campo ->
        val torna = piano.ritorno.takeIf { campo == Campo.RITORNO }
        val iniziale = torna?.let { it.ora to it.minuto } ?: piano.ora ?: OraRoma.daEpoch(adessoMs()).let { it.ora to it.minuto }
        var entro by remember { mutableStateOf(torna == null && piano.entro) }
        val statoOra = rememberTimePickerState(initialHour = iniziale.first, initialMinute = iniziale.second, is24Hour = true)
        AlertDialog(
            onDismissRequest = { mostraOra = null },
            title = { Text(Testi.t(if (torna == null) Chiave.SCEGLI_ORA else Chiave.RITORNO_ORA)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    // Il ritorno, e un viaggio con una tappa, si cercano per ora di partenza.
                    if (torna == null && piano.tipo != TipoViaggio.CON_TAPPA) SceltaEntro(entro) { entro = it }
                    TimePicker(state = statoOra)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (torna == null) piano.scegliOra(statoOra.hour to statoOra.minute, entro)
                    else piano.tornaScelto = torna.copy(ora = statoOra.hour, minuto = statoOra.minute)
                    mostraOra = null
                }) { Text(Testi.t(Chiave.OK)) }
            },
            dismissButton = {
                // «Adesso» è solo per l'andata.
                TextButton(onClick = {
                    if (torna == null) piano.scegliOra(null, false)
                    mostraOra = null
                }) { Text(Testi.t(if (torna == null) Chiave.ADESSO else Chiave.ANNULLA)) }
            },
        )
    }
}

/** «Parto alle | Arrivo entro», sopra l'orologio. */
@Composable
internal fun SceltaEntro(entro: Boolean, onCambia: (Boolean) -> Unit) = Segmentato(
    listOf(Testi.t(Chiave.PARTO_ALLE), Testi.t(Chiave.ARRIVO_ENTRO)), if (entro) 1 else 0, Testi.t(Chiave.SCEGLI_ORA), { onCambia(it == 1) },
)

private const val MASSIMO_TRATTE = SchedaPianifica.MASSIMO_TRATTE
private const val AGGIORNA_TRATTE_MS = 2 * 60_000L
