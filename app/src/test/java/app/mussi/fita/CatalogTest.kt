package app.mussi.fita

import org.junit.Test
import org.junit.Assert.*

class CatalogTest {
    @Test fun switchMetadataAndNames() {
        assertEquals("Game Name",switchTitle("Game_Name [0100000000000000] [v1].nup"))
        for(folder in listOf("NS","PeanutsNative","Nintendo-Switch")) assertEquals("switch",systemFolder(folder))
        val file=java.io.File.createTempFile("fita-art",".nup")
        try {
            val data=java.nio.ByteBuffer.allocate(300).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            data.putInt(0,0x0150554e).putLong(8,128L).putLong(16,112L)
            data.putInt(128,0x01434f54).putInt(132,1)
            data.putLong(208,240L).putInt(216,28)
            data.position(240)
            data.putInt(5).putInt(4).put("Test".toByteArray())
            data.putInt(3).putInt(8).put(byteArrayOf(-119,80,78,71,13,10,26,10))
            file.writeBytes(data.array())
            val art=file.inputStream().use { readNativeArt(it.channel) }
            assertEquals("Test",art?.title)
            assertEquals(8,art?.icon?.size)
            data.putLong(208,Long.MAX_VALUE)
            file.writeBytes(data.array())
            assertNull(file.inputStream().use { readNativeArt(it.channel) })
        } finally { file.delete() }
    }
    @Test fun appSourcesAndArchitecture() {
        assertNull(AppSources.listUrl("http://example.org/list.json"))
        assertEquals("https://raw.githubusercontent.com/owner/repo/main/list.json",
            AppSources.listUrl("https://github.com/owner/repo/blob/main/list.json"))
        val files=listOf("app-x86_64.apk" to "desktop","app-arm64-v8a.apk" to "handheld","sources.zip" to "skip")
        assertEquals("handheld",AppSources.pickApk(files,"",false,0,listOf("arm64-v8a")))
        assertTrue(AppSources.newer("1.10.0","1.9.1"))
    }
    @Test fun boxTurnKeepsTheSpineVisibleAndBackReadable() {
        for(degrees in 0..180) {
            val box=BoxProjection(110f,160f,36f,degrees.toFloat(),10f)
            assertTrue(box.halfWidth>15f)
            assertTrue(box.lid!!.all { it.isFinite() })
            if(degrees==90) {
                assertNull(box.face)
                assertNotNull(box.edge)
            }
            if(degrees>100) {
                assertTrue(box.back)
                val face=box.face!!
                assertTrue(face[0]<face[2])
            }
        }
    }
    @Test fun providerMatches() {
        assertEquals(systems.keys,screenIds.keys)
        assertEquals(systems.keys,aliases.keys)
        assertEquals(225,screenIds["switch"])
        assertTrue(platformMatch("switch","Nintendo Switch"))
        assertFalse(platformMatch("gb","Nintendo Game Boy Advance"))
        assertEquals("Adventure",searchTitle("Adventure (USA) [v0].nup"))
        assertEquals(matchKey("Zelda, The"),matchKey("The Zelda"))
        assertNotEquals(matchKey("Adventure"),matchKey("Adventure 2"))
    }
    @Test fun peanutsAndMediaMatching() {
        assertTrue(accepts(systemFolder("Peanuts Native"),"Game.NUP"))
        assertTrue(isNativeSwitch("switch","Game.NUP"))
        assertFalse(isNativeSwitch("switch","Game.xci"))
        assertFalse(switchSubfolder("0100000000000000-work"))
        assertTrue(switchSubfolder("0100000000000000"))
        assertEquals(listOf("Adventure (USA)"),artNames("Adventure (USA).a26"))
        assertTrue("Adventure (USA)" in artNames("Adventure.a26"))
        assertEquals("A _ B",artNames("A & B.zip").first())
        assertEquals(systems.keys-"switch",artRepos.keys)
    }
    @Test fun dedicatedSystemArtAndGameGearFit() {
        assertEquals("psx",consolePhotos["psx"])
        assertEquals("gg",consolePhotos["gamegear"])
        assertFalse(wideCartridge("gamegear"))
        val k=fittedScale(135f,175f,housing("gamegear"),wideCartridge("gamegear"))
        assertTrue(94*k>135*.8 && 106*k<175)
    }
    @Test fun nintendoFoldersAndMedia() {
        for(name in listOf("GC","GameCube","Nintendo GameCube","ngc")) {
            assertTrue(accepts(systemFolder(name),"Game.RVZ"))
            assertFalse(accepts(systemFolder(name),"Game.xci"))
            assertEquals(Housing.JEWEL_CASE,housing(systemFolder(name)))
        }
        for(name in listOf("SWITCH","Nintendo Switch","nsw")) {
            assertTrue(accepts(systemFolder(name),"Game.XCI"))
            assertTrue(accepts(systemFolder(name),"Game.nsp"))
            assertEquals(Housing.CARD_CASE,housing(systemFolder(name)))
        }
    }
    @Test fun opticalMediaFillsTheTrayWithoutClipping() {
        for(y in listOf(135f,164f,179f)) {
            val k=fittedScale(y*1.15f,y,Housing.JEWEL_CASE)
            assertTrue(k*96/y in .88f.. .92f)
            assertTrue(k*99<y-7)
            val width=y*.58f
            val u=fittedScale(width,y,Housing.UMD_CASE)
            assertTrue(u*96/width in .83f.. .92f)
            assertTrue(u*99<width-7)
        }
    }
    @Test fun newPlatformsHaveCoresAndRecognizeOnlyTheirExtensions() {
        for((id,ext) in mapOf("genesis" to "gen","megadrive" to "md","mastersystem" to "sms",
            "gamegear" to "gg","atari2600" to "a26","pcengine" to "pce")) {
            assertTrue(accepts(id,"Orbit.$ext"))
            assertFalse(accepts(id,"Orbit.pdf"))
            assertEquals(systems.getValue(id).core,cores(id).first())
        }
        assertTrue("sameboy" in cores("gb"))
        assertTrue(cores("3ds").isEmpty())
    }
    @Test fun metadataUsesEsDeDatesAndRatings() {
        assertEquals("Studio  ·  Puzzle  ·  1996  ·  85%",facts(mapOf("developer" to "Studio",
            "genre" to "Puzzle","releasedate" to "19960901T000000","rating" to "0.85")))
        assertEquals("",facts(mapOf("rating" to "NaN","releasedate" to "unknown")))
    }
    @Test fun librarySizesAndLetters() {
        assertTrue(columns(1066f,0)>columns(1066f,1))
        assertTrue(columns(1066f,1)>columns(1066f,2))
        assertEquals('#',letter("1942"))
        assertEquals('P',letter(" puzzle"))
        assertTrue(isUpgrade("0.7.1","v0.8.0"))
    }
    @Test fun estimatedTime() {
        assertEquals("<1 min",timing(14000))
        assertEquals("0 min",timing(0))
        assertEquals("1h 2m",timing(3720000))
    }
    @Test fun bedroomLightRampsAcrossDawnAndDusk() {
        assertEquals(0f,daylight(0f),0f)
        assertEquals(1f,daylight(12f),0f)
        assertEquals(.5f,daylight(19f),.001f)
        assertTrue(daylight(7f)>daylight(6f))
        assertEquals(daylight(24f),daylight(0f),0f)
    }
    @Test fun curtainsLeaveTelevisionAndShelfFixed() {
        for(t in 0..60) {
            assertEquals(0f,curtainOffset(480f,180f,t.toFloat()),0f)
            assertEquals(0f,curtainOffset(240f,300f,t.toFloat()),0f)
        }
        assertTrue(curtainOffset(240f,210f,0f)!=curtainOffset(240f,210f,1f))
    }
    @Test fun previewOnlyOnActiveMediaScreenshotPage() {
        assertTrue(companionClip(true,0,1))
        assertFalse(companionClip(false,0,1))
        assertFalse(companionClip(true,0,2))
        assertFalse(companionClip(true,1,1))
        assertEquals("A short story",synopsis(" A   short\n story "))
        assertEquals(1500,synopsis("z".repeat(2000)).length)
        assertTrue(isUpgrade("0.6.0","v0.7.0"))
    }
    @Test fun contactShadowFadesAsCartridgeClearsTheInsert() {
        assertEquals(1f,contactStrength(0f),0f)
        assertEquals(.25f,contactStrength(.175f),.001f)
        assertEquals(0f,contactStrength(.35f),0f)
        assertEquals(0f,contactStrength(1f),0f)
    }
    @Test fun landscapeInsertUsesTheFullWidthWithoutClipping() {
        for(system in listOf("n64","snes","gba")) {
            assertTrue(wideCartridge(system))
            val x=212.5f
            for(ratio in listOf(1.25f,1.38f,1.65f)) {
                val y=x/ratio
                val scale=fittedScale(x,y,housing(system),wideCartridge(system))
                assertTrue(scale>1.4f*fittedScale(x,y,housing(system)))
                assertTrue(scale*105<x-12 && scale*73<y-18)
            }
        }
        assertFalse(wideCartridge("gb"))
    }
    @Test fun largerCartridgeFitsWithinFoldedEdges() {
        for(x in listOf(95f,140f,179f,212f)) {
            val y=179f
            val scale=fittedScale(x,y,Housing.FOLDING_BOX)
            val previous=minOf((x-12)/108,(y-14)/126)*.86f
            assertTrue(scale>previous*1.17f)
            assertTrue(105*scale<x-12)
            assertTrue(116*scale<y-18)
        }
    }
    @Test fun caseSettlesBeforeOpeningAndStaysCentered() {
        for(paper in listOf(true,false)) {
            assertEquals(0f,casePose(.2f,paper).opening,0f)
            assertEquals(1f,casePose(.4f,paper).lift,0f)
            assertEquals(CasePose(1f,1f,1f),casePose(1f,paper))
            var previous=casePose(0f,paper)
            for(i in 1..100) {
                val pose=casePose(i/100f,paper)
                assertTrue(pose.shift-previous.shift in 0f..0.03f)
                assertTrue(pose.opening-previous.opening in 0f..0.021f)
                if(paper) assertTrue(pose.shift<=pose.opening)
                previous=pose
            }
        }
    }
    @Test fun hingedLidTurnsEdgeOnAndLandsFlat() {
        assertEquals(1f,hingeProjection(0f).first,.001f)
        assertEquals(0f,hingeProjection(.5f).first,.001f)
        assertTrue(hingeProjection(.5f).second in 1f..1.14f)
        assertEquals(-1f,hingeProjection(1f).first,.001f)
        assertEquals(1f,hingeProjection(1f).second,.001f)
    }
    @Test fun packagingBySystem() {
        for(id in listOf("gb","gbc","gba")) assertEquals(Housing.FOLDING_BOX,housing(id))
        for(id in listOf("nds","3ds")) assertEquals(Housing.CARD_CASE,housing(id))
        assertEquals(Housing.JEWEL_CASE,housing("psx"))
        assertEquals(Housing.UMD_CASE,housing("psp"))
    }
    @Test fun mediaLeavesTrayAndCenters() {
        for(kind in Housing.values()) {
            val start=mediaLift(0f,kind)
            assertEquals(0f,start.x,.001f)
            assertEquals(0f,start.y,.001f)
            assertEquals(1f,start.zoom,.001f)
            assertTrue(mediaLift(.35f,kind).y < 0f)
            val end=mediaLift(1f,kind)
            assertEquals(-1f,end.x,.001f)
            assertEquals(1.1f,end.zoom*kind.scale,.001f)
            assertEquals(end,mediaLift(2f,kind))
        }
    }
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
