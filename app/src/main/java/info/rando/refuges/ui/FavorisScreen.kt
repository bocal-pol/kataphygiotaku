package info.rando.refuges.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import info.rando.refuges.AppViewModel
import info.rando.refuges.R
import info.rando.refuges.data.Point

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavorisScreen(vm: AppViewModel, onFiche: (Point) -> Unit, onMassifs: () -> Unit) {
    val favoris by vm.favoris.collectAsStateWithLifecycle()
    val horsLigne by vm.horsLigne.collectAsStateWithLifecycle()
    val pos by vm.position.collectAsStateWithLifecycle()
    val boussole by vm.boussole.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    var confirmer by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        LargeTopAppBar(
            title = { Text("Favoris") },
            actions = { if (favoris.isNotEmpty()) IconButton({ partagerGpx(ctx, "favoris-taku", favoris) }) { Ico(R.drawable.ic_lu_download, desc = "Exporter en GPX") } },
            colors = TopAppBarDefaults.largeTopAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        )
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(40.dp).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surface), contentAlignment = Alignment.Center) {
                                Ico(R.drawable.ic_lu_cloud_off, tint = MaterialTheme.colorScheme.primary)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Hors ligne", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                Text("${horsLigne.size} points enregistrés sur le téléphone", style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer)
                            }
                        }
                        Text("Ils restent consultables sans réseau : carte, recherche et fiches. Ajoutez une zone depuis le panneau Carte, ou un massif entier.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onMassifs, shape = MaterialTheme.shapes.medium) { Ico(R.drawable.ic_lu_mountain, taille = 18.dp); Spacer(Modifier.width(8.dp)); Text("Massifs") }
                            if (horsLigne.isNotEmpty()) {
                                OutlinedButton({ partagerGpx(ctx, "taku-hors-ligne", horsLigne) }, shape = MaterialTheme.shapes.medium) { Text("GPX") }
                                TextButton({ confirmer = true }) { Text("Vider") }
                            }
                        }
                    }
                }
            }
            item { TitreSection("Mes favoris (${favoris.size})", R.drawable.ic_lu_star, Modifier.padding(top = 12.dp, bottom = 4.dp)) }
            if (favoris.isEmpty()) item {
                EtatVide(R.drawable.ic_lu_star, "Pas encore de favori", "Touchez l'étoile d'une fiche : le refuge sera disponible même sans réseau.")
            }
            items(favoris, key = { it.id }) { p ->
                Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface) { LignePoint(p, pos, boussole, onClick = { onFiche(p) }) }
            }
        }
    }
    if (confirmer) AlertDialog(
        onDismissRequest = { confirmer = false },
        title = { Text("Supprimer les données hors ligne ?") },
        text = { Text("Les favoris sont conservés.") },
        confirmButton = { TextButton({ vm.viderHorsLigne(); confirmer = false }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Supprimer") } },
        dismissButton = { TextButton({ confirmer = false }) { Text("Annuler") } },
    )
}
