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

    private val services = """{"elements":[
      {"type":"way","id":10,"center":{"lat":50.3,"lon":5.9},"tags":{"tourism":"camp_site","name":"Camping de la Lienne"}},
      {"type":"node","id":11,"lat":50.31,"lon":5.91,"tags":{"tourism":"camp_site","backcountry":"yes"}},
      {"type":"node","id":12,"lat":50.32,"lon":5.92,"tags":{"shop":"bakery","name":"Chez Paul","opening_hours":"Mo-Sa 07:00-18:00"}},
      {"type":"node","id":13,"lat":50.33,"lon":5.93,"tags":{"emergency":"defibrillator","defibrillator:location":"Façade de la mairie","indoor":"no"}},
      {"type":"node","id":14,"lat":50.34,"lon":5.94,"tags":{"amenity":"toilets","fee":"no"}},
      {"type":"node","id":15,"lat":50.35,"lon":5.95,"tags":{"amenity":"toilets","drinking_water":"yes"}},
      {"type":"node","id":16,"lat":50.36,"lon":5.96,"tags":{"railway":"station","name":"Aywaille"}},
      {"type":"node","id":17,"lat":50.37,"lon":5.97,"tags":{"railway":"halt"}}
    ]}"""

    @Test fun servicesEtHebergement() {
        val pts = Api.parseOsm(services).associateBy { it.lien.substringAfterLast('/').toLong() }
        assertEquals(Categorie.CAMPING, pts[10]!!.categorie)
        assertEquals("Camping de la Lienne", pts[10]!!.nom)
        assertEquals(Categorie.BIVOUAC, pts[11]!!.categorie)
        assertEquals("Aire de bivouac", pts[11]!!.nom)
        assertEquals(Categorie.RAVITAILLEMENT, pts[12]!!.categorie)
        assertEquals("Boulangerie (OSM)", pts[12]!!.typeNom)
        assertEquals("Mo-Sa 07:00-18:00", pts[12]!!.info("horaires")?.valeur)
        assertEquals(Categorie.DEA, pts[13]!!.categorie)
        assertEquals("Façade de la mairie", pts[13]!!.info("emplacement")?.valeur)
        assertEquals(Categorie.TOILETTES, pts[14]!!.categorie)
        assertEquals(Categorie.EAU, pts[15]!!.categorie) // toilettes avec eau potable = point d'eau
        assertEquals(Categorie.GARE, pts[16]!!.categorie)
        assertEquals("Aywaille", pts[16]!!.nom)
        assertEquals("Halte ferroviaire", pts[17]!!.nom)
    }
}
