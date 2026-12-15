package io.github.pizzacatz.randremind.data

/**
 * Famous rhythms. [notes] are lengths in beats and a negative number is a rest, so a tune can be checked against
 * its sheet music. The name is what a reminder saves, so never rename one.
 */
class Tune(val name: String, val group: String, beatMs: Int, vararg notes: Double) {
    val timings: List<Long> = buildList {
        var wait = 0L
        notes.forEach { n ->
            val ms = Math.round(Math.abs(n) * beatMs)
            if (n < 0) wait += ms
            else {
                // Phone motors need a moment to stop, or neighboring notes blur into one.
                val gap = (ms / 4).coerceIn(60, 120)
                add(wait); add(ms - gap); wait = gap
            }
        }
    }
}

private const val T = 1 / 3.0
private const val CLASSIC = "Classics"
private const val SCREEN = "Film and TV"
private const val GAME = "Games and phones"
private const val ROCK = "Rock"
private const val CROWD = "Sing-alongs and stadiums"

val TUNES: List<Tune> = listOf(
    Tune("Shave and a Haircut", CROWD, 340, 1.0, .5, .5, 1.0, 1.0, -1.0, 1.0, 1.0),
    Tune("Happy Birthday", CROWD, 450, 2 * T, T, 1.0, 1.0, 1.0, 2.0, 2 * T, T, 1.0, 1.0, 1.0, 2.0),
    Tune("Jingle Bells", CROWD, 330, 1.0, 1.0, 2.0, 1.0, 1.0, 2.0, 1.0, 1.0, 1.5, .5, 3.0),
    Tune("Twinkle Twinkle", CROWD, 360, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 2.0),
    Tune("La Cucaracha", CROWD, 380, .5, .5, .5, 1.5, 1.0, .5, .5, .5, 1.5, 1.0),
    Tune("Take Me Out to the Ball Game", CROWD, 320, 2.0, 1.0, 1.0, 1.0, 1.0, 3.0, 3.0),
    Tune("Charge!", CROWD, 500, T, T, T, 2 * T, T, 2.0),
    Tune("Let's Go Clap", CROWD, 360, 1.0, 1.0, .5, .5, 1.0, .5, .5, .5, .5, 1.0, 1.0),

    Tune("Beethoven's Fifth", CLASSIC, 400, .5, .5, .5, 2.0, -.5, .5, .5, .5, 2.5),
    Tune("Ode to Joy", CLASSIC, 340, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.5, .5, 2.0),
    Tune("William Tell Overture", CLASSIC, 520, .25, .25, .5, .25, .25, .5, .25, .25, .5, .5, .5, .25, .25, .5, .25, .25, .5, .25, .25, 1.0),
    Tune("Eine kleine Nachtmusik", CLASSIC, 430, 1.0, -.5, .5, 1.0, -.5, .5, .5, .5, .5, .5, 1.5),
    Tune("Here Comes the Bride", CLASSIC, 520, 1.0, .75, .25, 2.0, 1.0, .75, .25, 2.0),

    Tune("Star Wars", SCREEN, 480, T, T, T, 2.0, 2.0, T, T, T, 2.0, 1.0),
    Tune("Imperial March", SCREEN, 580, 1.0, 1.0, 1.0, .75, .25, 1.0, .75, .25, 2.0),
    Tune("Mission: Impossible", SCREEN, 360, 1.5, 1.5, 1.0, 1.0, 1.5, 1.5, 1.0, 1.0),
    Tune("James Bond", SCREEN, 520, .5, .25, .25, .5, 1.0, .5, .5, .5, .5, .25, .25, .5, 1.0, .5, .5, .5),
    Tune("Pink Panther", SCREEN, 500, T, 5 * T, T, 5 * T, T, 2 * T, T, 2 * T, T, 2 * T, T, 2 * T, 2.5),
    Tune("Indiana Jones", SCREEN, 520, .75, .25, .5, 2.5, .75, .25, 3.0),
    Tune("Harry Potter", SCREEN, 380, 1.0, 1.5, .5, 1.0, 2.0, 1.0, 3.0, 3.0),
    Tune("Game of Thrones", SCREEN, 360, 3.0, 3.0, .5, .5, 2.0, 2.0, .5, .5, 3.0),
    Tune("Jaws", SCREEN, 420, .5, 1.0, -2.0, .5, 1.0, -1.0, .5, .5, .5, .5, .5, .5, .5, .5, 1.5),
    Tune("The Addams Family", SCREEN, 420, .5, .5, .5, 1.0, 1.0, .5, .5, .5, .5, 1.0, 1.0, 1.0),
    Tune("Batman", SCREEN, 380, .5, .5, .5, .5, .5, .5, .5, .5, 1.0, 2.0),
    Tune("Jeopardy!", SCREEN, 350, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 2.0, 1.0, 1.0, 1.0, 1.0, 1.5, .5, .5, .5, .5, .5),
    Tune("The Good, the Bad and the Ugly", SCREEN, 520, .25, .25, .25, .25, 2.0, 1.0, 1.0, 2.0),

    Tune("Super Mario", GAME, 340, .5, .5, -.5, .5, -.5, .5, 1.0, 1.0, -1.0, 1.0),
    Tune("Tetris", GAME, 350, 1.0, .5, .5, 1.0, .5, .5, 1.0, .5, .5, 1.0, .5, .5, 1.5, .5, 1.0, 1.0, 1.0, 1.0, 1.5),
    Tune("Victory Fanfare", GAME, 440, T, T, T, 1.0, 1.0, 1.0, 2 * T, T, 2.0),
    Tune("Nokia Ringtone", GAME, 340, .5, .5, 1.0, 1.0, .5, .5, 1.0, 1.0, .5, .5, 1.0, 1.0, 2.5),

    Tune("We Will Rock You", ROCK, 660, .5, .5, 1.0, .5, .5, 1.0, .5, .5, 1.0),
    Tune("Seven Nation Army", ROCK, 484, 1.5, .5, .75, .75, .5, 2.0, 2.0),
    Tune("Smoke on the Water", ROCK, 440, 1.0, 1.0, 1.5, 1.0, 1.0, .5, 2.0, 1.0, 1.0, 1.5, 1.0, 1.5),
    Tune("Eye of the Tiger", ROCK, 540, .5, -1.0, .5, .5, .5, -1.0, .5, .5, .5, -1.0, .5, .5, 1.5),
    Tune("The Final Countdown", ROCK, 520, .25, .25, 1.0, 1.0, -1.5, .25, .25, .5, .5, 1.0, -1.5, .25, .25, 1.0, 1.0),
)
