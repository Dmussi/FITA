package app.mussi.fita

import org.junit.Test
import org.junit.Assert.*

class CatalogTest {
    @Test fun upgrades() {
        assertTrue(isUpgrade("0.3.0","v0.10.0"))
        assertTrue(isUpgrade("0.3.0","v1.0.0"))
        for(tag in listOf("v0.2.9","v0.3.0","v0.4.0-beta","../bad","v999999999999.0.0"))
            assertFalse(isUpgrade("0.3.0",tag))
    }
    @Test fun displayNames() {
        assertEquals("Orbit (Disc 2)", displayTitle("Orbit (USA, Europe) (Disc 2).chd"))
        assertEquals("Dr. Orbit",displayTitle("Dr. Orbit (Brazil).gb"))
        assertEquals("Orbit (USA)".lowercase(),key("Orbit (USA).gb"))
    }
    @Test fun shapes() {
        assertEquals(1f,boxRatio("gb",null),0f)
        assertEquals(1.38f,boxRatio("snes",null),0f)
        assertEquals(.69f,boxRatio("nes",.69f),0f)
    }
    @Test fun artwork() { assertEquals(key("Dr. Orbit (USA).GBA"),key("dr. orbit (usa).png")) }
    @Test fun discTracks() { assertTrue(accepts("psx","Orbit.cue")); assertFalse(accepts("psx","Track 1.bin")) }
    @Test fun hidden() { assertFalse(accepts("gba","._Orbit.gba")); assertTrue(accepts("gba","Orbit.GBA")) }
    @Test fun volumes() {
        assertEquals("/storage/emulated/0/Games/A B.gba",storagePath("primary:Games/A B.gba"))
        assertEquals("/storage/A12B-34CD/PSX/A.chd",storagePath("A12B-34CD:PSX/A.chd"))
        assertNull(storagePath("cloud:Game.nds"))
        assertNull(storagePath("primary:../Game.nds"))
    }
}
