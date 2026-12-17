package app.mussi.fita

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CollectionsTest {
    @Test fun aGameGoesInSeveralCollectionsAndSurvivesSaving() {
        var c = Collections().create("  RPGs ").create("Couch").create("rpgs")
        assertEquals(listOf("RPGs", "Couch"), c.names())
        c = c.toggle("RPGs", "gba/Golden Sun.gba").toggle("couch", "gba/Golden Sun.gba")
        assertTrue(c.holds("RPGs", "gba/Golden Sun.gba") && c.holds("Couch", "gba/Golden Sun.gba"))
        c = c.toggle("Couch", "gba/Golden Sun.gba").rename("Couch", "Party")
        assertFalse(c.holds("Party", "gba/Golden Sun.gba"))
        assertEquals(c, Collections.decode(c.encode()))
        assertEquals(listOf("RPGs"), c.delete("party").names())
        assertEquals(Collections(), Collections.decode("not json"))
    }
}
