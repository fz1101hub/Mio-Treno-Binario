package it.miotreno.core.tempo

/** Data e ora locali in Italia. [giornoSettimana]: 1 = lunedì … 7 = domenica. */
data class DataOra(
    val anno: Int,
    val mese: Int,
    val giorno: Int,
    val ora: Int,
    val minuto: Int,
    val secondo: Int,
    val giornoSettimana: Int,
    val scartoOre: Int,
)

/**
 * Ora italiana senza librerie esterne: CET d'inverno, CEST d'estate con le regole europee
 * (dall'ultima domenica di marzo all'ultima domenica di ottobre, cambio alle 01:00 UTC).
 */
object OraRoma {
    private const val MS_GIORNO = 86_400_000L
    private const val MS_ORA = 3_600_000L
    private val GIORNI_EN = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    private val MESI_EN = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

    /** Ore da aggiungere all'UTC: 1 d'inverno, 2 d'estate. */
    fun scartoOre(epochMs: Long): Int {
        val anno = daGiorni(floorDiv(epochMs, MS_GIORNO)).first
        val inizio = giorniDaData(anno, 3, ultimaDomenica(anno, 3)) * MS_GIORNO + MS_ORA
        val fine = giorniDaData(anno, 10, ultimaDomenica(anno, 10)) * MS_GIORNO + MS_ORA
        return if (epochMs in inizio until fine) 2 else 1
    }

    fun daEpoch(epochMs: Long): DataOra {
        val scarto = scartoOre(epochMs)
        val locale = epochMs + scarto * MS_ORA
        val giorni = floorDiv(locale, MS_GIORNO)
        val msNelGiorno = locale - giorni * MS_GIORNO
        val (anno, mese, giorno) = daGiorni(giorni)
        val secondi = (msNelGiorno / 1000).toInt()
        return DataOra(
            anno = anno,
            mese = mese,
            giorno = giorno,
            ora = secondi / 3600,
            minuto = (secondi % 3600) / 60,
            secondo = secondi % 60,
            giornoSettimana = giornoSettimana(giorni),
            scartoOre = scarto,
        )
    }

    /** Istante UTC della mezzanotte italiana del giorno di [epochMs] (serve a ViaggiaTreno). */
    fun mezzanotte(epochMs: Long): Long {
        val d = daEpoch(epochMs)
        val giorni = giorniDaData(d.anno, d.mese, d.giorno)
        // La mezzanotte è sempre in ora solare o legale "piena": il cambio avviene alle 2 o alle 3.
        val candidato = giorni * MS_GIORNO - d.scartoOre * MS_ORA
        return giorni * MS_GIORNO - scartoOre(candidato) * MS_ORA
    }

    /** L'ultimo minuto (23:59) del giorno di [epochMs]. */
    fun fineGiorno(epochMs: Long): Long = daEpoch(epochMs).let { aEpoch(it.anno, it.mese, it.giorno, 23, 59) }

    private val FESTE = setOf(101, 106, 425, 501, 602, 815, 1101, 1208, 1225, 1226)

    /** Domenica o festa nazionale (gli orari «feriali» comprendono il sabato). */
    fun festivo(epochMs: Long): Boolean {
        val d = daEpoch(epochMs)
        if (d.giornoSettimana == 7 || d.mese * 100 + d.giorno in FESTE) return true
        // San Francesco, di nuovo festa nazionale dal 2026.
        if (d.anno >= 2026 && d.mese == 10 && d.giorno == 4) return true
        return giorniDaData(d.anno, d.mese, d.giorno) == pasqua(d.anno) + 1
    }

    /** La domenica di Pasqua (algoritmo gregoriano anonimo), in giorni dal 1970. */
    private fun pasqua(anno: Int): Long {
        val a = anno % 19
        val b = anno / 100
        val c = anno % 100
        val h = (19 * a + b - b / 4 - (b - (b + 8) / 25 + 1) / 3 + 15) % 30
        val l = (32 + 2 * (b % 4) + 2 * (c / 4) - h - c % 4) % 7
        val m = (a + 11 * h + 22 * l) / 451
        val somma = h + l - 7 * m + 114
        return giorniDaData(anno, somma / 31, somma % 31 + 1)
    }

