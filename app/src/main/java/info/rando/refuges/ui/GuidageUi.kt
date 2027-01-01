package info.rando.refuges.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.unit.dp
import info.rando.refuges.R
import info.rando.refuges.guidage.EtatGuidage
import info.rando.refuges.util.Geo
import kotlin.math.roundToInt

/**
 * Guidage en cours : prochaine étape, reste à parcourir et à monter, alerte hors trace, profil en direct.
 * [compact] : version carte (sans réglages). [boussole] : orientation du téléphone, pour la flèche de retour.
 */
@Composable
fun BlocGuidage(
    g: EtatGuidage, onArreter: () -> Unit, onAlertes: (Boolean) -> Unit, modifier: Modifier = Modifier,
    compact: Boolean = false, boussole: Float? = null, onCarte: (() -> Unit)? = null,
) {
    val s = g.suivi
    val hors = s?.horsTrace == true
    val fond = if (hors) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surface
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = fond, shadowElevation = if (compact) 10.dp else 0.dp) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(if (hors) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center) {
                    val rot = if (hors && s?.capRetour != null) (s.capRetour - (boussole ?: 0f)).toFloat() else 0f
                    Ico(if (hors) R.drawable.ic_lu_navigation_2 else R.drawable.ic_lu_route, taille = 22.dp,
                        tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.rotate(rot))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(when {
                        s == null -> "Recherche du GPS…"
                        s.arrive -> "Vous êtes arrivé !"
                        hors -> "Hors du tracé : ${Geo.formatDistance(s.ecart)}"
                        s.prochaine != null && s.prochaine.index != g.pts.size - 1 -> "${s.prochaine.nom}"
                        else -> "Arrivée"
                    }, style = MaterialTheme.typography.titleMedium, maxLines = 2)
                    Text(when {
                        s == null -> "Guidage : ${g.nom}"
                        s.arrive -> g.nom
                        hors -> "Rejoignez le chemin vers ${Geo.direction(s.capRetour ?: 0.0)}" + if (boussole == null) "" else " (suivez la flèche)"
                        s.versProchaine != null -> "dans ${Geo.formatDistance(s.versProchaine)}" +
                            (s.dPlusVersProchaine?.takeIf { it >= 10 }?.let { " · ↑ ${it.roundToInt()} m" } ?: "")
                        else -> g.nom
                    }, style = MaterialTheme.typography.bodyMedium,
                        color = if (hors) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (s != null && !s.arrive) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CaseGuidage(Geo.formatDistance(s.restant), "reste", Modifier.weight(1f))
                CaseGuidage("${s.dPlusRestant.roundToInt()} m", "à monter", Modifier.weight(1f))
                CaseGuidage("${s.dMoinsRestant.roundToInt()} m", "à descendre", Modifier.weight(1f))
                CaseGuidage(Geo.formatHeures(s.heuresRestantes), "de marche", Modifier.weight(1f))
            }
            if (g.pts.count { it.ele != null } > 10) ProfilTrace(g.pts, faitM = s?.fait, stations = g.stations, hauteur = if (compact) 70.dp else 110.dp)
            if (!compact) Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Alerte si je quitte le tracé", style = MaterialTheme.typography.bodyMedium)
                    Text("Vibration et son, même écran éteint", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(g.alertes, onAlertes)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                onCarte?.let { OutlinedButton(it, Modifier.weight(1f), shape = MaterialTheme.shapes.medium) {
                    Ico(R.drawable.ic_lu_map, taille = 16.dp); Spacer(Modifier.width(6.dp)); Text("Carte") } }
                OutlinedButton(onArreter, Modifier.weight(1f), shape = MaterialTheme.shapes.medium) {
                    Ico(R.drawable.ic_lu_square, taille = 16.dp); Spacer(Modifier.width(6.dp)); Text(if (onCarte != null) "Arrêter" else "Arrêter le guidage")
                }
            }
        }
    }
}

@Composable
private fun CaseGuidage(valeur: String, libelle: String, modifier: Modifier) {
    Column(modifier.clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(vertical = 8.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(valeur, style = MaterialTheme.typography.titleSmall, maxLines = 1)
        Text(libelle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}
