package info.rando.refuges.data

import org.junit.Assert.*
import org.junit.Test

/** Vraie réponse Overpass (tuile 50.6–50.7 N / 5.5–5.6 E, Liège) obtenue avec la requête de l'appli. */
class OsmLiegeTest {
    @Test fun liege() {
        val json = javaClass.classLoader!!.getResource("overpass_liege.json")!!.readText()
        val pts = Api.parseOsm(json)
        val parCat = pts.groupingBy { it.categorie }.eachCount()
        println("Liège : ${pts.size} points → $parCat")
        assertEquals(78, pts.size)
        assertEquals(36, parCat.getValue(Categorie.EAU))
        assertEquals(4, parCat.getValue(Categorie.NON_POTABLE))
        assertEquals(21, parCat.getValue(Categorie.CIMETIERE))
        assertTrue(pts.all { it.lat in 50.6..50.7 && it.lon in 5.5..5.6 })
        assertEquals(pts.size, pts.map { it.id }.toSet().size)
    }
}
