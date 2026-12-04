package it.miotreno.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.miotreno.app.MioTrenoApp
import it.miotreno.core.fonti.AvvisoRfi
import it.miotreno.core.fonti.Lavori
import it.miotreno.core.fonti.Scioperi
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CancellationException

/** Che cosa dice un avviso: guasto (arancione), sciopero (rosso), informazione (grigio). */
enum class TipoAvviso { GUASTO, SCIOPERO, INFO }

data class AvvisoVista(val tipo: TipoAvviso, val titolo: String, val testo: String, val fonte: String, val link: String?)

data class GruppoAvvisi(val titolo: String, val avvisi: List<AvvisoVista>, val vuoto: String? = null)

/** Interruttore come quelli delle tavole: 52×32, pallino bianco. */
@Composable
fun Interruttore(acceso: Boolean, descrizione: String, onCambia: (Boolean) -> Unit) {
    val p = colori
    Box(
        Modifier.size(width = 52.dp, height = 32.dp).clip(RoundedCornerShape(16.dp)).background(if (acceso) p.primario else p.bordo)
            .toggleable(value = acceso, role = Role.Switch, onValueChange = onCambia)
            .semantics { contentDescription = descrizione }
            .padding(4.dp),
        contentAlignment = if (acceso) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(Modifier.size(24.dp).background(if (acceso) p.suPrimario else Color.White, CircleShape))
    }
}