    /** Istante UTC di una data e ora italiane. */
    fun aEpoch(anno: Int, mese: Int, giorno: Int, ora: Int, minuto: Int): Long {
        val localeMs = giorniDaData(anno, mese, giorno) * MS_GIORNO + ora * MS_ORA + minuto * 60_000L
        val primo = localeMs - scartoOre(localeMs - MS_ORA) * MS_ORA
        return localeMs - scartoOre(primo) * MS_ORA
    }

    /** "17:05" */
    fun oraMinuti(epochMs: Long): String {
        val d = daEpoch(epochMs)
        return "${d.ora}:${due(d.minuto)}"
    }

    /** Formato chiesto da ViaggiaTreno per partenze e arrivi: "Wed Dec 02 2026 17:30:00 GMT+0100". */
    fun perViaggiaTreno(epochMs: Long): String {
        val d = daEpoch(epochMs)
        return "${GIORNI_EN[d.giornoSettimana - 1]} ${MESI_EN[d.mese - 1]} ${due(d.giorno)} ${d.anno} " +
            "${due(d.ora)}:${due(d.minuto)}:${due(d.secondo)} GMT+0${d.scartoOre}00"
    }

    /** "31/12/2026" */
    fun data(epochMs: Long): String {
        val d = daEpoch(epochMs)
        return "${due(d.giorno)}/${due(d.mese)}/${d.anno}"
    }

    fun stessoGiorno(a: Long, b: Long): Boolean {
        val x = daEpoch(a)
        val y = daEpoch(b)
        return x.anno == y.anno && x.mese == y.mese && x.giorno == y.giorno
    }

    // --- Calendario (algoritmi di Howard Hinnant, giorni dal 1970-01-01) ---------------------

    fun giorniDaData(anno: Int, mese: Int, giorno: Int): Long {
        val y = (if (mese <= 2) anno - 1 else anno).toLong()
        val era = floorDiv(y, 400)
        val annoEra = y - era * 400
        val mp = (mese + 9) % 12
        val giornoAnno = (153 * mp + 2) / 5 + giorno - 1
        val giornoEra = annoEra * 365 + annoEra / 4 - annoEra / 100 + giornoAnno
        return era * 146_097 + giornoEra - 719_468
    }

    fun daGiorni(giorni: Long): Triple<Int, Int, Int> {
        val z = giorni + 719_468
        val era = floorDiv(z, 146_097)
        val giornoEra = z - era * 146_097
        val annoEra = (giornoEra - giornoEra / 1460 + giornoEra / 36_524 - giornoEra / 146_096) / 365
        val giornoAnno = giornoEra - (365 * annoEra + annoEra / 4 - annoEra / 100)
        val mp = (5 * giornoAnno + 2) / 153
        val giorno = (giornoAnno - (153 * mp + 2) / 5 + 1).toInt()
        val mese = (if (mp < 10) mp + 3 else mp - 9).toInt()
        val anno = (annoEra + era * 400 + if (mese <= 2) 1 else 0).toInt()
        return Triple(anno, mese, giorno)
    }

    /** 1 = lunedì … 7 = domenica. Il 1970-01-01 era giovedì. */
    fun giornoSettimana(giorni: Long): Int = (floorMod(giorni + 3, 7) + 1).toInt()

    fun giorniNelMese(anno: Int, mese: Int): Int = when (mese) {
        2 -> if ((anno % 4 == 0 && anno % 100 != 0) || anno % 400 == 0) 29 else 28
        4, 6, 9, 11 -> 30
        else -> 31
    }

    private fun ultimaDomenica(anno: Int, mese: Int): Int {
        val ultimo = giorniNelMese(anno, mese)
        val gs = giornoSettimana(giorniDaData(anno, mese, ultimo))
        return ultimo - (gs % 7)
    }

    private fun due(n: Int): String = if (n < 10) "0$n" else n.toString()

    private fun floorDiv(a: Long, b: Long): Long {
        val q = a / b
        return if ((a % b != 0L) && ((a < 0) != (b < 0))) q - 1 else q
    }

    private fun floorMod(a: Long, b: Long): Long = a - floorDiv(a, b) * b
}

/** Quando parte davvero un treno delle [orarioMs]: più tardi se è in ritardo, mai prima; chi è in anticipo aspetta il suo orario. */
fun partenzaPrevista(orarioMs: Long, ritardo: Int?): Long = orarioMs + (ritardo ?: 0).coerceAtLeast(0) * 60_000L
