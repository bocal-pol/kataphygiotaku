package info.rando.refuges

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.location.LocationManager
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import info.rando.refuges.data.Api
import info.rando.refuges.data.Categorie
import info.rando.refuges.data.Point
import info.rando.refuges.ui.couleur
import info.rando.refuges.ui.icone
import info.rando.refuges.util.Geo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import kotlin.math.floor

/**
 * Widget d'écran d'accueil : abri et point d'eau les plus proches, distance, direction,
 * coucher du soleil. Se met à jour toutes les 30 min, au toucher du bouton « actualiser »,
 * et à chaque recherche « Autour de moi » dans l'appli.
 */
class TakuWidget : AppWidgetProvider() {

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        afficher(ctx) // tout de suite avec les dernières données connues
        val fin = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try { withTimeoutOrNull(25_000) { actualiser(ctx) } } finally { fin.finish() }
        }
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        if (intent.action == ACTION_RAFRAICHIR) {
            val fin = goAsync()
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                try { withTimeoutOrNull(25_000) { actualiser(ctx) } } finally { fin.finish() }
            }
        }
    }

    companion object {
        const val ACTION_RAFRAICHIR = "info.rando.refuges.WIDGET_RAFRAICHIR"
        const val EXTRA_POINT = "point_id"
        private const val PREFS = "widget"
        private val ABRIS = setOf(Categorie.CABANE, Categorie.REFUGE, Categorie.GITE, Categorie.ABRI)

        /** Mémorise la dernière position connue (appelé par l'appli). */
        fun memoriserPosition(ctx: Context, lat: Double, lon: Double) {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putFloat("lat", lat.toFloat()).putFloat("lon", lon.toFloat()).apply()
        }

        /** L'appli a trouvé les points proches : on met le widget à jour sans requête réseau. */
        fun publier(ctx: Context, lat: Double, lon: Double, proches: List<Point>) {
            val abri = proches.filter { it.categorie in ABRIS && !it.ferme }.minByOrNull { Geo.distance(lat, lon, it.lat, it.lon) }
            val eau = proches.filter { it.categorie == Categorie.EAU }.minByOrNull { Geo.distance(lat, lon, it.lat, it.lon) }
            enregistrer(ctx, lat, lon, abri, eau)
            afficher(ctx)
        }

        private fun enregistrer(ctx: Context, lat: Double, lon: Double, abri: Point?, eau: Point?) {
            fun j(p: Point?) = p?.let { JSONObject().put("id", it.id).put("nom", it.nom).put("lat", it.lat).put("lon", it.lon)
                .put("type", it.typeId).put("ferme", it.ferme).put("osm", it.osm).toString() }
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putFloat("lat", lat.toFloat()).putFloat("lon", lon.toFloat())
                .putString("abri", j(abri)).putString("eau", j(eau))
                .putLong("maj", System.currentTimeMillis()).apply()
        }

        @SuppressLint("MissingPermission")
        private suspend fun actualiser(ctx: Context) {
            val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val loc = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
                .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
            val lat = loc?.latitude ?: prefs.getFloat("lat", Float.NaN).toDouble()
            val lon = loc?.longitude ?: prefs.getFloat("lon", Float.NaN).toDouble()
            if (lat.isNaN() || lon.isNaN()) { afficher(ctx); return }
            val api = Api(ctx.cacheDir)
            val b = Geo.bboxAutour(lat, lon, 8.0)
            val wri = runCatching { api.pointsBbox(b, nb = 300) }.getOrDefault(emptyList())
            val osm = runCatching { api.osmTuile(floor(lon * 10).toInt(), floor(lat * 10).toInt()) }.getOrDefault(emptyList())
            if (wri.isEmpty() && osm.isEmpty()) { memoriserPosition(ctx, lat, lon); afficher(ctx); return }
            publier(ctx, lat, lon, wri + osm)
        }

        /** Construit la vue du widget à partir des données mémorisées. */
        fun afficher(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, TakuWidget::class.java))
            if (ids.isEmpty()) return
            val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val lat = prefs.getFloat("lat", Float.NaN).toDouble()
            val lon = prefs.getFloat("lon", Float.NaN).toDouble()
            val v = RemoteViews(ctx.packageName, R.layout.widget_taku)

            val ouvrir = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            v.setOnClickPendingIntent(R.id.w_racine, ouvrir)
            val rafraichir = PendingIntent.getBroadcast(ctx, 1, Intent(ctx, TakuWidget::class.java).setAction(ACTION_RAFRAICHIR),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            v.setOnClickPendingIntent(R.id.w_rafraichir, rafraichir)

            val soleil = if (!lat.isNaN()) Geo.soleil(lat, lon) else null
            v.setTextViewText(R.id.w_maj, soleil?.let { "Coucher du soleil ${it.second}" } ?: "Ouvrez Taku pour localiser")

            ligne(ctx, v, prefs.getString("abri", null), lat, lon, Categorie.CABANE,
                R.id.w_ligne_abri, R.id.w_icone_abri, R.id.w_nom_abri, R.id.w_dist_abri, R.id.w_dir_abri, R.id.w_fleche_abri, 10, "Aucun abri à moins de 8 km")
            ligne(ctx, v, prefs.getString("eau", null), lat, lon, Categorie.EAU,
                R.id.w_ligne_eau, R.id.w_icone_eau, R.id.w_nom_eau, R.id.w_dist_eau, R.id.w_dir_eau, R.id.w_fleche_eau, 11, "Aucun point d'eau connu ici")
            mgr.updateAppWidget(ids, v)
        }

        private fun ligne(
            ctx: Context, v: RemoteViews, json: String?, lat: Double, lon: Double, defaut: Categorie,
            idLigne: Int, idIcone: Int, idNom: Int, idDist: Int, idDir: Int, idFleche: Int, code: Int, vide: String,
        ) {
            val o = json?.let { runCatching { JSONObject(it) }.getOrNull() }
            if (o == null || lat.isNaN()) {
                v.setImageViewBitmap(idIcone, pastille(ctx, defaut.couleur.toArgb(), defaut.icone()))
                v.setTextViewText(idNom, if (lat.isNaN()) "Position inconnue" else vide)
                v.setTextViewText(idDist, "—"); v.setTextViewText(idDir, "")
                return
            }
            val p = Point(o.getInt("id"), o.getString("nom"), o.getDouble("lat"), o.getDouble("lon"), null,
                o.getInt("type"), "", "", etatId = if (o.optBoolean("ferme")) "fermeture" else null, osm = o.optBoolean("osm"))
            val d = Geo.distance(lat, lon, p.lat, p.lon)
            val cap = Geo.cap(lat, lon, p.lat, p.lon)
            v.setImageViewBitmap(idIcone, pastille(ctx, p.couleur.toArgb(), p.categorie.icone()))
            v.setTextViewText(idNom, p.nom)
            v.setTextViewText(idDist, Geo.formatDistance(d))
            v.setTextViewText(idDir, Geo.direction(cap))
            v.setImageViewBitmap(idFleche, fleche(ctx, cap.toFloat()))
            val i = Intent(ctx, MainActivity::class.java).putExtra(EXTRA_POINT, p.id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            v.setOnClickPendingIntent(idLigne, PendingIntent.getActivity(ctx, code, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        }

        /** Pastille ronde colorée + icône blanche. */
        fun pastille(ctx: Context, couleur: Int, icone: Int): Bitmap {
            val t = (36 * ctx.resources.displayMetrics.density).toInt()
            val b = Bitmap.createBitmap(t, t, Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            c.drawCircle(t / 2f, t / 2f, t / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = couleur })
            ContextCompat.getDrawable(ctx, icone)?.mutate()?.let { d ->
                d.setTint(android.graphics.Color.WHITE)
                val m = (t * 0.26f).toInt(); d.setBounds(m, m, t - m, t - m); d.draw(c)
            }
            return b
        }

        /** Flèche de direction tournée vers le cap (par rapport au nord). */
        private fun fleche(ctx: Context, cap: Float): Bitmap {
            val t = (24 * ctx.resources.displayMetrics.density).toInt()
            val b = Bitmap.createBitmap(t, t, Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            c.rotate(cap, t / 2f, t / 2f)
            ContextCompat.getDrawable(ctx, R.drawable.ic_lu_navigation_2)?.mutate()?.let { d ->
                d.setTint(0xFFD9E6BF.toInt()); d.setBounds(0, 0, t, t); d.draw(c)
            }
            return b
        }
    }
}