/** «Avvisi e scioperi» come nella tavola M3-Avvisi. */
@Composable
fun ContenutoAvvisi(
    filtri: List<String>,
    filtro: Int,
    gruppi: List<GruppoAvvisi>,
    promemoria: Boolean,
    onFiltro: (Int) -> Unit,
    onPromemoria: (Boolean) -> Unit,
    onGarantiti: () -> Unit,
    onAvviso: (AvvisoVista) -> Unit,
    onIndietro: () -> Unit,
) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(Testi.t(Chiave.AVVISI_SCIOPERI), onIndietro)
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp)
                    .semantics { contentDescription = Testi.t(Chiave.MOSTRA) },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                filtri.forEachIndexed { i, f -> ChipScelta(f, i == filtro) { onFiltro(i) } }
            }
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                for (g in gruppi) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(g.titolo, style = stile(16, FontWeight.Medium, p.testo), modifier = Modifier.semantics { heading() })
                        if (g.avvisi.isEmpty() && g.vuoto != null) Text(g.vuoto, style = stile(14, colore = p.testo2))
                        for (a in g.avvisi) SchedaAvviso(a) { onAvviso(a) }
                    }
                }
                Column(Modifier.fillMaxWidth().scheda(p, 16.dp)) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 14.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(Testi.t(Chiave.RICORDAMI_SCIOPERI), style = stile(15, FontWeight.Medium, p.testo))
                            Text(Testi.t(Chiave.RICORDAMI_SCIOPERI_SOTTO), style = stile(12, colore = p.testo2))
                        }
                        Interruttore(promemoria, Testi.t(Chiave.RICORDAMI_SCIOPERI_DESCRIZIONE), onPromemoria)
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(p.divisore))
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onGarantiti).padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(Testi.t(Chiave.TRENI_GARANTITI), style = stile(14, FontWeight.Medium, p.primario), modifier = Modifier.weight(1f))
                        Icon(Icone.Avanti, contentDescription = null, tint = p.primario, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SchedaAvviso(a: AvvisoVista, onClick: () -> Unit) {
    val p = colori
    val (sfondo, colore) = when (a.tipo) {
        TipoAvviso.GUASTO -> p.avvisoSfondo to p.avviso
        TipoAvviso.SCIOPERO -> p.erroreSfondo to p.errore
        TipoAvviso.INFO -> p.chip to p.suChip
    }
    Row(
        Modifier.fillMaxWidth().scheda(p, 16.dp).clickable(enabled = a.link != null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(32.dp).background(sfondo, CircleShape), contentAlignment = Alignment.Center) {
            Icon(if (a.tipo == TipoAvviso.INFO) Icone.Info else Icone.Allarme, contentDescription = null, tint = colore, modifier = Modifier.size(18.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(a.titolo, style = stile(14, FontWeight.Bold, p.testo))
            if (a.testo.isNotEmpty()) Text(a.testo, style = stile(13, colore = p.testo), maxLines = 6)
            Text(a.fonte, style = stile(12, colore = p.testo2))
        }
    }
}

private fun vista(a: AvvisoRfi): AvvisoVista {
    val parole = (a.titolo + " " + a.testo).lowercase()
    val guasto = listOf("guasto", "rallent", "interrott", "sospes", "ritard", "inconveniente", "soccorso").any { it in parole }
    return AvvisoVista(
        tipo = if (guasto) TipoAvviso.GUASTO else TipoAvviso.INFO,
        titolo = a.titoloBello,
        testo = a.testo,
        fonte = "RFI · " + a.data,
        link = a.link,
    )
}

/** Gli articoli italiani delle regioni, per «Tutto il Lazio», «Tutta la Lombardia», «Tutte le Marche». */
private fun tuttaLaRegione(regione: String): String {
    val r = regione.trim().lowercase().replaceFirstChar { it.uppercase() }
    if (Testi.lingua.name != "IT") return r
    return when (r.lowercase()) {
        "lombardia", "liguria", "valle d'aosta", "toscana", "campania", "puglia", "basilicata", "calabria", "sicilia", "sardegna" -> "Tutta la $r"
        "marche" -> "Tutte le $r"
        "abruzzo", "umbria", "emilia-romagna", "emilia romagna" -> "Tutto l'$r".replace("Tutto l'Umbria", "Tutta l'Umbria").replace("Tutto l'Emilia", "Tutta l'Emilia")
        else -> "Tutto il $r"
    }
}

/** «Avvisi e scioperi» collegata ai dati: RFI (avvisi e aggiornamenti) e il calendario scioperi del Ministero. */
@Composable
fun SchermataAvvisi(app: MioTrenoApp, onIndietro: () -> Unit) {
    val contesto = LocalContext.current
    val stato by app.stato.collectAsStateWithLifecycle()
    val scioperi by app.scioperi.collectAsStateWithLifecycle()
    val tratte = remember(stato) { app.dati.tratteDa(stato) }
    val stazioni = remember(stato) { app.dati.stazioniPreferiteDa(stato) }
    val promemoria = remember(stato) { app.dati.promemoriaScioperiDa(stato) }
    var avvisi by remember { mutableStateOf<List<AvvisoRfi>>(emptyList()) }
    var filtro by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        app.aggiornaScioperi()
        avvisi = try {
            (app.avvisiRfi.aggiornamenti() + app.avvisiRfi.avvisi()).distinctBy { it.link }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }

    val adesso = adessoMs()
    val sullaLinea = Lavori.perTratte(avvisi, tratte, adesso)
    val nelleStazioni = Lavori.perStazioni(avvisi, stazioni, adesso).filter { it !in sullaLinea }
    val regione = (sullaLinea + nelleStazioni).groupingBy { it.regione }.eachCount().maxByOrNull { it.value }?.key?.takeIf { it.isNotBlank() }
    val diRegione = if (regione != null) avvisi.filter { it.regione.equals(regione, ignoreCase = true) } else avvisi
    val prossimi = Scioperi.prossimi(scioperi, adesso).take(6)
    val gruppoScioperi = GruppoAvvisi(
        Testi.t(Chiave.GRUPPO_SCIOPERI),
        prossimi.map { s ->
            AvvisoVista(
                TipoAvviso.SCIOPERO, s.titolo,
                listOfNotNull(Scioperi.periodo(s), s.testo.takeIf { it.isNotEmpty() }).joinToString(" · "),
                Testi.t(Chiave.FONTE_MINISTERO), s.link ?: Scioperi.PAGINA,
            )
        },
        vuoto = Testi.t(Chiave.NESSUN_SCIOPERO),
    )
    val gruppi = when (filtro) {
        0 -> listOf(
            GruppoAvvisi(Testi.t(Chiave.GRUPPO_LINEA), sullaLinea.map(::vista), vuoto = Testi.t(Chiave.NESSUN_AVVISO)),
            GruppoAvvisi(Testi.t(Chiave.GRUPPO_STAZIONI), nelleStazioni.map(::vista)),
            gruppoScioperi,
        ).filter { it.avvisi.isNotEmpty() || it.vuoto != null }
        1 -> listOf(GruppoAvvisi(Testi.t(Chiave.GRUPPO_REGIONE), diRegione.take(20).map(::vista), vuoto = Testi.t(Chiave.NESSUN_AVVISO)), gruppoScioperi)
        else -> listOf(GruppoAvvisi(Testi.t(Chiave.GRUPPO_STAZIONI), Lavori.perStazioni(avvisi, stazioni, adesso).map(::vista), vuoto = Testi.t(Chiave.NESSUN_AVVISO)))
    }

    ContenutoAvvisi(
        filtri = listOf(
            Testi.t(Chiave.FILTRO_MIE_LINEE),
            regione?.let { tuttaLaRegione(it) } ?: Testi.t(Chiave.FILTRO_REGIONE),
            Testi.t(Chiave.FILTRO_STAZIONI),
        ),
        filtro = filtro,
        gruppi = gruppi,
        promemoria = promemoria,
        onFiltro = { filtro = it },
        onPromemoria = { app.dati.promemoriaScioperi = it },
        onGarantiti = {
            runCatching { contesto.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(TRENI_GARANTITI))) }
        },
        onAvviso = { a -> a.link?.let { link -> runCatching { contesto.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) } } },
        onIndietro = onIndietro,
    )
}

/** La pagina di Trenitalia con i treni garantiti durante gli scioperi (Infomobilità). */
private const val TRENI_GARANTITI = "https://www.trenitalia.com/it/informazioni/Infomobilita/notizie-infomobilita.html"

/** Quanti scioperi dei treni cominciano nei prossimi 7 giorni (il pallino rosso sulla campanella). */
@Composable
fun scioperiInArrivo(app: MioTrenoApp): Int {
    val scioperi by app.scioperi.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { app.aggiornaScioperi() }
    val adesso = adessoMs()
    return Scioperi.prossimi(scioperi, adesso).count { s -> (s.inizioMs ?: Long.MAX_VALUE) < adesso + 7 * 86_400_000L }
}
