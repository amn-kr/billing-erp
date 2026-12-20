package billingo.app

import billingo.app.data.Me
import billingo.app.data.MeUser
import billingo.app.data.Route
import billingo.app.data.Screen
import billingo.app.ui.parts.Page
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** Which changes move the screen (Motion.kt): a new key slides or fades, the same key only shows newer data. */
class PageTest {
    private val me = Me(MeUser("u1", "Asha", "asha@example.com"))
    private val home = Screen.Home(me)

    @Test fun newerDataOnTheSamePageDoesNotMove() {
        assertEquals(Page(home, null, 0).key, Page(Screen.Home(me.copy(role = "owner")), null, 0).key)
        assertEquals(Page(Screen.Starting(), null, 0).key, Page(Screen.Starting(billingo.app.data.ApiError(0, "")), null, 0).key)
    }

    @Test fun anotherPageMoves() {
        val bills = Page(home, Route.SaleBills, 1).key
        assertNotEquals(Page(home, null, 0).key, bills)
        assertNotEquals(bills, Page(home, Route.Bill("b1", "INV-1"), 2).key)
        assertNotEquals(Page(home, Route.Bill("b1", "INV-1"), 2).key, Page(home, Route.Bill("b2", "INV-2"), 2).key)
        // the same party opened again from its own bill is a page of its own
        assertNotEquals(Page(home, Route.Party("p1", "Asha"), 1).key, Page(home, Route.Party("p1", "Asha"), 3).key)
    }
}
