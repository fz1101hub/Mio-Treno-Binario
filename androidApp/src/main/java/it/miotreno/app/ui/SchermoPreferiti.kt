package it.miotreno.app.ui

import androidx.compose.foundation.layout.width
import it.miotreno.core.schermate.Preferiti
import it.miotreno.core.schermate.schedaPreferito
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.miotreno.app.MioTrenoApp
import it.miotreno.core.modello.Andamento
import it.miotreno.app.sempre.ControlloSempre
import it.miotreno.core.sempre.RigaSempre
import it.miotreno.core.sempre.SceltaSempre
import it.miotreno.core.sempre.TrenoDiSempre
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay

/** «Treni preferiti» come nella tavola M3-Preferiti. */
@Composable
fun ContenutoPreferiti(
    aggiornato: String,
    treni: List<SchedaPreferito>,
    onIndietro: () -> Unit,
    onAggiungi: () -> Unit,
    onTreno: (Int) -> Unit,
    /** «Il treno di sempre»: la scelta, i treni che si possono guardare e che cosa fare quando cambia. */
    sempre: SceltaSempre = SceltaSempre(),
    righeSempre: List<RigaSempre> = emptyList(),
    onSempre: (SceltaSempre) -> Unit = {},
) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(Testi.t(Chiave.TRENI_PREFERITI), onIndietro) {
            PulsanteIcona(Icone.Piu, Testi.t(Chiave.AGGIUNGI_TRENO), onAggiungi, tinta = p.primario, dimensioneIcona = 24.dp)
        }
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().height(30.dp).background(p.tonale, RoundedCornerShape(15.dp)).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icone.Ricarica, contentDescription = null, tint = p.suTonale, modifier = Modifier.size(16.dp))
                Text(aggiornato, style = stile(12, FontWeight.Medium, p.suTonale), maxLines = 1)
            }
            if (treni.isEmpty()) Text(Testi.t(Chiave.NESSUN_TRENO_PREFERITO), style = stile(15, colore = p.testo2))
            for (t in treni) SchedaTrenoPreferito(t) { onTreno(t.numero) }
            Text(Testi.t(Chiave.PUOI_SALVARNE), style = stile(13, colore = p.testo2))
            if (righeSempre.isNotEmpty()) SezioneSempre(sempre, righeSempre, onSempre)
        }
    }
}

/** «Il treno di sempre»: un interruttore per treno e, se ce n'è uno acceso, i giorni. */
@Composable
private fun SezioneSempre(scelta: SceltaSempre, righe: List<RigaSempre>, onCambia: (SceltaSempre) -> Unit) {
    val p = colori
    Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TitoloGruppo(Testi.t(Chiave.SEMPRE_TITOLO))
        GruppoRighe {
            righe.forEachIndexed { i, r ->
                RigaInterruttoreImpostazioni(r.titolo, r.sotto, r.acceso, primo = i == 0) { onCambia(scelta.conTreno(r.numero, it)) }
            }
            if (righe.any { it.acceso }) {
                Separatore(false)
                Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(Testi.t(Chiave.SVEGLIA_GIORNI), style = stile(12, colore = p.testo2))
                    Giorni(scelta.giorni) { onCambia(scelta.commutaGiorno(it)) }
                }
            }
        }
        if (righe.any { it.acceso }) RiquadroNotificheSpente()
        Text(Testi.t(Chiave.SEMPRE_NOTA), style = stile(13, colore = p.testo2))
    }
}

