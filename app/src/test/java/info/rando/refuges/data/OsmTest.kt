package info.rando.refuges.data

import org.junit.Assert.*
import org.junit.Test

/** Analyse d'une réponse Overpass (format standard OSM JSON) contenant les différents cas d'eau. */
class OsmTest {
    private val json = """{"elements":[
      {"type":"node","id":1,"lat":50.64,"lon":5.57,"tags":{"amenity":"drinking_water"}},
      {"type":"node","id":2,"lat":50.65,"lon":5.58,"tags":{"man_made":"water_tap","drinking_water":"no"}},
      {"type":"way","id":3,"center":{"lat":50.62,"lon":5.55},"tags":{"landuse":"cemetery","name":"Cimetière de Robermont"}},
      {"type":"node","id":4,"lat":50.63,"lon":5.56,"tags":{"shop":"bakery","name":"Boulangerie","drinking_water:refill":"yes"}},
      {"type":"node","id":5,"lat":45.1,"lon":6.1,"tags":{"natural":"spring","seasonal":"yes"}},
      {"type":"node","id":6,"lat":45.1,"lon":6.1,"tags":{"amenity":"bench"}}
    ]}"""

    @Test fun categories() {
        val pts = Api.parseOsm(json)
        assertEquals(5, pts.size)
        assertEquals(Categorie.EAU, pts[0].categorie)
        assertEquals("Oui", pts[0].info("potable")?.valeur)
        assertEquals(Categorie.NON_POTABLE, pts[1].categorie)
        assertEquals(Categorie.CIMETIERE, pts[2].categorie)
        assertEquals(50.62, pts[2].lat, 1e-9)
        assertEquals("Cimetière de Robermont", pts[2].nom)
        assertEquals(Categorie.EAU, pts[3].categorie)
        assertEquals("Boulangerie", pts[3].nom)
        assertEquals(Categorie.EAU, pts[4].categorie)
        assertTrue(pts.all { it.id < 0 && it.osm })
        assertEquals(pts.size, pts.map { it.id }.toSet().size)
    }
}
