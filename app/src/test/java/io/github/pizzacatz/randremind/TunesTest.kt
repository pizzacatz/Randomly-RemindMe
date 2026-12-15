package io.github.pizzacatz.randremind

import io.github.pizzacatz.randremind.data.*
import org.junit.Assert.*
import org.junit.Test

class TunesTest {
    @Test fun `every tune can be felt and is not too long`() = TUNES.forEach { t ->
        assertEquals(t.name, 0, t.timings.size % 2)
        assertEquals(t.name, 0L, t.timings[0])
        t.timings.drop(1).forEach { assertTrue("${t.name} has a step of $it ms", it >= 60) }
        assertTrue("${t.name} lasts ${t.timings.sum()} ms", t.timings.sum() <= 6500)
    }
    @Test fun `names are unique`() {
        val all = TUNES.map { it.name } + VIBRATIONS.map { it.first }
        assertEquals(all.size, all.toSet().size)
    }
    @Test fun `shave and a haircut waits before two bits`() =
        assertEquals(listOf<Long>(0, 255, 85, 110, 60, 110, 60, 255, 85, 255, 425, 255, 85, 255), TUNES.first { it.name == "Shave and a Haircut" }.timings)
    @Test fun `a reminder finds its tune`() {
        val r = Reminder(vibrate = "Tetris")
        assertTrue(AppData().vibration(r).size > 30)
        assertEquals("Tetris", AppData().vibrationName(r))
    }
    @Test fun `pattern 1 is the original one`() =
        assertEquals(listOf<Long>(0, 250, 200, 250, 150, 150, 75, 150, 75, 150), AppData().vibration(Reminder(vibrate = "Pattern 1")))
}
