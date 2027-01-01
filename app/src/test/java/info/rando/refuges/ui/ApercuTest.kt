package info.rando.refuges.ui

import android.location.Location
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.NightMode
import info.rando.refuges.Fiche
import info.rando.refuges.R
import info.rando.refuges.data.*
import org.junit.Rule
import org.junit.Test

/** Enregistre les captures en pleine résolution (1080×1920) pour la fiche Play Store. */
class PleineTaille(private val nuit: Boolean) : app.cash.paparazzi.SnapshotHandler {
    private val ordre = listOf("autour", "fiche", "enregistrement", "securite")
    override fun newFrameHandler(snapshot: app.cash.paparazzi.Snapshot, frameCount: Int, fps: Int) = object : app.cash.paparazzi.SnapshotHandler.FrameHandler {
        override fun handle(image: java.awt.image.BufferedImage) {
            val nom = snapshot.testName.methodName
            val i = ordre.indexOf(nom); if (i < 0) return
            val dir = java.io.File(System.getProperty("user.dir"), "../fastlane/metadata/android/fr-FR/images/phoneScreenshots").apply { mkdirs() }
            javax.imageio.ImageIO.write(image, "png", java.io.File(dir, "${i + 1 + if (nuit) 4 else 0}_${nom}${if (nuit) "_sombre" else ""}.png"))
        }
        override fun close() {}
    }
    override fun close() {}
}

