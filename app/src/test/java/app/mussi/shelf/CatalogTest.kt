package app.mussi.shelf

import org.junit.Test
import org.junit.Assert.*

class CatalogTest {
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
