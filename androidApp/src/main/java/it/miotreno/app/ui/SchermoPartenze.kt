package it.miotreno.app.ui

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.shape.CircleShape
import it.miotreno.core.schermate.StatoLinea
import it.miotreno.core.schermate.LivelloLinea
import it.miotreno.core.schermate.LineaAdesso
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.onClick
import it.miotreno.core.puntualita.PuntualitaFermata
import it.miotreno.core.fonti.SaluteFonti
import it.miotreno.core.funzioni.Funzione
import it.miotreno.core.schermate.SchedaPianoB
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.size
import it.miotreno.core.schermate.LeTuePartenze
import android.widget.Toast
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.miotreno.app.MioTrenoApp
import it.miotreno.core.dati.TrenoPreferito
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.ProssimiTreni
import it.miotreno.core.tratte.ProssimoTreno
import it.miotreno.core.tratte.Tratta
import kotlinx.coroutines.CancellationException

class AzioniPartenze(
    val onAvvisi: () -> Unit = {},
    val onCambiaDirezione: () -> Unit = {},
    val onCorsa: (String) -> Unit = {},
    val onPreferito: (String) -> Unit = {},
    val onSuccessivi: () -> Unit = {},
    val onPrimoUltimo: () -> Unit = {},
    val onMioMattino: () -> Unit = {},
    val onRiprova: () -> Unit = {},
    val onCercaTratta: () -> Unit = {},
    val onPianoB: () -> Unit = {},
)

/** «Le tue partenze» come nella tavola M3-Partenze. [da] null = nessuna tratta salvata. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ContenutoPartenze(
    da: String?,
    a: String?,
    aggiornato: String?,
    prossima: CorsaPartenza?,
    altre: List<CorsaPartenza>,
    caricamento: Boolean,
    errore: Boolean,
    avvisiNuovi: Boolean,
    azioni: AzioniPartenze,
    scioperi: Int = 0,
    /** «Regionale 3214 soppresso»: con il Piano B acceso, l'invito a vedere le alternative. */
    pianoB: String? = null,
    /** «Treni | Bus e metro» sotto il titolo, se c'è da scegliere. */
    scelta: (@Composable () -> Unit)? = null,
    /** I ritardi sono arrivati insieme agli orari. */
    vivo: Boolean = true,
    /** «Sulla linea 4 treni su 7 con oltre 10 minuti di ritardo». */
    linea: StatoLinea? = null,
) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataMarchio(avvisiNuovi, azioni.onAvvisi, scioperi)
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            TitoloGrande(Testi.t(Chiave.LE_TUE_PARTENZE))
            scelta?.invoke()
            if (da == null || a == null) {
                Text(Testi.t(Chiave.NESSUNA_TRATTA), style = stile(15, colore = p.testo2))
                PulsantePieno(Testi.t(Chiave.CERCA_UNA_TRATTA), azioni.onCercaTratta)
                return@Column
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(Testi.t(Chiave.TRATTA_ATTIVA), style = stile(12, FontWeight.Medium, p.testo2, spaziatura = 1f))
                    Text(da, style = stile(18, FontWeight.Medium, p.testo), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(a, style = stile(18, FontWeight.Medium, p.testo), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                PulsanteIcona(Icone.Freccia, Testi.t(Chiave.CAMBIA_DIREZIONE), azioni.onCambiaDirezione, tinta = p.suTonale, sfondo = p.tonale)
            }
            if (aggiornato != null) PillolaTempoReale(aggiornato, Modifier.fillMaxWidth(), vivo)
            if (linea != null) RigaLinea(linea)
            when {
                prossima != null -> SchedaProssimaCorsa(prossima) { azioni.onCorsa(prossima.chiave) }
                caricamento -> Attesa()
                errore -> Messaggio(Testi.t(Chiave.ERRORE_RETE), Testi.t(Chiave.RIPROVA), azioni.onRiprova)
                else -> Text(Testi.t(Chiave.NESSUN_TRENO), style = stile(15, colore = p.testo2))
            }
            if (pianoB != null) InvitoPianoB(pianoB, azioni.onPianoB)
            if (altre.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    TitoloSezioneLink(Testi.t(Chiave.ALTRE_CORSE))
                    for (c in altre) RigaAltraCorsa(c, { azioni.onCorsa(c.chiave) }, { azioni.onPreferito(c.chiave) })
                }
            }
            // Con i caratteri grandi, o in portoghese, vanno a capo.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChipTonale(Testi.t(Chiave.SUCCESSIVI), azioni.onSuccessivi)
                ChipTonale(Testi.t(Chiave.PRIMO_ULTIMO), azioni.onPrimoUltimo)
                ChipTonale(Testi.t(Chiave.IL_MIO_MATTINO), azioni.onMioMattino)
            }
        }
    }
}

