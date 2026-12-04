package it.miotreno.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.miotreno.app.MioTrenoApp
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.NomiTreni
import it.miotreno.core.modello.Stazione
import it.miotreno.core.primoultimo.Estremo
import it.miotreno.core.primoultimo.PrimoUltimo
import it.miotreno.core.puntualita.StatistichePuntualita
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CancellationException

/** Come si riempie la colonna a destra di una scheda. */
enum class ColonnaEstremo { DI_SOLITO, ADESSO, PARTITO, NIENTE }

/** Una scheda della tavola: «Ultimo treno di stasera · 23:42 · Regionale 2299 · Binario 13 · Penultimo 23:12». */
data class SchedaEstremo(
    val titolo: String,
    val ora: String,
    val treno: String,
    val binario: String?,
    val altro: String?,
    val colonna: ColonnaEstremo,
    val ritardo: Int?,
    /** «ultimo mese» o «parte 23:45». */
    val nota: String?,
)

/** «Primo e ultimo treno» come nella tavola M3-PrimoUltimo. */
@Composable
fun ContenutoPrimoUltimo(
    verso: Int,
    tratta: String,
    giorni: List<String>,
    giorno: Int,
    schede: List<SchedaEstremo>,
    caricamento: Boolean,
    errore: String?,
    onVerso: (Int) -> Unit,
    onGiorno: (Int) -> Unit,
    onIndietro: () -> Unit,
) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(Testi.t(Chiave.PRIMO_ULTIMO_TITOLO), onIndietro)
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Segmentato(
                listOf(Testi.t(Chiave.ANDATA_MINUSCOLO), Testi.t(Chiave.RITORNO_MINUSCOLO)), verso, Testi.t(Chiave.TRATTA_PAROLA), onVerso,
            )
            TestoTratta(tratta, stile(14, colore = p.testo2))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                giorni.forEachIndexed { i, g -> ChipScelta(g, i == giorno) { onGiorno(i) } }
            }
            when {
                caricamento && schede.isEmpty() -> Attesa()
                errore != null && schede.isEmpty() -> Text(errore, style = stile(14, colore = p.testo2), modifier = Modifier.padding(vertical = 8.dp))
                else -> schede.forEach { SchedaEstremoVista(it) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icone.Info, contentDescription = null, tint = p.testo2, modifier = Modifier.size(18.dp))
                Text(Testi.t(Chiave.INFO_PRIMO_ULTIMO), style = stile(13, colore = p.testo2))
            }
        }
    }
}

@Composable
private fun SchedaEstremoVista(s: SchedaEstremo) {
    val p = colori
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).scheda(p, 20.dp)) {
        Column(Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(s.titolo, style = stile(14, FontWeight.Medium, p.testo2))
            Text(s.ora, style = stile(40, FontWeight.Bold, p.testo, cifreUguali = true).copy(lineHeight = 44.sp))
            Text(s.treno, style = stile(15, FontWeight.Medium, p.testo))
            Box(Modifier.padding(vertical = 6.dp).fillMaxWidth().height(1.dp).background(p.divisore))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier.weight(1f).clearAndSetSemantics { contentDescription = s.binario?.let { Testi.t(Chiave.BINARIO_NUMERO, it) } ?: "" },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (s.binario != null) {
                        Text(Testi.t(Chiave.BINARIO_PAROLA), style = stile(14, colore = p.testo2))
                        RiquadroBinarioPiccolo(s.binario, StatoBinario.PREVISTO)
                    }
                }
                if (s.altro != null) Text(s.altro, style = stile(13, colore = p.testo2))
            }
        }
        DivisoreTratteggiato(14.dp)
        val r = s.ritardo
        when (s.colonna) {
            ColonnaEstremo.PARTITO -> ColonnaRitardo("", Testi.t(Chiave.VOCE_PARTITO), p.testo2, larghezza = 92.dp, dimensione = 13, nota = s.nota)
            ColonnaEstremo.ADESSO -> ColonnaRitardo(
                Testi.t(Chiave.VOCE_RITARDO), if (r != null) numeroRitardo(r) else "–", if (r != null) coloreRitardo(p, r) else p.testo2,
                larghezza = 92.dp, dimensione = 28, nota = s.nota,
            )
            ColonnaEstremo.DI_SOLITO -> ColonnaRitardo(
                Testi.t(Chiave.VOCE_DI_SOLITO), if (r != null) numeroRitardo(r) else "–", if (r != null) coloreRitardo(p, r, true) else p.testo2,
                larghezza = 92.dp, dimensione = 28, nota = s.nota,
            )
            ColonnaEstremo.NIENTE -> ColonnaRitardo(Testi.t(Chiave.VOCE_DI_SOLITO), "–", p.testo2, larghezza = 92.dp, dimensione = 28)
        }
    }
}

