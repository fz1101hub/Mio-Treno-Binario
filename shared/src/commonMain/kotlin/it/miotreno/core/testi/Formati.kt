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

    /** 0 → "Diretto", 1 → "1 cambio", 2 → "2 cambi". */
    fun cambi(numero: Int): String = when {
        numero <= 0 -> Testi.t(Chiave.DIRETTO)
        numero == 1 -> Testi.t(Chiave.UN_CAMBIO)
        else -> Testi.t(Chiave.PIU_CAMBI, numero.toString())
    }

    /** «24 dicembre 2026» per un giorno contato dal 1970-01-01. */
    fun giornoMeseAnno(giorni: Long): String {
        val (anno, mese, giorno) = it.miotreno.core.tempo.OraRoma.daGiorni(giorni)
        return "$giorno ${nomeMese(mese)} $anno"
    }

    /** "martedì 8 dicembre 2026". */
    fun giornoEsteso(ms: Long, conAnno: Boolean): String {
        val d = OraRoma.daEpoch(ms)
        return "${nomeGiorno(d.giornoSettimana)} ${d.giorno} ${nomeMese(d.mese)}" + if (conAnno) " ${d.anno}" else ""
    }

    /** "8 dicembre". */
    fun giornoBreve(ms: Long): String = OraRoma.daEpoch(ms).let { "${it.giorno} ${nomeMese(it.mese)}" }

    /** 2500 → "25 €", 4750 → "47,50 €". */
    fun euroBreve(centesimi: Int): String = euro(centesimi).replace(",00", "").replace(".00", "")

    /** 11 → "novembre" ("November" in inglese e tedesco). */
    fun nomeMese(mese: Int): String = Testi.t(Chiave.NOMI_MESI).split(',').getOrElse(mese - 1) { mese.toString() }

    /** 1 = lunedì … 7 = domenica, minuscolo come nelle frasi («Primo treno di sabato»). */
    fun nomeGiorno(giorno: Int): String = Testi.t(Chiave.NOMI_GIORNI).split(',').getOrElse(giorno - 1) { giorno.toString() }

    /** 77 (decimi) → "7,7" ("7.7" in inglese). */
    /** 7400 → "7.400" (in inglese "7,400"). */
    fun migliaia(valore: Int): String {
        val cifre = kotlin.math.abs(valore).toString()
        val separatore = if (Testi.lingua == Lingua.EN) ',' else '.'
        val gruppi = cifre.reversed().chunked(3).joinToString(separatore.toString()).reversed()
        return if (valore < 0) "-$gruppi" else gruppi
    }

    fun decimi(valore: Int): String {
        val testo = "${valore / 10}" + if (valore % 10 != 0) ",${valore % 10}" else ""
        return if (Testi.lingua == Lingua.EN) testo.replace(',', '.') else testo
    }

    /** 1990 → "19,90 €" (in inglese "€19.90"). */
    fun euro(centesimi: Int): String {
        val intero = centesimi / 100
        val resto = centesimi % 100
        val decimali = if (resto < 10) "0$resto" else resto.toString()
        return if (Testi.lingua == Lingua.EN) "€$intero.$decimali" else "$intero,$decimali €"
    }
}
