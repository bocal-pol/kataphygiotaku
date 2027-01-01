package info.rando.refuges

import info.rando.refuges.data.Itineraires
import info.rando.refuges.data.Trace
import info.rando.refuges.data.TracePt
import info.rando.refuges.guidage.Evenement
import info.rando.refuges.guidage.SuiviTrace
import info.rando.refuges.util.Geo
import org.junit.Assert.*
import org.junit.Test

class GuidageTest {
    // 10 km plein nord, un point tous les ~111 m ; on monte de 500 m sur les 5 premiers km puis on redescend de 200 m
    private val pts = (0..90).map { i -> TracePt(45.0 + i * 0.001, 6.0, if (i <= 45) 1000.0 + i * 500.0 / 45 else 1500.0 - (i - 45) * 200.0 / 45) }
    private val trace = Trace("t", "Test", listOf(pts), listOf(TracePt(45.045, 6.0, null, "Col")))
    private fun suivi() = SuiviTrace(pts, Geo.stations(trace))
    private val decalage100m = 100 / (111_320 * Math.cos(Math.toRadians(45.0)))   // 100 m vers l'est, en degrés

    @Test fun surLaTrace() {
        val s = suivi()
        val (e, ev) = s.maj(45.018, 6.0002)   // km 2, à 16 m
        assertFalse(e.horsTrace); assertTrue(ev.isEmpty())
        assertEquals(2000.0, e.fait, 60.0)
        assertEquals(8000.0, e.restant, 60.0)
        assertEquals("Col", e.prochaine!!.nom)
        assertEquals(3000.0, e.versProchaine!!, 80.0)
        assertEquals(300.0, e.dPlusVersProchaine!!, 15.0)   // de 1222 à 1500 m
        assertEquals(300.0, e.dPlusRestant, 15.0)
        assertEquals(200.0, e.dMoinsRestant, 10.0)
        assertTrue(e.ecart < 20)
    }

    @Test fun sortieConfirmeeEtRetour() {
        val s = suivi()
        s.maj(45.02, 6.0)
        val (e1, ev1) = s.maj(45.021, 6.0 + decalage100m)
        assertFalse("une seule position loin ne suffit pas", e1.horsTrace); assertTrue(ev1.isEmpty())
        val (e2, ev2) = s.maj(45.022, 6.0 + decalage100m)
        assertTrue(e2.horsTrace); assertEquals(listOf(Evenement.SORTIE), ev2)
        assertEquals(270.0, e2.capRetour!!, 10.0)   // le chemin est à l'ouest
        val (e3, ev3) = s.maj(45.023, 6.0 + decalage100m * 0.4)   // 40 m : pas encore assez près (hystérésis)
        assertTrue(e3.horsTrace); assertTrue(ev3.isEmpty())
        val (e4, ev4) = s.maj(45.024, 6.0)
        assertFalse(e4.horsTrace); assertEquals(listOf(Evenement.RETOUR), ev4)
    }

    @Test fun allerRetourNeSautePasAuRetour() {
        val ar = Itineraires.allerRetour(pts.take(46))   // 5 km aller puis 5 km retour sur le même chemin
        val s = SuiviTrace(ar, emptyList())
        var avant = -1.0
        // on marche tout l'aller puis tout le retour, une position tous les 200 m environ
        for (i in ar.indices step 2) {
            val (e, _) = s.maj(ar[i].lat, ar[i].lon)
            assertTrue("progression à l'indice $i : ${e.fait} après $avant", e.fait >= avant - 1)
            avant = e.fait
        }
        assertEquals(10_000.0, avant, 120.0)
    }

    @Test fun etapeEtArrivee() {
        val s = suivi()
        val evs = mutableListOf<Evenement>()
        for (i in 0..90) evs += s.maj(pts[i].lat, pts[i].lon).second
        assertEquals(listOf(Evenement.APPROCHE_ETAPE, Evenement.ARRIVEE), evs)
        assertTrue(s.maj(pts.last().lat, pts.last().lon).first.arrive)
    }

    @Test fun recalageSurRaccourci() {
        val s = suivi()
        s.maj(45.001, 6.0)
        val (e, _) = s.maj(45.07, 6.0)   // reprise 7,8 km plus loin (bus, raccourci) : on se recale
        assertEquals(7784.0, e.fait, 30.0)
        assertFalse(e.horsTrace)
    }

    @Test fun fusionEtInversion() {
        val a = Trace("a", "Via Mosana", listOf(listOf(TracePt(50.0, 5.0, null), TracePt(50.1, 5.0, null))), emptyList())
        val b = Trace("b", "GR 654", listOf(listOf(TracePt(50.3, 5.0, null), TracePt(50.1005, 5.0, null))), listOf(TracePt(50.2, 5.0, null, "Dinant")))
        val c = Trace("c", "Camino", listOf(listOf(TracePt(50.31, 5.0, null), TracePt(50.5, 5.0, null))), emptyList())
        val (f, trous) = Itineraires.fusionner(listOf(a, b, c), "Compostelle")
        assertEquals(listOf(50.0, 50.1, 50.1005, 50.3, 50.31, 50.5), f.points.map { it.lat })
        assertEquals(listOf(56.0, 1112.0), trous.map { Math.round(it / 2.0) * 2.0 })   // ~55 m puis ~1,1 km comblés
        assertEquals(setOf("Dinant", "GR 654", "Camino"), f.waypoints.mapNotNull { it.nom }.toSet())
        // le premier tronçon est retourné si c'est son début qui touche le suivant
        val (g, _) = Itineraires.fusionner(listOf(Itineraires.inverser(a), b), "x")
        assertEquals(50.0, g.points.first().lat, 1e-9)
        assertEquals(listOf(50.1, 50.0), Itineraires.inverser(a).points.map { it.lat })
    }
}
