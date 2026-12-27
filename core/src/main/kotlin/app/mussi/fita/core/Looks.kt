package app.mussi.fita.core

/** How the player's room looks: the hour, the shelf's wood, the colour of what is lit. */
object Looks {
    /** [air]: how much light there is on the boxes besides the lamp. */
    class Room(val id: String, val name: String, val air: Triple<Float, Float, Float>, val rain: Boolean = false)
    val rooms = listOf(
        Room("clock", "Follow the Clock", Triple(1f, 1f, 1f)), Room("morning", "Morning", Triple(1.35f, 1.22f, 1.05f)), Room("day", "Day", Triple(1.5f, 1.5f, 1.5f)),
        Room("sunset", "Sunset", Triple(1f, 1f, 1f)), Room("night", "Night", Triple(.72f, .80f, 1.10f)), Room("rain", "Rainy Evening", Triple(.86f, .95f, 1.05f), rain = true),
        Room("own", "My Picture", Triple(1f, 1f, 1f)),
    )
    /** The hours to choose from, in every theme. */
    val hours = rooms.filter { it.id != "own" }

    /**
     * A whole room: its picture at every hour, where things are in it, and
     * what goes with it. Places are in the picture's pixels, [WIDE] by [TALL].
     * [screen]: the middle of the television's glass and half its size.
     * [lamp]: where the light breathes. [window]: panes the rain runs down.
     * [blank]: the poster's frame and the flag's cloth are empty in the
     * picture, and what hangs there takes its light from them.
     */
    class Theme(val id: String, val name: String, val screen: FloatArray, val lamp: FloatArray, val window: List<FloatArray>, val poster: FloatArray, val flag: FloatArray,
                val sag: FloatArray = floatArrayOf(0f, 0f), val cloth: FloatArray = floatArrayOf(0f, 0f), val light: FloatArray = floatArrayOf(1f, 1f, 1f), val wood: Int = 0, val colour: Int = 0, val hang: String? = null, val blank: Boolean = true,
                /** Where a fire flickers, if there is one. */
                val fire: FloatArray? = null,
                /** What falls behind the glass in the last of the hours: 1 rain, 2 snow, 3 meteors. */
                val falls: Int = 1,
                /** What an hour is called here, by its id, when not as everywhere. */
                val called: Map<String, String> = emptyMap()) {
        fun hour(r: Room) = called[r.id] ?: r.name
        init { require(screen.size == 4 && lamp.size == 2 && window.all { it.size == 4 } && poster.size == 8 && flag.size == 8 && sag.size == 2 && cloth.size == 2 && light.size == 3 && (fire == null || fire.size == 2)) { "A place is missing in the theme $name." } }
        /** Middle and half size of the n-th pane, as shares of the picture; nothing where there is none. */
        fun pane(n: Int): FloatArray = window.getOrNull(n)?.let { (a, b, c, d) -> floatArrayOf((a + c) / 2 / WIDE, (b + d) / 2 / TALL, (c - a) / 2 / WIDE, (d - b) / 2 / TALL) } ?: floatArrayOf(-9f, -9f, 0f, 0f)
        val glass get() = floatArrayOf(screen[0] / WIDE, screen[1] / TALL, screen[2] / WIDE, screen[3] / TALL)
    }
    const val WIDE = 1672f; const val TALL = 941f
    /** The one FITA began with. Its poster and flag are painted in. */
    val bedroom = Theme("bedroom", "Bedroom", floatArrayOf(1211.7f, 398f, 141f, 107f), floatArrayOf(1519.8f, 362.3f), listOf(floatArrayOf(646.2f, 21.6f, 786.7f, 465.8f), floatArrayOf(801.7f, 21.6f, 990.7f, 465.8f)),
        floatArrayOf(324.3f, 145.8f, 460.9f, 145f, 460.9f, 380.1f, 324f, 379.8f), floatArrayOf(1544f, 196.4f, 1653.8f, 211f, 1649.2f, 293f, 1539.2f, 279.8f), cloth = floatArrayOf(1536f, 192f), blank = false)

    fun room(id: String?) = rooms.firstOrNull { it.id == id }
    /** The room at an hour of the day. */
    fun at(hour: Int): Room = room(when (hour) { in 5..8 -> "morning"; in 9..16 -> "day"; in 17..19 -> "sunset"; else -> "night" })!!

    val woods = listOf("Walnut" to 0x8A5631, "Oak" to 0xC79560, "Cherry" to 0x8C3B28, "Ebony" to 0x3A302C, "White" to 0xE4DED2)
    val colours = listOf("Mint" to 0x8BE9B4, "Sky" to 0x8CCBFF, "Pink" to 0xFFA6CB, "Amber" to 0xFFCB66, "Lilac" to 0xC5AEFF, "Orange" to 0xFFA465)
}
