package info.rando.refuges

import info.rando.refuges.data.TracePt
import info.rando.refuges.util.Geo
import org.junit.Assert.*
import org.junit.Test

class PreparationTest {
    // trace nord-sud de ~111 km (Liège → Luxembourg environ), un point tous les ~111 m
    private val trace = (0..1000).map { TracePt(50.6 - it * 0.001, 5.57, null) }

    @Test fun tuilesCouvrentLaBande() {
        val t = Geo.tuilesLeLong(trace, 2.0)
        // 1,1° de latitude → 12 rangées ; ±2 km autour de 5,57° → colonnes 55 et 56
        assertTrue(t.all { it.first in 55..56 })
        assertEquals((495..506).toSet(), t.map { it.second }.toSet())
        assertTrue(t.contains(55 to 506) && t.contains(55 to 495))
        assertTrue(t.size <= 24)
    }

    @Test fun troncons() {
        val tr = Geo.troncons(trace, 25_000.0)
        assertEquals(5, tr.size)
        assertEquals(trace.first(), tr.first().first())
        assertEquals(trace.last(), tr.last().last())
        // tronçons jointifs
        for (i in 1 until tr.size) assertEquals(tr[i - 1].last(), tr[i].first())
    }

    @Test fun traverseeLongue() {
        // GR5 simplifié : 1000 km en diagonale → quelques centaines de zones seulement
        val gr5 = (0..10000).map { TracePt(51.0 - it * 0.0007, 5.0 + it * 0.0003, null) }
        val n = Geo.tuilesLeLong(gr5, 2.0).size
        assertTrue("$n zones", n in 100..400)
    }
}
