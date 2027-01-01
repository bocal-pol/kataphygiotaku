package info.rando.refuges.ui

import android.location.Location
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import info.rando.refuges.AppViewModel
import info.rando.refuges.Fiche
import info.rando.refuges.R
import info.rando.refuges.data.InfoComp
import info.rando.refuges.data.Meteo
import info.rando.refuges.data.Point
import info.rando.refuges.util.Geo
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun FicheScreen(vm: AppViewModel, retour: () -> Unit, versCarte: (Double, Double) -> Unit) {
    val f by vm.fiche.collectAsStateWithLifecycle()
    val favoris by vm.favoris.collectAsStateWithLifecycle()
    val pos by vm.position.collectAsStateWithLifecycle()
    val boussole by vm.boussole.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val p = f.point
    FicheContenu(
        f, favori = p != null && favoris.any { it.id == p.id }, pos = pos, boussole = boussole,
        retour = retour,
        onFavori = { p?.let(vm::basculerFavori) },
        onPartager = { p?.let { partagerTexte(ctx, "${it.nom} (${it.typeNom}${it.alt?.let { a -> ", $a m" } ?: ""})\n${Geo.decimal(it.lat, it.lon)}\n${it.lien}") } },
        onNaviguer = { p?.let { naviguerVers(ctx, it.lat, it.lon, it.nom) } },
        onCarte = { p?.let { versCarte(it.lat, it.lon) } },
        onSite = { p?.let { ouvrirLien(ctx, it.lien) } },
        onGpx = { p?.let { partagerGpx(ctx, it.nom, listOf(it)) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FicheContenu(
    f: Fiche, favori: Boolean, pos: Location?, boussole: Float?,
    retour: () -> Unit, onFavori: () -> Unit, onPartager: () -> Unit, onNaviguer: () -> Unit,
    onCarte: () -> Unit, onSite: () -> Unit, onGpx: () -> Unit,
) {
    val p = f.point
    var photo by remember { mutableStateOf<String?>(null) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.navigationBars,
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = { IconButton(retour) { Ico(R.drawable.ic_lu_arrow_left, desc = "Retour") } },
                actions = {
                    if (p != null) {
                        IconButton(onFavori) {
                            Ico(R.drawable.ic_lu_star, desc = if (favori) "Retirer des favoris" else "Ajouter aux favoris",
                                tint = if (favori) Color(0xFFE0A100) else LocalContentColor.current)
                        }
                        IconButton(onPartager) { Ico(R.drawable.ic_lu_share_2, desc = "Partager") }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = (p?.couleur ?: MaterialTheme.colorScheme.primary).copy(alpha = if (LocalExtras.current.sombre) .22f else .10f)),
            )
        },
    ) { pad ->
        if (p == null) {
            Box(Modifier.padding(pad).fillMaxSize(), contentAlignment = Alignment.Center) {
                if (f.chargement) CircularProgressIndicator() else EtatVide(R.drawable.ic_lu_cloud_off, "Fiche indisponible", f.erreur ?: "")
            }
            return@Scaffold
        }
        val c = p.couleur
        val sombre = LocalExtras.current.sombre
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            // ---- en-tête
            item {
                Column(
                    Modifier.fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(c.copy(alpha = if (sombre) .22f else .10f), MaterialTheme.colorScheme.background)))
                        .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Pastille(p, 60.dp)
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.typeNom.removeSuffix(" (OSM)").replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelLarge,
                                color = if (sombre) c.eclaircir() else c)
                            Text(p.nom, style = MaterialTheme.typography.headlineSmall)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Chiffre(R.drawable.ic_lu_mountain_snow, p.alt?.let { "$it m" } ?: "—", "Altitude", Modifier.weight(1f))
                        Chiffre(R.drawable.ic_lu_bed_single, p.places ?: p.info("places")?.valeur?.takeIf { it != "Inconnu" } ?: "—", "Places", Modifier.weight(1f))
                        if (pos != null) {
                            val d = Geo.distance(pos.latitude, pos.longitude, p.lat, p.lon)
                            Chiffre(R.drawable.ic_lu_navigation_2, Geo.formatDistance(d), Geo.direction(Geo.cap(pos.latitude, pos.longitude, p.lat, p.lon)), Modifier.weight(1f))
                        }
                    }
                    if (f.chargement) LinearProgressIndicator(Modifier.fillMaxWidth().clip(CircleShape))
                    if (f.horsLigne) Fait(R.drawable.ic_lu_cloud_off, "Données hors ligne")
                    f.erreur?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
            }
            // ---- état
            if (p.ferme || p.etat != null) item {
                val alerte = p.ferme
                Row(
                    Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(MaterialTheme.shapes.medium)
                        .background(if (alerte) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Ico(if (alerte) R.drawable.ic_lu_triangle_alert else R.drawable.ic_lu_info,
                        tint = if (alerte) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(10.dp))
                    Text(p.etat ?: p.etatId.orEmpty(), style = MaterialTheme.typography.bodyMedium,
                        color = if (alerte) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface)
                }
            }
            // ---- actions
            item {
                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onNaviguer, Modifier.weight(1.8f).height(48.dp), shape = MaterialTheme.shapes.medium,
                        contentPadding = PaddingValues(horizontal = 10.dp)) {
                        Ico(R.drawable.ic_lu_navigation_2, taille = 18.dp); Spacer(Modifier.width(6.dp)); Text("Y aller", maxLines = 1, softWrap = false)
                    }
                    ActionIcone(R.drawable.ic_lu_map, "Carte", onCarte)
                    ActionIcone(R.drawable.ic_lu_external_link, if (p.osm) "OSM" else "Site", onSite)
                    ActionIcone(R.drawable.ic_lu_download, "GPX", onGpx)
                }
            }
            // ---- équipements
            val infos = p.infos.filter { !(it.cle == "places" && p.places != null) }
            if (infos.isNotEmpty()) item {
                Bloc(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                    TitreSection("Sur place", R.drawable.ic_lu_house)
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = 2) {
                        infos.forEach { Equipement(it, Modifier.weight(1f)) }
                    }
                }
            }
            p.remarque?.let { item { Section("Remarques", R.drawable.ic_lu_info) { SelectionContainer { Text(it, style = MaterialTheme.typography.bodyLarge) } } } }
            p.acces?.let { item { Section("Accès", R.drawable.ic_lu_footprints) { SelectionContainer { Text(it, style = MaterialTheme.typography.bodyLarge) } } } }
            p.proprio?.let { item { Section("Gestionnaire", R.drawable.ic_lu_phone) { SelectionContainer { Text(it, style = MaterialTheme.typography.bodyLarge) } } } }
            item { BlocMeteo(f.meteo, f.meteoErreur) }
            item {
                Section("Coordonnées", R.drawable.ic_lu_compass) {
                    SelectionContainer {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            LigneValeur("WGS84", Geo.decimal(p.lat, p.lon))
                            LigneValeur("DMS", Geo.dms(p.lat, p.lon))
                            LigneValeur("UTM", Geo.utm(p.lat, p.lon))
                        }
                    }
                    Geo.soleil(p.lat, p.lon)?.let { (l, co) ->
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Fait(R.drawable.ic_lu_sunrise, "Lever $l"); Fait(R.drawable.ic_lu_sunset, "Coucher $co")
                        }
                    }
                }
            }
            if (!p.osm) {
                item {
                    TitreSection("Commentaires & photos", R.drawable.ic_lu_message_square, Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 6.dp))
                }
                val cs = f.commentaires
                if (cs == null) item { LinearProgressIndicator(Modifier.padding(16.dp).fillMaxWidth()) }
                else if (cs.isEmpty()) item { Text("Aucun commentaire pour l'instant.", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                else items(cs, key = { it.id }) { co ->
                    Bloc(Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(32.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                                Text(co.auteur.trim().take(1).uppercase(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            }
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(co.auteur.trim(), style = MaterialTheme.typography.labelLarge)
                                Text(dateFr(co.date), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        co.photo?.let { url ->
                            AsyncImage(url, "Photo", contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth().height(200.dp).clip(MaterialTheme.shapes.medium).clickable { photo = co.photoGrande ?: url })
                        }
                        if (co.texte.isNotBlank()) Text(co.texte, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                item {
                    Text("Données refuges.info (CC BY-SA). Pour commenter ou ajouter une photo, utilisez le site.",
                        Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else item {
                Text("Donnée © contributeurs OpenStreetMap (ODbL).", Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    photo?.let { url ->
        AlertDialog(onDismissRequest = { photo = null }, confirmButton = { TextButton({ photo = null }) { Text("Fermer") } },
            text = { AsyncImage(url, "Photo", Modifier.fillMaxWidth(), contentScale = ContentScale.Fit) })
    }
}

private fun dateFr(d: String): String = runCatching {
    val j = LocalDate.parse(d.take(10))
    "${j.dayOfMonth} ${j.month.getDisplayName(TextStyle.FULL, Locale.FRENCH)} ${j.year}"
}.getOrDefault(d.take(10))

@Composable
private fun Chiffre(icone: Int, valeur: String, libelle: String, modifier: Modifier) {
    Surface(modifier, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Ico(icone, taille = 16.dp, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(6.dp))
            Text(valeur, style = MaterialTheme.typography.titleMedium, maxLines = 1)
            Text(libelle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun RowScope.ActionIcone(icone: Int, libelle: String, onClick: () -> Unit) {
    Surface(Modifier.weight(1f).height(48.dp).clickableSimple(onClick), shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Ico(icone, taille = 18.dp)
            Text(libelle, style = MaterialTheme.typography.labelSmall)
        }
    }
}

private fun iconeEquipement(cle: String): Int = when (cle) {
    "eau", "potable" -> R.drawable.ic_lu_droplet
    "bois" -> R.drawable.ic_lu_trees
    "poele", "cheminee", "feu" -> R.drawable.ic_lu_flame
    "couvertures", "places_matelas", "places" -> R.drawable.ic_lu_bed_single
    "latrines" -> R.drawable.ic_lu_house
    "manque_un_mur" -> R.drawable.ic_lu_triangle_alert
    "horaires" -> R.drawable.ic_lu_clock
    "saison" -> R.drawable.ic_lu_snowflake
    "emplacement" -> R.drawable.ic_lu_map_pin
    "interieur" -> R.drawable.ic_lu_house
    "tentes" -> R.drawable.ic_lu_tent
    "site" -> R.drawable.ic_lu_external_link
    else -> R.drawable.ic_lu_info
}

@Composable
private fun Equipement(i: InfoComp, modifier: Modifier) {
    val ouvert = if (i.cle == "horaires") info.rando.refuges.util.Horaires.ouvert(i.valeur) else null
    val oui = i.valeur == "Oui" || ouvert == true; val non = i.valeur == "Non" || ouvert == false; val inconnu = i.valeur == "Inconnu"
    // « Manque un mur : Oui » est une mauvaise nouvelle
    val bon = if (i.cle == "manque_un_mur") non else oui
    val ext = LocalExtras.current
    val coul = when {
        inconnu -> MaterialTheme.colorScheme.onSurfaceVariant
        i.cle == "manque_un_mur" && oui -> ext.alerte
        bon -> ext.succes
        non -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onSurface
    }
    Row(
        modifier.clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Ico(iconeEquipement(i.cle), taille = 18.dp, tint = if (inconnu || (non && i.cle != "manque_un_mur")) MaterialTheme.colorScheme.outline else coul)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(i.nom, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            Text(if (inconnu) "Non renseigné" else i.valeur, style = MaterialTheme.typography.labelLarge, color = coul, maxLines = 3)
            ouvert?.let { Text(if (it) "Ouvert maintenant" else "Fermé maintenant", style = MaterialTheme.typography.labelSmall, color = coul) }
        }
    }
}

@Composable
private fun Section(titre: String, icone: Int, contenu: @Composable ColumnScope.() -> Unit) {
    Bloc(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
        TitreSection(titre, icone)
        contenu()
    }
}

@Composable
private fun LigneValeur(nom: String, valeur: String) {
    Row {
        Text(nom, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(64.dp))
        Text(valeur, style = MaterialTheme.typography.bodyMedium)
    }
}

fun iconeMeteo(code: Int?): Int = when (code) {
    0 -> R.drawable.ic_lu_sun
    1, 2 -> R.drawable.ic_lu_cloud_sun
    3 -> R.drawable.ic_lu_cloud
    45, 48 -> R.drawable.ic_lu_cloud_fog
    51, 53, 55, 56, 57 -> R.drawable.ic_lu_cloud_drizzle
    61, 63, 65, 66, 67, 80, 81, 82 -> R.drawable.ic_lu_cloud_rain
    71, 73, 75, 77, 85, 86 -> R.drawable.ic_lu_snowflake
    95, 96, 99 -> R.drawable.ic_lu_cloud_lightning
    else -> R.drawable.ic_lu_cloud
}

@Composable
private fun BlocMeteo(m: Meteo?, erreur: String?) {
    Section("Météo au refuge", R.drawable.ic_lu_cloud_sun) {
        when {
            m != null -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Ico(iconeMeteo(m.codeActuel), taille = 44.dp, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${m.tActuelle?.roundToInt() ?: "–"}°", style = MaterialTheme.typography.displaySmall)
                        Text(Geo.meteoTexte(m.codeActuel).substringAfter(' '), style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Fait(R.drawable.ic_lu_wind, "${m.ventActuel?.roundToInt() ?: "–"} km/h" + (m.rafalesActuelles?.let { " · raf. ${it.roundToInt()}" } ?: ""))
                        m.isoZero?.let { Fait(R.drawable.ic_lu_thermometer, "0 °C à ${it.roundToInt()} m") }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                m.jours.forEach { j ->
                    val d = runCatching { LocalDate.parse(j.date) }.getOrNull()
                    val nom = if (d == LocalDate.now()) "Auj." else d?.dayOfWeek?.getDisplayName(TextStyle.SHORT, Locale.FRENCH)?.replaceFirstChar { it.uppercase() } ?: j.date
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(nom, style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(48.dp))
                        Ico(iconeMeteo(j.code), taille = 20.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(10.dp))
                        Text("${j.tMin.roundToInt()}°", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(34.dp))
                        Text("${j.tMax.roundToInt()}°", style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(34.dp))
                        Spacer(Modifier.weight(1f))
                        if (j.neige > 0.1) { Fait(R.drawable.ic_lu_snowflake, "${j.neige.roundToInt()} cm"); Spacer(Modifier.width(4.dp)) }
                        else if (j.pluie > 0.2) { Fait(R.drawable.ic_lu_cloud_rain, "%.0f mm".format(Locale.FRENCH, j.pluie)); Spacer(Modifier.width(4.dp)) }
                        Fait(R.drawable.ic_lu_wind, "${j.rafales.roundToInt()}")
                    }
                }
                Text("Open-Meteo, calculé à l'altitude du point.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            erreur != null -> Text(erreur, color = MaterialTheme.colorScheme.onSurfaceVariant)
            else -> LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
}
