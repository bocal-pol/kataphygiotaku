package info.rando.refuges.ui

import android.location.Location
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import info.rando.refuges.R
import info.rando.refuges.enregistrement.Enregistrement
import info.rando.refuges.enregistrement.EtatEnreg
import info.rando.refuges.util.Geo
import info.rando.refuges.util.PointDepart
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Couleur de la trace en cours d'enregistrement (carte et interface). */
val CouleurEnreg = Color(0xFFE65100)

/**
 * « Me ramener au départ » : flèche (boussole), distance à vol d'oiseau et, si une trace est en cours,
 * distance pour revenir par le même chemin.
 */
@Composable
fun CarteRetourDepart(
    depart: PointDepart, pos: Location?, boussole: Float?, cheminM: Double?,
    onCarte: () -> Unit, onNaviguer: () -> Unit, onEffacer: (() -> Unit)?, modifier: Modifier = Modifier,
) {
    Surface(modifier.fillMaxWidth().clickableSimple(onCarte), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .7f))) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Ico(R.drawable.ic_lu_undo_2, taille = 18.dp, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text("Retour au départ", style = MaterialTheme.typography.titleMedium)
                    Text(depart.libelle + " · " + heure(depart.t), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (onEffacer != null) IconButton(onEffacer) { Ico(R.drawable.ic_lu_x, desc = "Effacer le point de départ", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            if (pos == null) Text("En attente du GPS…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            else {
                val d = Geo.distance(pos.latitude, pos.longitude, depart.lat, depart.lon)
                val cap = Geo.cap(pos.latitude, pos.longitude, depart.lat, depart.lon)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(56.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                        Ico(R.drawable.ic_lu_navigation_2, Modifier.rotate((cap - (boussole ?: 0f)).toFloat()),
                            tint = MaterialTheme.colorScheme.onPrimary, taille = 28.dp, desc = "Direction du départ")
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(Geo.formatDistance(d), style = MaterialTheme.typography.headlineSmall)
                        Text("à vol d'oiseau, direction ${Geo.direction(cap)}" + if (boussole == null) " (boussole indisponible)" else "",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        cheminM?.takeIf { it > d * 1.1 }?.let {
                            Text("${Geo.formatDistance(it)} par le chemin suivi · ≈ ${Enregistrement.formatDuree((it / 4000 * 3_600_000).toLong())}",
                                style = MaterialTheme.typography.bodySmall, color = CouleurEnreg)
                        }
                    }
                }
                if (d < 30) Text("Vous êtes au point de départ.", style = MaterialTheme.typography.bodyMedium, color = LocalExtras.current.succes)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onCarte, Modifier.weight(1f), shape = MaterialTheme.shapes.medium) {
                    Ico(R.drawable.ic_lu_map, taille = 16.dp); Spacer(Modifier.width(6.dp)); Text("Carte")
                }
                Button(onNaviguer, Modifier.weight(1f), shape = MaterialTheme.shapes.medium) {
                    Ico(R.drawable.ic_lu_navigation_2, taille = 16.dp); Spacer(Modifier.width(6.dp)); Text("Y aller")
                }
            }
        }
    }
}

private fun heure(t: Long): String =
    java.text.SimpleDateFormat("d MMM 'à' HH:mm", java.util.Locale.FRANCE).format(java.util.Date(t))

/** Met à jour l'heure courante chaque seconde tant que l'enregistrement tourne (chrono). */
@Composable
fun maintenantEnDirect(actif: Boolean): Long {
    var t by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(actif) { while (actif) { t = System.currentTimeMillis(); delay(1000) } }
    return t
}