@Composable
private fun SchedaTrenoPreferito(t: SchedaPreferito, onClick: () -> Unit) {
    val binarioOra = t.binario
    val binarioPrimaOra = t.binarioPrima
    val notaOra = t.nota
    val sottoOra = t.sotto
    val p = colori
    val (voce, numero, dimensione, colore) = when (t.stato) {
        StatoPreferito.RITARDO -> Quattro(Testi.t(Chiave.VOCE_RITARDO), numeroRitardo(t.ritardo), 26, coloreRitardo(p, t.ritardo))
        StatoPreferito.PARTITO -> Quattro("", Testi.t(Chiave.VOCE_PARTITO), 13, p.ok)
        StatoPreferito.SOPPRESSO -> Quattro("", Testi.t(Chiave.SOPPRESSO).uppercase(), 13, p.errore)
        StatoPreferito.NON_CIRCOLA -> Quattro("", Testi.t(Chiave.VOCE_NON_CIRCOLA), 13, p.testo2)
        StatoPreferito.NON_SI_SA -> Quattro(Testi.t(Chiave.VOCE_RITARDO), "–", 26, p.testo2)
    }
    val parole = when (t.stato) {
        StatoPreferito.PARTITO -> Testi.t(Chiave.TRENO_PARTITO_ALLE, t.partitoAlle ?: "")
        StatoPreferito.NON_CIRCOLA -> Testi.t(Chiave.OGGI_NON_CIRCOLA)
        else -> ritardoAParole(if (t.stato == StatoPreferito.NON_SI_SA) null else t.ritardo, false, t.stato == StatoPreferito.SOPPRESSO)
    }
    val descrizione = listOfNotNull(
        Testi.t(Chiave.ALLE_ORE, t.ora), t.treno, t.tratta,
        binarioOra?.let { if (binarioPrimaOra != null) Testi.t(Chiave.BINARIO_ERA, it, binarioPrimaOra) else Testi.t(Chiave.BINARIO, it) },
        parole, notaOra,
    ).joinToString(", ")
    Row(
        Modifier.fillMaxWidth().heightIn(min = 104.dp).height(IntrinsicSize.Min).scheda(p, 20.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = descrizione
                role = Role.Button
            },
    ) {
        Column(Modifier.weight(1f).padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(t.ora, style = stile(22, FontWeight.Bold, p.testo, cifreUguali = true), modifier = Modifier.alignByBaseline())
                Text(
                    t.treno,
                    style = stile(15, FontWeight.Medium, p.testo),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.alignByBaseline(),
                )
            }
            TestoTratta(t.tratta, stile(13, colore = p.testo2))
            if (binarioOra != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(Testi.t(Chiave.BINARIO_PAROLA), style = stile(13, colore = p.testo2))
                    RiquadroBinarioPiccolo(binarioOra, t.statoBinario, binarioPrimaOra)
                }
            }
            if (notaOra != null) Text(notaOra, style = stile(12, colore = if (t.stato == StatoPreferito.SOPPRESSO) p.errore else p.testo2))
        }
        DivisoreTratteggiato(12.dp)
        Column(
            Modifier.padding(horizontal = 4.dp).width(84.dp).heightIn(min = 104.dp).padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        ) {
            if (voce.isNotEmpty()) Text(voce, style = stile(11, FontWeight.Bold, p.testo2, spaziatura = 1f), maxLines = 1)
            Text(
                numero,
                style = stile(dimensione, FontWeight.Bold, colore, cifreUguali = true).copy(lineHeight = (dimensione * 1.2f).sp, textAlign = TextAlign.Center),
            )
            if (sottoOra != null) Text(sottoOra, style = stile(11, colore = p.testo2), maxLines = 1)
        }
    }
}

private data class Quattro<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

/** «Treni preferiti» collegata ai dati: si aggiorna da sola ogni minuto mentre è aperta. */
@Composable
fun SchermataPreferiti(app: MioTrenoApp, onIndietro: () -> Unit, onAggiungi: () -> Unit, onTreno: (Int) -> Unit) {
    val stato by app.stato.collectAsStateWithLifecycle()
    val preferiti = remember(stato) { app.dati.treniPreferitiDa(stato) }
    var andamenti by remember { mutableStateOf<Map<Int, Andamento?>>(emptyMap()) }
    var quando by remember { mutableStateOf(adessoMs()) }
    var sempre by remember { mutableStateOf(app.locali.sempre) }
    val conNotifiche = rememberConNotifiche()
    MentreSiVede(preferiti.map { it.numero }) {
        while (true) {
            andamenti = coroutineScope {
                preferiti.map { t ->
                    async {
                        try {
                            t.numero to Preferiti.andamento(app.viaggiaTreno, t)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            // Senza risposta resta quello di prima; se non c'è, «non si sa».
                            if (t.numero in andamenti) t.numero to andamenti[t.numero] else null
                        }
                    }
                }.awaitAll().filterNotNull().toMap()
            }
            quando = adessoMs()
            delay(AGGIORNA_MS)
        }
    }
    ContenutoPreferiti(
        aggiornato = Testi.t(Chiave.TRENI_PREFERITI_AGGIORNATI, preferiti.size.toString(), OraRoma.oraMinuti(quando)),
        treni = preferiti.map { t ->
            if (t.numero !in andamenti) schedaPreferito(t, null).copy(stato = StatoPreferito.NON_SI_SA, sotto = null)
            else schedaPreferito(t, andamenti[t.numero])
        },
        onIndietro = onIndietro,
        onAggiungi = onAggiungi,
        onTreno = onTreno,
        sempre = sempre,
        righeSempre = TrenoDiSempre.righe(preferiti, sempre),
        onSempre = { nuova ->
            fun salva() {
                sempre = nuova
                app.locali.sempre = nuova
                ControlloSempre.programma(app)
            }
            // Il permesso delle notifiche si chiede quando si accende un treno.
            if (nuova.treni.size > sempre.treni.size) conNotifiche { salva() } else salva()
        },
    )
}

private const val AGGIORNA_MS = 60_000L
