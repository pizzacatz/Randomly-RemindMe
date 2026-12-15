package io.github.pizzacatz.randremind.data

/**
 * Famous rhythms, each cut to its hook: two seconds at most. [notes] are lengths in beats and a negative number is a rest, so a tune can be checked against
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
    Tune("Shave and a Haircut", CROWD, 260, 1.0, .5, .5, 1.0, 1.0, -1.0, 1.0, 1.0),
    Tune("Shave and a Haircut, Unfinished", CROWD, 260, 1.0, .5, .5, 1.0, 1.0),
    Tune("Cha-Cha-Cha", CROWD, 300, .5, .5, 1.0),
    Tune("Charge!", CROWD, 400, T, T, T, 2 * T, T, 1.5),
    Tune("Let's Go Clap", CROWD, 300, 1.0, 1.0, .5, .5, 1.0),
    Tune("La Cucaracha", CROWD, 340, .5, .5, .5, 1.5, 1.0),
    Tune("Happy Birthday", CROWD, 360, 2 * T, T, 1.0, 1.0, 1.0, 1.5),
    Tune("Jingle Bells", CROWD, 220, 1.0, 1.0, 2.0, 1.0, 1.0, 2.0),
    Tune("Twinkle Twinkle", CROWD, 220, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 2.0),
    Tune("Take Me Out to the Ball Game", CROWD, 220, 2.0, 1.0, 1.0, 1.0, 1.0, 2.0),

    Tune("Beethoven's Fifth", CLASSIC, 340, .5, .5, .5, 2.0),
    Tune("Toccata and Fugue", CLASSIC, 480, .25, .25, 1.5),
    Tune("Hallelujah Chorus", CLASSIC, 320, 1.5, .5, .5, 1.0),
    Tune("Funeral March", CLASSIC, 500, 1.0, .75, .25, 1.0),
    Tune("Here Comes the Bride", CLASSIC, 480, 1.0, .75, .25, 1.5),
    Tune("Ride of the Valkyries", CLASSIC, 240, 1.5, .5, 1.0, 3.0, 2.0),
    Tune("William Tell Overture", CLASSIC, 480, .25, .25, .5, .25, .25, .5, .25, .25, .5, .5, .5),
    Tune("Ode to Joy", CLASSIC, 240, 1.0, 1.0, 1.0, 1.0, 1.5, .5, 2.0),
    Tune("Eine kleine Nachtmusik", CLASSIC, 280, 1.0, -.5, .5, 1.0, -.5, .5, .5, .5, .5, .5, 1.0),

    Tune("Netflix Ta-Dum", SCREEN, 400, T, 1.0),
    Tune("Law & Order", SCREEN, 320, .5, 1.0),
    Tune("Dun Dun Dunnn", SCREEN, 400, .5, .5, 2.0),
    Tune("Inception", SCREEN, 1300, 1.0),
    Tune("NBC Chimes", SCREEN, 300, 1.0, 1.0, 2.0),
    Tune("Psycho", SCREEN, 400, .5, .5, .5, .5, .5, .5),
    Tune("Close Encounters", SCREEN, 300, 1.0, 1.0, 1.0, 1.0, 2.0),
    Tune("The Good, the Bad and the Ugly", SCREEN, 500, .25, .25, .25, .25, 1.5),
    Tune("Star Wars", SCREEN, 390, T, T, T, 2.0, 1.5),
    Tune("Imperial March", SCREEN, 380, 1.0, 1.0, 1.0, 2 * T, T, 1.0),
    Tune("Mission: Impossible", SCREEN, 300, 1.5, 1.5, 1.0, 1.0),
    Tune("James Bond", SCREEN, 480, .5, .25, .25, .5, 1.0, .5, .5, .5),
    Tune("Pink Panther", SCREEN, 390, T, 5 * T, T, 5 * T),
    Tune("Indiana Jones", SCREEN, 480, .75, .25, .5, 1.5),
    Tune("Harry Potter", SCREEN, 250, 1.0, 1.5, .5, 1.0, 2.0, 1.0),
    Tune("Game of Thrones", SCREEN, 290, 1.0, 1.0, .5, .5, 1.0, 1.0, .5, .5),
    Tune("Jaws", SCREEN, 290, .5, 1.0, -1.0, .5, 1.0, .5, .5, .5, .5),
    Tune("The Addams Family", SCREEN, 360, .5, .5, .5, 1.0, 1.0, .5),
    Tune("Batman", SCREEN, 270, .5, .5, .5, .5, .5, .5, .5, .5, 1.0, 1.0),
    Tune("Beverly Hills Cop", SCREEN, 480, 1.0, .75, .5, .25, .5, .5, .5),
    Tune("Jeopardy!", SCREEN, 240, 1.0, 1.0, 1.0, 1.0, 1.5, .5, .5, .5, .5, .5),

    Tune("Mario Coin", GAME, 480, .25, 1.0),
    Tune("Super Mario", GAME, 280, .5, .5, -.5, .5, -.5, .5, 1.0, 1.0),
    Tune("Tetris", GAME, 260, 1.0, .5, .5, 1.0, .5, .5, 1.0, .5, .5, 1.0),
    Tune("Victory Fanfare", GAME, 360, T, T, T, 1.0, 1.0, 1.0, 2 * T, T, .5),
    Tune("Nokia Ringtone", GAME, 260, .5, .5, 1.0, 1.0, .5, .5, 1.0, 1.0),
    Tune("Nokia Text Message", GAME, 280, .5, .5, .5, 1.0, 1.0, .5, .5, .5),
    Tune("SOS in Morse Code", GAME, 280, .5, .5, .5, 1.0, 1.0, 1.0, .5, .5, .5),

    Tune("The Final Countdown", ROCK, 500, .25, .25, 1.0, 1.0),
    Tune("Under Pressure", ROCK, 480, .5, .5, .5, .25, .25, .5, .5),
    Tune("Iron Man", ROCK, 400, 1.0, 1.0, .5, .5, 1.0),
    Tune("We Will Rock You", ROCK, 480, .5, .5, 1.0, .5, .5, 1.0),
    Tune("Seven Nation Army", ROCK, 390, 1.5, .5, .75, .75, .5, 1.0),
    Tune("Smoke on the Water", ROCK, 280, 1.0, 1.0, 1.5, 1.0, 1.0, .5, 1.0),
    Tune("Eye of the Tiger", ROCK, 350, .5, -1.0, .5, .5, .5, -1.0, .5, .5, .5),
)
