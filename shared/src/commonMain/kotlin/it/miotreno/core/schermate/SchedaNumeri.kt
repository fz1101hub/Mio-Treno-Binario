package it.miotreno.core.schermate

import it.miotreno.core.modello.NomiTreni
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.Tratta
import it.miotreno.core.viaggi.RiepilogoViaggi
import it.miotreno.core.viaggi.Statistiche
import it.miotreno.core.viaggi.TrenoFrequente
import it.miotreno.core.viaggi.Viaggio
import kotlin.math.roundToInt

// «Il tuo mese in treno» e «Il tuo anno in treno», uguali su Android e iPhone.

/** Colori delle caselle e dei record, dalle tavole. */
enum class ColoreNumeri { TESTO, BUONO, AVVISO, ERRORE }

/** Una casella dei numeri: «38 · viaggi · 21 giorni feriali». */
data class CasellaNumeri(val valore: String, val nome: String, val nota: String?, val colore: ColoreNumeri)

/** Una riga dei treni o dei record: «Il più affidabile · Regionale 3216 delle 8:27 · 29 volte su 30». */
data class RigaRecord(val titolo: String, val nome: String, val valore: String, val colore: ColoreNumeri)

data class PaginaMese(
    val titolo: String,
    val sottotitolo: String,
    val caselle: List<CasellaNumeri>,
    val settimane: List<Int>,
    val etichette: List<String>,
    val treni: List<RigaRecord>,
    /** «Venerdì 27 novembre · Regionale 3218» e «+23 min». */
    val ritardoPiuLungo: String?,
    val minutiPiuLungo: String?,
    /** Il viaggio di [ritardoPiuLungo], per il riepilogo da mostrare al lavoro; null se non ha gli orari. */
    val idPiuLungo: String?,
    val vuoto: Boolean,
)

data class PaginaAnno(
    val titolo: String,
    val sottotitolo: String?,
    val viaggi: String,
    val km: String,
    val paragone: String?,
    val caselle: List<CasellaNumeri>,
    val mesi: List<Int>,
    /** «G», «F», «M»… quante sono le barre. */
    val iniziali: List<String>,
    val notaMesi: String?,
    val record: List<RigaRecord>,
    val vuoto: Boolean,
    val anno: Int,
    val nota: String,
)

object Numeri {
    /** Chilometri stimati per viaggio, come scritto nelle tavole. */
    private const val KM_A_VIAGGIO = 10

    /** kg di CO₂ risparmiati per km rispetto all'auto (0,16 − 0,03, come nel dettaglio). */
    private const val CO2_RISPARMIO_KM = 0.13

    /** «REG 3216 · 8:27» → «Regionale 3216 delle 8:27». */
    private fun nomeTreno(t: TrenoFrequente): String {
        val parti = t.nome.split(" · ")
        val sigla = parti[0]
        val ora = parti.getOrNull(1)
        val nome = "${NomiTreni.lungo(sigla.substringBefore(' '))} ${sigla.substringAfter(' ', "")}".trim()
        return if (ora != null) Testi.t(Chiave.TRENO_DELLE, nome, ora) else nome
    }

    private fun nomeTreno(v: Viaggio): String = "${NomiTreni.lungo(v.categoria)} ${v.sigla.substringAfterLast(' ')}".trim()

    private fun inOrario(r: RiepilogoViaggi) = CasellaNumeri(
        r.inOrario.toString(), Testi.t(Chiave.STAT_IN_ORARIO_NOME),
        Testi.t(Chiave.STAT_IN_ORARIO_NOTA, (r.percentualeInOrario ?: 0).toString()), ColoreNumeri.BUONO,
    )

    private fun co2(r: RiepilogoViaggi, km: Int = r.viaggi * KM_A_VIAGGIO) = CasellaNumeri(
        "~${(km * CO2_RISPARMIO_KM).roundToInt()} kg", Testi.t(Chiave.STAT_CO2_NOME), Testi.t(Chiave.STAT_CO2_NOTA), ColoreNumeri.TESTO,
    )

    /** Nei primi giorni del mese si racconta quello appena finito. */
    private const val PRIMI_GIORNI = 7

