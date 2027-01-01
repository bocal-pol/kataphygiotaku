package info.rando.refuges

import info.rando.refuges.data.Trace
import info.rando.refuges.data.TracePt
import info.rando.refuges.util.Geo
import org.junit.Assert.*
import org.junit.Test

class EtapesTest {
    // 10 km vers le nord (un point tous les ~111 m) : montée de 800 m sur 5 km puis descente de 300 m
    private val pts = (0..90).map { i -> TracePt(45.0 + i * 0.001, 6.0, if (i <= 45) 1000.0 + i * 800.0 / 45 else 1800.0 - (i - 45) * 300.0 / 45) }

    @Test fun kmEffortEtDuree() {
        val s = Geo.stats(pts)
        assertEquals(10.0, s.distance / 1000, 0.1)
        assertEquals(800.0, s.dPlus, 5.0)
        assertEquals(18.0, s.kmEffort, 0.2)             // 10 km + 800/100
        assertEquals("4 h 31", Geo.formatHeures(Geo.dureeMarche(10_000.0, 800.0, 300.0)))
    }

    @Test fun stationsDepuisWaypoints() {
        val t = Trace("x", "Test", listOf(pts), listOf(
            TracePt(45.0452, 6.001, null, "Col du Loup"),        // près du sommet, ~80 m de la trace
            TracePt(45.0, 6.0, null, "Parking"),                 // au départ → nomme le départ
            TracePt(45.02, 6.05, null, "Trop loin"),             // 4 km de la trace → ignoré
            TracePt(45.07, 6.0, null, "Source"),
        ))
        val st = Geo.stations(t)
        assertEquals(listOf("Parking", "Col du Loup", "Source", "Arrivée"), st.map { it.nom })
        assertEquals(5.0, st[1].km, 0.15)
        assertEquals(1800.0, st[1].alt!!, 20.0)
        val e = Geo.etapes(t, st)
        assertEquals(3, e.size)
        assertEquals(800.0, e[0].stats.dPlus, 5.0)
        assertEquals(0.0, e[0].stats.dMoins, 1.0)
        assertEquals(10.0, e.sumOf { it.stats.distance } / 1000, 0.1)
    }

    @Test fun stationsDepuisTroncons() {
        val t = Trace("x", "Test", listOf(pts.subList(0, 46), pts.subList(46, 91)), emptyList())
        assertEquals(listOf("Départ", "Fin du tronçon 1", "Arrivée"), Geo.stations(t).map { it.nom })
        // sans aucun repère : départ → arrivée
        assertEquals(2, Geo.stations(Trace("x", "T", listOf(pts), emptyList())).size)
    }
}