/** Com'è la linea adesso: un pallino del colore giusto e una frase. */
@Composable
private fun RigaLinea(l: StatoLinea) {
    val p = colori
    val colore = when (l.livello) {
        LivelloLinea.REGOLARE -> p.linea
        LivelloLinea.RALLENTATA -> p.avviso
        LivelloLinea.IN_RITARDO -> p.errore
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.padding(top = 5.dp).size(8.dp).background(colore, CircleShape))
        Text(l.testo, style = stile(13, colore = p.testo))
    }
}

@Composable
private fun SchedaProssimaCorsa(c: CorsaPartenza, onDettagli: () -> Unit) {
    val ritardoOra = c.ritardo
    val p = colori
    val descrizione = listOfNotNull(
        Testi.t(Chiave.PROSSIMA_CORSA), c.treno, Testi.t(Chiave.ALLE_ORE, c.ora), c.destinazione,
        c.binario?.let { Testi.t(Chiave.BINARIO, it) } ?: c.binarioSolito?.let { it.breve + ", " + it.conteggio },
        ritardoAParole(ritardoOra, c.storico, c.soppresso), c.parteAlle,
    ).joinToString(", ")
    // Tutta la scheda apre i dettagli: con TalkBack è una voce sola, con la sua azione.
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).scheda(p, 20.dp).clickable(role = Role.Button, onClickLabel = Testi.t(Chiave.DETTAGLI), onClick = onDettagli)
            .clearAndSetSemantics {
                contentDescription = descrizione
                role = Role.Button
                onClick(Testi.t(Chiave.DETTAGLI)) { onDettagli(); true }
            },
    ) {
        Column(Modifier.weight(1f).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(Testi.t(Chiave.PROSSIMA_CORSA), style = stile(14, FontWeight.Medium, p.testo2))
            Text(c.ora, style = stile(44, FontWeight.Bold, p.testo, cifreUguali = true).copy(lineHeight = 48.sp))
            Text(c.treno, style = stile(16, FontWeight.Medium, p.testo), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(c.destinazione, style = stile(14, colore = p.testo2), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box(Modifier.padding(vertical = 6.dp).fillMaxWidth().height(1.dp).background(p.divisore))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val solito = c.binarioSolito
                if (solito != null) {
                    // Non è confermato: senza grassetto, con quante volte su quante.
                    Column(Modifier.weight(1f)) {
                        Text(solito.breve.replaceFirstChar { it.uppercase() }, style = stile(14, colore = p.testo2))
                        Text(solito.conteggio, style = stile(12, colore = p.testo2))
                    }
                } else {
                    Text(
                        buildAnnotatedString {
                            append(Testi.t(Chiave.BINARIO_PAROLA) + " ")
                            withStyle(SpanStyle(fontSize = 17.sp, fontWeight = FontWeight.Bold, color = p.testo)) { append(c.binario ?: "–") }
                        },
                        style = stile(15, colore = p.testo2),
                        modifier = Modifier.weight(1f),
                    )
                }
                LinkFreccia(Testi.t(Chiave.DETTAGLI), onDettagli, dimensione = 15, dimensioneIcona = 18.dp, altezza = 40.dp)
            }
        }
        DivisoreTratteggiato(14.dp)
        when {
            c.soppresso -> ColonnaRitardo("", Testi.t(Chiave.SOPPRESSO).uppercase(), p.errore, larghezza = 100.dp, dimensione = 13)
            ritardoOra == null -> ColonnaRitardo(Testi.t(Chiave.VOCE_RITARDO), "–", p.testo2, larghezza = 100.dp, dimensione = 40, dimensioneVoce = 12)
            else -> ColonnaRitardo(
                Testi.t(if (c.storico) Chiave.VOCE_DI_SOLITO else Chiave.VOCE_RITARDO),
                numeroRitardo(ritardoOra),
                coloreRitardo(p, ritardoOra, c.storico),
                nota = c.parteAlle,
                larghezza = 100.dp,
                dimensione = 40,
                dimensioneVoce = 12,
                dimensioneNota = 13,
                spazio = 4.dp,
            )
        }
    }
}

