package info.rando.refuges

import info.rando.refuges.util.MiseAJour
import org.junit.Assert.*
import org.junit.Test

class MiseAJourTest {
    @Test fun comparaison() {
        assertTrue(MiseAJour.comparer("v1.10", "1.9") > 0)
        assertTrue(MiseAJour.comparer("1.1", "1.1.0") == 0)
        assertTrue(MiseAJour.comparer("v1.0", "1.1") < 0)
    }

    private val json = """{"tag_name":"v1.2","draft":false,"prerelease":false,"body":"Nouveautés",
        "html_url":"https://github.com/x/y/releases/tag/v1.2",
        "assets":[{"name":"notes.txt","browser_download_url":"u1"},{"name":"Kataphygiotaku-1.2.apk","browser_download_url":"https://github.com/x/y/releases/download/v1.2/Kataphygiotaku-1.2.apk"}]}"""

    @Test fun nouvelleVersion() {
        val v = MiseAJour.lire(json, "1.1")!!
        assertEquals("1.2", v.nom)
        assertTrue(v.apk.endsWith(".apk"))
        assertEquals("Nouveautés", v.notes)
    }

    @Test fun dejaAJour() {
        assertNull(MiseAJour.lire(json, "1.2"))
        assertNull(MiseAJour.lire(json, "1.3"))
    }
}
