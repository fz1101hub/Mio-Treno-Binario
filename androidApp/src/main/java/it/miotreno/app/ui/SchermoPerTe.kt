package it.miotreno.app.ui

import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import it.miotreno.core.schermate.PerTe
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.miotreno.app.MioTrenoApp
import it.miotreno.app.posizione.PosizioneTelefono
import it.miotreno.core.funzioni.Funzione
import it.miotreno.core.modello.Stazione
import it.miotreno.core.sincro.StatoSincronizzato
import it.miotreno.core.stima.Posizione
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.CasaLavoro
import it.miotreno.core.tratte.Tratta
import it.miotreno.core.voce.Assistente
import it.miotreno.core.vicino.UltimoTreno

/** Una riga di Per te: icona nel tondo menta, titolo, sottotitolo, freccia. */
data class VocePerTe(val chiave: String, val icona: ImageVector, val titolo: String, val sotto: String? = null)

/** «Per te» come nella tavola M3-PerTe: le tue stazioni, le tratte salvate, il tuo viaggio. */
@Composable
fun ContenutoPerTe(
    stazioni: List<VocePerTe>,
    tratte: List<VocePerTe>,
    viaggio: List<VocePerTe>,
    onVoce: (String) -> Unit,
    onAggiungiTratta: () -> Unit,
    altro: @Composable () -> Unit = {},
    /** Tenendo premuta una tratta o una stazione: che cosa si può fare, con il suo testo. */
    menu: (String) -> List<Pair<String, () -> Unit>> = { emptyList() },
) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            TitoloGrande(Testi.t(Chiave.SCHEDA_PER_TE), Modifier.weight(1f))
        }
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (stazioni.isNotEmpty()) {
                Sezione(Testi.t(Chiave.MIE_STAZIONI)) { ElencoVoci(stazioni, onVoce, menu) }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(Testi.t(Chiave.TRATTE_SALVATE), style = stile(16, FontWeight.Medium, p.testo), modifier = Modifier.weight(1f).semantics { heading() })
                    Box(
                        Modifier.heightIn(min = 32.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onAggiungiTratta)
                            .padding(horizontal = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(Testi.t(Chiave.AGGIUNGI_PIU), style = stile(14, FontWeight.Medium, p.primario))
                    }
                }
                if (tratte.isEmpty()) {
                    Text(Testi.t(Chiave.NESSUNA_TRATTA), style = stile(14, colore = p.testo2))
                } else {
                    ElencoVoci(tratte, onVoce, menu)
                    Text(Testi.t(if (tratte.size > 1) Chiave.TRATTE_PREMI_PRIMA else Chiave.TRATTE_PREMI), style = stile(12, colore = p.testo2), modifier = Modifier.padding(horizontal = 2.dp))
                }
            }
            Sezione(Testi.t(Chiave.IL_MIO_VIAGGIO)) { ElencoVoci(viaggio, onVoce) }
            altro()
        }
    }
}

@Composable
private fun Sezione(titolo: String, contenuto: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(titolo, style = stile(16, FontWeight.Medium, colori.testo), modifier = Modifier.semantics { heading() })
        contenuto()
    }
}

