package it.miotreno.core.orario

import it.miotreno.core.tempo.OraRoma

/** Una linea delle ferrovie regionali, con i codici dei capolinea nell'orario sul telefono. */
data class LineaRegionale(val id: String, val nome: String, val operatore: String, val da: String, val a: String)

/** Una corsa: minuti dalla mezzanotte del giorno di servizio (anche oltre 24:00). */
data class CorsaLinea(val parte: Int, val arriva: Int)

/**
 * Le ferrovie regionali con l'orario ufficiale: Cotral, EAV, TFT, Trento–Malè, Alto Adige, ARST, Appulo Lucane,
 * Ferrotramviaria, Gargano, Genova–Casella. Trenord e Trenitalia si trovano già in Pianifica e nei tabelloni. La
 * Roma–Viterbo è a pezzi, come l'orario di Cotral: fra Montebello e Morlupo ci sono i lavori e girano gli autobus.
 */
object LineeRegionali {
    val TUTTE = listOf(
        LineaRegionale("lido", "Roma–Lido", "Cotral", "cotral:RL_PORTASPAOLO", "cotral:RL_COLOMBO"),
        LineaRegionale("viterbo", "Roma–Viterbo", "Cotral", "cotral:RN_FLAMINIO", "cotral:RN_MONTEBELLO"),
        LineaRegionale("circumvesuviana", "Circumvesuviana", "EAV", "eav:6003", "S09986"),
        LineaRegionale("cumana", "Cumana", "EAV", "S09107", "NC001599"),
        LineaRegionale("circumflegrea", "Circumflegrea", "EAV", "S09107", "NC001513"),
        LineaRegionale("sarno", "Napoli–Sarno", "EAV", "eav:6003", "S09702"),
        LineaRegionale("poggiomarino", "Napoli–Poggiomarino", "EAV", "eav:6003", "NC001439"),
        LineaRegionale("catalano", "Catalano–Viterbo", "Cotral", "cotral:RN_CATALANO", "cotral:RN_VITERBO"),
        LineaRegionale("morlupo", "Morlupo–Catalano", "Cotral", "cotral:RN_MORLUPO", "cotral:RN_CATALANO"),
        LineaRegionale("aversa", "Piscinola–Aversa", "EAV", "eav:6711", "S09006"),
        LineaRegionale("piedimonte", "Napoli–Piedimonte", "EAV", "eav:6701", "S09999"),
        LineaRegionale("stia", "Arezzo–Stia", "TFT", "tft:AR-RFI_22", "tft:STIA_22"),
        LineaRegionale("sinalunga", "Arezzo–Sinalunga", "TFT", "tft:AR-RFI_22", "tft:SINALUNGA_22"),
        LineaRegionale("male", "Trento–Malè", "Trentino Trasporti", "trentino:2426", "trentino:2600"),
        LineaRegionale("venosta", "Val Venosta", "STA", "S02216", "S02200"),
        LineaRegionale("pusteria", "Val Pusteria", "STA", "S02011", "sta:Parentit:22021:1980"),
        LineaRegionale("renon", "Renon", "STA", "NC001811", "NC001819"),
        LineaRegionale("alghero", "Sassari–Alghero", "ARST", "S12807", "NC000005"),
        LineaRegionale("sorso", "Sassari–Sorso", "ARST", "S12807", "NC000438"),
        LineaRegionale("nuoro", "Macomer–Nuoro", "ARST", "S12869", "NC000290"),
        LineaRegionale("gravina", "Bari–Gravina", "Ferrovie Appulo Lucane", "NC000637", "S11306"),
        LineaRegionale("matera", "Altamura–Matera", "Ferrovie Appulo Lucane", "NC000595", "NC000969"),
        LineaRegionale("avigliano", "Potenza–Avigliano", "Ferrovie Appulo Lucane", "NC001119", "NC000021"),
        LineaRegionale("andria", "Bari–Andria", "Ferrotramviaria", "NC000634", "NC000609"),
        LineaRegionale("lucera", "Foggia–Lucera", "Ferrovie del Gargano", "S11100", "S11647"),
        LineaRegionale("casella", "Genova–Casella", "AMT Genova", "NC001831", "NC001849"),
    )

    /** I treni di [linea] nel giorno [giorno] (giorni dal 1970), dal primo all'ultimo. */
    fun corse(o: Orario, linea: LineaRegionale, inversa: Boolean, giorno: Int): List<CorsaLinea> {
        val da = o.nodo(if (inversa) linea.a else linea.da) ?: return emptyList()
        val a = o.nodo(if (inversa) linea.da else linea.a) ?: return emptyList()
        val fuori = HashSet<CorsaLinea>()
        for (c in 0 until o.corse) {
            if (o.bus(c)) continue
            val prima = o.corsaPrima[c]
            var parte = -1
            for (i in prima until prima + o.corsaFermate[c]) {
                val nodo = o.fermataNodo[i]
                if (parte < 0) {
                    if (nodo == da && o.fermataVincoli[i].toInt() and 1 == 0) parte = o.fermataPartenza[i]
                } else if (nodo == a && o.fermataVincoli[i].toInt() and 2 == 0) {
                    if (o.attiva(c, giorno)) fuori += CorsaLinea(parte, o.fermataArrivo[i])
                    break
                }
            }
        }
        return fuori.sortedBy { it.parte }
    }

    /** Le linee con almeno un treno nella settimana da [adessoMs]: quelle senza orario valido non si mostrano. */
    fun attive(o: Orario, adessoMs: Long): List<LineaRegionale> {
        val oggi = giorno(adessoMs)
        return TUTTE.filter { l -> o.nodo(l.da) != null && o.nodo(l.a) != null && (0..6).any { corse(o, l, false, oggi + it).isNotEmpty() } }
    }

    fun giorno(ms: Long): Int = OraRoma.daEpoch(ms).let { OraRoma.giorniDaData(it.anno, it.mese, it.giorno) }.toInt()
}
