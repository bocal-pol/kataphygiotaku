package info.rando.refuges

import info.rando.refuges.data.Itineraires
import info.rando.refuges.data.TracePt
import info.rando.refuges.data.TypeParcours
import info.rando.refuges.util.Geo
import org.junit.Assert.*
import org.junit.Test

class ItinerairesTest {
    private fun way(id: Int, vararg pts: Pair<Double, Double>) =
        """{"type":"way","id":$id,"geometry":[${pts.joinToString(",") { """{"lat":${it.first},"lon":${it.second}}""" }}]}"""

    /** Superroute de deux étapes ; la 2e étape a un chemin à l'envers, la 1re commence par un chemin à l'envers. */
    private val json = """{"elements":[
      {"type":"relation","id":1,"members":[{"type":"relation","ref":2,"role":""},{"type":"relation","ref":3,"role":""}],"tags":{"type":"superroute","name":"GR Test"}},
      {"type":"relation","id":2,"members":[{"type":"way","ref":10,"role":""},{"type":"way","ref":11,"role":""},{"type":"way","ref":19,"role":"alternative"}],"tags":{"name":"Étape A"}},
      {"type":"relation","id":3,"members":[{"type":"way","ref":12,"role":""},{"type":"way","ref":13,"role":""}],"tags":{"name":"Étape B"}},
      ${way(10, 50.01 to 5.0, 50.0 to 5.0)},
      ${way(11, 50.01 to 5.0, 50.02 to 5.0)},
      ${way(19, 50.0 to 6.0, 50.5 to 6.0)},
      ${way(12, 50.03 to 5.0, 50.02 to 5.0)},
      ${way(13, 50.03 to 5.0, 50.04 to 5.0)}
    ]}"""

    @Test fun assemblageDansLOrdre() {
        val t = Itineraires.assembler(json, 1, "x")
        assertEquals("GR Test", t.nom)
        assertEquals(1, t.segments.size)
        val lats = t.points.map { it.lat }
        assertEquals(listOf(50.0, 50.01, 50.02, 50.03, 50.04), lats)   // variante ignorée, chemins retournés
        assertEquals(listOf("Étape A", "Étape B"), t.waypoints.map { it.nom })
        assertEquals(50.0, t.waypoints[0].lat, 1e-9)   // recalé après retournement du premier chemin
        assertEquals(50.02, t.waypoints[1].lat, 1e-9)
        assertEquals(listOf("Étape A", "Étape B", "Arrivée"), Geo.stations(t).map { it.nom })
    }

    @Test fun recollerLesTrous() {
        val a = listOf(TracePt(50.0, 5.0, null), TracePt(50.01, 5.0, null))
        val b = listOf(TracePt(50.025, 5.0, null), TracePt(50.0105, 5.0, null))   // à l'envers, 50 m de trou
        val c = listOf(TracePt(51.0, 5.0, null), TracePt(51.01, 5.0, null))      // 100 km plus loin
        val r = Itineraires.recoller(listOf(a, b, c))
        assertEquals(2, r.size)
        assertEquals(50.025, r[0].last().lat, 1e-9)
    }

    @Test fun requetes() {
        assertTrue(Itineraires.requeteRecherche("gr5").contains("[ref~\"^GR[ -]?5$\",i]"))
        assertTrue(Itineraires.requeteRecherche("GR 654").contains("^GR[ -]?654$"))
        val c = Itineraires.requeteRecherche("chemin de Compostelle")
        assertTrue(c.contains("Jakobsweg") && c.contains("Via Mosana") && c.contains("GR ?65[0-9]"))
        assertTrue(Itineraires.requeteRecherche("Via \"x\"").contains("Via \\\"x\\\""))
    }

