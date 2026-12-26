package billingo.app

import androidx.lifecycle.viewModelScope
import billingo.app.data.Api
import billingo.app.data.AppModel
import billingo.app.data.Me
import billingo.app.data.MeBusiness
import billingo.app.data.MeUser
import billingo.app.data.Membership
import billingo.app.data.MemoryStore
import billingo.app.data.MyInvite
import billingo.app.data.Screen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The two pages between Sign In and Home: Choose A New Password and Join This Shop, against a pretend server. */
@OptIn(ExperimentalCoroutinesApi::class)
class JoinTest {
    private lateinit var server: MockWebServer
    private val store = MemoryStore()
    private var temporary = false
    private var shop = false
    private var invited = false
    /** the first /me after a change gets no useful answer */
    private var meFails = false
    private val sent = java.util.concurrent.CopyOnWriteArrayList<Pair<String, String>>()

    private fun json(code: Int, body: String) = MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body)
    private val tokens = """{"accessToken":"A1","expiresIn":900,"refreshToken":"R1","refreshExpires":"2027-01-18T10:00:00.000Z"}"""
    private fun me() = """{"user":{"id":"u1","name":"","email":"ravi@example.com","mustChangePassword":$temporary},"business":${if (shop) """{"id":"b1","name":"Asha Traders","features":[]}""" else "null"},"role":null,"permissions":[],"memberships":${if (shop) """[{"businessId":"b1","businessName":"Asha Traders","role":"owner"}]""" else "[]"},"invites":${if (invited) """[{"id":"i1","businessName":"Sharma Traders","role":"billing_staff","name":"Ravi"}]""" else "[]"}}"""

    @Before fun start() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val body = request.body.readUtf8()
                    sent += request.path!! to body
                    return when (request.path) {
                        "/api/me" -> if (meFails) json(500, "{}") else json(200, me())
                        "/api/auth/login", "/api/auth/refresh" -> json(200, tokens)
                        "/api/auth/change-password" -> when {
                            "\"current\":\"temp-1234\"" !in body -> json(400, """{"message":"The current password is wrong.","field":"current"}""")
                            "\"password\":\"temp-1234\"" in body -> json(400, """{"message":"Choose a new password, not the temporary one.","field":"password"}""")
                            else -> { temporary = false; MockResponse().setResponseCode(204) }
                        }
                        "/api/invites/i1/accept" -> if (invited) { invited = false; shop = true; json(200, tokens) } else json(404, """{"message":"This invite is no longer open."}""")
                        else -> json(200, "[]")
                    }
                }
            }
            start()
        }
    }

    /** Home goes on loading after a test has its answer: end that first, or it fails in the next test (seen on GitHub, not here). */
    @After fun stop() {
        runBlocking { models.forEach { it.viewModelScope.coroutineContext.job.cancelAndJoin() } }
        server.shutdown()
        Dispatchers.resetMain()
    }

    private val models = mutableListOf<AppModel>()
    private fun model() = AppModel(Api(server.url("/").toString(), store), store) { false }.also { models += it }
    private fun wait(what: String, ok: () -> Boolean) {
        val end = System.currentTimeMillis() + 5000
        while (!ok()) { if (System.currentTimeMillis() > end) throw AssertionError("still waiting: $what"); Thread.sleep(10) }
    }
    private fun AppModel.done() = wait("the answer") { !busy }
    private fun signedIn(password: String = "temp-1234") = model().apply { signIn("ravi@example.com", password); done() }

    @Test fun `after a temporary password their own is chosen first, without typing the temporary one again`() {
        temporary = true; invited = true
        val m = signedIn()
        assertEquals(Screen.NewPassword(ask = false), m.screen)
        m.newPassword("", "short", "short"); m.done()
        assertEquals(AppModel.SHORT_PASSWORD, m.problem?.code)
        m.newPassword("", "long enough 1", "long enough 2"); m.done()
        assertEquals(AppModel.NOT_THE_SAME, m.problem?.code)
        m.newPassword("", "temp-1234", "temp-1234"); m.done()
        assertEquals(AppModel.STILL_TEMPORARY, m.problem?.code)
        m.newPassword("", "long enough 1", "long enough 1"); m.done()
        assertNull(m.problem)
        // then the invite
        assertTrue(m.screen is Screen.Join)
    }

    @Test fun `when the app was closed in between, the temporary password is asked for`() {
        temporary = true; shop = true; store.refreshToken = "R0"
        val m = model()
        wait("the page") { m.screen is Screen.NewPassword }
        assertEquals(Screen.NewPassword(ask = true), m.screen)
        m.newPassword("", "long enough 1", "long enough 1"); m.done()
        assertEquals(AppModel.NEED_TEMPORARY, m.problem?.code)
        m.newPassword("wrong one", "long enough 1", "long enough 1"); m.done()
        assertEquals(AppModel.WRONG_TEMPORARY, m.problem?.code)
        m.newPassword("temp-1234", "long enough 1", "long enough 1"); m.done()
        assertTrue(m.screen is Screen.Home)
    }

    @Test fun `joining needs a name and opens the shop`() {
        invited = true
        val m = signedIn("own password")
        assertEquals("Sharma Traders", (m.screen as Screen.Join).invite.businessName)
        m.join("  "); m.done()
        assertEquals(AppModel.NEED_NAME, m.problem?.code)
        m.join(" Ravi Kumar "); m.done()
        assertTrue(m.screen is Screen.Home)
        assertEquals("""{"name":"Ravi Kumar"}""", sent.first { it.first.endsWith("/accept") }.second)
    }

    @Test fun `a cancelled invite says so and stays on the page`() {
        invited = true
        val m = signedIn("own password")
        invited = false
        m.join("Ravi"); m.done()
        assertEquals(AppModel.INVITE_GONE, m.problem?.code)
        assertTrue(m.screen is Screen.Join)
    }

    @Test fun `not now opens their own shop, and signing out forgets the sign-in`() {
        invited = true; shop = true
        val m = signedIn("own password")
        assertTrue(m.screen is Screen.Join)
        m.notNow()
        assertTrue(m.screen is Screen.Home)
        m.signOut(); m.done()
        assertEquals(Screen.SignIn, m.screen)
        assertNull(store.refreshToken)
    }

    @Test fun `a lost answer after the password is saved offers Try Again, not the same form`() {
        temporary = true; shop = true
        val m = signedIn()
        meFails = true
        m.newPassword("", "long enough 1", "long enough 1"); m.done()
        assertTrue((m.screen as Screen.Starting).problem != null)
        meFails = false
        m.resume(); wait("Home") { m.screen is Screen.Home }
        assertFalse(temporary)
    }

    @Test fun `someone with a shop sees an invite when signing in, not each time the app opens`() {
        val user = MeUser("u1", "Asha", "asha@example.com")
        val invite = MyInvite("i1", "Sharma Traders", "field_salesman")
        val none = Me(user, invites = listOf(invite))
        val own = none.copy(business = MeBusiness("b1", "Asha Traders"), memberships = listOf(Membership("b1", "Asha Traders", role = "owner"), Membership("b2", "Asha Mart", role = "owner")))
        assertTrue(AppModel.firstScreen(none, choose = false, knowsPassword = false) is Screen.Join)
        assertTrue(AppModel.firstScreen(own, choose = true, knowsPassword = false) is Screen.Join)
        assertTrue(AppModel.firstScreen(own, choose = false, knowsPassword = false) is Screen.Home)
        assertTrue(AppModel.firstScreen(own.copy(invites = emptyList()), choose = true, knowsPassword = false) is Screen.Choose)
        assertEquals(Screen.NewPassword(false), AppModel.firstScreen(own.copy(user = user.copy(mustChangePassword = true)), choose = true, knowsPassword = true))
    }
}