    /** (anno, mese) da raccontare: quello in corso, o nei suoi primi giorni quello prima, se ha dei viaggi. */
    internal fun meseDaRaccontare(viaggi: List<Viaggio>, adessoMs: Long): Pair<Int, Int> {
        val oggi = OraRoma.daEpoch(adessoMs)
        val prima = if (oggi.mese == 1) oggi.anno - 1 to 12 else oggi.anno to oggi.mese - 1
        val conViaggi = viaggi.any { v -> OraRoma.daEpoch(v.partenzaMs).let { it.anno to it.mese } == prima }
        return if (oggi.giorno <= PRIMI_GIORNI && conViaggi) prima else oggi.anno to oggi.mese
    }

    /** L'anno da raccontare: a gennaio quello appena finito, se ha dei viaggi. */
    internal fun annoDaRaccontare(viaggi: List<Viaggio>, adessoMs: Long): Int {
        val oggi = OraRoma.daEpoch(adessoMs)
        val prima = oggi.anno - 1
        return if (oggi.mese == 1 && viaggi.any { OraRoma.daEpoch(it.partenzaMs).anno == prima }) prima else oggi.anno
    }

    /** «Il tuo mese in treno» da mostrare adesso. */
    fun mese(viaggi: List<Viaggio>, tratta: Tratta?, adessoMs: Long): PaginaMese {
        val (anno, mese) = meseDaRaccontare(viaggi, adessoMs)
        return mese(viaggi, tratta, anno, mese)
    }

    /** Il mese [mese] dell'anno [anno]. */
    fun mese(viaggi: List<Viaggio>, tratta: Tratta?, anno: Int, mese: Int): PaginaMese {
        val r = Statistiche.mese(viaggi, anno, mese)
        val feriali = viaggi.map { OraRoma.daEpoch(it.partenzaMs) }
            .filter { it.anno == anno && it.mese == mese && it.giornoSettimana <= 5 }.map { it.giorno }.distinct().size
        val nomeMese = Formati.nomeMese(mese)
        val lungo = r.ritardoPiuLungo
        return PaginaMese(
            titolo = Testi.t(Chiave.MESE_IN_TRENO, nomeMese),
            sottotitolo = listOfNotNull(
                "${nomeMese.replaceFirstChar { it.uppercase() }} $anno", tratta?.let { "${it.da.nomeBello} ↔ ${it.a.nomeBello}" },
            ).joinToString(" · "),
            caselle = listOf(
                CasellaNumeri(r.viaggi.toString(), Testi.t(Chiave.STAT_VIAGGI_NOME), Testi.t(Chiave.STAT_GIORNI_FERIALI, feriali.toString()), ColoreNumeri.TESTO),
                inOrario(r),
                CasellaNumeri("${r.minutiPersi}′", Testi.t(Chiave.STAT_PERSI_NOME), Testi.t(Chiave.STAT_MINUTI_VIAGGIO, Formati.decimi(r.minutiAViaggioPer10)), ColoreNumeri.AVVISO),
                co2(r),
            ),
            settimane = r.perPeriodo,
            etichette = r.etichette,
            treni = listOfNotNull(
                r.piuAffidabile?.let {
                    RigaRecord(Testi.t(Chiave.STAT_PIU_AFFIDABILE), nomeTreno(it), Testi.t(Chiave.STAT_VOLTE_IN_ORARIO, it.inOrario.toString(), it.volte.toString()), ColoreNumeri.BUONO)
                },
                r.menoAffidabile?.let {
                    RigaRecord(Testi.t(Chiave.STAT_MENO_AFFIDABILE), nomeTreno(it), Testi.t(Chiave.STAT_RITARDO_MEDIO, it.ritardoMedio.toString()), ColoreNumeri.ERRORE)
                },
            ),
            ritardoPiuLungo = lungo?.let { v ->
                Testi.t(Chiave.STAT_RITARDO_GIORNO, Formati.giornoEsteso(v.partenzaMs, conAnno = false).replaceFirstChar { it.uppercase() }, nomeTreno(v))
            },
            minutiPiuLungo = lungo?.let { "+${it.ritardo} min" },
            idPiuLungo = lungo?.takeIf { it.arrivoMs != null }?.id,
            vuoto = r.viaggi == 0,
        )
    }

    /** «Il tuo anno in treno»: l'anno in corso fino a oggi, a gennaio quello appena finito. */
    fun anno(viaggi: List<Viaggio>, adessoMs: Long): PaginaAnno = anno(viaggi, adessoMs, null)

