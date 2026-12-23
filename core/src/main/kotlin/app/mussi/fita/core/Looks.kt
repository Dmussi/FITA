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
    fun room(id: String?) = rooms.firstOrNull { it.id == id }
    /** The room at an hour of the day. */
    fun at(hour: Int): Room = room(when (hour) { in 5..8 -> "morning"; in 9..16 -> "day"; in 17..19 -> "sunset"; else -> "night" })!!

    val woods = listOf("Walnut" to 0x8A5631, "Oak" to 0xC79560, "Cherry" to 0x8C3B28, "Ebony" to 0x3A302C, "White" to 0xE4DED2)
    val colours = listOf("Mint" to 0x8BE9B4, "Sky" to 0x8CCBFF, "Pink" to 0xFFA6CB, "Amber" to 0xFFCB66, "Lilac" to 0xC5AEFF, "Orange" to 0xFFA465)
}
