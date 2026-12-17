package app.mussi.fita

import org.junit.Test
import org.junit.Assert.*

class CatalogTest {
    @Test fun homeSelection() {
        val ids=listOf("a","b","c","d","e","f")
        assertEquals(listOf(5,2),homeOrder(ids,listOf("gone","f","c","f")))
        assertEquals(listOf(0,1,2,3,4),homeOrder(ids,listOf("removed")))
        assertTrue(homeOrder(emptyList(),listOf("old")).isEmpty())
    }
    private val index=GameIndex(listOf(
        IndexedGame("a","gb","Ação! (Brazil).gb"),
        IndexedGame("b","gb","Orbit (Japan).gb"),
        IndexedGame("c","gb","Orbit (USA).gb"),
        IndexedGame("d","gba","Orbit (USA).gba"),
        IndexedGame("e","psx","Disc.cue")
    ))
    @Test fun search() {
        fun find(s:String) = index.results(s,null,CollectionTab.ALL,emptySet(),emptyList())
        assertEquals(listOf(0),find("ACAO"))
        assertEquals(listOf(2,3),find("usa ORBIT"))
        assertEquals(listOf(3),find("advance orbit"))
        assertEquals(listOf(1),find("Orbit Japan"))
        assertEquals(listOf(4),find("playstation"))
        assertEquals(emptyList<Int>(),find("nothing like this"))
    }
    @Test fun filteredCollections() {
        val stars=setOf("b","d")
        val recent=listOf("gone","d","c","d")
        assertEquals(listOf(1),index.results("orbit","gb",CollectionTab.FAVORITES,stars,recent))
        assertEquals(listOf(3,2),index.results("",null,CollectionTab.RECENT,stars,recent))
        assertEquals(listOf(2),index.results("usa","gb",CollectionTab.RECENT,stars,recent))
    }
    @Test fun systemsWrap() {
        assertEquals(4,index.systemStep(1,-1))
        assertEquals(3,index.systemStep(2,1))
        assertEquals(0,index.systemStep(4,1))
        assertEquals(0..2,index.range(2))
        assertEquals(4..4,index.range(4))
        assertEquals(0,GameIndex(emptyList()).systemStep(0,-1))
        assertTrue(GameIndex(emptyList()).range(0).isEmpty())
    }
    @Test fun launchHistory() {
        val recent=(1..50).fold(emptyList<String>()) { ids,i -> rememberLaunch(ids,"$i") }
        assertEquals(30,recent.size)
        assertEquals("50",recent.first())
        assertEquals("21",recent.last())
        val repeated=rememberLaunch(recent,"31")
        assertEquals(listOf("31","50","49"),repeated.take(3))
        assertEquals(30,repeated.distinct().size)
    }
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
