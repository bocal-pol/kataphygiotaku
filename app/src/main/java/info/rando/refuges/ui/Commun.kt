package info.rando.refuges.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Path as APath
import android.graphics.drawable.BitmapDrawable
import android.location.Location
import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import info.rando.refuges.R
import info.rando.refuges.data.Categorie
import info.rando.refuges.data.Gpx
import info.rando.refuges.data.Point
import info.rando.refuges.util.Geo
import java.io.File

// ---------------------------------------------------------------- icônes (Lucide)

@DrawableRes
fun Categorie.icone(): Int = when (this) {
    Categorie.CABANE -> R.drawable.ic_lu_tent
    Categorie.REFUGE -> R.drawable.ic_lu_house
    Categorie.GITE -> R.drawable.ic_lu_bed_double
    Categorie.ABRI -> R.drawable.ic_lu_mountain
    Categorie.EAU -> R.drawable.ic_lu_droplet
    Categorie.PASSAGE -> R.drawable.ic_lu_triangle_alert
    Categorie.BATIMENT -> R.drawable.ic_lu_warehouse
    Categorie.CIMETIERE -> R.drawable.ic_lu_church
    Categorie.NON_POTABLE -> R.drawable.ic_lu_droplet_off
    Categorie.CAMPING -> R.drawable.ic_lu_caravan
    Categorie.BIVOUAC -> R.drawable.ic_lu_tent_tree
    Categorie.RAVITAILLEMENT -> R.drawable.ic_lu_shopping_basket
    Categorie.DEA -> R.drawable.ic_lu_heart_pulse
    Categorie.TOILETTES -> R.drawable.ic_lu_toilet
    Categorie.GARE -> R.drawable.ic_lu_train_front
    Categorie.AUTRE -> R.drawable.ic_lu_map_pin
}

/** Couleur d'affichage d'un point : gris s'il est fermé ou détruit. */
val Point.couleur: Color get() = if (ferme) Color(0xFF8A8F98) else categorie.couleur

@Composable
fun Ico(@DrawableRes res: Int, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current, taille: Dp = 20.dp, desc: String? = null) =
    Icon(painterResource(res), desc, modifier.size(taille), tint = tint)

/** Pastille de catégorie : carré arrondi teinté, icône dans la couleur de la catégorie. */
@Composable
fun Pastille(p: Point, taille: Dp = 44.dp) {
    val c = p.couleur
    val sombre = LocalExtras.current.sombre
    Box(
        Modifier.size(taille).clip(RoundedCornerShape(taille * 0.28f))
            .background(c.copy(alpha = if (sombre) 0.24f else 0.13f)),
        contentAlignment = Alignment.Center,
    ) { Ico(p.categorie.icone(), tint = if (sombre) c.eclaircir() else c, taille = taille * 0.5f) }
}

fun Color.eclaircir(f: Float = 0.35f) = Color(red + (1 - red) * f, green + (1 - green) * f, blue + (1 - blue) * f, alpha)

/** Petite étiquette « fait » : icône + texte (altitude, places, eau…). */
@Composable
fun Fait(@DrawableRes icone: Int?, texte: String, couleur: Color = MaterialTheme.colorScheme.onSurfaceVariant, fond: Color = MaterialTheme.colorScheme.surfaceVariant) {
    Row(
        Modifier.clip(RoundedCornerShape(6.dp)).background(fond).padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icone != null) { Ico(icone, tint = couleur, taille = 13.dp); Spacer(Modifier.width(4.dp)) }
        Text(texte, style = MaterialTheme.typography.labelSmall, color = couleur, maxLines = 1)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FaitsPoint(p: Point, extra: String? = null) {
    val eau = p.info("eau")?.valeur == "Oui" || p.categorie == Categorie.EAU
    val places = p.places ?: p.info("places")?.valeur?.takeIf { it != "Inconnu" }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (p.ferme) Fait(R.drawable.ic_lu_triangle_alert, "Fermé", MaterialTheme.colorScheme.onErrorContainer, MaterialTheme.colorScheme.errorContainer)
        when (info.rando.refuges.util.Horaires.ouvert(p.info("horaires")?.valeur)) {
            true -> Fait(R.drawable.ic_lu_clock, "Ouvert", Color(0xFF1B5E20), Color(0xFF2E7D32).copy(alpha = .14f))
            false -> Fait(R.drawable.ic_lu_clock, "Fermé maintenant", MaterialTheme.colorScheme.onErrorContainer, MaterialTheme.colorScheme.errorContainer)
            null -> {}
        }
        p.alt?.let { Fait(R.drawable.ic_lu_mountain_snow, "$it m") }
        places?.let { Fait(R.drawable.ic_lu_bed_single, "$it pl.") }
        if (eau && p.categorie != Categorie.EAU) Fait(R.drawable.ic_lu_droplet, "Eau", Categorie.EAU.couleur, Categorie.EAU.couleur.copy(alpha = .12f))
        if (p.info("poele")?.valeur == "Oui" || p.info("cheminee")?.valeur == "Oui") Fait(R.drawable.ic_lu_flame, "Feu")
        if (p.osm) Fait(null, "OSM")
        extra?.let { Fait(R.drawable.ic_lu_route, it) }
    }
}

/** Ligne de liste pour un point : pastille, nom, type, faits et distance/direction. */
@Composable
fun LignePoint(p: Point, pos: Location?, boussole: Float?, onClick: () -> Unit, extra: String? = null) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Pastille(p)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(p.nom, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(p.typeNom.removeSuffix(" (OSM)").ifBlank { p.categorie.label }.replaceFirstChar { it.uppercase() },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            FaitsPoint(p, extra)
        }
        if (pos != null) { Spacer(Modifier.width(10.dp)); DistanceFleche(pos, p.lat, p.lon, p.alt, boussole) }
    }
}

