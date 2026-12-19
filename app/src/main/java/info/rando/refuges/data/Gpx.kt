package info.rando.refuges.data

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader

object Gpx {
    /** Lit un fichier GPX (traces <trk>, routes <rte> et waypoints <wpt>). */
    fun lire(xml: String, id: String, nomParDefaut: String): Trace {
        val p = Xml.newPullParser()
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        p.setInput(StringReader(xml))
        val segments = mutableListOf<List<TracePt>>()
        val wpts = mutableListOf<TracePt>()
        var courant: MutableList<TracePt>? = null
        var nomTrace: String? = null
        var lat = 0.0; var lon = 0.0; var ele: Double? = null; var nom: String? = null
        var dansPt = false
        val pile = ArrayDeque<String>()
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            when (p.eventType) {
                XmlPullParser.START_TAG -> {
                    val t = p.name.substringAfter(':')
                    pile.addLast(t)
                    when (t) {
                        "trkseg", "rte" -> courant = mutableListOf()
                        "trkpt", "rtept", "wpt" -> {
                            dansPt = true
                            lat = p.getAttributeValue(null, "lat")?.toDoubleOrNull() ?: 0.0
                            lon = p.getAttributeValue(null, "lon")?.toDoubleOrNull() ?: 0.0
                            ele = null; nom = null
                        }
                    }
                }
                XmlPullParser.TEXT -> {
                    val txt = p.text?.trim().orEmpty()
                    if (txt.isNotEmpty()) when (pile.lastOrNull()) {
                        "ele" -> if (dansPt) ele = txt.toDoubleOrNull()
                        "name" -> if (dansPt) nom = txt
                            else if (nomTrace == null && pile.getOrNull(pile.size - 2) in setOf("trk", "rte", "metadata")) nomTrace = txt
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (pile.removeLastOrNull()) {
                        "trkpt", "rtept" -> { courant?.add(TracePt(lat, lon, ele, nom)); dansPt = false }
                        "wpt" -> { wpts += TracePt(lat, lon, ele, nom); dansPt = false }
                        "trkseg", "rte" -> { courant?.takeIf { it.isNotEmpty() }?.let(segments::add); courant = null }
                    }
                }
            }
        }
        require(segments.isNotEmpty() || wpts.isNotEmpty()) { "Aucune trace ni point dans ce fichier GPX" }
        return Trace(id, nomTrace ?: nomParDefaut, segments, wpts)
    }

    /** Export de points en GPX (waypoints). */
    fun ecrire(nom: String, points: List<Point>): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
        append("""<gpx version="1.1" creator="Refuges Rando" xmlns="http://www.topografix.com/GPX/1/1">""").append('\n')
        append("<metadata><name>").append(esc(nom)).append("</name></metadata>\n")
        for (pt in points) {
            append("""<wpt lat="${pt.lat}" lon="${pt.lon}">""")
            pt.alt?.let { append("<ele>$it</ele>") }
            append("<name>").append(esc(pt.nom)).append("</name>")
            append("<type>").append(esc(pt.typeNom)).append("</type>")
            val desc = listOfNotNull(pt.places?.let { "Places : $it" }, pt.remarque, pt.acces).joinToString("\n")
            if (desc.isNotBlank()) append("<desc>").append(esc(desc)).append("</desc>")
            append("<link href=\"").append(esc(pt.lien)).append("\"/>")
            append("</wpt>\n")
        }
        append("</gpx>\n")
    }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
