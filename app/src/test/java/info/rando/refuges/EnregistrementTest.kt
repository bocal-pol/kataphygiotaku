package info.rando.refuges

import info.rando.refuges.enregistrement.Enregistrement
import info.rando.refuges.enregistrement.EtatEnreg
import info.rando.refuges.enregistrement.PtEnreg
import org.junit.Assert.*
import org.junit.Test

class EnregistrementTest {
    @Test fun distanceEtDenivele() {
        var e = EtatEnreg(actif = true)
        // 11 points vers le nord tous les ~111 m, altitude qui monte de 10 m puis bruit de ±2 m
        val alts = listOf(100.0, 110.0, 120.0, 122.0, 120.0, 121.0, 130.0, 140.0, 135.0, 125.0, 124.0)
        alts.forEachIndexed { i, z -> e = Enregistrement.ajouterCalcul(e, PtEnreg(45.0 + i * 0.001, 6.0, z, i * 60_000L)) }
        assertEquals(1112.0, e.distance, 5.0)
        assertEquals(40.0, e.dPlus, 0.1)    // 100→110→120→130→140 (le bruit de 2 m est ignoré)
        assertEquals(15.0, e.dMoins, 0.1)   // 140→125
        assertEquals(11, e.points.size)
    }

    @Test fun dureeHorsPause() {
        val e = EtatEnreg(actif = true, dureeMs = 10 * 60_000, repere = 1_000_000)
        assertEquals(15 * 60_000L, e.duree(1_000_000 + 5 * 60_000))
        assertEquals(10 * 60_000L, e.copy(pause = true, repere = 0).duree(9_999_999))
        assertEquals("1 h 05", Enregistrement.formatDuree(65 * 60_000))
        assertEquals("42 min", Enregistrement.formatDuree(42 * 60_000))
    }

    @Test fun gpxRelisible() {
        val pts = listOf(PtEnreg(45.0, 6.0, 1000.0, 1_700_000_000_000), PtEnreg(45.001, 6.001, 1010.0, 1_700_000_060_000))
        val xml = Enregistrement.gpx("Rando & test", pts)
        assertTrue(xml.contains("<time>2023-11-14T22:13:20Z</time>"))
        assertTrue(xml.contains("<name>Rando &amp; test</name>"))
        assertEquals(2, Regex("<trkpt ").findAll(xml).count())
        assertTrue(xml.contains("<ele>1010.0</ele>"))
    }
}