    /** Con [kmVeri] quelli misurati sulle linee ([SchedaItalia]), se no una stima. */
    fun anno(viaggi: List<Viaggio>, adessoMs: Long, kmVeri: Int?): PaginaAnno {
        val oggi = OraRoma.daEpoch(adessoMs)
        val anno = annoDaRaccontare(viaggi, adessoMs)
        val r = Statistiche.anno(viaggi, anno)
        val km = kmVeri ?: (r.viaggi * KM_A_VIAGGIO)
        val mesi = if (anno == oggi.anno) r.perPeriodo.take(oggi.mese) else r.perPeriodo
        val peggiore = mesi.withIndex().maxByOrNull { it.value }?.takeIf { it.value > 0 }
        val ore = r.minutiPersi / 60
        val finito = anno != oggi.anno || (oggi.mese == 12 && oggi.giorno == 31)
        return PaginaAnno(
            titolo = Testi.t(Chiave.ANNO_IN_TRENO, anno.toString()),
            sottotitolo = if (finito) null else Testi.t(Chiave.ANNO_DAL, Formati.giornoBreve(adessoMs)),
            viaggi = Testi.t(Chiave.ANNO_VIAGGI, Formati.migliaia(r.viaggi)),
            km = Testi.t(if (kmVeri == null) Chiave.ANNO_KM else Chiave.ANNO_KM_VERI, Formati.migliaia(km)),
            paragone = when {
                km > 6900 -> Testi.t(Chiave.KM_NEW_YORK)
                km > 2400 -> Testi.t(Chiave.KM_MOSCA)
                km > 1430 -> Testi.t(Chiave.KM_LONDRA)
                km > 1100 -> Testi.t(Chiave.KM_PARIGI)
                km > 480 -> Testi.t(Chiave.KM_MILANO)
                else -> null
            },
            caselle = listOf(
                CasellaNumeri(
                    Testi.t(Chiave.STAT_PERCENTO, (r.percentualeInOrario ?: 0).toString()), Testi.t(Chiave.STAT_IN_ORARIO_NOME), inOrario(r).nota, ColoreNumeri.BUONO,
                ),
                CasellaNumeri(
                    if (ore >= 1) Testi.t(Chiave.STAT_ORE_PERSE, ore.toString()) else "${r.minutiPersi}′", Testi.t(Chiave.STAT_PERSI_NOME),
                    Testi.t(Chiave.STAT_MINUTI_PER_VIAGGIO, Formati.migliaia(r.minutiPersi), Formati.decimi(r.minutiAViaggioPer10)), ColoreNumeri.AVVISO,
                ),
                co2(r, km),
                CasellaNumeri(r.soppressi.toString(), Testi.t(Chiave.STAT_SOPPRESSI_NOME), Testi.t(Chiave.STAT_SOPPRESSI_NOTA), ColoreNumeri.TESTO),
            ),
            mesi = mesi,
            iniziali = Testi.t(Chiave.INIZI_MESI).split(',').take(mesi.size),
            notaMesi = peggiore?.let { Testi.t(Chiave.STAT_MESE_PEGGIORE, Formati.nomeMese(it.index + 1), it.value.toString()) },
            record = listOfNotNull(
                r.piuPreso?.let { RigaRecord(Testi.t(Chiave.STAT_PIU_PRESO), nomeTreno(it), Testi.t(Chiave.STAT_VOLTE, it.volte.toString()), ColoreNumeri.TESTO) },
                r.piuAffidabile?.let {
                    RigaRecord(Testi.t(Chiave.STAT_PIU_AFFIDABILE), nomeTreno(it), Testi.t(Chiave.STAT_IN_ORARIO_PERCENTO, (it.inOrario * 100 / it.volte).toString()), ColoreNumeri.BUONO)
                },
                r.ritardoPiuLungo?.let { v ->
                    RigaRecord(
                        Testi.t(Chiave.STAT_RITARDO_PIU_LUNGO),
                        Testi.t(Chiave.STAT_RITARDO_GIORNO, nomeTreno(v), Formati.giornoEsteso(v.partenzaMs, conAnno = false)),
                        "+${v.ritardo} min", ColoreNumeri.ERRORE,
                    )
                },
            ),
            vuoto = r.viaggi == 0,
            anno = anno,
            nota = Testi.t(if (kmVeri == null) Chiave.STAT_NOTA_ANNO else Chiave.STAT_NOTA_ANNO_VERI),
        )
    }
}
