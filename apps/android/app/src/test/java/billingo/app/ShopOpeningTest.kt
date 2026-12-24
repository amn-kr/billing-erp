package billingo.app

import billingo.app.ui.start.shutterUp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Shop Opening picture (owner, 24 Dec 2026): the shutter opens once and never closes again. */
class ShopOpeningTest {
    @Test fun `the shutter only goes up, and stays up however long the wait is`() {
        val up = (0..1800).map { shutterUp(it / 10f) }
        assertEquals(0f, up.first(), 0f)
        assertTrue(up.zipWithNext().all { (a, b) -> b >= a })
        assertTrue(up.drop(20).all { it >= 0.999f })
    }
}
