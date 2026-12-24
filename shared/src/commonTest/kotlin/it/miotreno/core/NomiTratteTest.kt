package it.miotreno.core

import it.miotreno.core.modello.NomiStazioni
import kotlin.test.Test
import kotlin.test.assertEquals

class NomiTratteTest {
    @Test
    fun cittaDiverseMostraLeCitta() {
        assertEquals("Roma → Torino", NomiStazioni.tratta("Roma Termini", "Torino Porta Nuova"))
        assertEquals("Milano → Bologna", NomiStazioni.tratta("Milano Centrale", "Bologna Centrale"))
    }

    @Test
    fun stessaCittaMostraLeStazioni() {
        assertEquals("Ostiense → Trastevere", NomiStazioni.tratta("Roma Ostiense", "Roma Trastevere"))
        assertEquals("Ostiense → Tiburtina", NomiStazioni.tratta("Roma Ostiense", "Roma Tiburtina"))
    }

    @Test
    fun cittaDiDueParole() {
        assertEquals("Reggio Emilia", NomiStazioni.citta("Reggio Emilia AV"))
        assertEquals("La Spezia → Genova", NomiStazioni.tratta("La Spezia Centrale", "Genova Brignole"))
        assertEquals("Lugano", NomiStazioni.citta("Lugano"))
    }

    @Test
    fun stazioneConIlNomeDellaCitta() {
        assertEquals("Fiumicino → Aeroporto", NomiStazioni.tratta("Fiumicino", "Fiumicino Aeroporto"))
    }

    @Test
    fun accentiScrittiConLApostrofo() {
        assertEquals("Forlì", NomiStazioni.bello("FORLI'"))
        assertEquals("Avigliano Città", NomiStazioni.bello("AVIGLIANO CITTA'"))
        assertEquals("Malè", NomiStazioni.bello("Male'"))
        assertEquals("Venezia Ca' Marcello", NomiStazioni.bello("VENEZIA CA' MARCELLO"))
        assertEquals("Sant'Agata", NomiStazioni.bello("SANT'AGATA"))
    }
}
