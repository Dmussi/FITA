package app.mussi.fita.core

import java.text.Normalizer

/** Letters made of squares, five wide and seven tall, as on Cappy's pixel board. Accents stand above or below. */
object PixelType {
    /** Rows for accents above a letter, the letter, and what hangs below it. */
    const val ABOVE = 3
    const val LETTER = 7
    const val TALL = ABOVE + LETTER + 2

    private val font: Map<Char, List<String>> = """
A .###. #...# #...# ##### #...# #...# #...#
B ####. #...# #...# ####. #...# #...# ####.
C .#### #.... #.... #.... #.... #.... .####
D ####. #...# #...# #...# #...# #...# ####.
E ##### #.... #.... ####. #.... #.... #####
F ##### #.... #.... ####. #.... #.... #....
G .#### #.... #.... #..## #...# #...# .####
H #...# #...# #...# ##### #...# #...# #...#
I ### .#. .#. .#. .#. .#. ###
J ..### ...#. ...#. ...#. ...#. #..#. .##..
K #...# #..#. #.#.. ##... #.#.. #..#. #...#
L #.... #.... #.... #.... #.... #.... #####
M #...# ##.## #.#.# #.#.# #...# #...# #...#
N #...# ##..# ##..# #.#.# #..## #..## #...#
O .###. #...# #...# #...# #...# #...# .###.
P ####. #...# #...# ####. #.... #.... #....
Q .###. #...# #...# #...# #.#.# #..#. .##.#
R ####. #...# #...# ####. #.#.. #..#. #...#
S .#### #.... #.... .###. ....# ....# ####.
T ##### ..#.. ..#.. ..#.. ..#.. ..#.. ..#..
U #...# #...# #...# #...# #...# #...# .###.
V #...# #...# #...# #...# #...# .#.#. ..#..
W #...# #...# #...# #.#.# #.#.# ##.## #...#
X #...# #...# .#.#. ..#.. .#.#. #...# #...#
Y #...# #...# .#.#. ..#.. ..#.. ..#.. ..#..
Z ##### ....# ...#. ..#.. .#... #.... #####
0 .###. #...# #..## #.#.# ##..# #...# .###.
1 .#. ##. .#. .#. .#. .#. ###
2 .###. #...# ....# ..##. .#... #.... #####
3 ####. ....# ....# .###. ....# ....# ####.
4 #..#. #..#. #..#. ##### ...#. ...#. ...#.
5 ##### #.... ####. ....# ....# #...# .###.
6 .###. #.... #.... ####. #...# #...# .###.
7 ##### ....# ...#. ..#.. ..#.. ..#.. ..#..
8 .###. #...# #...# .###. #...# #...# .###.
9 .###. #...# #...# .#### ....# ....# .###.
. . . . . . . #
: . . # . . # .
! # # # # # . #
' # # . . . . .
- .... .... .... #### .... .... ....
_ ..... ..... ..... ..... ..... ..... #####
/ ....# ....# ...#. ..#.. .#... #.... #....
+ ..... ..#.. ..#.. ##### ..#.. ..#.. .....
? .###. #...# ....# ..##. ..#.. ..... ..#..
& .##.. #..#. #..#. .##.. #.#.# #..#. .##.#
@ .###. #...# #.### #.#.# #.### #.... .####
( .# #. #. #. #. #. .#
) #. .# .# .# .# .# #.
# .#.#. .#.#. ##### .#.#. ##### .#.#. .#.#.
""".trim().lines().associate { l -> l[0] to l.substring(2).split(' ') } + mapOf(' ' to List(7) { "..." }, ',' to listOf("..", "..", "..", "..", "..", ".#", "#."))

    /** Accents by their Unicode marks: where they are squares, in the three rows above. */
    private val marks = mapOf('\u0301' to listOf("...#.", "..#..", "....."), '\u0300' to listOf(".#...", "..#..", "....."), '\u0302' to listOf("..#..", ".#.#.", "....."),
        '\u0303' to listOf(".##.#", "#.##.", "....."), '\u0308' to listOf(".#.#.", ".....", "....."), '\u030A' to listOf("..#..", ".#.#.", "..#.."), '\u030C' to listOf(".#.#.", "..#..", "....."))
    private const val TAIL = '\u0327'

    /** Rows of squares, or null when a letter isn't one of these: another font writes it then. */
    fun write(text: String): Array<BooleanArray>? {
        // Newer Androids put a narrow space before AM and PM.
        val plain = Normalizer.normalize(text.map { if (it.isWhitespace() || it == '\u00A0' || it == '\u202F') ' ' else it }.joinToString("").replace('\u2019', '\'').trim().uppercase(), Normalizer.Form.NFD)
        if (plain.isEmpty()) return null
        val at = ArrayList<Pair<Int, List<String>>>(); val on = ArrayList<Pair<Int, Char>>(); var x = 0
        for (c in plain) {
            if (c in marks || c == TAIL) { if (at.isEmpty()) return null; on += at.lastIndex to c; continue }
            val g = font[c] ?: return null
            at += x to g; x += g[0].length + 1
        }
        val rows = Array(TALL) { BooleanArray(x - 1) }
        for ((l, g) in at) for (r in 0 until LETTER) for (i in g[r].indices) if (g[r][i] == '#') rows[ABOVE + r][l + i] = true
        for ((i, m) in on) {
            val (l, g) = at[i]; val shift = l + (g[0].length - 5) / 2
            fun put(r: Int, k: Int) { if (shift + k in rows[0].indices) rows[r][shift + k] = true }
            if (m == TAIL) { put(ABOVE + LETTER, 2); put(ABOVE + LETTER + 1, 1) }
            else marks.getValue(m).forEachIndexed { r, s -> s.forEachIndexed { k, c -> if (c == '#') put(r, k) } }
        }
        return rows
    }
}