@Composable
private fun ElencoVoci(voci: List<VocePerTe>, onVoce: (String) -> Unit, menu: (String) -> List<Pair<String, () -> Unit>> = { emptyList() }) {
    val p = colori
    ElencoUnito {
        for (v in voci) {
            val azioni = menu(v.chiave)
            var aperto by remember(v.chiave) { mutableStateOf(false) }
            Row(
                // Nella tavola min-height 50 più 4 + 4 di margine: 58.
                Modifier.fillMaxWidth().heightIn(min = 58.dp).background(p.superficie)
                    .combinedClickable(
                        role = Role.Button,
                        onLongClickLabel = azioni.takeIf { it.isNotEmpty() }?.let { Testi.t(Chiave.ALTRO_PER, v.titolo) },
                        onLongClick = azioni.takeIf { it.isNotEmpty() }?.let { { aperto = true } },
                    ) { onVoce(v.chiave) }
                    .padding(start = 12.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.size(34.dp).background(p.tonale, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(v.icona, contentDescription = null, tint = p.suTonale, modifier = Modifier.size(18.dp))
                }
                Column(Modifier.weight(1f)) {
                    TestoTratta(v.titolo, stile(15, FontWeight.Medium, p.testo))
                    if (!v.sotto.isNullOrEmpty()) Text(v.sotto, style = stile(12, colore = p.testo2), maxLines = 2)
                }
                Icon(Icone.Avanti, contentDescription = null, tint = p.testo, modifier = Modifier.size(20.dp))
                DropdownMenu(expanded = aperto, onDismissRequest = { aperto = false }, containerColor = p.superficie) {
                    for ((testo, azione) in azioni) {
                        DropdownMenuItem(text = { Text(testo, style = stile(15, colore = p.testo)) }, onClick = { aperto = false; azione() })
                    }
                }
            }
        }
    }
}

/** Minuti a piedi dalla posizione alla stazione: linea d'aria allungata del 30%, al passo delle preferenze. */
fun minutiAPiedi(tu: Posizione, stazione: Posizione, metriAlMinuto: Int = 60): Int =
    Assistente.minutiAPiedi(tu, stazione, metriAlMinuto)

private fun iconaPerTe(chiave: String): ImageVector = when (chiave) {
    PerTe.SEGUITO -> Icone.Campanella
    PerTe.PUNTUALITA -> Icone.Grafico
    PerTe.MESE -> Icone.CalendarioNota
    PerTe.LAVORI -> Icone.Avviso
    PerTe.CAMBIO -> Icone.Calendario
    PerTe.ACCESSIBILITA -> Icone.Sedia
    PerTe.ORARI -> Icone.Segnalibro
    PerTe.AGENDA -> Icone.Valigia
    PerTe.ALTRE_FERROVIE -> Icone.Mondo
    PerTe.GITA -> Icone.Percorso
    PerTe.MATTINO, PerTe.IMPOSTAZIONI -> Icone.Sole
    else -> Icone.Stella
}

/** Per te collegata ai dati. Le voci compaiono quando la loro schermata c'è e la funzione è accesa. */
@Composable
fun SchermataPerTe(
    app: MioTrenoApp,
    stato: StatoSincronizzato,
    onApri: (Stazione) -> Unit,
    onApriTratta: (Tratta) -> Unit,
    onAggiungiTratta: () -> Unit,
    onTreniPreferiti: () -> Unit,
    onAbbonamento: () -> Unit,
    onOrariSalvati: () -> Unit,
    onRiepilogo: (annuale: Boolean) -> Unit,
    onViaggiLavoro: () -> Unit,
    onLavori: () -> Unit,
    onSeguito: (Int?) -> Unit,
    onMattino: () -> Unit,
    onPuntualita: () -> Unit,
    onAccessibilita: () -> Unit,
    onCambioOrario: () -> Unit,
    onSveglia: () -> Unit,
    onImpostazioni: () -> Unit,
    onAgenda: () -> Unit,
    onAltreFerrovie: () -> Unit,
    onIndirizzoCasa: () -> Unit = {},
    onGita: () -> Unit = {},
) {
    val contesto = LocalContext.current
    val orari by app.orariSalvati.collectAsStateWithLifecycle()
    val viaggi by app.viaggi.collectAsStateWithLifecycle()
    val preferite = remember(stato) { app.dati.stazioniPreferiteDa(stato) }
    val tratte = remember(stato) { app.dati.tratteDa(stato) }
    var aPiedi by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    LaunchedEffect(preferite.map { it.codice }) {
        if (!PosizioneTelefono.permesso(contesto)) return@LaunchedEffect
        val tu = PosizioneTelefono.attuale(contesto) ?: return@LaunchedEffect
        aPiedi = preferite.mapNotNull { s ->
            runCatching { app.viaggiaTreno.posizioneStazione(s.codice) }.getOrNull()
                ?.let { s.codice to minutiAPiedi(tu, it, app.dati.preferenzeViaggio.passo.metriAlMinuto) }
        }.filter { it.second <= PerTe.MASSIMO_A_PIEDI }.toMap()
    }

    val stazioni = preferite.map { s ->
        val icona = when (app.dati.luogo(s)) {
            Chiave.CASA -> Icone.Casa
            Chiave.LAVORO -> Icone.Valigia
            else -> Icone.Stazione
        }
        VocePerTe("stazione:" + s.codice, icona, app.dati.nomeConLuogo(s), aPiedi[s.codice]?.let { Testi.t(Chiave.A_PIEDI_MIN, it.toString()) })
    }
    val voceTratte = PerTe.tratte(tratte).map { VocePerTe(it.chiave, Icone.Percorso, it.titolo, it.sotto) }
    val viaggio = PerTe.viaggio(app.dati, tratte, viaggi, orari.size, app.ultimiAvvisi?.second, adessoMs())
        .map { VocePerTe(it.chiave, iconaPerTe(it.chiave), it.titolo, it.sotto) }

    ContenutoPerTe(
        stazioni = stazioni,
        tratte = voceTratte,
        viaggio = viaggio,
        onVoce = { chiave ->
            when {
                chiave.startsWith("stazione:") -> preferite.firstOrNull { "stazione:" + it.codice == chiave }?.let(onApri)
                chiave.startsWith("tratta:") -> tratte.firstOrNull { "tratta:" + it.id == chiave }?.let(onApriTratta)
                chiave == "preferiti" -> onTreniPreferiti()
                chiave == "mese" -> onRiepilogo(false)
                chiave == "anno" -> onRiepilogo(true)
                chiave == "orari" -> onOrariSalvati()
                chiave == "abbonamento" -> onAbbonamento()
                chiave == "sveglia" -> onSveglia()
                chiave == "lavoro" -> onViaggiLavoro()
                chiave == "lavori" -> onLavori()
                chiave == "seguito" -> onSeguito(app.dati.trenoSeguito(adessoMs())?.numero)
                chiave == "mattino" -> onMattino()
                chiave == "puntualita" -> onPuntualita()
                chiave == "accessibilita" -> onAccessibilita()
                chiave == "cambio" -> onCambioOrario()
                chiave == "impostazioni" -> onImpostazioni()
                chiave == PerTe.AGENDA -> onAgenda()
                chiave == PerTe.ALTRE_FERROVIE -> onAltreFerrovie()
                chiave == PerTe.GITA -> onGita()
            }
        },
        onAggiungiTratta = onAggiungiTratta,
        menu = { chiave ->
            if (chiave.startsWith("stazione:")) {
                listOf(Testi.t(Chiave.TOGLI_STAZIONE) to { app.dati.togliPreferita(chiave.removePrefix("stazione:")) })
            } else {
                val id = chiave.removePrefix("tratta:")
                listOfNotNull(
                    if (tratte.firstOrNull()?.id == id) null else Testi.t(Chiave.METTI_PER_PRIMA) to { app.dati.mettiPerPrima(id) },
                    when (tratte.firstOrNull { it.id == id }?.casaLavoro) {
                        CasaLavoro.ANDATA -> Testi.t(Chiave.USA_NOMI_STAZIONI) to { app.dati.impostaCasaLavoro(null) }
                        else -> Testi.t(Chiave.CHIAMA_CASA_LAVORO) to { app.dati.impostaCasaLavoro(id) }
                    },
                    Testi.t(Chiave.TOGLI_TRATTA) to { app.dati.togliTratta(id) },
                )
            }
        },
        altro = {
            // Le funzioni che hanno ancora la loro scheda qui, finché non arrivano le schermate delle tavole.
            val adesso = adessoMs()
            if (app.dati.attiva(Funzione.ULTIMO) && tratte.isNotEmpty() && UltimoTreno.daMostrare(adesso)) {
                Sezione(Testi.t(Chiave.ULTIMO_TITOLO)) { SchedaUltimo(app, tratte.first(), remember(stato) { app.dati.indirizzoCasa }, onIndirizzoCasa) }
            }
            if (app.dati.attiva(Funzione.CALENDARIO)) {
                Sezione(Testi.t(Chiave.CALENDARIO_TITOLO)) { SchedaCalendario(app, tratte.firstOrNull()?.da) }
            }
        },
    )
}