abstract class Base(nuit: Boolean, store: Boolean = false) {
    @get:Rule val paparazzi = if (store) Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_6.copy(screenHeight = 1920, nightMode = if (nuit) NightMode.NIGHT else NightMode.NOTNIGHT, softButtons = false),
        showSystemUi = false,
        snapshotHandler = PleineTaille(nuit),
    ) else Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_6.copy(nightMode = if (nuit) NightMode.NIGHT else NightMode.NOTNIGHT, softButtons = false),
        maxPercentDifference = 100.0,
        showSystemUi = false,
    )
    private val cl = javaClass.classLoader!!
    val wri by lazy { Api.parseFeatures(cl.getResource("bbox.json")!!.readText(), true) }
    val osm by lazy { Api.parseOsm(cl.getResource("overpass_liege.json")!!.readText()) }
    val pos = Location("gps").apply { latitude = 45.345; longitude = 6.64; altitude = 1850.0; accuracy = 6f }
    val proches by lazy {
        // points d'eau OSM ramenés autour du refuge pour l'aperçu
        val eaux = osm.filter { it.categorie == Categorie.EAU || it.categorie == Categorie.CIMETIERE }.take(4).mapIndexed { i, p ->
            p.copy(lat = 45.342 + i * 0.004, lon = 6.635 + i * 0.006)
        }
        (wri + eaux).sortedBy { info.rando.refuges.util.Geo.distance(pos.latitude, pos.longitude, it.lat, it.lon) }
    }
    val meteo = Meteo(-2.9, 8.0, 16.2, 3, 1960.0, listOf(
        MeteoJour("2026-12-19", 3, -6.0, -1.0, 0.0, 0.0, 22.0, "08:31", "16:58"),
        MeteoJour("2026-12-20", 71, -8.0, -3.0, 0.0, 12.0, 41.0, "08:31", "16:59"),
        MeteoJour("2026-12-21", 1, -9.0, -2.0, 0.0, 0.0, 18.0, "08:32", "16:59"),
        MeteoJour("2026-12-22", 0, -7.0, 1.0, 0.0, 0.0, 12.0, "08:32", "17:00"),
        MeteoJour("2026-12-23", 61, -3.0, 2.0, 6.4, 0.0, 30.0, "08:33", "17:00"),
    ))
    val commentaires = listOf(
        Commentaire(1, "2026-04-18 14:52:11", "Stéphanie", "Nous avons passé une nuit au refuge. Refuge en excellent état, propre. 2 grosses bouteilles de gaz, couverts, ustensiles, 16 couvertures, 8 lits.", null, null),
        Commentaire(2, "2026-03-02 18:31:22", "Marc", "Il faut bien prendre de quoi démarrer un feu (papier, petit bois).", null, null),
    )

    fun ecran(c: @Composable () -> Unit) = paparazzi.snapshot { TakuTheme { Surface(color = MaterialTheme.colorScheme.background) { c() } } }

    @Test fun autour() = ecran { ProchesContenu(pos, null, proches, false, 5.0, true, "💧 36 points OSM", {}, {}, {}, {}) }

    @Test fun fiche() = ecran {
        FicheContenu(Fiche(point = wri.first { it.id == 10207 }, chargement = false, commentaires = commentaires, meteo = meteo),
            favori = true, pos = pos, boussole = null, {}, {}, {}, {}, {}, {}, {})
    }

    val dea by lazy { Api.parseOsm("""{"elements":[{"type":"node","id":13,"lat":45.349,"lon":6.645,"tags":{"emergency":"defibrillator","name":"DEA – Mairie","defibrillator:location":"Façade de la mairie, à gauche de l'entrée"}}]}""").first() }

    @Test fun securite() = ecran { SecuriteContenu(pos, 78, {}, {}, {}, {}, dea = dea) }

    @Test fun guidage() = ecran {
        val alt = listOf(1020.0, 1350.0, 1880.0, 2210.0, 1990.0, 1700.0, 1540.0, 1800.0, 2050.0, 1620.0)
        val pts = (0..900).map { i -> val k = i / 100.0; val a = alt[k.toInt().coerceAtMost(8)]; val b = alt[(k.toInt() + 1).coerceAtMost(9)]
            info.rando.refuges.data.TracePt(45.30 + i * 0.0002, 6.60, a + (b - a) * (k % 1)) }
        val t = info.rando.refuges.data.Trace("x", "Tour du Thabor", listOf(pts), listOf(
            info.rando.refuges.data.TracePt(pts[300].lat, pts[300].lon, null, "Col des Rochilles"),
            info.rando.refuges.data.TracePt(pts[560].lat, pts[560].lon, null, "Refuge du Thabor")))
        val st = info.rando.refuges.util.Geo.stations(t)
        val s1 = info.rando.refuges.guidage.SuiviTrace(pts, st).maj(pts[180].lat, pts[180].lon).first
        val s2 = info.rando.refuges.guidage.SuiviTrace(pts, st).run { maj(pts[400].lat, pts[400].lon); maj(pts[410].lat, 6.6016); maj(pts[412].lat, 6.6017).first }
        val g = info.rando.refuges.guidage.EtatGuidage(true, "x", "Tour du Thabor", pts, st, s1)
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            BlocGuidage(g, {}, {})
            BlocGuidage(g.copy(suivi = s2), {}, {}, compact = true, boussole = 0f, onCarte = {})
        }
    }

    @Test fun itineraires() = ecran {
        val l = info.rando.refuges.data.Itineraires.parseListe("""{"elements":[
          {"type":"relation","id":1,"tags":{"route":"hiking","network":"iwn","ref":"JW","name":"Via Mosana","from":"Aix-la-Chapelle","to":"Namur","distance":"147"}},
          {"type":"relation","id":2,"tags":{"type":"superroute","network":"nwn","ref":"GR 654","name":"Voie de Vézelay"}},
          {"type":"relation","id":3,"tags":{"route":"hiking","network":"nwn","ref":"GR 121","name":"De Liège à Bruxelles"}},
          {"type":"relation","id":4,"tags":{"route":"hiking","network":"lwn","name":"Saint-Georges-sur-Meuse Circuit 4"}}]}""")
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Sentiers balisés", style = MaterialTheme.typography.headlineSmall)
            ConseilCompostelle()
            l.forEachIndexed { i, it -> LigneItineraire(it, false, distanceM = listOf(8000.0, 95000.0, 1200.0, 900.0)[i]) {} }
            PanneauParcours(3, info.rando.refuges.data.TypeParcours.BOUCLE, {}, true, {},
                (0..200).map { info.rando.refuges.data.TracePt(45.3 + it * 0.0003, 6.6 + kotlin.math.sin(it / 20.0) * 0.004, 1200.0 + kotlin.math.sin(it / 30.0) * 180) })
        }
    }

    @Test fun etapes() = ecran {
        val alt = listOf(1020.0, 1350.0, 1880.0, 2210.0, 1990.0, 1700.0, 1540.0, 1800.0, 2050.0, 1620.0)
        val pts = (0..900).map { i -> val k = i / 100.0; val a = alt[k.toInt().coerceAtMost(8)]; val b = alt[(k.toInt() + 1).coerceAtMost(9)]
            info.rando.refuges.data.TracePt(45.30 + i * 0.0002, 6.60 + kotlin.math.sin(i / 60.0) * 0.01, a + (b - a) * (k % 1)) }
        val t = info.rando.refuges.data.Trace("x", "Tour du Thabor", listOf(pts), listOf(
            info.rando.refuges.data.TracePt(45.30, 6.60, null, "Valmeinier – parking"),
            info.rando.refuges.data.TracePt(pts[300].lat, pts[300].lon, null, "Col des Rochilles"),
            info.rando.refuges.data.TracePt(pts[560].lat, pts[560].lon, null, "Refuge du Thabor"),
        ))
        val s = info.rando.refuges.util.Geo.stats(pts)
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Bloc { StatsEffort(s) }
            EtapesParcours(info.rando.refuges.util.Geo.etapes(t)) {}
        }
    }

    @Test fun enregistrement() = ecran {
        val pts = (0 until 40).map { info.rando.refuges.enregistrement.PtEnreg(45.33 + it * 0.0004, 6.62 + it * 0.0003, 1500.0 + it * 8, it * 60_000L) }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Traces", style = MaterialTheme.typography.headlineMedium)
            BlocEnregistrement(info.rando.refuges.enregistrement.EtatEnreg(actif = true, points = pts, distance = 4230.0, dPlus = 312.0, dMoins = 20.0, dureeMs = 5_400_000), {}, {}, {}, {})
            CarteRetourDepart(info.rando.refuges.util.PointDepart(45.33, 6.62, 1_767_268_800_000, "Début de l'enregistrement"), pos, null, 4230.0, {}, {}, null)
            BlocHorsLigneContenu(null, null, {}, {})
            BlocHorsLigneContenu(info.rando.refuges.data.Store.Preparation(1_767_268_800_000, 212, 6843, 117, 4120, 2.0), null, {}, {})
        }
    }

    @Test fun apropos() = ecran { AProposContenu({}, {}, null, null, {}) }

    @Test fun carte() = ecran {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFFE8EBD9), Color(0xFFD5DCC2), Color(0xFFC9D2B4))))) {
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surface, shadowElevation = 6.dp) {
                    Row(Modifier.fillMaxWidth().padding(16.dp)) { Ico(R.drawable.ic_lu_search); Spacer(Modifier.width(12.dp)); Text("Rechercher un refuge, un lieu…", color = MaterialTheme.colorScheme.onSurfaceVariant); Spacer(Modifier.weight(1f)); Ico(R.drawable.ic_lu_layers) }
                }
                FiltresRapides(Categorie.entries.toSet() - Categorie.SERVICES - Categorie.PASSAGE + Categorie.RAVITAILLEMENT, sentiers = true) {}
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Pilule(null, "36 points OSM") }
            }
            Box(Modifier.align(androidx.compose.ui.Alignment.BottomCenter).padding(12.dp)) {
                val s = wri.first { it.id == 10207 }
                CarteResume {
                    androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Pastille(s, 52.dp); Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) { Text(s.nom, style = MaterialTheme.typography.titleMedium); Text("Cabane non gardée", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        DistanceFleche(pos, s.lat, s.lon, s.alt, null)
                    }
                    FaitsPoint(s)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button({}, Modifier.weight(1f), shape = MaterialTheme.shapes.medium) { Ico(R.drawable.ic_lu_info, taille = 18.dp); Spacer(Modifier.width(8.dp)); Text("Voir la fiche") }
                        OutlinedButton({}, Modifier.weight(1f), shape = MaterialTheme.shapes.medium) { Ico(R.drawable.ic_lu_navigation_2, taille = 18.dp); Spacer(Modifier.width(8.dp)); Text("Y aller") }
                    }
                }
            }
        }
    }

    @Test fun widget() {
        val ctx = paparazzi.context
        val racine = FrameLayout(ctx).apply { setBackgroundColor(0xFF5E7A8C.toInt()); setPadding(40, 40, 40, 40) }
        val v = LayoutInflater.from(ctx).inflate(R.layout.widget_taku, racine, false)
        v.layoutParams = FrameLayout.LayoutParams((340 * ctx.resources.displayMetrics.density).toInt(), (180 * ctx.resources.displayMetrics.density).toInt())
        // mêmes rendus que le vrai widget
        v.findViewById<android.widget.ImageView>(R.id.w_icone_abri).setImageBitmap(info.rando.refuges.TakuWidget.pastille(ctx, 0xFFC0582B.toInt(), R.drawable.ic_lu_tent))
        v.findViewById<android.widget.ImageView>(R.id.w_icone_eau).setImageBitmap(info.rando.refuges.TakuWidget.pastille(ctx, 0xFF1565C0.toInt(), R.drawable.ic_lu_droplet))
        racine.addView(v)
        paparazzi.snapshot(racine)
    }

    @Test fun marqueurs() {
        val ctx = paparazzi.context
        val col = android.widget.LinearLayout(ctx).apply { orientation = android.widget.LinearLayout.VERTICAL; setBackgroundColor(0xFFE8EBD9.toInt()); setPadding(30, 30, 30, 30) }
        Categorie.entries.chunked(6).forEach { groupe ->
            val ligne = android.widget.LinearLayout(ctx).apply { setPadding(0, 12, 0, 12) }
            groupe.forEach { c ->
                val cell = android.widget.LinearLayout(ctx).apply { orientation = android.widget.LinearLayout.VERTICAL; gravity = android.view.Gravity.CENTER_HORIZONTAL }
                cell.addView(android.widget.ImageView(ctx).apply { setImageDrawable(IconesCarte.epingle(ctx, c.couleur.value.shr(32).toInt(), c.icone())) })
                cell.addView(android.widget.TextView(ctx).apply { text = c.label.substringBefore(" (").take(14); textSize = 9f; setTextColor(0xFF333333.toInt()) })
                ligne.addView(cell, android.widget.LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
            col.addView(ligne)
        }
        paparazzi.snapshot(col)
    }

    @Test fun icone() {
        val ctx = paparazzi.context
        val f = FrameLayout(ctx).apply { setBackgroundColor(0xFF607D8B.toInt()); setPadding(60, 60, 60, 60) }
        val taille = (108 * ctx.resources.displayMetrics.density).toInt()
        val masque = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL }
        val icone = android.widget.FrameLayout(ctx).apply {
            background = ctx.getDrawable(R.drawable.ic_launcher_background)
            foreground = ctx.getDrawable(R.drawable.ic_launcher_foreground)
            clipToOutline = true; outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
        }
        f.addView(icone, FrameLayout.LayoutParams(taille, taille))
        paparazzi.snapshot(f)
    }
}

class ApercuClair : Base(false)
class ApercuSombre : Base(true)

/** Captures Play Store : lancées seulement avec -Dstore=true (./gradlew testDebugUnitTest -Pstore). */
class ApercuStore : Base(false, true) { @org.junit.Before fun seulementSiDemande() = org.junit.Assume.assumeTrue(System.getProperty("store") == "true") }
class ApercuStoreSombre : Base(true, true) { @org.junit.Before fun seulementSiDemande() = org.junit.Assume.assumeTrue(System.getProperty("store") == "true") }
