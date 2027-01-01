package info.rando.refuges.util

import java.time.LocalDateTime

/**
 * Lecture simplifiée des horaires OpenStreetMap (clé opening_hours) pour savoir si un lieu est ouvert.
 * Gère les formes courantes : « 24/7 », « Mo-Fr 08:00-19:00; Sa 08:00-12:00; Su off »,
 * plusieurs plages (« 07:00-12:30,14:00-19:00 »), les plages qui passent minuit.
 * Renvoie null quand le format n'est pas compris (mois, semaines, jours fériés seuls…) : on affiche alors le texte brut.
 */
object Horaires {
    private val jours = mapOf("Mo" to 1, "Tu" to 2, "We" to 3, "Th" to 4, "Fr" to 5, "Sa" to 6, "Su" to 7)
    private val plage = Regex("""^(\d{1,2}):(\d{2})\s*-\s*(\d{1,2}):(\d{2})\+?$""")

    private data class Regle(val jours: Set<Int>?, val plages: List<Pair<Int, Int>>) // minutes depuis minuit, fin exclue

    fun ouvert(oh: String?, maintenant: LocalDateTime = LocalDateTime.now()): Boolean? {
        if (oh.isNullOrBlank()) return null
        val texte = oh.trim()
        if (texte == "24/7") return true
        val regles = texte.split(';').map { it.trim() }.filter { it.isNotEmpty() }.map { lireRegle(it) ?: return null }
        val jour = maintenant.dayOfWeek.value
        val minute = maintenant.hour * 60 + maintenant.minute
        // une plage de la veille qui déborde après minuit (ex. 18:00-02:00)
        val veille = if (jour == 1) 7 else jour - 1
        derniere(regles, veille)?.plages?.forEach { (d, f) -> if (f > 24 * 60 && minute < f - 24 * 60) return true }
        val r = derniere(regles, jour) ?: return false
        return r.plages.any { (d, f) -> minute in d until f }
    }

    /** Comme en OSM, la dernière règle qui cite un jour l'emporte. */
    private fun derniere(regles: List<Regle>, jour: Int) = regles.lastOrNull { it.jours == null || jour in it.jours }

    private fun lireRegle(r: String): Regle? {
        val morceaux = r.split(Regex("\\s+"), limit = 2)
        val joursTxt: String?; val heuresTxt: String
        if (morceaux[0].first().isLetter() && morceaux[0] != "off" && morceaux[0] != "closed") {
            joursTxt = morceaux[0]; heuresTxt = morceaux.getOrNull(1)?.trim() ?: return null
        } else { joursTxt = null; heuresTxt = r }
        val js = joursTxt?.let { lireJours(it) ?: return null }
        if (heuresTxt == "off" || heuresTxt == "closed") return Regle(js, emptyList())
        if (heuresTxt == "24/7" || heuresTxt == "00:00-24:00") return Regle(js, listOf(0 to 24 * 60))
        val plages = heuresTxt.split(',').map { p ->
            val m = plage.matchEntire(p.trim()) ?: return null
            val (h1, m1, h2, m2) = m.destructured
            val d = h1.toInt() * 60 + m1.toInt()
            var f = h2.toInt() * 60 + m2.toInt()
            if (f <= d) f += 24 * 60 // passe minuit
            d to f
        }
        return Regle(js, plages)
    }

    private fun lireJours(t: String): Set<Int>? {
        val res = mutableSetOf<Int>()
        for (item in t.split(',')) {
            if (item == "PH" || item == "SH") continue // jours fériés / vacances : ignorés
            val bornes = item.split('-')
            val a = jours[bornes[0]] ?: return null
            if (bornes.size == 1) { res += a; continue }
            val b = jours[bornes[1]] ?: return null
            var j = a
            while (true) { res += j; if (j == b) break; j = if (j == 7) 1 else j + 1 }
        }
        return res // vide si la règle ne concerne que les jours fériés : elle ne s'applique jamais
    }
}
