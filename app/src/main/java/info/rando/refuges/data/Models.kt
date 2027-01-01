package info.rando.refuges.data

import androidx.compose.ui.graphics.Color

/** Catégories de points connues de refuges.info (ids de la table point_type). */
enum class Categorie(val ids: Set<Int>, val label: String, val lettre: String, val couleur: Color) {
    CABANE(setOf(7), "Cabane non gardée", "C", Color(0xFFC0582B)),
    REFUGE(setOf(10), "Refuge gardé", "R", Color(0xFFB71C1C)),
    GITE(setOf(9), "Gîte d'étape", "G", Color(0xFF6A1B9A)),
    ABRI(setOf(29), "Abri naturel", "A", Color(0xFF6D4C41)),
    EAU(setOf(23), "Point d'eau", "E", Color(0xFF1565C0)),
    PASSAGE(setOf(3), "Passage délicat", "!", Color(0xFFF57F17)),
    BATIMENT(setOf(28), "Bâtiment à investiguer", "B", Color(0xFF546E7A)),
    CIMETIERE(setOf(-1), "Cimetière (robinet probable)", "✝", Color(0xFF5D7F6B)),
    NON_POTABLE(setOf(-2), "Eau non potable", "e", Color(0xFF78909C)),
    CAMPING(setOf(-3), "Camping", "⛺", Color(0xFF00796B)),
    BIVOUAC(setOf(-4), "Aire de bivouac", "b", Color(0xFF827717)),
    RAVITAILLEMENT(setOf(-5), "Ravitaillement", "€", Color(0xFFAD1457)),
    DEA(setOf(-6), "Défibrillateur (DEA)", "♥", Color(0xFF00A651)),
    TOILETTES(setOf(-7), "Toilettes publiques", "WC", Color(0xFF00ACC1)),
    GARE(setOf(-8), "Gare", "G", Color(0xFF283593)),
    AUTRE(emptySet(), "Autre", "•", Color(0xFF424242));

    companion object {
        /** Services (commerces, DEA, toilettes, gares) : masqués par défaut sur la carte pour ne pas la surcharger en ville. */
        val SERVICES = setOf(RAVITAILLEMENT, DEA, TOILETTES, GARE)
        fun of(typeId: Int): Categorie = entries.firstOrNull { typeId in it.ids } ?: AUTRE
    }
}

/** Une information complémentaire (eau à proximité, poêle, places...). */
data class InfoComp(val cle: String, val nom: String, val valeur: String)

data class Point(
    val id: Int,
    val nom: String,
    val lat: Double,
    val lon: Double,
    val alt: Int?,
    val typeId: Int,
    val typeNom: String,
    val lien: String,
    val etat: String? = null,
    val etatId: String? = null,
    val places: String? = null,
    val proprio: String? = null,
    val remarque: String? = null,
    val acces: String? = null,
    val dateCreation: String? = null,
    val dateModif: String? = null,
    val infos: List<InfoComp> = emptyList(),
    /** Point issu d'OpenStreetMap (et non de refuges.info) */
    val osm: Boolean = false,
    /** Fiche complète disponible (vs détail simple) */
    val complet: Boolean = false,
) {
    val categorie: Categorie get() = Categorie.of(typeId)
    fun info(cle: String): InfoComp? = infos.firstOrNull { it.cle == cle }
    val ferme: Boolean get() = etatId == "fermeture" || etatId == "detruit"
}

data class Commentaire(
    val id: Int,
    val date: String,
    val auteur: String,
    val texte: String,
    val photo: String?,
    val photoGrande: String?,
)

data class Massif(val id: Int, val nom: String, val couleur: String, val polygones: List<List<Pair<Double, Double>>>)

data class Lieu(val nom: String, val lat: Double, val lon: Double)

data class MeteoJour(
    val date: String, val code: Int, val tMin: Double, val tMax: Double,
    val pluie: Double, val neige: Double, val rafales: Double,
    val lever: String, val coucher: String,
)

data class Meteo(
    val tActuelle: Double?, val ventActuel: Double?, val rafalesActuelles: Double?,
    val codeActuel: Int?, val isoZero: Double?, val jours: List<MeteoJour>,
)

/** Trace GPX importée. */
data class Trace(
    val id: String,
    val nom: String,
    val segments: List<List<TracePt>>,
    val waypoints: List<TracePt>,
) {
    val points: List<TracePt> get() = segments.flatten()
}

data class TracePt(val lat: Double, val lon: Double, val ele: Double?, val nom: String? = null)

data class Bbox(val ouest: Double, val sud: Double, val est: Double, val nord: Double) {
    fun contient(lat: Double, lon: Double) = lat in sud..nord && lon in ouest..est
    override fun toString() = "%.5f,%.5f,%.5f,%.5f".format(java.util.Locale.US, ouest, sud, est, nord)
}
