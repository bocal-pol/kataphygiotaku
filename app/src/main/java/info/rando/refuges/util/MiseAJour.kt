package info.rando.refuges.util

import android.content.Context
import info.rando.refuges.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Vérifie s'il existe une version plus récente publiée sur GitHub (releases du dépôt). */
object MiseAJour {
    data class Version(val nom: String, val notes: String, val apk: String, val page: String)

    private const val PREFS = "mise_a_jour"
    private const val JOUR = 24 * 3600 * 1000L

    /** Compare "1.10" et "1.9" correctement. Positif si a > b. */
    fun comparer(a: String, b: String): Int {
        val x = a.trimStart('v', 'V').split('.', '-').map { it.toIntOrNull() ?: 0 }
        val y = b.trimStart('v', 'V').split('.', '-').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
            if (d != 0) return d
        }
        return 0
    }

    fun lire(json: String, actuelle: String): Version? {
        val o = JSONObject(json)
        val tag = o.optString("tag_name").ifBlank { return null }
        if (o.optBoolean("draft") || o.optBoolean("prerelease")) return null
        if (comparer(tag, actuelle) <= 0) return null
        val assets = o.optJSONArray("assets")
        var apk = ""
        if (assets != null) for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            if (a.optString("name").endsWith(".apk")) { apk = a.optString("browser_download_url"); break }
        }
        val page = o.optString("html_url")
        return Version(tag.trimStart('v', 'V'), o.optString("body").trim(), apk.ifBlank { page }, page)
    }

    /** Au plus une vérification par jour ; [forcer] pour le bouton manuel. */
    suspend fun verifier(ctx: Context, forcer: Boolean = false): Version? = withContext(Dispatchers.IO) {
        if (!BuildConfig.MAJ_GITHUB) return@withContext null
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val maintenant = System.currentTimeMillis()
        if (!forcer && maintenant - p.getLong("derniere", 0) < JOUR) return@withContext null
        try {
            val client = OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).build()
            val req = Request.Builder()
                .url("https://api.github.com/repos/${BuildConfig.DEPOT_GITHUB}/releases/latest")
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "Kataphygiotaku-Android/${BuildConfig.VERSION_NAME}")
                .build()
            client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) return@withContext null
                p.edit().putLong("derniere", maintenant).apply()
                val v = lire(r.body!!.string(), BuildConfig.VERSION_NAME) ?: return@withContext null
                if (!forcer && p.getString("ignoree", null) == v.nom) null else v
            }
        } catch (e: Exception) { null }
    }

    fun ignorer(ctx: Context, v: Version) =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("ignoree", v.nom).apply()
}
