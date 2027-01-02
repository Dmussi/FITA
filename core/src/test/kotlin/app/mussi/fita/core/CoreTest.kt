package app.mussi.fita.core

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class CoreTest {
    private fun shelf(vararg ids: String, index: Int = 0): Shelf {
        val systems = ids.map { Systems[it]!! }
        val boxes = systems.map { Models.box(it) }
        return Shelf({ boxes[it] }, { Models.media(systems[it]) }).apply { show(ids.size, index) }
    }
    private fun Shelf.run(seconds: Float) = repeat((seconds * 60).roundToInt()) { step(1 / 60f) }

    @Test fun foldersFindTheirSystem() {
        assertEquals("gba", Systems.ofFolder("GBA")!!.id)
        assertEquals("gba", Systems.ofFolder("Game Boy Advance")!!.id)
        assertEquals("megadrive", Systems.ofFolder("genesis")!!.id)
        assertEquals("gc", Systems.ofFolder("ngc")!!.id)
        assertNull(Systems.ofFolder("saves"))
        val claimed = Systems.all.flatMap { it.folders }
        assertEquals("two systems claim one folder", claimed.size, claimed.toSet().size)
    }

    @Test fun aGameInTwoFoldersIsThereOnce() {
        val gba = Systems["gba"]!!; val psx = Systems["psx"]!!
        val home = "primary:Roms"; val card = "1A2B-3C4D:Games"
        // The same place in its system's folder, whatever that folder is called.
        assertEquals(Folders.spot(gba, home, "$home/gba/Orbit.gba"), Folders.spot(gba, card, "$card/Game Boy Advance/orbit.GBA"))
        assertEquals(Folders.spot(gba, home, "$home/gba/Orbit.gba"), Folders.spot(gba, "$home/gba", "$home/gba/Orbit.gba"))
        assertEquals(Folders.spot(gba, "1A2B-3C4D:", "1A2B-3C4D:gba/Orbit.gba"), Folders.spot(gba, "1A2B-3C4D:gba", "1A2B-3C4D:gba/Orbit.gba"))
        assertNotEquals(Folders.spot(psx, home, "$home/psx/One/disc.cue"), Folders.spot(psx, card, "$card/psx/Two/disc.cue"))
        // The first folder's copy stays, and one folder keeps all it has.
        assertEquals(listOf("a1", "a2", "b1"), Folders.once(listOf(listOf("a1", "a2"), listOf("a3", "b1")), { it.take(1) }))
        assertNull(Folders.own(home)); assertEquals("gba", Folders.own("$home/gba")!!.id); assertEquals("gba", Folders.own("primary:gba")!!.id)
    }

    @Test fun aGameThatIsAwayOpensButDoesNotGoIn() {
        val s = shelf("gba", "snes", index = 1); var here = false; var said = 0; var played = 0
        s.mayPlay = { here || it != 1 }; s.onBarred = { said++ }; s.onInserted = { played++ }
        assertTrue(s.press()); s.run(2f); assertEquals(Shelf.Stage.OPEN, s.stage); assertEquals(1f, s.opened, .001f); assertEquals(0, said)
        assertFalse(s.press()); s.run(12f); assertEquals(Shelf.Stage.OPEN, s.stage); assertEquals(1, said)
        // Its back can be read, and A there says the same.
        assertTrue(s.flip()); s.run(1f); assertFalse(s.press()); s.run(12f); assertTrue(s.flipped); assertEquals(2, said); assertEquals(0, played)
        // The card is back while the box is open.
        here = true; assertTrue(s.press()); s.run(12f); assertEquals(1, played)
        s.returned(); here = false; s.press(); s.run(.1f); assertFalse("a quick second press", s.press()); s.back(); s.run(3f); assertEquals(Shelf.Stage.BROWSING, s.stage)
    }

    @Test fun hiddenAndForeignFilesStayOff() {
        val gba = Systems["gba"]!!
        assertTrue(Systems.accepts(gba, "Orbit.GBA"))
        assertFalse(Systems.accepts(gba, "._Orbit.gba"))
        assertFalse(Systems.accepts(gba, "Orbit.sav"))
    }

    @Test fun titlesReadLikeTitles() {
        assertEquals("The Tale of Orbit: Moon", Titles.of("Tale of Orbit, The - Moon (USA) (Rev 1).gba"))
        assertEquals("Orbit", Titles.of("Orbit [!].sfc"))
        assertEquals("Dr. Orbit", Titles.of("Dr. Orbit.nes"))
        assertEquals('T', Titles.letter("The Tale"))
        assertEquals('E', Titles.letter("Épico"))
        assertEquals('#', Titles.letter("1942"))
    }

    @Test fun everyModelIsWholeAndFitsItsBox() {
        for (sys in Systems.all) {
            val box = Models.box(sys)
            val media = Models.media(sys)
            assertTrue("${sys.id}: its media is wider than its box", media.width < box.width && media.height < box.height)
            assertTrue("${sys.id}: its media is thicker than its box", media.depth < box.depth)
            assertTrue(media.parts.any { it.picture == Picture.LABEL })
            assertTrue(box.parts.any { it.picture == Picture.FRONT } && box.parts.any { it.picture == Picture.SPINE })
            for (part in box.parts + media.parts) {
                val n = part.mesh.corners.size / 8
                assertTrue(n in 3..32767 && part.mesh.order.size % 3 == 0)
                assertTrue(part.mesh.order.all { it in 0 until n })
                assertTrue("${sys.id}: a broken corner", part.mesh.corners.all { it.isFinite() })
                for (i in 0 until n) {
                    val (x, y, z) = List(3) { part.mesh.corners[i * 8 + 3 + it] }
                    assertEquals("${sys.id}: a normal of the wrong length", 1f, sqrt(x * x + y * y + z * z), .02f)
                }
            }
        }
    }

    @Test fun nothingSticksOutOfACase() {
        // The Master System's cartridge holder once did at the sides, and a disc's at the top.
        for (sys in Systems.all) for (shape in listOf(null, .55f, .7f, .8f, 1f, 1.13f, 1.4f, 1.7f)) {
            val box = Models.box(sys, shape); if (box.kind == Box.CARTON) continue
            for (part in box.parts) part.mesh.corners.let { c -> for (i in c.indices step 8) assertTrue("${sys.id} $shape ${part.surface} ${part.picture}", kotlin.math.abs(c[i]) < box.width / 2 + .003f && kotlin.math.abs(c[i + 1]) < box.height / 2 + .003f) }
            val m = Models.media(sys); val k = Models.snug(box.width, box.height, m)
            assertTrue("${sys.id} $shape", m.width * k < box.width - .07f && m.height * k < box.height - .07f)
        }
    }

    @Test fun everyCartridgeHasAWholeFace() {
        // The Game Boy's cut corner once left its front undrawn.
        fun face(p: Part): Float {
            val c = p.mesh.corners
            var sum = 0f
            for (t in p.mesh.order.indices step 3) {
                val (a, b, d) = List(3) { p.mesh.order[t + it].toInt() * 8 }
                if (c[a + 5] > .99f) sum += ((c[b] - c[a]) * (c[d + 1] - c[a + 1]) - (c[b + 1] - c[a + 1]) * (c[d] - c[a])) / 2
            }
            return sum
        }
        for (sys in Systems.all) {
            val m = Models.media(sys)
            val whole = m.width * m.height
            assertTrue("${sys.id}: its front is missing", face(m.parts[0]) > whole * .68f)
            assertTrue("${sys.id}: its label is missing", face(m.parts.first { it.picture == Picture.LABEL }) > whole * .12f)
            for (p in m.parts) assertTrue("${sys.id}: a part drawn twice over", face(p) <= whole * 1.001f)
        }
    }

    @Test fun theLabelIsFoundOnACartridgeScan() {
        val w = 120; val h = 130
        val px = IntArray(w * h) { i ->
            val x = i % w; val y = i / w
            if (x in 20..99 && y in 45..109) (0xFF shl 24) or ((x * 3) shl 16) or (y shl 8) or 220 else 0xFF9A9CA0.toInt()
        }
        val box = LabelBox.find(px, w, h)!!
        assertTrue(abs(box[0] - 20) <= 2 && abs(box[1] - 45) <= 2 && abs(box[2] - 100) <= 2 && abs(box[3] - 110) <= 2)
        // A label on its own is left as it is.
        assertNull(LabelBox.find(IntArray(w * h) { (0xFF shl 24) or (it * 2654435 and 0xFFFFFF) }, w, h))
    }

    @Test fun aWholeCartridgeIsToldFromItsLabel() {
        val nes = Skins["nes"]!!; val h = 400; val w = (h * nes.aspect).toInt()
        // As ScreenScraper shows one: clear round it, steps at its foot, a busy label up to its top edge.
        val px = IntArray((w + 40) * (h + 40)) { i ->
            val x = i % (w + 40) - 20; val y = i / (w + 40) - 20
            if (x !in 0 until w || y !in 0 until h || y > h * .83f && (x < w * .06f || x > w * .94f)) 0
            else if (x > w * .41f && x < w * .86f && y < h * .67f) (0xFF shl 24) or (i * 2654435 and 0xFFFFFF) else 0xFF9A9CA0.toInt()
        }
        val at = CartFace.whole(px, w + 40, h + 40, nes.aspect)!!
        assertEquals(listOf(20, 20, 20 + w, 20 + h), at.toList())
        val s = CartFace.sticker(nes)
        assertTrue(s[0] in .38f.. .43f && s[1] < .01f && s[2] in .84f.. .89f && s[3] in .65f.. .71f)
        // A label alone, a cartridge of another mould and a picture of nothing are not.
        assertNull(CartFace.whole(IntArray(240 * 400) { (0xFF shl 24) or (it * 2654435 and 0xFFFFFF) }, 240, 400, nes.aspect))
        assertNull(CartFace.whole(px, w + 40, h + 40, 1.4f)); assertNull(CartFace.whole(IntArray(100 * 100), 100, 100, 1f))
        for (sys in Systems.all) Skins[sys.id]?.takeIf { it.label.isNotEmpty() }?.let { k -> CartFace.sticker(k).let { assertTrue(sys.id, it.all { v -> v in -.001f..1.001f } && it[2] > it[0] && it[3] > it[1]) } }
    }

    @Test fun screenScraperPicturesAreChosenByRegion() {
        assertTrue(Systems.all.all { it.id in ScreenScraper.systems })
        assertEquals("jp", ScreenScraper.regions("Rockman (Japan).nes").first()); assertEquals(listOf("us", "eu"), ScreenScraper.regions("Lolo (USA, Europe).nes").take(2))
        fun m(t: String, r: String) = ScreenScraper.Media(t, r, "https://x/$t/$r")
        val all = listOf(m("box-2D", "eu"), m("box-2D", "us"), m("box-2D", "jp"), m("support-texture", "us"), m("support-2D", "jp"), m("ss", ""))
        assertEquals("jp", ScreenScraper.pick(all, "covers", ScreenScraper.regions("A (Japan).nes"))!!.region); assertEquals("us", ScreenScraper.pick(all, "covers", ScreenScraper.regions("A.nes"))!!.region)
        // The whole cartridge from elsewhere is better than the label alone.
        assertEquals("support-2D", ScreenScraper.pick(all, "physicalmedia", listOf("us"))!!.type)
        assertNotNull(ScreenScraper.pick(all, "screenshots", listOf("us"))); assertNull(ScreenScraper.pick(all, "titlescreens", listOf("us")));
        assertEquals(CartFace.TELEVISION, CartFace.onTelevision(256f / 224f), 0f); assertEquals(16f / 9, CartFace.onTelevision(16f / 9), 0f)
        assertNull(ScreenScraper.pick(all, "spines", listOf("us")))
        assertEquals("1990  ·  HAL Laboratory  ·  Puzzle  ·  1 player", ScreenScraper.facts("1990-03-01", "HAL Laboratory", "Puzzle", "1"))
        assertNull(ScreenScraper.refusal(404, "Erreur : Rom non trouvée !")); assertTrue("password" in ScreenScraper.refusal(403, "Erreur de login : Vérifier vos identifiants !")!!)
        assertTrue("tomorrow" in ScreenScraper.refusal(430, "")!!)
    }

    @Test fun hollowShapesFillExactly() {
        // An L: two triangles too many would cover its missing corner.
        val l = listOf(P(0f, 0f), P(2f, 0f), P(2f, 1f), P(1f, 1f), P(1f, 2f), P(0f, 2f))
        val area = Shaper.triangles(l).sumOf { (a, b, c) ->
            val (p, q, r) = listOf(l[a], l[b], l[c])
            abs((q.x - p.x) * (r.y - p.y) - (q.y - p.y) * (r.x - p.x)) / 2.0
        }
        assertEquals(3.0, area, 1e-4)
    }

    @Test fun aScanSetsTheBoxShape() {
        val snes = Systems["snes"]!!
        val wide = Models.box(snes, 1.4f)
        val tall = Models.box(snes, .7f)
        assertTrue(wide.width > wide.height && tall.height > tall.width)
        assertEquals("a nonsense scan is ignored", Models.box(snes).width, Models.box(snes, 9f).width, 0f)
    }

    @Test fun theSpringSettlesAtAnyFrameRate() {
        for (fps in listOf(30, 60, 120)) {
            val s = Spring(0f, 13f).apply { target = 5f }
            repeat(fps * 2) { s.step(1f / fps); assertTrue("overshoot at $fps", s.value <= 5.001f) }
            assertEquals(5f, s.value, .001f)
        }
    }

    @Test fun theShelfStopsAtItsEnds() {
        val s = shelf("gba", "snes")
        assertFalse(s.move(-1)); assertTrue(s.move(1)); assertFalse(s.move(1))
        assertEquals(1, s.index)
    }

    @Test fun aOpensThenPlaysOnce() {
        val s = shelf("gba", "psx", "switch", index = 2)
        val played = ArrayList<Int>()
        s.onInserted = { played += it }
        s.press(); s.run(2f)
        assertEquals(Shelf.Stage.OPEN, s.stage)
        assertFalse("the shelf holds still while a box is open", s.move(-1))
        s.press(); s.run(2f)
        assertEquals(listOf(2), played)
        assertEquals(Shelf.Stage.INSIDE, s.stage)
        s.returned(); s.run(.1f)
        assertEquals(Shelf.Stage.BROWSING, s.stage)
    }

    @Test fun twoQuickPressesPlayToo() {
        val s = shelf("snes")
        var played = 0
        s.onInserted = { played++ }
        s.press(); s.run(.1f); s.press(); s.run(3f)
        assertEquals(1, played)
    }

    @Test fun bPutsTheGameBack() {
        val s = shelf("gba")
        s.onInserted = { fail("started a game after B") }
        assertFalse(s.back())
        s.press(); s.run(2f); s.press(); s.run(.4f)
        assertTrue(s.back()); s.run(3f)
        assertEquals(Shelf.Stage.BROWSING, s.stage)
    }

    @Test fun theOpenGameStaysOnScreen() {
        for (sys in Systems.all) for (aspect in listOf(1f, 4 / 3f, 1.5f, 16 / 9f, 20 / 9f)) {
            val s = shelf(sys.id)
            s.press(); s.run(2f)
            val f = s.frame(aspect)
            val see = f.project * f.view
            for (d in f.draws.filter { it.part.picture == Picture.LABEL }) {
                val c = d.part.mesh.corners
                for (i in 0 until c.size / 8) {
                    val w = d.at.point(c[i * 8], c[i * 8 + 1], c[i * 8 + 2])
                    val p = see.point(w[0], w[1], w[2])
                    assertTrue("${sys.id} at $aspect: label off screen (${p[0] / p[3]}, ${p[1] / p[3]})",
                        abs(p[0] / p[3]) < 1.02f && abs(p[1] / p[3]) < 1.0f)
                }
            }
        }
    }

    @Test fun theSameTitleInOtherWords() {
        fun same(a: String, b: String) = ScreenScraper.same(listOf("Other", a), b)
        assertTrue(same("Legend Of Zelda - Ocarina Of Time The", "The Legend of Zelda: Ocarina of Time")); assertTrue(same("Crisis Core - Final Fantasy 7", "Crisis Core - Final Fantasy VII")); assertTrue(same("Pitfall!", "Pitfall"))
        assertFalse(same("Patapon 2", "Patapon")); assertFalse(same("Tekken 6", "Tekken - Dark Resurrection")); assertFalse(same("Adventure", "Lilly Adventure")); assertFalse(ScreenScraper.same(listOf("Ratchet"), ""))
    }

    @Test fun anOpenBoxTurnsRound() {
        val sys = Systems["psx"]!!; val box = Models.box(sys)
        val shelf = Shelf({ box }, { Models.media(sys) }); fun run(s: Float) = repeat((s * 60).toInt()) { shelf.step(1 / 60f) }
        shelf.show(3, 0); assertFalse(shelf.flip()); shelf.press(); run(1.5f)
        // The back is towards you: its normal comes out of the screen.
        fun back() = shelf.frame(1.78f).draws.first { it.game == 0 && it.part.picture == Picture.BACK }.let { d -> d.at.m[10] * d.part.mesh.corners[5] }
        assertTrue(back() < 0); assertTrue(shelf.flip()); run(1.5f); assertTrue(back() > 0); assertTrue(shelf.flipped)
        // Play from there: it turns back first, then the game goes in.
        var played = -1; shelf.onInserted = { played = it }; shelf.press(); assertEquals(Shelf.Stage.OPEN, shelf.stage); run(5f); assertEquals(0, played); assertFalse(shelf.flipped)
        shelf.returned(); shelf.press(); run(1.5f); shelf.flip(); run(1f); shelf.back(); run(2f); assertEquals(Shelf.Stage.BROWSING, shelf.stage); assertFalse(shelf.flipped)
    }

    @Test fun aHackIsFoundByName() {
        assertEquals("Banjo-Kazooie", ScreenScraper.asked("Banjo-Kazooie+NS v2.0")); assertEquals("Super Mario Land DX", ScreenScraper.asked("Super Mario Land DX")); assertEquals("Vice City", ScreenScraper.asked("Vice City"))
        val saga = "Mario & Luigi: Superstar Saga + Bowser's Minions"; assertEquals(saga, ScreenScraper.asked(saga)); assertTrue(ScreenScraper.same(listOf("Mario & Luigi : Superstar Saga + Bowser's Minions"), saga))
        assertEquals(listOf("banjo kazooie", "kazooie", "banjo"), ScreenScraper.tries("banjo kazooie ")); assertEquals(listOf("Banjo"), ScreenScraper.tries("Banjo"))
        assertEquals(2, ScreenScraper.fits(listOf("Banjo-Kazooie"), "banjo kazooie")); assertEquals(1, ScreenScraper.fits(listOf("Banjo-Tooie"), "banjo kazooie")); assertEquals(1, ScreenScraper.fits(listOf("Pokémon Red"), "pokemon"))
        assertEquals(2, ScreenScraper.full("Banjo-Kazooie")); assertEquals(0, ScreenScraper.fits(listOf("Tetris"), "banjo"))
    }

    @Test fun consolesAndGamesNeverStandTogether() {
        val swap = Swap(); var frames = 0
        fun run(n: Int, ready: Boolean = true) = repeat(n) { swap.step(1 / 60f, ready); frames++; assertTrue(swap.consoles == 0f || swap.games == 0f) }
        swap.toGames = true; run(30, ready = false); assertEquals(0f, swap.games); assertEquals(0f, swap.consoles)
        run(30); assertTrue(swap.resting); assertEquals(1f, swap.games)
        // In and out again, before either has arrived.
        swap.toGames = false; run(5); swap.toGames = true; run(4); swap.toGames = false; run(12); swap.toGames = true; run(3); swap.toGames = false
        run(30); assertTrue(swap.resting); assertEquals(1f, swap.consoles)
    }

    @Test fun aGameGoesIntoItsConsole() {
        val nes = Systems["nes"]!!
        val folder = listOf("src/main/assets", "../app/src/main/assets", "app/src/main/assets").map { java.io.File(it, "decks") }.first { it.exists() }
        val decks = folder.listFiles()!!.map { Deck.read(it.nameWithoutExtension, it.readBytes()) }
        for (d in decks) {
            assertNotNull(d.id, Decks[d.id])
            val way = Decks[d.id]!!
            // Not every console has a door, or a light.
            for (m in listOfNotNull(Deck.Moves.BODY, Deck.Moves.POWER, Deck.Moves.SCREEN.takeIf { way.kind == Decks.Kind.HAND }, Deck.Moves.DOOR.takeIf { way.opens != 0f || way.flap != 0f }, Deck.Moves.LIGHT.takeIf { d.id !in setOf("atari2600", "pcengine", "switch", "lynx", "wonderswan") })) assertTrue("${d.id} $m", d.bits.any { it.moves == m })
            val media = Models.media(Systems[d.id]!!)
            for (t in listOf(0f, .5f, .8f, 1f, 1.2f, 2f)) assertTrue(Decks.scene(d, media, 0, floatArrayOf(0f, 1f, 2f, .7f, 0f, 0f, 0f), t).draws.all { w -> w.at.m.all { it.isFinite() } })
        }
        // Every console FITA knows is a real one.
        assertEquals(Systems.all.map { it.id }.toSet(), decks.map { it.id }.toSet())
        val deck = decks.first { it.id == "nes" }
        val heard = ArrayList<Shelf.Cue>(); var played = 0
        fun shelf() = Shelf({ Models.box(nes) }, { Models.media(nes) }, deckOf = { deck }).apply { show(2, 0); onCue = { heard += it }; onInserted = { played++ } }
        fun Shelf.run(seconds: Float) { var t = seconds; while (t > 0) { step(1 / 60f); frame(1.78f); t -= 1 / 60f } }
        shelf().apply { press(); run(1.5f); press(); run(Decks.ALL + .1f); assertEquals(Shelf.Stage.INSIDE, stage) }
        assertEquals(listOf(Shelf.Cue.DOOR, Shelf.Cue.SLOT, Shelf.Cue.SHUT, Shelf.Cue.POWER, Shelf.Cue.SCREEN), heard); assertEquals(1, played)
        // Pressing again skips the rest, once.
        shelf().apply { press(); run(1.5f); press(); assertFalse(press()); run(.6f); assertTrue(press()); assertEquals(Shelf.Stage.INSIDE, stage); assertFalse(press()) }
        assertEquals(2, played)
        // Taken back before the television, it goes home.
        shelf().apply { press(); run(1.5f); press(); run(.8f); assertTrue(back()); run(2.5f); assertEquals(Shelf.Stage.BROWSING, stage) }
        assertEquals(2, played)
    }

    @Test fun nothingPassesThroughTheShelf() {
        for (sys in Systems.all) for (aspect in listOf(4 / 3f, 16 / 9f)) {
            val s = shelf(sys.id)
            s.press()
            repeat(200) { step ->
                if (step == 100) s.press()
                s.step(1 / 60f)
                for (d in s.frame(aspect).draws) for (i in 0 until d.part.mesh.corners.size / 8) {
                    val c = d.part.mesh.corners
                    val w = d.at.point(c[i * 8], c[i * 8 + 1], c[i * 8 + 2])
                    assertFalse("${sys.id} at $aspect, frame $step: through the board at y ${w[1]}, z ${w[2]}", w[1] < -.02f && w[1] > -.17f && w[2] < Models.EDGE - .02f)
                }
            }
        }
    }

    @Test fun theLobbyPutsOneConsoleInFront() {
        val l = Lobby().apply { show(listOf(.7f, 1.4f, 1.1f), 0) }
        assertFalse(l.move(-1)); assertTrue(l.move(1))
        repeat(120) { l.step(1 / 60f) }
        val draws = l.draws(0f)
        assertEquals("the front one is drawn last", 1, draws.last().game)
        assertTrue("they sit on the shelf", draws.all { it.at.m[13] in -.2f..0f })
        assertTrue(l.draws(1f).isEmpty())
    }

    @Test fun boxesWaitOutsideUntilTheyComeIn() {
        val s = shelf("snes", "gba", "nes")
        val f = s.frame(16 / 9f, .9f)
        val see = f.project * f.view
        for (d in f.draws) { val w = d.at.m; val p = see.point(w[12], w[13], w[14]); assertTrue(p[0] / p[3] > 1f) }
        assertTrue(s.frame(16 / 9f, 1f).draws.isEmpty())
    }

    @Test fun aWideBoxLeavesRoomForItsNeighbour() {
        val s = shelf("snes", "snes", "snes", index = 1)
        val x = s.frame(16 / 9f).draws.groupBy { it.game }.mapValues { (_, ds) ->
            ds.flatMap { d -> val c = d.part.mesh.corners; (c.indices step 8).map { d.at.point(c[it], c[it + 1], c[it + 2])[0] } } }
        assertTrue("the next box touches the front one", x[2]!!.min() > x[1]!!.max() - .02f)
        assertTrue("the one before touches it", x[0]!!.max() < x[1]!!.min() + .02f)
    }

    @Test fun cartonsOpenAtTheirShortEnd() {
        assertTrue(Models.box(Systems["snes"]!!).side)
        assertTrue(Models.box(Systems["n64"]!!).side)
        for (id in listOf("gb", "gba", "nes", "atari2600", "gamegear")) assertFalse(id, Models.box(Systems[id]!!).side)
        // A tall release of a system with wide boxes opens at the top.
        assertFalse(Models.box(Systems["snes"]!!, .58f).side)
        // Shut, no folding part moves.
        val box = Models.box(Systems["snes"]!!)
        for (j in Joint.entries) assertArrayEquals(Mat4().m, box.fold(j, 0f, 0f).m, 1e-5f)
    }

    @Test fun aCartridgeNeverCutsThroughItsBox() {
        for (sys in Systems.all.filter { it.box == Box.CARTON }) {
            val s = shelf(sys.id)
            val box = Models.box(sys)
            s.press()
            repeat(62) { step ->
                s.step(1 / 60f)
                val f = s.frame(16 / 9f)
                val front = f.draws.firstOrNull { it.part.picture == Picture.FRONT && it.game == 0 }!!
                for (d in f.draws.filter { it.part.picture == Picture.LABEL }) {
                    // The cartridge's middle against the box's front, in the box's own space.
                    val m = front.at.m
                    val scale2 = m[8] * m[8] + m[9] * m[9] + m[10] * m[10]
                    val v = d.part.mesh.corners
                    for (i in 0 until v.size / 8) {
                        val w = d.at.point(v[i * 8], v[i * 8 + 1], v[i * 8 + 2])
                        val local = FloatArray(3) { a -> (0..2).sumOf { ((w[it] - m[12 + it]) * m[a * 4 + it]).toDouble() }.toFloat() / scale2 }
                        val inside = abs(local[0]) < box.width / 2 && abs(local[1]) < box.height / 2
                        if (inside && step < 56) assertTrue("${sys.id}, frame $step: through the front", local[2] < box.depth / 2)
                    }
                }
            }
        }
    }

    @Test fun anEmptyShelfDrawsNothing() {
        val s = shelf()
        assertFalse(s.press()); s.run(.1f)
        assertTrue(s.frame(1.5f).draws.isEmpty())
    }

    // ---- The capybara ----------------------------------------------------

    private fun Capy.run(seconds: Float) { var t = seconds; while (t > 0) { step(1 / 60f); t -= 1 / 60f } }

    @Test fun theCapybaraStaysOnTheShelfAndLeavesTheMiddleFree() {
        for (seed in 1..12) for (aspect in listOf(4 / 3f, 16 / 9f)) {
            val c = Capy(kotlin.random.Random(seed)); c.fit(aspect); c.run(4f)
            var still = 0
            repeat(60 * 120) {
                if (it % 600 == 0) c.stir()
                c.step(1 / 60f)
                assertTrue("off the shelf at ${c.x}", abs(c.x) < 1.32f * aspect)
                if (c.doing != Capy.Doing.RUNNING) { still++; assertTrue("in the way at ${c.x}", abs(c.x) > 1.2f) }
            }
            assertTrue(still > 5000)
        }
    }

    @Test fun theCapybaraRestsAndLetsTheScreenRest() {
        val c = Capy(kotlin.random.Random(3)); c.fit(16 / 9f)
        assertTrue(c.busy)
        c.run(45f)
        assertTrue(c.doing == Capy.Doing.PLAYING || c.doing == Capy.Doing.SLEEPING); assertFalse(c.busy)
        c.stir(); c.late = true; c.run(45f); assertEquals(Capy.Doing.SLEEPING, c.doing)
        c.stir(); assertEquals(Capy.Doing.STANDING, c.doing); assertTrue(c.busy)
        c.jump(); assertEquals(Capy.Doing.JUMPING, c.doing); c.run(1f); assertEquals(Capy.Doing.STANDING, c.doing)
    }

    @Test fun everyCapybaraCellIsInsideItsPicture() {
        assertEquals(Capy.ROWS * Capy.COLUMNS, Capy.cells.size)
        for ((i, p) in Capy.cells.withIndex()) p.mesh.corners.let { v -> for (k in v.indices step 8) {
            assertEquals(i % Capy.COLUMNS, (v[k + 6] * Capy.COLUMNS).toInt()); assertEquals(i / Capy.COLUMNS, (v[k + 7] * Capy.ROWS).toInt())
        } }
    }

    // ---- Guides ----------------------------------------------------------

    private val faq = """
CAPY QUEST WALKTHROUGH
======================

This guide was written for a
wide screen and wraps early.

=================================================
1. THE RIVER                              [RIV01]
=================================================

  Item        Price
  Melon       300

- First thing
- Second thing
""".trimIndent()

    @Test fun aTextGuideFlowsAndKeepsItsTables() {
        val p = Guides.plain(faq)
        assertEquals(listOf("CAPY QUEST WALKTHROUGH", "1. THE RIVER"), p.headings.map { it.title })
        assertTrue("<p>This guide was written for a wide screen and wraps early.</p>" in p.body)
        assertTrue("<pre>  Item        Price\n  Melon       300</pre>" in p.body)
        assertTrue("First thing<br>- Second thing" in p.body)
        assertTrue("&lt;b&gt;" in Guides.plain("<b>x</b>").body)
    }

    @Test fun aListInATextGuideStaysAList() {
        val prose = "Follow the river until you reach the old mill, then talk to the miller who\nlives there and he will give you the key to the cellar. Do not open it yet."
        val p = Guides.plain("$prose\n\nIntroduction\nCommanding Officers\nScoring System\n\n$prose\n\n$prose\n")
        assertTrue("Introduction<br>Commanding Officers<br>Scoring System" in p.body)
        assertTrue("the miller who lives there" in p.body)
    }

    @Test fun aWebGuideKeepsItsHeadingsAndRunsNothing() {
        val p = Guides.web("<h2 class=x>Start &amp; <b>go</b></h2><img src=x onerror=alert(1)><script>alert(2)</script><h3 id=own>Next</h3>")
        assertEquals(listOf("Start & go", "Next"), p.headings.map { it.title })
        val page = Guides.document(p)
        assertTrue(page.indexOf("Content-Security-Policy") < page.indexOf("<main>"))
        assertTrue(Guides.ALLOWED.startsWith("default-src 'none'")); assertFalse("script" in Guides.ALLOWED)
    }

    @Test fun guideAddressesAreTold() {
        val game = "https://gamefaqs.gamespot.com/gba/123456-capy-quest"
        assertEquals(GuideSites.Place.GAME, GuideSites.place(game)); assertEquals(GuideSites.Place.GAME, GuideSites.place("$game?x=1"))
        assertEquals(GuideSites.Place.LIST, GuideSites.place("$game/faqs")); assertEquals("$game/faqs", GuideSites.listOf("$game/"))
        assertEquals(GuideSites.Place.GUIDE, GuideSites.place("$game/faqs/9876/part-2"))
        assertEquals(GuideSites.Place.ELSEWHERE, GuideSites.place("$game/reviews")); assertEquals(GuideSites.Place.ELSEWHERE, GuideSites.place("https://evil.example/gamefaqs.gamespot.com/gba/1-x/faqs/1"))
        assertTrue(GuideSites.sameGuide("$game/faqs/9876", "$game/faqs/9876/part-2")); assertFalse(GuideSites.sameGuide("$game/faqs/9876", "$game/faqs/5"))
        assertFalse(GuideSites.sameGuide("$game/faqs/9876", "https://other.example/gba/123456-capy-quest/faqs/9876"))
        assertFalse(GuideSites.isWeb("javascript:alert(1)")); assertFalse(GuideSites.isWeb("file:///x")); assertFalse(GuideSites.isWeb("http://a.b/"))
    }

    // ---- Get Apps --------------------------------------------------------

    private fun app(filter: String = "", out: Boolean = false, pattern: String = "", groups: String = "") =
        StoreApp("a.b", "A", "", "https://x.y/z", "", emptyList(), "", apkFilter = filter, apkFilterOut = out, versionPattern = pattern, versionGroups = groups)

    @Test fun theRightDownloadIsPicked() {
        val files = listOf("App-x86_64.apk", "App-arm64-v8a.apk", "App-armeabi-v7a.apk", "App-universal.apk", "notes.txt").map { it to "https://x/$it" }
        assertEquals("https://x/App-arm64-v8a.apk", Apps.pick(files, app(), listOf("arm64-v8a", "armeabi-v7a")))
        assertEquals("https://x/App-universal.apk", Apps.pick(files.filter { "v7a" !in it.first && "arm64" !in it.first }, app(), listOf("arm64-v8a", "armeabi-v7a")))
        assertEquals("https://x/App-armeabi-v7a.apk", Apps.pick(files, app("arm64|universal|x86", out = true), listOf("arm64-v8a", "armeabi-v7a")))
        assertEquals(null, Apps.pick(files.take(1), app(), listOf("arm64-v8a")))
    }

    @Test fun versionsAreReadAndCompared() {
        assertEquals("2.1", Apps.version(app(pattern = "v(\\d+)\\.(\\d+)", groups = "\$1.\$2"), "Release v2.1b"))
        assertTrue(Apps.newer("v2.1", "2.0.3-abc")); assertFalse(Apps.newer("2.0.3", "2.0.3 (12)")); assertFalse(Apps.newer("nightly", "1.0")); assertTrue(Apps.newer("1.0.0-preview.60", "1.0.0-preview.59"))
        assertEquals("https://x.y/r/1.10.0/", Apps.sorted(listOf("https://x.y/r/1.9.9/", "https://x.y/r/1.10.0/", "https://x.y/r/1.2.0/"), false, false, false).last())
    }

    @Test fun aPagesLinksAreFound() {
        val page = "<a class=b href='../f/a.apk'>Get <b>it</b></a><a href=\"http://x.y/b.apk\">no</a><script>{\"u\":\"https:\\/\\/c.d\\/e.apk\"}</script>"
        assertEquals(listOf("https://x.y/f/a.apk" to "Get it"), Apps.links(page, "https://x.y/p/q", false))
        assertEquals("https://c.d/e.apk", Apps.links(page, "https://x.y/p/q", true).last().first)
    }

    // ---- Play time and search -----------------------------------------------

    @Test fun playTimeReadsWell() {
        assertEquals(listOf("", "1 min", "59 min", "1 h", "3 h 20 min", "12 h"), listOf(59L, 60, 3599, 3600, 12000, 43500).map(Played::time))
        assertEquals(listOf("today", "yesterday", "5 days ago", "3 weeks ago", "2 months ago"), listOf(100L, 99, 95, 79, 35).map { Played.ago(it, 100) })
    }

    @Test fun onlyTimeAwakeCounts() {
        assertEquals(600L, Played.session(1_000, 50_000, 601_000, 50_400))
        // The device was restarted: its clocks say nothing about the game.
        assertEquals(0L, Played.session(900_000, 50_000, 100_000, 9_000_000)); assertEquals(0L, Played.session(1_000, 50_000, 601_000, 9_000_000))
    }

    @Test fun searchPutsTheLikeliestFirst() {
        val all = listOf("Super Orbit", "The Orbit", "Pok\u00e9 Melon", "Orbit 2", "Exorbitant")
        assertEquals(listOf("Orbit 2", "The Orbit", "Super Orbit", "Exorbitant"), Played.find("ORBIT", all) { it })
        assertEquals(listOf("Pok\u00e9 Melon"), Played.find("poke", all) { it }); assertTrue(Played.find("  ", all) { it }.isEmpty())
    }

    // ---- The same game in other lists --------------------------------------

    @Test fun aGameIsFoundUnderItsOtherNames() {
        val set = listOf("Legend of Orbit, The: The Minish Moon", "Melon Emerald Version | Melon Ruby Version", "~Hack~ Melon Emerald Kaizo", "Orbit 2")
        fun at(t: String) = Names.pick(set, t) { it }
        assertEquals(set[0], at("The Legend of Orbit: The Minish Moon")); assertEquals(set[1], at("Melon Ruby Version")); assertEquals(set[3], at("Orbit 2")); assertEquals(null, at("Or"))
        assertEquals(Names.plain("Pok\u00e9mon & Friends"), Names.plain("Pokemon and Friends (USA)"))
    }

    @Test fun coversAreMatchedByNameThenRegion() {
        val c = Names.Covers(listOf("Orbit Wars (Europe).png", "Orbit Wars (USA).png", "Orbit Wars (USA) (Demo).png", "Orbit Wars (Japan).png", "Sun _ Moon - Saga (USA).png", "Legend of Orbit, The (USA) (Rev 1).png"))
        assertEquals("Orbit Wars (Europe).png", c.of("Orbit Wars (Europe) (En,Fr).gba")); assertEquals("Orbit Wars (USA).png", c.of("Orbit Wars.zip"))
        assertEquals("Sun _ Moon - Saga (USA).png", c.of("Sun & Moon - Saga (USA).gba")); assertEquals("Sun _ Moon - Saga (USA).png", c.of("Sun and Moon - Saga.gba"))
        assertEquals("Legend of Orbit, The (USA) (Rev 1).png", c.of("The Legend of Orbit.sfc")); assertEquals(null, c.of("Another Game.gba"))
    }

    @Test fun boxesAreFoundByAnyNameAndRegion() {
        val b = Names.Boxes(listOf("Orbit: Wars|Orbit Senki|\u30ab\u30fc\u30c9 2\tu:a.jpg e:b.jpg j:c.jpg\te:d.jpg\t", "Melon Red Version\tj:e.png\t\tj:f.png", "Other|Orbit Wars\tu:x.jpg\t\t", "broken"))
        assertEquals(mapOf("covers" to "a.jpg", "backcovers" to "d.jpg"), b.of("Orbit - Wars (USA) (Rev 1).gba")); assertEquals("b.jpg", b.of("Orbit - Wars (Europe).gba")["covers"])
        assertEquals("c.jpg", b.of("Orbit Senki (Japan).gba")["covers"]); assertEquals("a.jpg", b.of("Orbit Wars.zip")["covers"])
        assertEquals(mapOf("covers" to "e.png", "spines" to "f.png"), b.of("Melon Red.gb")); assertEquals(emptyMap<String, String>(), b.of("2.gb")); assertEquals(emptyMap<String, String>(), b.of("Another Game.gb"))
    }

    @Test fun azaharsCompressedGamesAreGames() { for (e in listOf("cci", "zcci", "zcxi", "z3dsx")) assertTrue(e, Systems.accepts(Systems["3ds"]!!, "Orbit.$e")) }

    @Test fun everyListKnowsOnlyFitasSystems() { for (id in Names.libretro.keys + Names.achievements.keys) assertTrue(id, Systems[id] != null) }

    // ---- Saves --------------------------------------------------------------

    @Test fun onlyTheGamesOwnSavesAreItsSaves() {
        val gba = setOf("gba", "agb"); val game = "Orbit Wars (USA).gba"
        for (n in listOf("Orbit Wars (USA).srm", "Orbit Wars (USA).state", "Orbit Wars (USA).state12", "Orbit Wars (USA).state.auto", "orbit wars (usa).sav", "Orbit Wars (USA)_1.mcd", "Orbit Wars (USA).sync-conflict-20261223-101500-ABCDEF2.srm")) assertTrue(n, SaveNames.ofGame(n, game, gba))
        for (n in listOf("Orbit Wars (USA).gba", "Orbit Wars (USA).zip", "Orbit Wars (USA).state.png", "Orbit Wars (USA) 2.srm", "Orbit Wars (USA) (Rev 1).srm", "Orbit Wars 2 (USA).srm", "Orbit Wars (USA)", "Orbit Wars (USA).cfg", "Other.srm")) assertFalse(n, SaveNames.ofGame(n, game, gba))
    }

    @Test fun syncthingsSecondCopyIsRecognised() {
        val c = SaveNames.conflict("Orbit (USA).sync-conflict-20261223-101500-ABCDEF2.srm")!!
        assertEquals("Orbit (USA).srm", c.original); assertEquals("ABCDEF2", c.device); assertEquals("20261223", c.day)
        assertEquals("Orbit.state.auto", SaveNames.conflict("Orbit.state.sync-conflict-20261223-101500-ABCDEF2.auto")!!.original)
        assertEquals(null, SaveNames.conflict("Orbit (USA).srm"))
    }

    @Test fun foldersAndCopiesAreCounted() {
        assertTrue(SaveNames.touches("/storage/emulated/0/RetroArch", "/storage/emulated/0/RetroArch/saves")); assertTrue(SaveNames.touches("/sdcard/RetroArch/saves/", "/storage/emulated/0/RetroArch"))
        assertFalse(SaveNames.touches("/storage/emulated/0/RetroArch2", "/storage/emulated/0/RetroArch")); assertFalse(SaveNames.touches("", "/storage/emulated/0/x"))
        assertEquals(listOf(2L, 1L), SaveNames.old(listOf(3, 1, 4, 2, 5), 3)); assertEquals("32 KB", SaveNames.size(32768))
    }

    @Test fun onlyTheSideThatChangedIsCarriedOver() {
        fun d(here: String?, there: String?, last: String?) = Exchange.decide(here, there, last)
        assertEquals(Exchange.Do.NOTHING, d("a", "a", null)); assertEquals(Exchange.Do.NOTHING, d(null, null, "a"))
        assertEquals(Exchange.Do.SEND, d("b", "a", "a")); assertEquals(Exchange.Do.SEND, d("a", null, null)); assertEquals(Exchange.Do.SEND, d("a", null, "a"))
        assertEquals(Exchange.Do.FETCH, d("a", "b", "a")); assertEquals(Exchange.Do.FETCH, d(null, "b", null)); assertEquals(Exchange.Do.FETCH, d(null, "a", "a"))
        // Both changed, or nobody knows: never guessed.
        assertEquals(Exchange.Do.ASK, d("b", "c", "a")); assertEquals(Exchange.Do.ASK, d("a", "b", null))
        for (n in listOf("Orbit.srm", "Orbit.sav", "Orbit.states.srm")) assertTrue(n, Exchange.travels(n))
        for (n in listOf("Orbit.state", "Orbit.state3", "Orbit.state.auto", "Orbit.sync-conflict-20261223-101500-ABCDEF2.srm")) assertFalse(n, Exchange.travels(n))
    }

    // ---- RomM ---------------------------------------------------------------

    @Test fun rommsConsolesAreFitas() {
        for ((r, f) in mapOf("gba" to "gba", "ngc" to "gc", "sms" to "mastersystem", "genesis" to "megadrive", "dc" to "dreamcast", "tg16" to "pcengine", "neo-geo-pocket" to "ngp", "neo-geo-pocket-color" to "ngp",
            "wonderswan-color" to "wonderswan", "sfam" to "snes", "famicom" to "nes", "atari2600" to "atari2600", "lynx" to "lynx", "psx" to "psx", "switch" to "switch", "new-nintendo-3ds" to "3ds")) assertEquals(r, f, RommNames.system(r)?.id)
        assertEquals("gb", RommNames.system("something-odd", "gb")?.id); assertEquals(null, RommNames.system("amiga", "amiga"))
    }

    @Test fun rommsSavesGetTheGamesOwnName() {
        fun n(name: String) = RommNames.save(name, "Orbit Wars (USA).gba", "My Orbit")
        assertEquals("My Orbit.srm", n("Orbit Wars (USA).srm")); assertEquals("My Orbit.srm", n("Orbit Wars (USA) [2026-12-23_10-15-00].srm")); assertEquals("My Orbit.srm", n("Orbit Wars (USA) [2026-12-23_10-15-00-123].srm"))
        assertEquals("My Orbit.srm", n("another name [2026-12-23 10-15-00].srm")); assertEquals("My Orbit.state.auto", n("Orbit Wars (USA).state.auto"))
    }

    @Test fun aGameNeverLeavesItsFolder() {
        assertEquals("passwd", RommNames.safe("../../etc/passwd")); assertEquals("x.gba", RommNames.safe("..\\x.gba")); assertEquals("_..", RommNames.safe("..").let { if (it == "_") "_.." else it })
        assertEquals("Orbit_ Wars.gba", RommNames.safe("Orbit: Wars.gba")); assertEquals("_.hidden", RommNames.safe(".hidden"))
    }

    @Test fun plainHttpOnlyAtHome() {
        for (h in listOf("192.168.1.20", "10.0.0.4", "172.20.1.1", "127.0.0.1", "100.90.1.2", "server", "romm.local", "nas.lan", "box.tail1.ts.net")) assertTrue(h, RommNames.home(h))
        for (h in listOf("8.8.8.8", "172.32.0.1", "192.169.1.1", "romm.example.com", "local.example.com", "2130706433", "")) assertFalse(h, RommNames.home(h))
        assertEquals(listOf("https://192.168.1.20:8080", "http://192.168.1.20:8080"), RommNames.addresses(" 192.168.1.20:8080 "))
        assertEquals(listOf("https://romm.example.com"), RommNames.addresses("romm.example.com/login?x=1")); assertEquals(listOf("http://nas.lan"), RommNames.addresses("HTTP://nas.lan/"))
        for (t in listOf("http://romm.example.com", "ftp://nas.lan", "user@nas.lan", "a b", "")) assertEquals(t, emptyList<String>(), RommNames.addresses(t))
    }

    // ---- Cappy ------------------------------------------------------------------

    private val hour = 3_600_000L

    @Test fun cappyIsNeverTheWorseForBeingLeftAlone() {
        val p = Pet(at = 1000); p.pass(1000 + 1000 * hour)
        for (n in Pet.Need.entries) assertTrue(n.name, p.of(n) >= Pet.COSY)
        assertEquals(100f, p.of(Pet.Need.REST), .01f); assertEquals(null, p.refuses(Pet.Act.MELON)); assertEquals(0, Pet.Act.MELON.price)
        // A clock set back changes nothing and heals itself.
        val food = p.food; p.pass(5); assertEquals(food, p.food, 0f); assertEquals(5L, p.at)
    }

    @Test fun cappyGrowsByWhatSheNeeded() {
        val p = Pet(food = 50f, joy = 100f, rest = 100f, clean = 100f)
        assertEquals(1, p.level); p.give(Pet.Act.MELON); assertEquals(25 / 4f, p.love, .01f)
        p.food = 96f; assertTrue(p.refuses(Pet.Act.MELON) != null); val love = p.love; p.give(Pet.Act.CUDDLE); assertEquals(love, p.love, .01f)
        assertTrue(p.refuses(Pet.Act.SUN)!!.contains("5")); p.love = 400f; assertEquals(5, p.level); assertEquals(0f, p.toward, .01f); assertEquals(null, p.refuses(Pet.Act.SUN))
        p.love = 24f; p.clean = 40f; assertTrue(p.give(Pet.Act.BATH)); assertEquals(2, p.level)
        p.coins = 1; p.food = 50f; assertTrue(p.refuses(Pet.Act.DRINK)!!.contains("2 coins"))
        p.rest = 5f; assertTrue(p.refuses(Pet.Act.BALL) != null); p.asleep = true; assertTrue(p.refuses(Pet.Act.CUDDLE) != null); p.doze(60f); assertFalse(p.asleep)
    }

    @Test fun coinsComeFromPlaying() {
        val p = Pet(coins = 0); assertEquals(20, p.earn(100 * 3600)); assertEquals(0, p.earn(100 * 3600)); assertEquals(0, p.earn(100 * 3600 + 299)); assertEquals(1, p.earn(100 * 3600 + 300)); assertEquals(21, p.coins)
        assertEquals(0, Pet(coins = 0).earn(0)); assertEquals(0, p.earn(10)); assertEquals(2, p.earn(610))
        assertEquals(5, p.gift(9)); assertEquals(0, p.gift(9)); assertEquals(5, p.gift(10))
        assertEquals(6, p.caught(99, 3).first); assertEquals(6, p.caught(99, 3).first); assertEquals(0, p.caught(99, 3).first); assertEquals(4, p.caught(20, 4).first)
    }

    @Test fun treatsAreCaughtByStandingUnderThem() {
        // Someone who always runs to the lowest treat, and someone who sleeps.
        fun play(good: Boolean): Catch { val c = Catch(kotlin.random.Random(7)); while (!c.over) { if (good) c.goal = c.falling.filter { it.y < Catch.MOUTH + .1f }.maxByOrNull { it.y }?.x; c.step(1 / 60f) }; return c }
        val a = play(true).score; val b = play(false).score
        assertTrue("$a and $b", a in 25..70 && b < a / 2)
    }

    @Test fun everyFlagHasColorsForTheHeadband() {
        val assets = java.io.File(System.getProperty("user.dir")).let { d -> generateSequence(d) { it.parentFile }.first { java.io.File(it, "app/src/main/assets").isDirectory } }.let { java.io.File(it, "app/src/main/assets") }
        val colors = java.io.File(assets, "flags/colors.txt").readLines().associate { it.substringBefore('\t') to it.substringAfter('\t').split(' ') }
        for (l in java.io.File(assets, "flags/names.txt").readLines().filter { it.isNotBlank() }) assertTrue(l, colors[l.substringBefore('\t')].let { c -> c != null && c.size in 1..3 && c.all { it.length == 6 && it.toIntOrNull(16) != null } })
        for (t in java.io.File(assets, "themes").listFiles()!!.filter { it.isDirectory }) assertTrue("$t", java.io.File(t, "band.png").isFile)
    }

    @Test fun cappyWritesNamesInSquares() {
        for (c in "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789.,:!?'-_/+&@()# ") assertNotNull("$c", PixelType.write("A$c" + "A"))
        // "I" is three wide, all others here five, with one between.
        assertEquals(3 + 1 + 5, PixelType.write("Ia")!![0].size)
        assertEquals(PixelType.write("5:14 PM")!!.size, PixelType.write("5:14\u202FPM")!!.size)
        // An accent stands above its letter and a cedilla hangs below.
        val a = PixelType.write("ã")!!; assertTrue(a[0].any { it } && a[1].any { it }); assertTrue(PixelType.write("ç")!![PixelType.TALL - 1].any { it })
        assertNull(PixelType.write("ディエゴ")); assertNull(PixelType.write("  "))
    }

    @Test fun everyHourHasARoomAndEveryRoomItsPicture() {
        for (h in 0..23) assertTrue("$h", Looks.at(h).id in setOf("morning", "day", "sunset", "night"))
        assertEquals("night", Looks.at(2).id); assertEquals("sunset", Looks.at(18).id)
        val assets = generateSequence(java.io.File(".").absoluteFile) { it.parentFile }.map { java.io.File(it, "app/src/main/assets") }.first { it.isDirectory }
        for (r in Looks.rooms) if (r.id !in setOf("clock", "own", "sunset")) for (e in listOf("", "_soft")) assertTrue(r.id + e, java.io.File(assets, "rooms/${r.id}$e.webp").isFile)
        // Every theme has all hours too, and says where its things are.
        for (t in java.io.File(assets, "themes").listFiles()!!) { for (h in Looks.hours) if (h.id != "clock") for (e in listOf("", "_soft")) assertTrue("$t ${h.id}$e", java.io.File(t, "${h.id}$e.webp").isFile); assertTrue(java.io.File(t, "theme.json").isFile && java.io.File(t, "cloth.png").isFile)
            // Its shelf and its colour are ones there are, and so is its poster.
            val said = java.io.File(t, "theme.json").readText(); fun of(k: String) = Regex("\"$k\": \"([^\"]+)\"").find(said)!!.groupValues[1]
            assertTrue("$t", Looks.woods.any { it.first == of("shelf") } && Looks.colours.any { it.first == of("color") } && java.io.File(assets, "posters/${of("hang")}.webp").isFile) }
        val b = Looks.bedroom; assertEquals(.7247f, b.glass[0], .001f); assertEquals(.4285f, b.pane(0)[0], .001f); assertEquals(.0565f, b.pane(1)[2], .001f); assertEquals(0f, b.pane(2)[2], 0f)
    }

    @Test fun aLabelThatIsNearlyTheWholeCartIsStillCutOut() {
        // An Atari cart's picture: black, a bright edge down each side, and a label over three quarters of it.
        val w = 300; val h = 344; fun paint(plastic: Int, stripes: Boolean) = IntArray(w * h) { i -> val x = i % w; val y = i / w
            (0xFF shl 24) or if (x in 16..283 && y in 22..321) (if (x in 50..250 && y in 70..280) 0xD02030 else 0xE8E8EC) else if (stripes && (x in 2..9 || x in 290..297)) 0xC8D0D8 else plastic }
        assertEquals(listOf(16, 22, 284, 322), LabelBox.find(paint(0x202024, true), w, h)!!.toList())
        // A label alone, with a margin of its own.
        assertNull(LabelBox.find(paint(0x9C9CA4, false), w, h)); assertNull(LabelBox.find(paint(0x1040A0, false), w, h))
    }

    @Test fun theClubsGamesAreFoundOnTheShelf() {
        val shelf = listOf("snes" to "Secret of Mana (USA)", "gb" to "Wario Land II", "nds" to "Castlevania - Portrait of Ruin (USA)", "psx" to "Xenogears", "gba" to "Mana")
        fun mine(t: String, vararg on: String) = Club.mine(shelf, t, on.toList(), { it.first }, { it.second })?.first
        assertEquals("snes", mine("Secret of Mana", "SNES", "Switch", "PS4")); assertEquals("nds", mine("Castlevania: Portrait of Ruin", "DS", "PC")); assertEquals("psx", mine("Xenogears", "PlayStation"))
        assertEquals("gb", mine("Wario Land II", "GBC")); assertEquals(null, mine("RoboCop")); assertEquals("megadrive", Club.system("Sega Genesis"))
        assertEquals(3 to 4, Played.streaks(setOf(10L, 9, 8, 3, 2, 1, 0), 10)); assertEquals(3 to 3, Played.streaks(setOf(9L, 8, 7), 10)); assertEquals(0 to 1, Played.streaks(setOf(5L), 10)); assertEquals(0 to 0, Played.streaks(emptySet(), 10))
    }

    @Test fun cappyKeepsCompany() {
        for (seed in 1..20) {
            val c = Company("Tetris", null, kotlin.random.Random(seed)); val seen = HashSet<Pet.Pose>(); val said = ArrayList<String>()
            assertEquals(null, c.pose); assertTrue(c.x < 0)
            repeat(12 * 3600) { val was = c.says; c.step(.0834f * 2); c.pose?.let(seen::add); if (c.says != null && c.says != was) said += c.says!!; if (it > 100) assertTrue(c.x in .1f..(.9f)) }
            assertTrue(Pet.Pose.GAME in seen && Pet.Pose.WAVE in seen && seen.size > 6)
            // She says hello, and a word each half hour. No more.
            assertEquals("Tetris! Have fun!", said.first()); assertEquals("$said", 5, said.size)
        }
        val c = Company("Tetris", null, kotlin.random.Random(3)); repeat(200) { c.step(.05f) }
        assertTrue(c.touch(c.x, .1f)); assertTrue(c.pose == Pet.Pose.LOVED || c.pose == Pet.Pose.HUG)
        assertTrue(!c.touch(.8f, .1f)); assertTrue(c.running); repeat(60) { c.step(.05f) }; assertEquals(.8f, c.x, .001f)
        c.cheer("You got it!"); assertEquals(Pet.Pose.TROPHY, c.pose); assertEquals("You got it!", c.says); assertEquals(1, c.cheers); repeat(80) { c.step(.05f) }; assertEquals(Pet.Pose.TROPHY, c.pose); repeat(40) { c.step(.05f) }; assertTrue(c.pose != Pet.Pose.TROPHY)
        val d = Company("Tetris", Pet.Pose.KING, kotlin.random.Random(4)); val worn = HashSet<Pet.Pose>(); repeat(36000) { d.step(.1f); d.pose?.let(worn::add) }; assertTrue(Pet.Pose.KING in worn && Pet.Pose.STAND !in worn && Pet.Pose.SIT !in worn)
        val p = Pet(coins = 30); assertFalse(p.buy(Pet.Outfit.KING)); assertFalse(p.buy(Pet.Outfit.MEDAL)); assertTrue(p.buy(Pet.Outfit.PARTY)); assertEquals(5, p.coins); assertEquals(Pet.Pose.PARTY, p.mood()); assertFalse(p.buy(Pet.Outfit.PARTY))
        // Late at night she mostly sleeps.
        val n = Company("Tetris", null, kotlin.random.Random(5)).apply { late = true }; var z = 0; repeat(36000) { n.step(.1f); if (n.asleep) z++ }; assertTrue("$z", z > 15000)
    }

    @Test fun aShaderOfRetroArchGoesBeforeTheMirror() {
        val files = mapOf(
            "crt/b.slangp" to "#reference \"../crt/a.slangp\"\nSHARP = 0.5 // softer\n",
            "crt/a.slangp" to "shaders = 2\nshader0 = \"../blurs/x.slang\" # first\nscale_type0 = source\nscale0 = 2.0\nalias0 = One\nshader1 = shaders/y.slang\nfilter_linear1 = true\ntextures = \"MASK;T2\"\nMASK = shaders/mask.png\nMASK_linear = true\nT2 = ../t.png\nSHARP = 1.0\nfeedback_pass = 0\n",
            "crt/c.slangp" to "shaders = \"1\"\nshader0 = \"y.slang\"\nscale_type_x0 = \"viewport\"\nscale_x0 = \"0.5\"\nscale_type_y0 = \"absolute\"\nscale_y0 = \"300\"\n")
        val out = Mirror.preset("mGBA", Mirror.Light.MEDIUM, Mirror.Line.THIN, Mirror.Place.TOP, true, Mirror.Look.NONE, Mirror.Strength.SOFT, listOf(Triple("crt/b.slangp", Slang.flat("crt/b.slangp", files::getValue), "web")), Slang.size(1920, 1080, Mirror.shape("gba"))).lines()
        for (l in listOf("shaders = \"3\"", "shader0 = \"../fita/slang/web/blurs/x.slang\"", "alias0 = \"One\"", "scale_type_x0 = \"source\"", "scale_y0 = \"2.0\"", "shader1 = \"../fita/slang/web/crt/shaders/y.slang\"",
            "scale_type_x1 = \"absolute\"", "scale_x1 = \"1620\"", "scale_y1 = \"1080\"", "shader2 = \"../fita/fita-mirror.slang\"", "scale_type2 = \"viewport\"", "MASK = \"../fita/slang/web/crt/shaders/mask.png\"", "T2 = \"../fita/slang/web/t.png\"",
            "MASK_linear = \"true\"", "SHARP = \"0.5\"", "FM_LIGHT = \"0.55\"")) assertTrue(l, l in out)
        assertEquals(1440 to 960, Slang.size(1920, 1080, Mirror.shape("gba"), Mirror.lines("gba"))); assertEquals(960 to 640, Slang.size(960, 720, 1.5f, 160)); assertEquals(1195 to 896, Slang.size(1920, 1080, Mirror.shape("snes"), Mirror.lines("snes")))
        assertTrue(Mirror.ours(out.joinToString("\n"))); assertTrue(out.none { "feedback" in it })
        val c = Slang.before(listOf(Slang.Part("crt/c.slangp", Slang.flat("crt/c.slangp", files::getValue), "")), 1440 to 1080, "m", emptyList())
        assertTrue("scale_x0 = \"720\"" in c && "scale_y0 = \"300\"" in c)
        // One on top of the other: a color shader stays as small as the game, a television gets its size.
        val color = Slang.Part("misc/d.slangp", mapOf("shaders" to "1", "shader0" to "misc/d.slang", "MASK" to "misc/m.png", "MASK_linear" to "false", "textures" to "MASK", "SHARP" to "3"), "w/")
        val b = Slang.Part("crt/b.slangp", Slang.flat("crt/b.slangp", files::getValue), "w/")
        val two = Slang.before(listOf(color, b), 1620 to 1080, "m", emptyList()).lines(); val turned = Slang.before(listOf(b, color), 1620 to 1080, "m", emptyList()).lines()
        for (l in listOf("shaders = \"4\"", "shader0 = \"w/misc/d.slang\"", "shader1 = \"w/blurs/x.slang\"", "alias1 = \"One\"", "scale_x2 = \"1620\"", "shader3 = \"m\"", "textures = \"MASK;T2\"", "MASK = \"w/misc/m.png\"", "MASK_linear = \"false\"", "SHARP = \"0.5\"")) assertTrue(l, l in two)
        assertTrue(two.none { it.startsWith("scale_type_x0") || it.startsWith("scale_type0") }); assertTrue("scale_x1 = \"1620\"" in turned && "scale_x2 = \"1620\"" in turned && "MASK_linear = \"true\"" in turned)
        assertTrue(runCatching { Slang.before(listOf(b, b), 1620 to 1080, "m", emptyList()) }.exceptionOrNull()!!.message!!.contains("twice"))
        val code = mapOf("m/a.slangp" to "shaders = 1\nshader0 = a.slang", "m/a.slang" to "#pragma parameter G \"Gamma\" 2.4 0.0 5.0 0.1\n", "m/b.slangp" to "shaders = 1\nshader0 = b.slang", "m/b.slang" to "#pragma parameter G  \"Gamma\" 2.2 0.0 5.0 0.1 // x\n",
            "m/c.slangp" to "shaders = 1\nshader0 = c.slang", "m/c.slang" to "#pragma parameter G \"Gamma\" 2.40 0 5.0 0.10\nPassOutput0")
        fun clash(vararg p: String) = Slang.clash(p.toList()) { _, f -> code.getValue(f).toByteArray() }
        assertEquals("a and b can't be combined.", clash("m/a.slangp", "m/b.slangp")); assertEquals(null, clash("m/c.slangp", "m/a.slangp")); assertEquals("c only works as the first shader.", clash("m/a.slangp", "m/c.slangp"))
        assertEquals(listOf("blurs/x.slang", "crt/shaders/y.slang", "crt/shaders/mask.png", "t.png"), Slang.needs("crt/a.slangp", files.getValue("crt/a.slangp").toByteArray()))
        assertEquals(listOf("inc/a.inc"), Slang.needs("crt/y.slang", "  #include \"../inc/a.inc\"\n// x".toByteArray()))
        assertTrue(runCatching { Slang.beside("a.slangp", "../../x") }.isFailure)
        assertEquals("guest / fast 2", Slang.name("crt/guest/fast-2.slangp")); assertEquals("CRT", Slang.kind("crt/a.slangp"))
    }

    @Test fun aShadersSettingsCanBeMoved() {
        val k = Slang.knobs("#pragma parameter T \"=== Title ===\" 0 0 1 1\n#pragma parameter N \"[ PART ]:\" 0.0 0.0 0.0 0.0\n#pragma parameter SIZE \"Pixel  Size\"   0.84 0.5 1.0 0.01 // x\n#pragma parameter BGR \"BGR\" 0 0 1 1\n")
        assertEquals(listOf("SIZE", "BGR"), k.map { it.id }); assertEquals("Pixel Size", k[0].name); assertEquals("0.84", k[0].says(k[0].start)); assertEquals("1", k[1].says(1f))
        assertEquals(.9f, k[0].near(.9004f)); assertEquals(1f, k[0].near(7f)); assertEquals(.5f, k[0].near(-7f)); assertEquals(1f, k[1].near(.6f))
        // Where it began can be had again, even between two steps.
        assertEquals(.333f, Slang.Knob("A", "A", .333f, 0f, 1f, .1f).near(.34f))
        val p = Mirror.preset("mGBA", "slangp", Mirror.Light.DIM, Mirror.Line.NONE, Mirror.Place.TOP, true, Mirror.Look.DOTS, Mirror.Strength.SOFT)
        val t = Mirror.tuned(p, mapOf("FM_GRID" to "0.75", "FM_WARM" to "0.20"))
        assertEquals(1, t.lines().count { it.startsWith("FM_GRID") }); assertTrue("FM_GRID = \"0.75\"\nFM_WARM = \"0.20\"\n" in t && t.startsWith("#reference") && Mirror.ours(t)); assertEquals(p, Mirror.tuned(p, emptyMap()))
        // Each of FITA's own is in both of its shaders, with the same ends.
        val assets = generateSequence(java.io.File(".").absoluteFile) { it.parentFile }.map { java.io.File(it, "app/src/main/assets") }.first { it.isDirectory }
        // RetroArch refuses the whole shader when one has a longer name.
        for (f in listOf("slang", "glsl")) for (l in java.io.File(assets, "mirror/fita-mirror.$f").readLines().filter { it.startsWith("#pragma parameter") }) assertTrue(l, l.split('"')[1].length <= 63)
        // As the shader itself: a handheld's square pixels, a television's 4:3, and all there is.
        assertEquals(listOf(100, 0, 1080, 720), Mirror.fit(240, 160, 1280, 720, emptyMap()).toList()); assertEquals(listOf(160, 0, 960, 720), Mirror.fit(256, 224, 1280, 720, mapOf("FM_SHAPE" to 1f)).toList())
        assertEquals(listOf(0, 0, 1280, 720), Mirror.fit(240, 160, 1280, 720, mapOf("FM_SHAPE" to 3f)).toList())
        for (f in listOf("slang", "glsl")) { val there = Slang.knobs(java.io.File(assets, "mirror/fita-mirror.$f").readText()).associateBy { it.id }
            for (m in Mirror.knobs(Mirror.Look.CRT, Mirror.Strength.SOFT)) { val s = there.getValue(m.id); assertEquals(s.high, m.high); assertTrue(m.low >= s.low); if (m.id != "FM_GRID") assertEquals(s.start, m.start) } }
    }

    @Test fun theMirrorLeavesEverythingElseAsItWas() {
        val old = "video_smooth = \"true\"\naspect_ratio_index = \"22\"\ninput_overlay = \"x = y\"\n"
        val on = Mirror.with(old)
        assertEquals("video_smooth = \"true\"\naspect_ratio_index = \"24\"\ninput_overlay = \"x = y\"\nvideo_scale_integer = \"false\"\nvideo_shader_enable = \"true\"\nauto_shaders_enable = \"true\"\n", on)
        assertEquals(on, Mirror.with(on)); assertEquals(old, Mirror.without(on, old))
        // The player's own later change stays.
        assertEquals("video_smooth = \"false\"\naspect_ratio_index = \"3\"\n", Mirror.without("video_smooth = \"false\"\naspect_ratio_index = \"3\"\nvideo_scale_integer = \"false\"\n", old))
        assertEquals(null, Mirror.without(Mirror.with(null), null))
        val gl = "video_driver = \"gl\"\n"; val vulkan = Mirror.with(gl, Mirror.Driver.VULKAN)
        assertTrue("video_driver = \"vulkan\"" in vulkan && "\"gl\"" !in vulkan); assertEquals(gl, Mirror.without(vulkan, gl)); assertEquals(null, Mirror.without(Mirror.with(null, Mirror.Driver.GLCORE), null))
        for (c in Mirror.cores.keys) for (k in Mirror.kinds) assertTrue(Mirror.ours(Mirror.preset(c, k, Mirror.Light.MEDIUM, Mirror.Line.THIN, Mirror.Place.TOP, true, Mirror.Look.DOTS, Mirror.Strength.SOFT)))
        // Every core of the mirror is one a system here can start, and the other way around.
        assertEquals(Mirror.cores.keys, Mirror.systems.flatMap(Mirror::foldersOf).toSet())
        assertEquals("gba", Mirror.mainOf("mGBA").id); assertEquals("gb", Mirror.mainOf("Gambatte").id); assertTrue(Mirror.systems.map { it.id }.containsAll(Mirror.handhelds))
        assertTrue("FM_GRID = \"0.0\"" in Mirror.preset("mGBA", "slangp", Mirror.Light.DIM, Mirror.Line.NONE, Mirror.Place.TOP, true, Mirror.Look.NONE, Mirror.Strength.STRONG))
        assertTrue(!Mirror.ours("shaders = 1\nshader0 = crt.slang"))
        val assets = generateSequence(java.io.File(".").absoluteFile) { it.parentFile }.map { java.io.File(it, "app/src/main/assets") }.first { it.isDirectory }
        for (f in Mirror.files) assertTrue(f, java.io.File(assets, "mirror/$f").isFile)
    }

    @Test fun aSwitchGameIsOneBoxAndItsNativeBuildAnother() {
        fun shown(vararg f: Pair<String, Long>) = SwitchFiles.boxes(f.toList()).map { f[it].first }.toSet()
        val game = "Star Orbit [010055D009F78000][v0].nsp"; val nup = "Star Orbit [010055D009F78000][v131072].nup"
        // An update can be bigger than its game.
        assertEquals(setOf(game, nup), shown(game to 10L, "Star Orbit [010055D009F78800][v131072].nsp" to 30L, "Star Orbit Extra Moon [010055D009F79001][v0].nsp" to 2L, nup to 40L,
            "Star Orbit [010055D009F78000].nutshell" to 1L, "010055D009F78000.nup" to 40L))
        assertEquals(setOf("Moon Kart.xci"), shown("Moon Kart (UPD) [v65536].nsp" to 5L, "Moon Kart.xci" to 9L, "Moon Kart [DLC].nsp" to 1L))
        assertEquals(setOf("Orbit 2.nsp", "Orbit 3.nsp", "tool.nro"), shown("Orbit 2.nsp" to -1L, "Orbit 3.nsp" to -1L, "tool.nro" to -1L))
        assertEquals(setOf("Moon Kart.nutshell"), shown("Moon Kart.nutshell" to 1L))
        assertEquals(SwitchFiles.key("Star Orbit [010055D009F78000][v0]"), SwitchFiles.key("star orbit"))
        assertTrue(SwitchFiles.parts("010055D009F78000", "pack") && SwitchFiles.parts("switch", "010055d009f78000-work") && !SwitchFiles.parts("switch", "pack"))
        // Names with brackets inside brackets, or torn ones, and add-ons with no name of their own.
        for (n in listOf("Star Orbit[US(1.2.0)v196608]", "Star Orbit(1.2.0)v196608]", "Star Orbit [010055D009F78800][US][v196608]")) { assertEquals(n, "Star Orbit", Titles.of("$n.nsp")); assertEquals(n, "starorbit", SwitchFiles.key(n)); assertTrue(n, SwitchFiles.extra("$n.nsp")) }
        assertEquals(setOf("Star Orbit.nsp"), shown("Star Orbit[US(1.2.0)v196608].nsp" to 20L, "Star Orbit.nsp" to 10L, "Star Orbit (DLC 1).nsp" to 1L, "Star Orbit (DLC 2).nsp" to 1L))
        assertEquals(setOf("Star Orbit.nup"), shown("Star Orbit.nup" to 9L, "Star Orbit [v65536].nsp" to 8L, "Star Orbit [DLC].nsp" to 1L))
        assertEquals(setOf("Orbit (USA) v2.nsp"), shown("Orbit (USA) v2.nsp" to 9L))
        assertTrue(!SwitchFiles.extra("Updated Classics (USA).nsp") && !SwitchFiles.extra("Orbit [v196608].xci"))
    }

    @Test fun ownSyncthingKnowsItsFolders() {
        for (p in listOf("/storage/emulated/0/RetroArch/saves", "/storage/1A2B-3C4D/RetroArch/saves/", "/sdcard/RetroArch/saves")) { assertEquals(p, "RetroArch/saves", OwnSync.label(p)) }
        assertTrue(OwnSync.saves("RetroArch/states") && OwnSync.saves("PPSSPP/PSP/SAVEDATA") && !OwnSync.saves("ROMs/gba"))
        for (p in listOf("/storage/emulated/0", "/storage/1A2B-3C4D/", "/storage/emulated/0/Android/data/com.retroarch/files", "/storage/emulated/0/Android")) assertNotNull(p, OwnSync.refused(p))
        for (p in listOf("/storage/emulated/0/RetroArch/saves", "/storage/emulated/0/Android/media/x")) assertNull(p, OwnSync.refused(p))
        val (code, body) = OwnSync.answer("HTTP/1.0 200 OK\r\nContent-Length: 4\r\nX: y\r\n\r\n{\r\n}".toByteArray())!!
        assertEquals(200, code); assertEquals("{\r\n}", String(body))
        assertNull(OwnSync.answer("HTTP/1.0 200 OK\r\nContent-Length: 9\r\n\r\n{}".toByteArray())); assertNull(OwnSync.answer(ByteArray(0)))
        assertTrue(String(OwnSync.question("POST", "/rest/x", "k", "{}".toByteArray())).endsWith("Content-Length: 2\r\n\r\n{}"))
    }

    @Test fun aSlowDeviceIsToldFromAStumble() {
        fun run(every: Float, dt: (Int) -> Float): Boolean { val p = Pace(every); return (0 until 100).map { p.slow(dt(it)) }.any { it } }
        assertFalse(run(1 / 60f) { 1 / 60f }); assertTrue(run(1 / 60f) { 1 / 30f })
        // Now and then a long frame, and a fast screen at seventy: both fine.
        assertFalse(run(1 / 60f) { if (it % 4 == 0) .09f else 1 / 60f }); assertFalse(run(1 / 120f) { 1 / 70f }); assertTrue(run(1 / 120f) { 1 / 45f })
        for (s in listOf(Shaders.ROOM_FRAGMENT, Shaders.SOLID_FRAGMENT)) { assertTrue(Shaders.light(s).startsWith("#version 300 es\n#define LIGHT\n")); assertEquals(Regex("#if").findAll(s).count(), Regex("#endif").findAll(s).count()) }
    }

    @Test fun aNewDevicesFirstSaveGoesWhereRetroArchLooks() {
        val systems = setOf("gba", "snes", "megadrive")
        fun at(there: List<String>, core: String? = "mGBA") = SaveNames.place(there, "gba", core, systems, Mirror.coreFolders)
        assertEquals("GBA", at(listOf("snes", "GBA"))); assertEquals("mGBA", at(listOf("Snes9x", "mGBA")))
        // This system has none yet, but others show how they are sorted.
        assertEquals("gba", at(listOf("snes"))); assertEquals("mGBA", at(listOf("Snes9x")))
        assertNull(at(emptyList())); assertNull(at(listOf("Snes9x"), core = null))
    }

    // ---- A folder in the cloud and on two devices ------------------------------

    private class Sky : Twin.Far {
        class F(val path: String, var bytes: ByteArray, var time: Long, var there: Boolean = true)
        val files = java.util.concurrent.ConcurrentHashMap<String, F>(); var late = false; var full = false; private val n = java.util.concurrent.atomic.AtomicInteger()
        private fun sum(b: ByteArray) = java.security.MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
        private fun node(id: String, f: F) = Twin.Node(id, f.path, sum(f.bytes), f.time, f.bytes.size.toLong())
        override fun all() = if (late) emptyList() else files.filter { it.value.there }.map { node(it.key, it.value) }
        override fun get(node: Twin.Node, to: java.io.File): String { val b = files[node.id]!!.bytes; to.writeBytes(b); return sum(b) }
        override fun put(path: String, from: java.io.File, print: String, time: Long, over: Twin.Node?): Twin.Node {
            if (full) throw Twin.Trouble("Full.")
            val id = over?.id ?: "f${n.incrementAndGet()}"; val f = F(path, from.readBytes(), time); files[id] = f; return node(id, f)
        }
        override fun drop(node: Twin.Node) { files[node.id]!!.there = false }
        override fun gone(id: String) = files[id]?.there != true
        fun say() = files.values.filter { it.there }.associate { it.path to String(it.bytes) }.toSortedMap()
    }
    private class Handheld(val sky: Sky, name: String) {
        val base = java.nio.file.Files.createTempDirectory("twin").toFile(); val dir = java.io.File(base, "saves").apply { mkdirs() }
        private val twin = Twin(dir, java.io.File(base, "record"), sky, name)
        fun sync(receive: Boolean = false) = twin.run(receive)
        fun file(path: String) = java.io.File(dir, path)
        fun put(path: String, what: String, ago: Long = 60) { file(path).apply { parentFile!!.mkdirs(); writeText(what); setLastModified((System.currentTimeMillis() / 1000 - ago) * 1000) } }
        fun say() = dir.walk().filter { it.isFile && !it.path.contains("/.") }.associate { it.relativeTo(dir).path to it.readText() }.toSortedMap()
        fun old() = java.io.File(dir, Twin.OLD).walk().filter { it.isFile }.map { it.readText() }.toList()
    }

    @Test fun aFolderIsTheSameOnEveryDevice() {
        val sky = Sky(); val a = Handheld(sky, "A"); val b = Handheld(sky, "B")
        a.put("gba/Orbit.srm", "one", 500); a.put("snes/Comet.state3", "state", 500); a.put(".stfolder/x", "mine")
        assertEquals(2, a.sync().sent); assertEquals(2, b.sync().got); assertEquals(a.say(), b.say()); assertEquals(sky.say(), b.say())
        assertTrue(a.sync().quiet && b.sync().quiet)
        // Played on: it goes over, and what was there is kept aside.
        b.put("gba/Orbit.srm", "two", 100); assertEquals(0, b.sync(receive = true).sent); assertEquals(1, b.sync().sent); a.sync()
        assertEquals("two", a.file("gba/Orbit.srm").readText()); assertEquals(listOf("one"), a.old())
        // Deleted on one: on the other too, but not lost.
        a.file("snes/Comet.state3").delete(); assertEquals(1, a.sync().dropped); assertEquals(1, b.sync().dropped)
        assertEquals(setOf("gba/Orbit.srm"), b.say().keys); assertTrue("state" in b.old()); assertTrue(a.sync().quiet)
    }

    @Test fun nothingIsLostWhenBothChangedOrOneWasWiped() {
        val sky = Sky(); val a = Handheld(sky, "A"); val b = Handheld(sky, "B")
        a.put("Orbit.srm", "one", 500); a.put("Comet.srm", "c", 500); a.sync(); b.sync()
        a.put("Orbit.srm", "older", 200); b.put("Orbit.srm", "newer", 100); a.sync(); assertEquals(listOf("Orbit.srm"), b.sync().both); b.sync(); a.sync()
        assertEquals("newer", a.file("Orbit.srm").readText()); assertEquals(a.say(), b.say()); assertEquals(3, a.say().size)
        val other = a.say().keys.first { it != "Orbit.srm" && it != "Comet.srm" }; assertEquals("Orbit.srm", SaveNames.conflict(other)!!.original); assertEquals("older", a.say()[other])
        // The other way about: the newer one was sent first.
        val c = Handheld(sky, "C"); c.put("Comet.srm", "ancient", 9000); c.sync(); assertEquals("c", c.file("Comet.srm").readText()); assertTrue("ancient" in c.say().values)
        // A new card: it all comes back, and no other device loses anything.
        c.sync(); a.sync(); val all = a.say(); a.dir.listFiles()!!.forEach { it.deleteRecursively() }; a.sync(); assertEquals(all, a.say()); assertEquals(all, sky.say())
        // A list that is behind deletes nothing.
        sky.late = true; b.sync(receive = true); sky.late = false; b.sync(); assertEquals(all, b.say())
        // Deleted there, changed here: it stays.
        a.put("Comet.srm", "c2", 50); sky.files.values.first { it.path == "Comet.srm" }.there = false; a.sync(); assertEquals("c2", sky.say()["Comet.srm"])
    }

    @Test fun aFolderInTheCloudCantReachOutOfItself() {
        for (x in listOf("../x", "a/../../x", "a//b", ".hidden/x", "a\\b", "", "a/.stfolder")) assertFalse(x, Twin.safe(x)); assertTrue(Twin.safe("PSP/SAVEDATA/ULUS10101/DATA.BIN"))
        assertFalse(Twin.wiped(setOf("a", "b", "c"), setOf("a"))); assertTrue(Twin.wiped(setOf("a"), emptySet())); assertFalse(Twin.wiped(emptySet(), emptySet()))
        // Capitals: one file on Android.
        val sky = Sky(); val a = Handheld(sky, "A"); val b = Handheld(sky, "B"); a.put("GBA/Orbit.srm", "one", 500); a.sync(); b.put("gba/orbit.srm", "one", 500); assertTrue(b.sync().quiet); assertEquals(1, sky.say().size)
        // What couldn't be sent is sent the next time.
        sky.full = true; a.put("GBA/Orbit.srm", "two", 90); assertThrows(Twin.Trouble::class.java) { a.sync() }; sky.full = false; assertEquals(1, a.sync().sent)
    }

    @Test fun aFolderHasAnId() {
        assertTrue(Regex("[a-z2-7]{5}-[a-z2-7]{5}").matches(Twin.tag())); assertEquals(Twin.tag("x"), Twin.tag("x")); assertNotEquals(Twin.tag(), Twin.tag())
        assertEquals("ra-saves", Twin.tagged(" ra-saves ")); assertNull(Twin.tagged("")); assertNull(Twin.tagged("a b")); assertNull(Twin.tagged("a'b"))
    }

    @Test fun twoDevicesShowOneCode() {
        val a = "AAAAAAA-BBBBBBB"; val b = "CCCCCCC-DDDDDDD"
        assertEquals(OwnSync.code(a, b), OwnSync.code(b, a)); assertNotEquals(OwnSync.code(a, b), OwnSync.code(a, "X")); assertTrue(Regex("[A-Z2-9]{4} [A-Z2-9]{4}").matches(OwnSync.code(a, b)))
        assertEquals("<relaysEnabled>false</relaysEnabled><localAnnounceEnabled>true</localAnnounceEnabled>", OwnSync.homely("<relaysEnabled>true</relaysEnabled><localAnnounceEnabled>true</localAnnounceEnabled>"))
    }

    @Test fun discsOfOneGameAreOneBox() {
        fun boxes(vararg f: String) = Discs.boxes(f.toList()).map { (i, d) -> f[i] to d.map { f[it] } }
        assertEquals(1, Discs.number("Orbit (USA) (Disc 1).chd")); assertEquals(2, Discs.number("Orbit [CD2].cue")); assertEquals(2, Discs.number("Orbit (Disc 2 of 3).iso")); assertEquals(2, Discs.number("Orbit (Disk B).cue"))
        assertEquals(2, Discs.number("Orbit - CD2.cue")); assertNull(Discs.number("Orbit (USA).chd")); assertNull(Discs.number("Disc World (USA).chd")); assertNull(Discs.number("Compact Disco (Discount).chd"))
        val a = "Orbit (USA) (Disc 1).chd"; val b = "Orbit (USA) (Disc 2) (Rev 1).chd"; val one = "Moon (USA).chd"
        assertEquals(listOf(a to listOf(a, b), one to emptyList()), boxes(b, a, one).sortedBy { it.first != a })
        // Another country's is another box.
        val e = "Orbit (Europe) (Disc 1).chd"; val f = "Orbit (Europe) (Disc 2).chd"
        assertEquals(setOf(a, e), boxes(a, b, e, f).map { it.first }.toSet())
        // A list of the discs stands for them, with or without the country.
        assertEquals(listOf("Orbit (USA).m3u" to listOf(a, b)), boxes(a, b, "Orbit (USA).m3u")); assertEquals(listOf("Orbit.m3u" to listOf(a, b)), boxes("Orbit.m3u", a, b))
        assertEquals(setOf("Orbit (USA).m3u", e), boxes(a, b, e, f, "Orbit (USA).m3u").map { it.first }.toSet())
        // Nothing is hidden that isn't sure: a second disc alone, two first discs, two prints.
        assertEquals(1, boxes(b).size); assertEquals(2, boxes(a, "Orbit (USA) (Disc 1) (Rev 1).chd").size); assertEquals(listOf(one to emptyList<String>()), boxes(one))
    }
}
