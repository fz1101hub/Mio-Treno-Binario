package it.miotreno.core.testi

import it.miotreno.core.tempo.OraRoma

/** Durate, cambi e prezzi scritti nella lingua dell'app. */
object Formati {
    /** 190 → "3 h 10 min"; 45 → "45 min". */
    fun durata(minuti: Int): String {
        val m = minuti.coerceAtLeast(0)
        return if (m >= 60) {
            Testi.t(Chiave.DURATA_ORE, (m / 60).toString(), (m % 60).toString())
        } else {
            Testi.t(Chiave.DURATA_MINUTI, m.toString())
        }
    }

    /** 60 → "1h", 90 → "1h 30m", 45 → "45 min": nelle pillole e nelle righe strette. */
    fun durataCorta(minuti: Int): String = when {
        minuti < 60 -> durata(minuti)
        minuti % 60 == 0 -> "${minuti / 60}h"
        else -> "${minuti / 60}h ${minuti % 60}m"
    }

    /** 0 → "Diretto", 1 → "1 cambio", 2 → "2 cambi". */
    fun cambi(numero: Int): String = when {
        numero <= 0 -> Testi.t(Chiave.DIRETTO)
        numero == 1 -> Testi.t(Chiave.UN_CAMBIO)
        else -> Testi.t(Chiave.PIU_CAMBI, numero.toString())
    }

    /** «24 dicembre 2026» per un giorno contato dal 1970-01-01. */
    fun giornoMeseAnno(giorni: Long): String {
        val (anno, mese, giorno) = OraRoma.daGiorni(giorni)
        return conAnno(giornoMese(giorno, mese), anno)
    }

    /** "martedì 8 dicembre 2026", "martes, 8 de diciembre de 2026", "Dienstag, 8. Dezember 2026". */
    fun giornoEsteso(ms: Long, conAnno: Boolean): String {
        val d = OraRoma.daEpoch(ms)
        val virgola = if (Testi.lingua in setOf(Lingua.ES, Lingua.DE, Lingua.PT)) "," else ""
        return "${nomeGiorno(d.giornoSettimana)}$virgola " + giornoMese(d.giorno, d.mese).let { if (conAnno) conAnno(it, d.anno) else it }
    }

    /** "8 dicembre". */
    fun giornoBreve(ms: Long): String = OraRoma.daEpoch(ms).let { giornoMese(it.giorno, it.mese) }

    /** "8 dicembre", "8 de diciembre", "8. Dezember". */
    private fun giornoMese(giorno: Int, mese: Int): String = when (Testi.lingua) {
        Lingua.ES, Lingua.PT -> "$giorno de ${nomeMese(mese)}"
        Lingua.DE -> "$giorno. ${nomeMese(mese)}"
        else -> "$giorno ${nomeMese(mese)}"
    }

    private fun conAnno(giornoMese: String, anno: Int): String =
        if (Testi.lingua == Lingua.ES || Testi.lingua == Lingua.PT) "$giornoMese de $anno" else "$giornoMese $anno"

    /** 2500 → "25 €", 4750 → "47,50 €". */
    fun euroBreve(centesimi: Int): String = euro(centesimi).replace(",00", "").replace(".00", "")

    /** 11 → "novembre" ("November" in inglese e tedesco). */
    fun nomeMese(mese: Int): String = Testi.t(Chiave.NOMI_MESI).split(',').getOrElse(mese - 1) { mese.toString() }

    /** 1 = lunedì … 7 = domenica, minuscolo come nelle frasi («Primo treno di sabato»). */
    fun nomeGiorno(giorno: Int): String = Testi.t(Chiave.NOMI_GIORNI).split(',').getOrElse(giorno - 1) { giorno.toString() }

    /** 7400 → "7.400" (in inglese "7,400", in francese "7 400" con uno spazio che non va a capo). */
    fun migliaia(valore: Int): String {
        val cifre = kotlin.math.abs(valore).toString()
        val separatore = if (Testi.lingua == Lingua.EN) ',' else if (Testi.lingua == Lingua.FR) '\u00A0' else '.'
        val gruppi = cifre.reversed().chunked(3).joinToString(separatore.toString()).reversed()
        return if (valore < 0) "-$gruppi" else gruppi
    }

    /** 77 (decimi) → "7,7" ("7.7" in inglese). */
    fun decimi(valore: Int): String {
        val testo = "${valore / 10}" + if (valore % 10 != 0) ",${valore % 10}" else ""
        return if (Testi.lingua == Lingua.EN) testo.replace(',', '.') else testo
    }

    /** 1990 → "19,90 €" (in inglese "€19.90"), con uno spazio che non va a capo. */
    fun euro(centesimi: Int): String {
        val intero = centesimi / 100
        val resto = centesimi % 100
        val decimali = if (resto < 10) "0$resto" else resto.toString()
        return if (Testi.lingua == Lingua.EN) "€$intero.$decimali" else "$intero,$decimali\u00A0€"
    }
}
