package it.miotreno.app.ui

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
import androidx.compose.runtime.LaunchedEffect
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
import it.miotreno.core.dati.TrenoPreferito
import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay

/** Come sta un treno preferito adesso. */
enum class StatoPreferito { RITARDO, PARTITO, SOPPRESSO, NON_CIRCOLA, NON_SI_SA }

data class SchedaPreferito(
    val numero: Int,
    val ora: String,
    val treno: String,
    val tratta: String,
    val binario: String?,
    val statoBinario: StatoBinario,
    val binarioPrima: String?,
    val stato: StatoPreferito,
    val ritardo: Int = 0,
    /** Sotto il numero: «parte 7:45», «alle 7:00», «oggi». */
    val sotto: String? = null,
    val nota: String? = null,
    /** Per i treni già partiti, l'ora reale di partenza. */
    val partitoAlle: String? = null,
)

/** «Treni preferiti» come nella tavola M3-Preferiti. */
@Composable
fun ContenutoPreferiti(
    aggiornato: String,
    treni: List<SchedaPreferito>,
    onIndietro: () -> Unit,
    onAggiungi: () -> Unit,
    onTreno: (Int) -> Unit,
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
        }
    }
}

@Composable
private fun SchedaTrenoPreferito(t: SchedaPreferito, onClick: () -> Unit) {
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
        t.binario?.let { if (t.binarioPrima != null) Testi.t(Chiave.BINARIO_ERA, it, t.binarioPrima) else Testi.t(Chiave.BINARIO, it) },
        parole, t.nota,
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
            if (t.binario != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(Testi.t(Chiave.BINARIO_PAROLA), style = stile(13, colore = p.testo2))
                    RiquadroBinarioPiccolo(t.binario, t.statoBinario, t.binarioPrima)
                }
            }
            if (t.nota != null) Text(t.nota, style = stile(12, colore = if (t.stato == StatoPreferito.SOPPRESSO) p.errore else p.testo2))
        }
        DivisoreTratteggiato(12.dp)
        Column(
            Modifier.padding(horizontal = 4.dp).size(width = 84.dp, height = 104.dp).padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        ) {
            if (voce.isNotEmpty()) Text(voce, style = stile(11, FontWeight.Bold, p.testo2, spaziatura = 1f), maxLines = 1)
            Text(
                numero,
                style = stile(dimensione, FontWeight.Bold, colore, cifreUguali = true).copy(lineHeight = (dimensione * 1.2f).sp, textAlign = TextAlign.Center),
            )
            if (t.sotto != null) Text(t.sotto, style = stile(11, colore = p.testo2), maxLines = 1)
        }
    }
}

private data class Quattro<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

/** Lo stato di adesso di un treno preferito, dall'andamento di oggi. */
fun schedaPreferito(t: TrenoPreferito, andamento: Andamento?): SchedaPreferito {
    val da = t.da
    val a = t.a
    val tratta = if (da != null && a != null) "${da.nomeBello} → ${a.nomeBello}" else ""
    val base = SchedaPreferito(t.numero, t.partenza, t.nome, tratta, null, StatoBinario.PREVISTO, null, StatoPreferito.NON_SI_SA)
    if (andamento == null) return base.copy(stato = StatoPreferito.NON_CIRCOLA, sotto = Testi.t(Chiave.OGGI_PAROLA))
    val fermata = da?.let { s -> andamento.fermate.firstOrNull { it.codice == s.codice } ?: andamento.fermate.maxByOrNull { LeFrecce.somiglianza(it.nome, s.nome) } }
    val effettivo = fermata?.binarioEffettivo
    val programmato = fermata?.binarioProgrammato
    val conBinario = base.copy(
        binario = fermata?.binario,
        statoBinario = when {
            effettivo != null && programmato != null && effettivo != programmato -> StatoBinario.CAMBIATO
            effettivo != null -> StatoBinario.CONFERMATO
            else -> StatoBinario.PREVISTO
        },
        binarioPrima = if (effettivo != null && programmato != null && effettivo != programmato) programmato else null,
    )
    val partitoMs = fermata?.partenzaRealeMs
    return when {
        andamento.soppresso || fermata?.soppressa == true -> conBinario.copy(stato = StatoPreferito.SOPPRESSO)
        partitoMs != null -> conBinario.copy(
            stato = StatoPreferito.PARTITO,
            sotto = Testi.t(Chiave.ALLE_ORE, OraRoma.oraMinuti(partitoMs)),
            partitoAlle = OraRoma.oraMinuti(partitoMs),
        )
        andamento.nonPartito -> conBinario
        else -> conBinario.copy(
            stato = StatoPreferito.RITARDO,
            ritardo = andamento.ritardo,
            sotto = fermata?.partenzaProgrammataMs?.takeIf { andamento.ritardo > 0 }
                ?.let { Testi.t(Chiave.PARTE_ALLE, OraRoma.oraMinuti(it + andamento.ritardo * 60_000L)) },
        )
    }
}

/** «Treni preferiti» collegata ai dati: si aggiorna da sola ogni minuto mentre è aperta. */
@Composable
fun SchermataPreferiti(app: MioTrenoApp, onIndietro: () -> Unit, onAggiungi: () -> Unit, onTreno: (Int) -> Unit) {
    val stato by app.stato.collectAsStateWithLifecycle()
    val preferiti = remember(stato) { app.dati.treniPreferitiDa(stato) }
    var andamenti by remember { mutableStateOf<Map<Int, Andamento?>>(emptyMap()) }
    var quando by remember { mutableStateOf(adessoMs()) }
    LaunchedEffect(preferiti.map { it.numero }) {
        while (true) {
            andamenti = coroutineScope {
                preferiti.map { t ->
                    async {
                        t.numero to try {
                            app.viaggiaTreno.andamentoDiOggi(t.numero)?.takeIf { OraRoma.stessoGiorno(it.dataPartenzaMs, adessoMs()) }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            null
                        }
                    }
                }.awaitAll().toMap()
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
    )
}

private const val AGGIORNA_MS = 60_000L