/** Bloc « Enregistrer ma trace » : démarrer, pause, arrêter, statistiques en direct. */
@Composable
fun BlocEnregistrement(
    e: EtatEnreg, onDemarrer: () -> Unit, onPause: () -> Unit, onReprendre: () -> Unit, onArreter: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val maintenant = maintenantEnDirect(e.actif && !e.pause)
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        color = if (e.actif) CouleurEnreg.copy(alpha = if (LocalExtras.current.sombre) .18f else .09f) else MaterialTheme.colorScheme.primaryContainer) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).clip(CircleShape).background(if (e.actif) CouleurEnreg else MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                    Ico(if (e.actif && !e.pause) R.drawable.ic_lu_circle_dot else R.drawable.ic_lu_footprints, tint = Color.White, taille = 20.dp)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(when { !e.actif -> "Enregistrer ma trace"; e.pause -> "Enregistrement en pause"; else -> "Enregistrement en cours" },
                        style = MaterialTheme.typography.titleMedium)
                    Text(if (e.actif) "Continue écran éteint · ${e.points.size} points"
                        else "Distance, dénivelé et durée de votre rando, puis export GPX",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (e.actif) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Mesure(Geo.formatDistance(e.distance), "Distance", Modifier.weight(1f))
                    Mesure(Enregistrement.formatDuree(e.duree(maintenant)), "Durée", Modifier.weight(1f))
                    Mesure("${e.dPlus.roundToInt()} m", "Montée", Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (e.pause) Button(onReprendre, Modifier.weight(1f), shape = MaterialTheme.shapes.medium) {
                        Ico(R.drawable.ic_lu_play, taille = 16.dp); Spacer(Modifier.width(6.dp)); Text("Reprendre")
                    } else OutlinedButton(onPause, Modifier.weight(1f), shape = MaterialTheme.shapes.medium) {
                        Ico(R.drawable.ic_lu_pause, taille = 16.dp); Spacer(Modifier.width(6.dp)); Text("Pause")
                    }
                    Button(onArreter, Modifier.weight(1f), shape = MaterialTheme.shapes.medium,
                        colors = ButtonDefaults.buttonColors(containerColor = CouleurEnreg, contentColor = Color.White)) {
                        Ico(R.drawable.ic_lu_square, taille = 16.dp); Spacer(Modifier.width(6.dp)); Text("Terminer")
                    }
                }
            } else Button(onDemarrer, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium) {
                Ico(R.drawable.ic_lu_circle_dot, taille = 18.dp); Spacer(Modifier.width(8.dp)); Text("Démarrer l'enregistrement")
            }
        }
    }
}

@Composable
private fun Mesure(valeur: String, libelle: String, modifier: Modifier) {
    Column(modifier.clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surface.copy(alpha = .85f)).padding(10.dp)) {
        Text(valeur, style = MaterialTheme.typography.titleMedium, maxLines = 1)
        Text(libelle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Dialogue de fin d'enregistrement : nommer, enregistrer, abandonner ou continuer. */
@Composable
fun DialogueFinEnregistrement(e: EtatEnreg, onEnregistrer: (String) -> Unit, onAbandonner: () -> Unit, onContinuer: () -> Unit) {
    val defaut = remember { "Rando du " + java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.FRANCE).format(java.util.Date(e.points.firstOrNull()?.t ?: System.currentTimeMillis())) }
    var nom by remember { mutableStateOf(defaut) }
    var confirmerAbandon by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onContinuer,
        icon = { Ico(R.drawable.ic_lu_flag) },
        title = { Text(if (confirmerAbandon) "Abandonner la trace ?" else "Terminer l'enregistrement") },
        text = {
            if (confirmerAbandon) Text("Les ${e.points.size} points enregistrés seront perdus.")
            else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("${Geo.formatDistance(e.distance)} · ${Enregistrement.formatDuree(e.duree())} · ↑ ${e.dPlus.roundToInt()} m ↓ ${e.dMoins.roundToInt()} m")
                OutlinedTextField(nom, { nom = it }, label = { Text("Nom de la trace") }, singleLine = true)
            }
        },
        confirmButton = {
            if (confirmerAbandon) TextButton(onAbandonner, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Abandonner") }
            else TextButton({ onEnregistrer(nom.trim().ifBlank { defaut }) }) { Text("Enregistrer") }
        },
        dismissButton = {
            Row {
                if (!confirmerAbandon) TextButton({ confirmerAbandon = true }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Abandonner") }
                TextButton(if (confirmerAbandon) ({ confirmerAbandon = false }) else onContinuer) { Text(if (confirmerAbandon) "Retour" else "Continuer") }
            }
        },
    )
}
