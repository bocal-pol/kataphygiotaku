package info.rando.refuges.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import info.rando.refuges.R
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import info.rando.refuges.AppViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MassifsScreen(vm: AppViewModel, retour: () -> Unit, versCarte: (Double, Double) -> Unit) {
    val massifs by vm.massifs.collectAsStateWithLifecycle()
    val chargement by vm.chargementMassifs.collectAsStateWithLifecycle()
    var q by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { vm.chargerMassifs() }

    Scaffold(containerColor = MaterialTheme.colorScheme.background, contentWindowInsets = WindowInsets.navigationBars, topBar = {
        TopAppBar(title = { Text("Massifs") },
            navigationIcon = { IconButton(retour) { Ico(R.drawable.ic_lu_arrow_left, desc = "Retour") } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background))
    }) { pad ->
        Column(Modifier.padding(pad)) {
            OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(12.dp), placeholder = { Text("Filtrer les ${massifs.size} massifs…") },
                leadingIcon = { Ico(R.drawable.ic_lu_search) }, singleLine = true, shape = MaterialTheme.shapes.medium)
            if (chargement) LinearProgressIndicator(Modifier.fillMaxWidth())
            LazyColumn {
                items(massifs.filter { q.isBlank() || it.nom.contains(q, true) }, key = { it.id }) { m ->
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
                        leadingContent = {
                            Box(Modifier.size(14.dp).clip(CircleShape).background(runCatching { Color(android.graphics.Color.parseColor(m.couleur)) }.getOrDefault(Color.Gray)))
                        },
                        headlineContent = { Text(m.nom, style = MaterialTheme.typography.bodyLarge) },
                        modifier = Modifier.clickableSimple {
                            val pts = m.polygones.flatten()
                            if (pts.isNotEmpty()) {
                                vm.coucheMassifs.value = true
                                versCarte(pts.map { it.first }.average(), pts.map { it.second }.average())
                            }
                        },
                        trailingContent = {
                            IconButton({ vm.telechargerMassif(m) }) { Ico(R.drawable.ic_lu_download, desc = "Enregistrer hors ligne", tint = MaterialTheme.colorScheme.primary) }
                        },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))
                }
            }
        }
    }
}
