@file:OptIn(ExperimentalMaterial3Api::class)

package it.miotreno.app.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import it.miotreno.app.MioTrenoApp
import it.miotreno.core.modello.Stazione
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi

private enum class Scheda(val rotta: String, val titolo: Chiave, val icona: ImageVector) {
    PARTENZE("partenze", Chiave.SCHEDA_PARTENZE, Icons.AutoMirrored.Filled.List),
    TRENO("treno", Chiave.SCHEDA_TRENO, Icons.Filled.Search),
    PREFERITI("preferiti", Chiave.SCHEDA_PREFERITI, Icons.Filled.Favorite),
    IMPOSTAZIONI("impostazioni", Chiave.SCHEDA_IMPOSTAZIONI, Icons.Filled.Settings),
}

@Composable
fun AppMioTreno(app: MioTrenoApp) {
    val stato by app.stato.collectAsStateWithLifecycle()
    val dati = app.dati
    val nav = rememberNavController()
    var stazione by remember { mutableStateOf(dati.ultimaStazione) }
    val apriStazione: (Stazione?) -> Unit = { nuova ->
        stazione = nuova
        if (nuova != null) dati.ultimaStazione = nuova
    }
    val voce by nav.currentBackStackEntryAsState()
    val rottaAttuale = voce?.destination?.route
    val mostraBarra = Scheda.entries.any { it.rotta == rottaAttuale }

    Scaffold(
        bottomBar = {
            if (mostraBarra) {
                NavigationBar {
                    for (scheda in Scheda.entries) {
                        NavigationBarItem(
                            selected = rottaAttuale == scheda.rotta,
                            onClick = { vaiAScheda(nav, scheda.rotta) },
                            icon = { Icon(scheda.icona, contentDescription = null) },
                            label = { Text(Testi.t(scheda.titolo)) },
                        )
                    }
                }
            }
        },
    ) { margini ->
        NavHost(
            navController = nav,
            startDestination = if (dati.primoAvvioFatto) Scheda.PARTENZE.rotta else "primoAvvio",
            modifier = Modifier.padding(margini),
        ) {
            composable("primoAvvio") {
                SchermataPrimoAvvio(
                    onScegli = {
                        dati.segnaPrimoAvvioFatto()
                        nav.navigate(Scheda.PARTENZE.rotta) { popUpTo("primoAvvio") { inclusive = true } }
                        nav.navigate("funzioni")
                    },
                    onInizia = {
                        dati.segnaPrimoAvvioFatto()
                        nav.navigate(Scheda.PARTENZE.rotta) { popUpTo("primoAvvio") { inclusive = true } }
                    },
                )
            }
            composable(Scheda.PARTENZE.rotta) {
                SchermataPartenze(
                    app = app,
                    stato = stato,
                    stazione = stazione,
                    onStazione = apriStazione,
                    onTreno = { riga -> nav.navigate("corsa/${riga.codiceOrigine}/${riga.numero}/${riga.dataPartenzaMs}") },
                )
            }
            composable(Scheda.TRENO.rotta) {
                SchermataTreno(app)
            }
            composable(Scheda.PREFERITI.rotta) {
                SchermataPreferiti(
                    app = app,
                    stato = stato,
                    onApri = { s ->
                        apriStazione(s)
                        vaiAScheda(nav, Scheda.PARTENZE.rotta)
                    },
                )
            }
            composable(Scheda.IMPOSTAZIONI.rotta) {
                SchermataImpostazioni(
                    app = app,
                    stato = stato,
                    onFunzioni = { nav.navigate("funzioni") },
                    onInformazioni = { nav.navigate("informazioni") },
                )
            }
            composable("funzioni") {
                SchermataFunzioni(app = app, stato = stato, onIndietro = { nav.popBackStack() })
            }
            composable("informazioni") {
                SchermataInformazioni(onIndietro = { nav.popBackStack() })
            }
            composable("corsa/{origine}/{numero}/{data}") { voceCorsa ->
                val argomenti = voceCorsa.arguments
                SchermataCorsa(
                    app = app,
                    codiceOrigine = argomenti?.getString("origine").orEmpty(),
                    numero = argomenti?.getString("numero")?.toIntOrNull() ?: 0,
                    dataPartenzaMs = argomenti?.getString("data")?.toLongOrNull() ?: 0L,
                    onIndietro = { nav.popBackStack() },
                )
            }
        }
    }
}

private fun vaiAScheda(nav: NavHostController, rotta: String) {
    nav.navigate(rotta) {
        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
