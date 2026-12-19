package info.rando.refuges.data

import org.junit.Assert.*
import org.junit.Test

/** Vérifie l'analyse d'une vraie réponse de l'API refuges.info (/api/bbox, detail=complet). */
class ParseTest {
    private val json = javaClass.classLoader!!.getResource("bbox.json")!!.readText()

    @Test fun analyseFeatures() {
        val pts = Api.parseFeatures(json, true)
        assertEquals(3, pts.size)
        val p = pts.first { it.id == 10207 }
        assertEquals("Refuge du Saut (Partie non gardée)", p.nom)
        assertEquals(Categorie.CABANE, p.categorie)
        assertEquals(2126, p.alt)
        assertEquals(45.33697, p.lat, 1e-6)
        assertEquals(6.6324, p.lon, 1e-6)
        assertEquals("10", p.places)
        assertEquals("Oui", p.info("eau")?.valeur)
        assertEquals("Oui", p.info("poele")?.valeur)
        assertFalse(p.ferme)
        assertNull(p.etat)
        assertTrue(p.remarque!!.startsWith("Gaz"))
        assertNotNull(p.acces)
    }
}
