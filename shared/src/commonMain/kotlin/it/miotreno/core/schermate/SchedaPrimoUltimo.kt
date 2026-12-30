package it.miotreno.core.schermate

import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.NomiTreni
import it.miotreno.core.modello.Stazione
import it.miotreno.core.primoultimo.Estremo
import it.miotreno.core.primoultimo.PrimoUltimo
import it.miotreno.core.puntualita.StatistichePuntualita
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.tempo.partenzaPrevista
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.OrarioTratta
import kotlinx.coroutines.CancellationException

// «Primo e ultimo treno», uguale su Android e iPhone.

/** Come si riempie la colonna a destra di una scheda. */
enum class ColonnaEstremo { DI_SOLITO, ADESSO, PARTITO, SOPPRESSO, NIENTE }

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

object SchedePrimoUltimo {
    /** Fino alle 3 di notte è ancora la giornata di ieri: «l'ultimo treno di stasera» è quello che deve ancora passare. */
    private fun diServizio(adessoMs: Long): Long = adessoMs - PrimoUltimo.INIZIO_ORE * 3_600_000L

    /** I giorni dei chip: oggi, domani e il prossimo fine settimana (se non è già oggi o domani). */
    fun giorni(adesso: Long): List<Int> {
        val oggi = OraRoma.daEpoch(diServizio(adesso)).giornoSettimana
        val giorni = mutableListOf(0, 1)
        for (fine in listOf(6, 7)) {
            val tra = (fine - oggi + 7) % 7
            if (tra > 1) giorni += tra
        }
        return giorni.distinct().sorted()
    }

    /** «Oggi», «Domani», «Sabato». */
    fun nomeGiorno(offset: Int, adesso: Long): String = when (offset) {
        0 -> Testi.t(Chiave.OGGI)
        1 -> Testi.t(Chiave.DOMANI)
        else -> Formati.nomeGiorno(OraRoma.daEpoch(diServizio(adesso) + offset * 86_400_000L).giornoSettimana).replaceFirstChar { it.uppercase() }
    }

    /** L'ultimo treno del giorno [tra] giorni e il primo di quello dopo; vuota se non ce ne sono. */
    @Throws(Exception::class)
    suspend fun carica(
        leFrecce: LeFrecce, viaggiaTreno: ViaggiaTreno, statistiche: StatistichePuntualita?, da: Stazione, a: Stazione, tra: Int, adessoMs: Long,
    ): List<SchedaEstremo> {
        val orario = OrarioTratta.fra(leFrecce, da, a) ?: return emptyList()
        // Da mezzogiorno: il cambio dell'ora legale non sposta il giorno.
        val mezzanotte = OraRoma.mezzanotte(OraRoma.mezzanotte(diServizio(adessoMs)) + 12 * 3_600_000L + tra * 86_400_000L)
        val dopo = OraRoma.mezzanotte(mezzanotte + 36 * 3_600_000L)
        val ultimo = PrimoUltimo.ultimo(orario, mezzanotte)
        val primo = PrimoUltimo.primo(orario, dopo)
        val titoloUltimo = when (tra) {
            0 -> Testi.t(Chiave.ULTIMO_STASERA)
            1 -> Testi.t(Chiave.ULTIMO_DOMANI)
            else -> Testi.t(Chiave.ULTIMO_DI, Formati.nomeGiorno(OraRoma.daEpoch(mezzanotte).giornoSettimana))
        }
        val titoloPrimo = if (tra == 0) Testi.t(Chiave.PRIMO_DOMANI)
        else Testi.t(Chiave.PRIMO_DI, Formati.nomeGiorno(OraRoma.daEpoch(dopo).giornoSettimana))
        return listOfNotNull(
            ultimo?.let { scheda(viaggiaTreno, it, titoloUltimo, Chiave.PENULTIMO_ALLE, da, statistiche, dalVivo = true) },
            primo?.let { scheda(viaggiaTreno, it, titoloPrimo, Chiave.SECONDO_ALLE, da, statistiche, dalVivo = false) },
        )
    }

    /** Il primo treno della soluzione e la sua scheda; [dalVivo]: se parte entro tre ore, il ritardo di adesso. */
    private suspend fun scheda(
        viaggiaTreno: ViaggiaTreno,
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
        if (dalVivo && tappa != null && numero != null && mancano in -2 * 3_600_000L..3 * 3_600_000L) {
            val a: Andamento? = try {
                viaggiaTreno.andamentoDellaTappa(tappa)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                null
            }
            // Alle 22 il treno delle 0:20 che ViaggiaTreno conosce può essere quello di ieri notte: non dice niente di stasera.
            val f = a?.takeIf { ViaggiaTreno.diQuestaCorsa(it, tappa) }?.fermate?.firstOrNull { it.codice == da.codice }
            if (a != null && f != null) {
                binario = f.binario ?: binario
                if (a.soppresso || ViaggiaTreno.salta(a, tappa)) {
                    colonna = ColonnaEstremo.SOPPRESSO
                    binario = null
                    ritardo = null
                    nota = null
                } else if (a.ripartito(f, adessoMs())) {
                    colonna = ColonnaEstremo.PARTITO
                    ritardo = null
                    nota = f.partenzaRealeMs?.let { OraRoma.oraMinuti(it) }
                } else if (a.ritardoNoto) {
                    colonna = ColonnaEstremo.ADESSO
                    ritardo = a.ritardo
                    nota = Testi.t(Chiave.PARTE_ALLE, OraRoma.oraMinuti(partenzaPrevista(s.partenzaMs, a.ritardo)))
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
}
