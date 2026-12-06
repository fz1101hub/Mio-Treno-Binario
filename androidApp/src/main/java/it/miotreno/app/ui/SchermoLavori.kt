package it.miotreno.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.miotreno.app.MioTrenoApp
import it.miotreno.core.fonti.Lavori
import it.miotreno.core.sincro.StatoSincronizzato
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CancellationException

/** Un avviso come scheda della tavola M3-Lavori. */
data class AvvisoLavori(
    val etichetta: String,
    val tocca: Boolean,
    val titolo: String,
    val testo: String,
    val nota: String,
    val link: String,
)

/** «Lavori sulle tue tratte» come nella tavola M3-Lavori. */
@Composable
fun ContenutoLavori(
    sotto: String?,
    schede: List<AvvisoLavori>?,
    errore: Boolean,
    giorniPrima: Int,
    onGiorniPrima: (Int) -> Unit,
    onLink: (String) -> Unit,
    onIndietro: () -> Unit,
) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(Testi.t(Chiave.LAVORI_SCHERMATA), onIndietro, altezza = 60.dp)
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (sotto != null) {
                Text(sotto, style = stile(13, colore = p.testo2), modifier = Modifier.padding(horizontal = 2.dp))
            }
            when {
                schede == null && errore -> Messaggio(Testi.t(Chiave.ERRORE_RETE))
                schede == null -> Attesa()
                schede.isEmpty() -> Text(
                    Testi.t(Chiave.LAVORI_NESSUNO), style = stile(14, colore = p.testo2),
                    modifier = Modifier.fillMaxWidth().scheda(p, 16.dp).padding(horizontal = 14.dp, vertical = 12.dp),
                )
                else -> schede.forEach { SchedaAvviso(it, onLink) }
            }
            Column(
                Modifier.fillMaxWidth().scheda(p, 16.dp).padding(start = 14.dp, end = 12.dp, top = 10.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(Testi.t(Chiave.AVVISAMI_PRIMA_DI), style = stile(15, FontWeight.Medium, p.testo))
                val voci = listOf(Testi.t(Chiave.UN_GIORNO), Testi.t(Chiave.TRE_GIORNI), Testi.t(Chiave.UNA_SETTIMANA))
                val valori = listOf(1, 3, 7)
                SegmentatoContorno(voci, valori.indexOf(giorniPrima).coerceAtLeast(0), Testi.t(Chiave.AVVISAMI_PRIMA_DI)) { onGiorniPrima(valori[it]) }
            }
            Text(
                Testi.t(Chiave.LAVORI_PIEDE), style = stile(12, colore = p.testo2).copy(lineHeight = 17.4.sp),
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }
    }
}