@Composable
private fun RigaAltraCorsa(c: CorsaPartenza, onClick: () -> Unit, onPreferito: () -> Unit) {
    val binarioPrimaOra = c.binarioPrima
    val p = colori
    val linea = p.divisore
    val descrizione = listOfNotNull(
        Testi.t(Chiave.ALLE_ORE, c.ora), c.treno, c.destinazione,
        c.binario?.let { if (binarioPrimaOra != null) Testi.t(Chiave.BINARIO_ERA, it, binarioPrimaOra) else Testi.t(Chiave.BINARIO, it) } ?: c.binarioSolito?.breve,
        ritardoAParole(c.ritardo, c.storico, c.soppresso),
        if (c.ultimo) Testi.t(Chiave.ULTIMO_DI_OGGI).lowercase() else null,
    ).joinToString(", ")
    Box(
        Modifier.fillMaxWidth().drawBehind {
            drawLine(linea, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), strokeWidth = 1.dp.toPx())
        },
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).height(IntrinsicSize.Min)
                .clickable(role = Role.Button, onClick = onClick)
                .clearAndSetSemantics {
                    contentDescription = descrizione
                    role = Role.Button
                },
        ) {
            Row(
                Modifier.weight(1f).align(Alignment.CenterVertically).padding(top = 8.dp, bottom = 8.dp, end = 46.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(c.ora, style = stile(20, FontWeight.Bold, p.testo, cifreUguali = true), modifier = Modifier.widthIn(min = 56.dp), maxLines = 1, softWrap = false)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(c.destinazione, style = stile(15, FontWeight.Medium, p.testo), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        buildAnnotatedString {
                            append(c.treno)
                            val bin = c.binario
                            if (bin != null) {
                                append(" · ")
                                val testo = if (binarioPrimaOra != null) Testi.t(Chiave.BINARIO_ERA, bin, binarioPrimaOra) else Testi.t(Chiave.BINARIO, bin)
                                if (binarioPrimaOra != null) {
                                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = p.avviso)) { append(testo) }
                                } else {
                                    append(testo)
                                }
                            }
                        },
                        style = stile(13, colore = p.testo2),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    c.binarioSolito?.let { Text(it.breve.replaceFirstChar { x -> x.uppercase() }, style = stile(13, colore = p.testo2), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    if (c.ultimo) {
                        Box(
                            Modifier.heightIn(min = 20.dp).background(p.erroreSfondo, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(Testi.t(Chiave.ULTIMO_DI_OGGI), style = stile(11, FontWeight.Bold, p.erroreTesto, spaziatura = 0.5f))
                        }
                    }
                }
            }
            DivisoreTratteggiato()
            ColonnaRitardoTratta(c.ritardo, c.storico, c.soppresso)
        }
        PulsanteIcona(
            if (c.preferito) Icone.CuorePieno else Icone.Cuore,
            Testi.t(if (c.preferito) Chiave.TOGLI_TRENO_PREFERITI else Chiave.AGGIUNGI_TRENO_PREFERITI, c.ora),
            onPreferito,
            tinta = p.primario,
            // La colonna del ritardo si allarga con il testo grande: il cuore resta fuori.
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 4.dp + 84.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.6f)),
        )
    }
}

