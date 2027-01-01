package info.rando.refuges.ui

import androidx.compose.foundation.layout.*
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import info.rando.refuges.AppViewModel
import info.rando.refuges.data.Point

private data class Onglet(val route: String, val label: String, val icone: Int)

private val onglets = listOf(
    Onglet("carte", "Carte", info.rando.refuges.R.drawable.ic_lu_map),
    Onglet("proches", "Autour", info.rando.refuges.R.drawable.ic_lu_compass),
    Onglet("traces", "Traces", info.rando.refuges.R.drawable.ic_lu_route),
    Onglet("favoris", "Favoris", info.rando.refuges.R.drawable.ic_lu_star),
    Onglet("sos", "Sécurité", info.rando.refuges.R.drawable.ic_lu_life_buoy),
)

@Composable
fun App(vm: AppViewModel) {
    TakuTheme {
        val nav = rememberNavController()
        val snack = remember { SnackbarHostState() }
        val msg by vm.message.collectAsStateWithLifecycle()
        LaunchedEffect(msg) { msg?.let { snack.showSnackbar(it); vm.message.value = null } }

        val entree by nav.currentBackStackEntryAsState()
        val route = entree?.destination?.route
        val demande by vm.ficheDemandee.collectAsStateWithLifecycle()
        LaunchedEffect(demande) { if (demande != null) { nav.navigate("fiche"); vm.ficheDemandee.value = null } }
        val ongletDemande by vm.ongletDemande.collectAsStateWithLifecycle()
        LaunchedEffect(ongletDemande) { ongletDemande?.let { nav.allerOnglet(it); vm.ongletDemande.value = null } }
        val aOuvrir by vm.traceAOuvrir.collectAsStateWithLifecycle()
        LaunchedEffect(aOuvrir) { if (aOuvrir != null && route != "traces") nav.allerOnglet("traces") }
        val ouvrir: (Point) -> Unit = { p -> vm.ouvrirFiche(p); nav.navigate("fiche") }
        val versCarte: (Double, Double) -> Unit = { lat, lon -> vm.centrer(lat, lon); nav.allerOnglet("carte") }

        // ---- mise à jour disponible sur GitHub
        val ctx = androidx.compose.ui.platform.LocalContext.current
        var nouvelle by remember { mutableStateOf<info.rando.refuges.util.MiseAJour.Version?>(null) }
        LaunchedEffect(Unit) { nouvelle = info.rando.refuges.util.MiseAJour.verifier(ctx) }
        nouvelle?.let { v ->
            AlertDialog(
                onDismissRequest = { nouvelle = null },
                icon = { Ico(info.rando.refuges.R.drawable.ic_lu_download, tint = MaterialTheme.colorScheme.primary) },
                title = { Text("Version ${v.nom} disponible") },
                text = { Text(v.notes.ifBlank { "Une nouvelle version de l'application est disponible." }.take(600)) },
                confirmButton = { Button({ ouvrirLien(ctx, v.apk); nouvelle = null }) { Text("Télécharger") } },
                dismissButton = { TextButton({ info.rando.refuges.util.MiseAJour.ignorer(ctx, v); nouvelle = null }) { Text("Plus tard") } },
            )
        }

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0),
            snackbarHost = { SnackbarHost(snack) { Snackbar(it, shape = MaterialTheme.shapes.medium) } },
            bottomBar = {
                if (onglets.any { it.route == route }) {
                    Column {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f))
                        NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                            onglets.forEach { o ->
                                val sel = route == o.route
                                NavigationBarItem(
                                    selected = sel,
                                    onClick = { nav.allerOnglet(o.route) },
                                    icon = { Ico(o.icone, taille = 22.dp) },
                                    label = { Text(o.label, style = MaterialTheme.typography.labelMedium) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    ),
                                )
                            }
                        }
                    }
                }
            },
        ) { pad ->
            NavHost(nav, startDestination = "carte", modifier = Modifier.padding(pad)) {
                composable("carte") { CarteScreen(vm, ouvrir, onMassifs = { nav.navigate("massifs") }, onItineraires = { nav.navigate("itineraires") }) }
                composable("proches") { ProchesScreen(vm, ouvrir, versCarte) }
                composable("traces") { TracesScreen(vm, ouvrir, versCarte, onItineraires = { nav.navigate("itineraires") }, onCreer = { nav.navigate("editeur") }) }
                composable("itineraires") { ItinerairesScreen(vm, retour = { nav.popBackStack() }, onCreer = { nav.navigate("editeur") }) }
                composable("editeur") { EditeurParcoursScreen(vm, retour = { nav.popBackStack() }) }
                composable("favoris") { FavorisScreen(vm, ouvrir, onMassifs = { nav.navigate("massifs") }) }
                composable("sos") { SecuriteScreen(vm, onAPropos = { nav.navigate("apropos") }, onFiche = ouvrir) }
                composable("apropos") { AProposScreen(retour = { nav.popBackStack() }) }
                composable("fiche") { FicheScreen(vm, retour = { nav.popBackStack() }, versCarte = versCarte) }
                composable("massifs") { MassifsScreen(vm, retour = { nav.popBackStack() }, versCarte = { lat, lon ->
                    vm.centrer(lat, lon, 11.0); nav.allerOnglet("carte") }) }
            }
        }
    }
}

private fun NavHostController.allerOnglet(route: String) = navigate(route) {
    popUpTo("carte") { saveState = true }
    launchSingleTop = true
    restoreState = true
}