/** I giorni dei chip: oggi, domani e il prossimo fine settimana (se non è già oggi o domani). */
private fun giorniScelti(adesso: Long): List<Int> {
    val oggi = OraRoma.daEpoch(adesso).giornoSettimana
    val giorni = mutableListOf(0, 1)
    for (fine in listOf(6, 7)) {
        val tra = (fine - oggi + 7) % 7
        if (tra > 1) giorni += tra
    }
    return giorni.distinct().sorted()
}

private fun nomeChip(offset: Int, adesso: Long): String = when (offset) {
    0 -> Testi.t(Chiave.OGGI)
    1 -> Testi.t(Chiave.DOMANI)
    else -> Formati.nomeGiorno(OraRoma.daEpoch(adesso + offset * 86_400_000L).giornoSettimana).replaceFirstChar { it.uppercase() }
}

/** Primo e ultimo treno collegata ai dati: orario di lefrecce.it, «di solito» dalle statistiche, ritardo di adesso. */
@Composable
fun SchermataPrimoUltimo(app: MioTrenoApp, trattaId: String?, onIndietro: () -> Unit) {
    val tratte = remember { app.dati.tratte() }
    val tratta = tratte.firstOrNull { it.id == trattaId } ?: tratte.firstOrNull()
    var verso by rememberSaveable { mutableIntStateOf(1) }
    var giorno by rememberSaveable { mutableIntStateOf(0) }
    val adesso = remember { adessoMs() }
    val offset = remember(adesso) { giorniScelti(adesso) }
    var schede by remember { mutableStateOf<List<SchedaEstremo>>(emptyList()) }
    var caricamento by remember { mutableStateOf(true) }
    var errore by remember { mutableStateOf<String?>(null) }

    if (tratta == null) {
        Column(Modifier.fillMaxSize().background(colori.sfondo)) {
            TestataIndietro(Testi.t(Chiave.PRIMO_ULTIMO_TITOLO), onIndietro)
            Messaggio(Testi.t(Chiave.NESSUNA_TRATTA))
        }
        return
    }
    val (da, a) = if (verso == 0) tratta.da to tratta.a else tratta.a to tratta.da

    LaunchedEffect(tratta.id, verso, giorno) {
        caricamento = true
        errore = null
        schede = emptyList()
        try {
            val idDa = app.leFrecce.idDi(da)
            val idA = app.leFrecce.idDi(a)
            if (idDa == null || idA == null) {
                errore = Testi.t(Chiave.NESSUN_TRENO_GIORNO)
            } else {
                val n = offset.getOrElse(giorno) { 0 }
                val mezzanotte = OraRoma.mezzanotte(adessoMs() + n * 86_400_000L)
                val dopo = OraRoma.mezzanotte(mezzanotte + 36 * 3_600_000L)
                val statistiche = app.puntualita()
                val ultimo = PrimoUltimo.ultimo(app.leFrecce, idDa, idA, mezzanotte)
                val primo = PrimoUltimo.primo(app.leFrecce, idDa, idA, dopo)
                val nomeDopo = Formati.nomeGiorno(OraRoma.daEpoch(dopo).giornoSettimana)
                val titoloUltimo = when (n) {
                    0 -> Testi.t(Chiave.ULTIMO_STASERA)
                    1 -> Testi.t(Chiave.ULTIMO_DOMANI)
                    else -> Testi.t(Chiave.ULTIMO_DI, Formati.nomeGiorno(OraRoma.daEpoch(mezzanotte).giornoSettimana))
                }
                val titoloPrimo = if (n == 0) Testi.t(Chiave.PRIMO_DOMANI) else Testi.t(Chiave.PRIMO_DI, nomeDopo)
                val nuove = mutableListOf<SchedaEstremo>()
                ultimo?.let { nuove += scheda(app, it, titoloUltimo, Chiave.PENULTIMO_ALLE, da, statistiche, dalVivo = true) }
                primo?.let { nuove += scheda(app, it, titoloPrimo, Chiave.SECONDO_ALLE, da, statistiche, dalVivo = false) }
                schede = nuove
                if (nuove.isEmpty()) errore = Testi.t(Chiave.NESSUN_TRENO_GIORNO)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errore = Testi.t(Chiave.ERRORE_RETE)
        }
        caricamento = false
    }

    ContenutoPrimoUltimo(
        verso = verso,
        tratta = "${da.nomeBello} → ${a.nomeBello}",
        giorni = offset.map { nomeChip(it, adesso) },
        giorno = giorno,
        schede = schede,
        caricamento = caricamento,
        errore = errore,
        onVerso = { verso = it },
        onGiorno = { giorno = it },
        onIndietro = onIndietro,
    )
}

/** Il primo treno della soluzione e la sua scheda; [dalVivo]: se parte entro tre ore, il ritardo di adesso. */
private suspend fun scheda(
    app: MioTrenoApp,
    e: Estremo,
    titolo: String,
    chiaveAltro: Chiave,
    da: Stazione,
    statistiche: StatistichePuntualita?,
    dalVivo: Boolean,
): SchedaEstremo {
    val s: Soluzione = e.soluzione
    val tappa = s.tratte.firstOrNull()
    val numero = tappa?.numero
    val nome = tappa?.let { "${it.categoria.ifBlank { NomiTreni.lungo(it.sigla) }} ${it.numero ?: ""}".trim() } ?: ""
    val solito = if (numero != null) statistiche?.fermata(numero, da.codice)?.second else null
    var binario = solito?.binarioSolito
    var colonna = if (solito != null) ColonnaEstremo.DI_SOLITO else ColonnaEstremo.NIENTE
    var ritardo = solito?.ritardoSolito
    var nota = if (solito != null) Testi.t(Chiave.ULTIMO_MESE) else null
    val mancano = s.partenzaMs - adessoMs()
    if (dalVivo && numero != null && mancano in -2 * 3_600_000L..3 * 3_600_000L) {
        val a: Andamento? = try {
            app.viaggiaTreno.andamentoDiOggi(numero)
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            null
        }
        val f = a?.fermate?.firstOrNull { it.codice == da.codice }
        if (a != null && f != null) {
            binario = f.binario ?: binario
            if (f.passata) {
                colonna = ColonnaEstremo.PARTITO
                ritardo = null
                nota = f.partenzaRealeMs?.let { OraRoma.oraMinuti(it) }
            } else {
                colonna = ColonnaEstremo.ADESSO
                ritardo = a.ritardo
                nota = Testi.t(Chiave.PARTE_ALLE, OraRoma.oraMinuti(s.partenzaMs + a.ritardo * 60_000L))
            }
        }
    }
    return SchedaEstremo(
        titolo = titolo,
        ora = s.partenza,
        treno = nome,
        binario = binario,
        altro = e.vicino?.let { Testi.t(chiaveAltro, it.partenza) },
        colonna = colonna,
        ritardo = ritardo,
        nota = nota,
    )
}