/** Distance, flèche de direction (orientée par la boussole si disponible) et dénivelé. */
@Composable
fun DistanceFleche(pos: Location, lat: Double, lon: Double, alt: Int?, boussole: Float?, grand: Boolean = false) {
    val d = Geo.distance(pos.latitude, pos.longitude, lat, lon)
    val cap = Geo.cap(pos.latitude, pos.longitude, lat, lon)
    val t = if (grand) 44.dp else 34.dp
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(min = 60.dp)) {
        Box(Modifier.size(t).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
            Ico(R.drawable.ic_lu_navigation_2, Modifier.rotate((cap - (boussole ?: 0f)).toFloat()),
                tint = MaterialTheme.colorScheme.primary, taille = t * 0.5f, desc = "Direction")
        }
        Spacer(Modifier.height(4.dp))
        Text(Geo.formatDistance(d), style = if (grand) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge)
        val dz = if (pos.hasAltitude() && alt != null) alt - pos.altitude.toInt() else null
        Text(Geo.direction(cap) + (dz?.let { "  ${if (it >= 0) "↑" else "↓"}${kotlin.math.abs(it)} m" } ?: ""),
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Titre de section avec icône. */
@Composable
fun TitreSection(texte: String, @DrawableRes icone: Int? = null, modifier: Modifier = Modifier, action: @Composable (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (icone != null) { Ico(icone, tint = MaterialTheme.colorScheme.primary, taille = 18.dp); Spacer(Modifier.width(8.dp)) }
        Text(texte, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        action?.invoke()
    }
}

/** Carte de contenu SiteV26 : fond surface, bordure fine, rayon 8 px. */
@Composable
fun Bloc(modifier: Modifier = Modifier, padding: Dp = 16.dp, contenu: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .7f)),
    ) { Column(Modifier.padding(padding), verticalArrangement = Arrangement.spacedBy(8.dp), content = contenu) }
}

/** État vide ou d'attente, centré. */
@Composable
fun EtatVide(@DrawableRes icone: Int, titre: String, texte: String, modifier: Modifier = Modifier, action: @Composable (() -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(72.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
            Ico(icone, tint = MaterialTheme.colorScheme.primary, taille = 32.dp)
        }
        Spacer(Modifier.height(16.dp))
        Text(titre, style = MaterialTheme.typography.titleMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(texte, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        action?.let { Spacer(Modifier.height(16.dp)); it() }
    }
}

fun Modifier.clickableSimple(f: () -> Unit): Modifier = this.clickable(onClick = f)

// ---------------------------------------------------------------- marqueurs de carte

/** Marqueurs en forme d'épingle (couleur de la catégorie, icône Lucide blanche). */
object IconesCarte {
    private val cache = HashMap<String, BitmapDrawable>()

    fun pour(ctx: Context, p: Point): BitmapDrawable = cache.getOrPut("${p.categorie}-${p.ferme}-${p.osm}") {
        epingle(ctx, p.couleur.toArgb(), p.categorie.icone(), petit = p.osm)
    }

    fun epingle(ctx: Context, couleur: Int, @DrawableRes icone: Int, petit: Boolean = false): BitmapDrawable {
        val d = ctx.resources.displayMetrics.density
        val w = ((if (petit) 26 else 32) * d).toInt()
        val h = (w * 1.28f).toInt()
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = android.graphics.Canvas(b)
        val r = w / 2f
        fun goutte(marge: Float) = APath().apply {
            val rr = r - marge
            addCircle(r, r, rr, APath.Direction.CW)
            moveTo(r - rr * 0.62f, r + rr * 0.78f)
            lineTo(r, h - marge * 1.6f)
            lineTo(r + rr * 0.62f, r + rr * 0.78f)
            close()
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        // ombre douce
        paint.color = 0x33000000
        cv.save(); cv.translate(0f, 1.5f * d); cv.drawPath(goutte(0.5f * d), paint); cv.restore()
        paint.color = android.graphics.Color.WHITE
        cv.drawPath(goutte(0.5f * d), paint)
        paint.color = couleur
        cv.drawPath(goutte(2.5f * d), paint)
        ContextCompat.getDrawable(ctx, icone)?.mutate()?.let { ic ->
            ic.setTint(android.graphics.Color.WHITE)
            val t = (r * 1.05f).toInt()
            val x = (r - t / 2f).toInt()
            ic.setBounds(x, x, x + t, x + t)
            ic.draw(cv)
        }
        return BitmapDrawable(ctx.resources, b)
    }
}

// ---------------------------------------------------------------- actions externes

fun naviguerVers(ctx: Context, lat: Double, lon: Double, nom: String) {
    val uri = Uri.parse("geo:$lat,$lon?q=$lat,$lon(${Uri.encode(nom)})")
    val i = Intent(Intent.ACTION_VIEW, uri)
    runCatching { ctx.startActivity(Intent.createChooser(i, "Naviguer avec…")) }
}

fun partagerTexte(ctx: Context, texte: String) {
    val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, texte)
    ctx.startActivity(Intent.createChooser(i, "Partager"))
}

fun ouvrirLien(ctx: Context, url: String) {
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}

fun partagerGpx(ctx: Context, nom: String, points: List<Point>) {
    val dir = File(ctx.cacheDir, "export").apply { mkdirs() }
    val f = File(dir, nom.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".gpx")
    f.writeText(Gpx.ecrire(nom, points))
    val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
    val i = Intent(Intent.ACTION_SEND).setType("application/gpx+xml")
        .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(i, "Exporter en GPX"))
}