/** «Le tue partenze» collegata ai dati: la tratta attiva, il verso del momento, ritardi e «di solito». */
@Composable
fun SchermataLeTuePartenze(
    app: MioTrenoApp,
    /** La tratta da mostrare (id); null = la prima. */
    attiva: String?,
    /** Da una scorciatoia dell'icona: comincia con «ritorno» o «andata»; null = il verso del momento. */
    versoChiesto: String? = null,
    onAvvisi: () -> Unit,
    onCorsa: (ProssimoTreno) -> Unit,
    onPrimoUltimo: (Tratta) -> Unit,
    onMioMattino: () -> Unit,
    onCercaTratta: () -> Unit,
    onPianoB: (Tratta) -> Unit = {},
    /** Passa a «Bus e metro»; null se «Indirizzi e mezzi pubblici» è spenta. */
    onBus: (() -> Unit)? = null,
) {
    val contesto = LocalContext.current
    val stato by app.stato.collectAsStateWithLifecycle()
    val tratte = remember(stato) { app.dati.tratteDa(stato) }
    val preferiti = remember(stato) { app.dati.treniPreferitiDa(stato).map { it.numero }.toSet() }
    var quanti by rememberSaveable { mutableIntStateOf(QUANTI_INIZIALI) }
    var giro by remember { mutableIntStateOf(0) }
    val base = tratte.firstOrNull { it.id == attiva } ?: tratte.firstOrNull()
    var girata by rememberSaveable(attiva, versoChiesto) {
        val delRitorno = base != null && base.versoDelMomento(adessoMs(), app.dati.ritornoDalle13).id != base.id
        mutableStateOf(versoChiesto != null && delRitorno != versoChiesto.startsWith("ritorno"))
    }
    val tratta = base?.versoDelMomento(adessoMs(), app.dati.ritornoDalle13)?.let { if (girata) it.girata() else it }

    var treni by remember { mutableStateOf<List<ProssimoTreno>>(emptyList()) }
    var diSolito by remember { mutableStateOf<Map<Int, PuntualitaFermata>>(emptyMap()) }
    var caricamento by remember { mutableStateOf(true) }
    var errore by remember { mutableStateOf(false) }
    var quando by remember { mutableStateOf<Long?>(null) }
    var trattaMostrata by remember { mutableStateOf<String?>(null) }

    MentreSiVede(tratta?.id, quanti, giro) {
        if (tratta == null) return@MentreSiVede
        // Un'altra tratta: via i treni di quella di prima.
        if (trattaMostrata != tratta.id) treni = emptyList()
        trattaMostrata = tratta.id
        while (true) {
            caricamento = true
            errore = false
            try {
                treni = ProssimiTreni.cerca(app.leFrecce, app.viaggiaTreno, tratta, quanti + 1)
                quando = adessoMs()
                val statistiche = app.puntualita()
                diSolito = LeTuePartenze.diSolito(treni, tratta, statistiche)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errore = true
            }
            caricamento = false
            delay(60_000)
        }
    }

    var linea by remember(tratta?.id) { mutableStateOf<StatoLinea?>(null) }
    // Cambia più piano del prossimo treno: si guarda ogni quattro minuti, solo se la pagina si vede.
    MentreSiVede(tratta?.id, giro) {
        if (tratta == null) return@MentreSiVede
        while (true) {
            linea = LineaAdesso.stato(app.viaggiaTreno, tratta.da, tratta.a, adessoMs())
            delay(LineaAdesso.OGNI_MS)
        }
    }

    val scioperi = scioperiInArrivo(app)
    val mostrati = treni.take(quanti)
    val prossima = mostrati.firstOrNull()?.let { LeTuePartenze.corsa(it, treni.getOrNull(1), diSolito, preferiti) }
    val altre = mostrati.drop(1).mapIndexed { i, t -> LeTuePartenze.corsa(t, treni.getOrNull(i + 2), diSolito, preferiti) }

    ContenutoPartenze(
        da = tratta?.da?.nomeBello,
        a = tratta?.a?.nomeBello,
        aggiornato = quando?.let { SaluteFonti.aggiornati(it, breve = false) },
        vivo = quando?.let { SaluteFonti.vivi(it) } != false,
        linea = linea,
        prossima = prossima,
        altre = altre,
        caricamento = caricamento,
        errore = errore,
        avvisiNuovi = scioperi > 0,
        scioperi = scioperi,
        pianoB = if (app.dati.attiva(Funzione.PIANO_B)) SchedaPianoB.invito(treni) else null,
        scelta = onBus?.let { vai -> { SceltaPartenze(false) { if (it) vai() } } },
        azioni = AzioniPartenze(
            onAvvisi = onAvvisi,
            onCambiaDirezione = { girata = !girata },
            onCorsa = { chiave ->
                mostrati.firstOrNull { LeTuePartenze.chiave(it) == chiave }?.let(onCorsa)
            },
            onPreferito = { chiave ->
                val t = mostrati.firstOrNull { LeTuePartenze.chiave(it) == chiave }
                val tappa = t?.soluzione?.tratte?.firstOrNull()
                val numero = tappa?.numero
                if (t != null && tappa != null && numero != null && tratta != null) {
                    if (numero in preferiti) {
                        app.dati.togliTrenoPreferito(numero)
                    } else if (!app.dati.aggiungiTrenoPreferito(TrenoPreferito(numero, tappa.nomeTreno, t.soluzione.partenza, tratta.da, tratta.a))) {
                        Toast.makeText(contesto, Testi.t(Chiave.PREFERITI_PIENI), Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onSuccessivi = { quanti += QUANTI_INIZIALI },
            onPrimoUltimo = { tratta?.let(onPrimoUltimo) },
            onMioMattino = onMioMattino,
            onRiprova = { giro++ },
            onCercaTratta = onCercaTratta,
            onPianoB = { tratta?.let(onPianoB) },
        ),
    )
}

private const val QUANTI_INIZIALI = 4