    @Test fun liste() {
        val l = Itineraires.parseListe("""{"elements":[
          {"type":"relation","id":5,"tags":{"route":"hiking","network":"lwn","name":"Promenade"}},
          {"type":"relation","id":6,"tags":{"route":"hiking","network":"iwn","name":"Via Mosana","ref":"JW","distance":"147 km"}},
          {"type":"relation","id":7,"tags":{"type":"superroute","network":"nwn","ref":"GR 65","name":"Chemin de Saint-Jacques via Le Puy"}}]}""")
        assertEquals(listOf(7L, 6L, 5L), l.map { it.id })
        assertEquals("GR 65 · Chemin de Saint-Jacques via Le Puy", l[0].titre)
        assertEquals(147.0, l[1].distanceKm!!, 0.1)
        assertEquals("Local", l[2].niveau)
    }

    @Test fun routageEtTypes() {
        val p = listOf(TracePt(45.0, 6.0, null), TracePt(45.01, 6.0, null), TracePt(45.01, 6.01, null))
        assertEquals(4, Itineraires.passages(p, TypeParcours.BOUCLE).size)
        assertEquals(p.first(), Itineraires.passages(p, TypeParcours.BOUCLE).last())
        val ar = Itineraires.allerRetour(p)
        assertEquals(5, ar.size); assertEquals(p.first(), ar.last())
        assertTrue(Itineraires.urlBRouter(p).contains("lonlats=6.000000,45.000000|6.000000,45.010000"))
        val br = Itineraires.parseBRouter("""{"type":"FeatureCollection","features":[{"type":"Feature","geometry":{"type":"LineString","coordinates":[[6.0,45.0,1020.5],[6.001,45.002,1031.0]]}}]}""")
        assertEquals(1031.0, br[1].ele!!, 0.01); assertEquals(45.002, br[1].lat, 1e-9)
        val os = Itineraires.parseOsrm("""{"routes":[{"geometry":{"coordinates":[[6.0,45.0],[6.1,45.1]]}}]}""")
        assertEquals(6.1, os[1].lon, 1e-9)
        val ld = Itineraires.ligneDroite(p.take(2))
        assertTrue(ld.size in 20..25)   // 1,1 km densifié tous les ~50 m
    }

    @Test fun altitudesInterpolees() {
        val pts = (0..10).map { TracePt(45.0 + it * 0.001, 6.0, null) }
        val idx = Itineraires.echantillon(pts, 500.0)
        assertEquals(listOf(0, 5, 10), idx)
        val r = Itineraires.interpoler(pts, idx, listOf(1000.0, null, 1100.0))
        assertEquals(1050.0, r[5].ele!!, 0.5)
        assertEquals(1100.0, r[10].ele!!, 0.01)
        assertTrue(Itineraires.urlAltitudes(pts.take(2)).endsWith("latitude=45.00000,45.00100&longitude=6.00000,6.00000"))
        assertEquals(listOf(12.5, null), Itineraires.parseAltitudes("""{"elevation":[12.5,NaN]}"""))
    }

    @Test fun etapesAuxLocalites() {
        val pts = (0..1000).map { TracePt(45.0 + it * 0.001, 6.0, null) }   // ~111 km plein nord
        val lieux = listOf(
            TracePt(45.2, 6.005, 3.0, "Hameau"),   // km 22, hameau
            TracePt(45.21, 6.004, 1.0, "Bourg"),   // km 23, petite ville → préférée
            TracePt(45.40, 6.0, 2.0, "Village"),   // km 44
            TracePt(45.62, 6.0, 2.0, "Autre"),     // km 69
            TracePt(45.85, 6.0, 2.0, "Dernier"),   // km 94
            TracePt(45.5, 6.2, 0.0, "Trop loin"),  // 15 km à l'est
        )
        val e = Geo.proposerEtapes(pts, lieux, 22_000.0)
        assertEquals(listOf("Bourg", "Village", "Autre", "Dernier"), e.map { it.nom })
        assertEquals(6.0, e[0].lon, 1e-9)   // posé sur la trace
    }
}
