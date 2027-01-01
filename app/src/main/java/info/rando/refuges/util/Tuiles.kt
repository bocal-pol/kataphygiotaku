package info.rando.refuges.util

import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.tileprovider.tilesource.ITileSource
import org.osmdroid.util.MapTileIndex

/** Source de tuiles définie par un modèle d'URL {z}/{x}/{y}. */
class SourceUrl(nom: String, minZ: Int, maxZ: Int, ext: String, private val modele: String, copyright: String) :
    OnlineTileSourceBase(nom, minZ, maxZ, 256, ext, arrayOf(""), copyright) {
    override fun getTileURLString(index: Long): String = modele
        .replace("{z}", MapTileIndex.getZoom(index).toString())
        .replace("{x}", MapTileIndex.getX(index).toString())
        .replace("{y}", MapTileIndex.getY(index).toString())
}

private fun ign(couche: String, format: String, ext: String, maxZ: Int) = SourceUrl(
    "IGN-$couche", 0, maxZ, ext,
    "https://data.geopf.fr/wmts?SERVICE=WMTS&REQUEST=GetTile&VERSION=1.0.0&LAYER=$couche&STYLE=normal" +
        "&FORMAT=$format&TILEMATRIXSET=PM&TILEMATRIX={z}&TILEROW={y}&TILECOL={x}",
    "© IGN Géoplateforme",
)

data class FondCarte(val nom: String, val description: String, val source: ITileSource, val telechargeable: Boolean)

object Tuiles {
    val fonds = listOf(
        FondCarte("OpenTopoMap", "Topographique mondial (courbes de niveau)", TileSourceFactory.OpenTopo, false),
        FondCarte("IGN Plan", "France – plan IGN v2", ign("GEOGRAPHICALGRIDSYSTEMS.PLANIGNV2", "image/png", ".png", 19), true),
        FondCarte("IGN Photos", "France – photos aériennes", ign("ORTHOIMAGERY.ORTHOPHOTOS", "image/jpeg", ".jpg", 19), true),
        FondCarte("SwissTopo", "Suisse – carte nationale", SourceUrl("SwissTopo", 0, 18, ".jpeg",
            "https://wmts.geo.admin.ch/1.0.0/ch.swisstopo.pixelkarte-farbe/default/current/3857/{z}/{x}/{y}.jpeg", "© swisstopo"), true),
        FondCarte("OpenStreetMap", "Carte OSM standard", TileSourceFactory.MAPNIK, false),
    )

    /**
     * Surcouche transparente de tous les sentiers balisés (GR, Compostelle, régionaux, locaux) d'après OpenStreetMap,
     * par Waymarked Trails (usage gratuit avec attribution).
     */
    val sentiers = SourceUrl("WaymarkedHiking", 0, 18, ".png", "https://tile.waymarkedtrails.org/hiking/{z}/{x}/{y}.png",
        "Sentiers © waymarkedtrails.org, OpenStreetMap")

    /** Surcouche des pentes > 30° (IGN) — utile pour évaluer le risque d'avalanche. */
    val pentes = ign("GEOGRAPHICALGRIDSYSTEMS.SLOPES.MOUNTAIN", "image/png", ".png", 17)
}