@Composable
private fun SchedaAvviso(s: AvvisoLavori, onLink: (String) -> Unit) {
    val p = colori
    val forma = RoundedCornerShape(16.dp)
    Column(
        Modifier.fillMaxWidth().clip(forma).background(p.superficie)
            .border(if (s.tocca) 2.dp else 1.dp, if (s.tocca) p.avvisoBordo else p.divisore, forma)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val (sfondo, colore) = if (s.tocca) p.avvisoSfondo to p.avviso else p.tonale to p.suTonale
        Box(Modifier.height(24.dp).background(sfondo, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
            Text(s.etichetta, style = stile(12, FontWeight.Bold, colore))
        }
        Text(s.titolo, style = stile(16, FontWeight.Bold, p.testo))
        Text(s.testo, style = stile(14, colore = p.testo).copy(lineHeight = 19.6.sp))
        Text(
            s.nota,
            style = stile(13, FontWeight.Medium, if (s.tocca) p.avviso else p.testo2).copy(lineHeight = 18.2.sp),
        )
        Row(
            Modifier.heightIn(min = 32.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { onLink(s.link) },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                Testi.t(Chiave.LEGGI_AVVISO_RFI),
                style = stile(13, FontWeight.Medium, p.primario).copy(textDecoration = TextDecoration.Underline),
            )
            Icon(Icone.Esterno, contentDescription = null, tint = p.primario, modifier = Modifier.size(14.dp))
        }
    }
}

/** Pulsanti a segmenti con il contorno (tavole M3-Lavori). */
@Composable
internal fun SegmentatoContorno(voci: List<String>, scelta: Int, descrizione: String, onScegli: (Int) -> Unit) {
    val p = colori
    val forma = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth().height(36.dp).clip(forma).border(1.dp, p.bordo, forma)
            .selectableGroup().semantics { contentDescription = descrizione },
    ) {
        voci.forEachIndexed { i, voce ->
            if (i > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(p.bordo))
            val scelto = i == scelta
            Box(
                Modifier.weight(1f).fillMaxHeight().background(if (scelto) p.selezione else p.superficie)
                    .selectable(selected = scelto, role = Role.RadioButton, onClick = { onScegli(i) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(voce, style = stile(13, FontWeight.Medium, if (scelto) p.suSelezione else p.testo), maxLines = 1)
            }
        }
    }
}

/** Le schede della tavola dagli avvisi RFI. */
fun schedeLavori(voci: List<Lavori.Voce>): List<AvvisoLavori> = voci.map { v ->
    val a = v.avviso
    val giorno = OraRoma.daEpoch(a.dataMs).giornoSettimana
    AvvisoLavori(
        etichetta = when {
            v.tocca -> Testi.t(Chiave.LAVORI_TOCCA)
            giorno >= 6 -> Testi.t(Chiave.LAVORI_FINE_SETTIMANA)
            else -> Testi.t(Chiave.LAVORI_REGIONE)
        },
        tocca = v.tocca,
        titolo = giornoEsteso(a.dataMs, conAnno = false).replaceFirstChar { it.uppercase() },
        testo = listOf(a.titoloBello, a.testo).filter { it.isNotBlank() }.joinToString(": "),
        nota = if (v.tocca) Testi.t(Chiave.LAVORI_TOCCA_NOTA, v.stazioni.joinToString(", ").ifEmpty { "…" }) else Testi.t(Chiave.LAVORI_NON_TOCCA),
        link = a.link,
    )
}

/** Funzioni › Lavori sulle tue tratte. */
@Composable
fun SchermataLavori(app: MioTrenoApp, stato: StatoSincronizzato, onIndietro: () -> Unit) {
    val contesto = LocalContext.current
    val tratte = remember(stato) { app.dati.tratteDa(stato) }
    var risultato by remember { mutableStateOf<Pair<List<String>, List<Lavori.Voce>>?>(null) }
    var controllati by remember { mutableStateOf<Long?>(null) }
    var errore by remember { mutableStateOf(false) }
    var giorni by remember { mutableIntStateOf(app.locali.lavoriGiorniPrima) }
    LaunchedEffect(tratte) {
        val adesso = adessoMs()
        val memoria = app.ultimiAvvisi
        val tutti = if (memoria != null && adesso - memoria.first < 30 * 60_000L) {
            memoria
        } else {
            try {
                (adesso to app.avvisiRfi.avvisi()).also { app.ultimiAvvisi = it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errore = true
                return@LaunchedEffect
            }
        }
        controllati = tutti.first
        risultato = Lavori.regionali(tutti.second, tratte, adesso)
    }
    val r = risultato
    ContenutoLavori(
        sotto = if (r != null && r.first.isNotEmpty()) {
            Testi.t(Chiave.LAVORI_SOTTO, r.first.joinToString(", "), OraRoma.oraMinuti(controllati ?: adessoMs()))
        } else {
            null
        },
        schede = r?.second?.let(::schedeLavori),
        errore = errore,
        giorniPrima = giorni,
        onGiorniPrima = {
            giorni = it
            app.locali.lavoriGiorniPrima = it
        },
        onLink = { link -> runCatching { contesto.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) } },
        onIndietro = onIndietro,
    )
}
