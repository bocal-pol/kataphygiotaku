package info.rando.refuges

import info.rando.refuges.util.Horaires
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class HorairesTest {
    // 2027-01-04 est un lundi
    private fun le(jour: Int, h: Int, m: Int = 0) = LocalDateTime.of(2027, 1, 3 + jour, h, m)

    @Test fun simple() {
        val oh = "Mo-Fr 08:00-19:00; Sa 08:00-12:00; Su off"
        assertEquals(true, Horaires.ouvert(oh, le(1, 9)))
        assertEquals(false, Horaires.ouvert(oh, le(1, 19)))
        assertEquals(true, Horaires.ouvert(oh, le(6, 11, 59)))
        assertEquals(false, Horaires.ouvert(oh, le(6, 12)))
        assertEquals(false, Horaires.ouvert(oh, le(7, 10)))
    }

    @Test fun plusieursPlagesEtListe() {
        val oh = "Tu,Th 07:00-12:30,14:00-19:00"
        assertEquals(true, Horaires.ouvert(oh, le(2, 7)))
        assertEquals(false, Horaires.ouvert(oh, le(2, 13)))
        assertEquals(true, Horaires.ouvert(oh, le(4, 18)))
        assertEquals(false, Horaires.ouvert(oh, le(3, 9)))
    }

    @Test fun cas() {
        assertEquals(true, Horaires.ouvert("24/7", le(3, 3)))
        assertEquals(true, Horaires.ouvert("06:00-21:00", le(7, 20)))
        assertEquals(true, Horaires.ouvert("Fr-Sa 18:00-02:00", le(7, 1)))   // dimanche 1 h, suite du samedi
        assertEquals(false, Horaires.ouvert("Fr-Sa 18:00-02:00", le(7, 3)))
        assertEquals(true, Horaires.ouvert("Su-Tu 10:00-11:00", le(1, 10)))  // plage de jours qui boucle
        assertEquals(true, Horaires.ouvert("Mo-Su 07:00-20:00; PH off", le(5, 8)))
        assertNull(Horaires.ouvert("Jan-Mar Mo-Fr 08:00-12:00", le(1, 9)))
        assertNull(Horaires.ouvert("sunrise-sunset", le(1, 9)))
        assertNull(Horaires.ouvert(null))
    }
}
