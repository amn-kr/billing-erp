package billingo.app

import androidx.lifecycle.viewModelScope
import billingo.app.data.Api
import billingo.app.data.ApiError
import billingo.app.data.AppModel
import billingo.app.data.AppVersion
import billingo.app.data.MemoryStore
import billingo.app.data.Notice
import billingo.app.data.Route
import billingo.app.data.Screen
import billingo.app.data.changes
import billingo.app.data.tooOld
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.buildJsonObject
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

/** The special states of design 7.4j, against a pretend server. */
@OptIn(ExperimentalCoroutinesApi::class)
class StatesTest {
    private lateinit var server: MockWebServer
    private val store = MemoryStore().apply { refreshToken = "R0" }
    private var plan = "trial"
    private var moved: String? = null
    private var permissions = """["settings.manage","sales.create"]"""
    private var minimum: String? = null
    private var refreshWorks = true
    /** the answers to the next saves of a bill; when used up, it is saved */
    private val saves = java.util.concurrent.LinkedBlockingQueue<MockResponse>()
    private val keys = java.util.concurrent.CopyOnWriteArrayList<String?>()

    private fun json(code: Int, body: String) = MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body)
    private fun refusal(code: String) = json(403, """{"message":"No.","code":"$code"}""")
    private fun me() = """{"user":{"id":"u1","name":"Asha","email":"asha@example.com"},"business":{"id":"b1","name":"Asha Traders","plan":"$plan","movedToPcOn":${moved?.let { "\"$it\"" }}},"role":"owner","permissions":$permissions,"memberships":[{"businessId":"b1","businessName":"Asha Traders","role":"owner"}]}"""

    @Before fun start() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = when {
                    request.path == "/api/me" -> json(200, me())
                    request.path == "/api/auth/refresh" -> if (refreshWorks) json(200, """{"accessToken":"A1","expiresIn":900,"refreshToken":"R1"}""") else json(401, """{"message":"Please sign in again."}""")
                    request.path!!.startsWith("/api/app-version") -> json(200, """{"latest":"1.2.0","download":"https://example.com/new.apk","minimum":${minimum?.let { "\"$it\"" }}}""")
                    request.path == "/api/sales" && request.method == "POST" -> { keys += request.getHeader("Idempotency-Key"); saves.poll() ?: json(200, """{"id":"s1","number":"INV-0001"}""") }
                    else -> json(200, "[]")
                }
            }
            start()
        }
    }

    @After fun stop() {
        runBlocking { models.forEach { it.viewModelScope.coroutineContext.job.cancelAndJoin() } }
        server.shutdown()
        Dispatchers.resetMain()
    }

    private val models = mutableListOf<AppModel>()
    private fun wait(what: String, ok: () -> Boolean) {
        val end = System.currentTimeMillis() + 5000
        while (!ok()) { if (System.currentTimeMillis() > end) throw AssertionError("still waiting: $what"); Thread.sleep(10) }
    }
    private fun opened(version: String = "") = AppModel(Api(server.url("/").toString(), store), store, version) { false }.also { models += it; wait("the first page") { it.screen !is Screen.Starting && !it.homeLoading } }

    @Volatile private var saved: String? = null
    @Volatile private var failed: ApiError? = null
    private fun AppModel.save() { saved = null; failed = null; viewModelScope.launch { try { saved = server.saveSale(buildJsonObject {}, "key-0001").number } catch (e: ApiError) { failed = e } } }

    @Test fun `a save without an answer can be sent again with the same key`() {
        val m = opened()
        saves += json(503, "{}")
        m.save()
        wait("the message") { m.notice == Notice.NotSaved }
        m.answer(again = true)
        wait("the save") { saved != null }
        assertEquals("INV-0001", saved)
        assertEquals(listOf("key-0001", "key-0001"), keys.toList())
        assertNull(m.notice)
    }

    @Test fun `go back gives the refusal to the page and sends nothing more`() {
        val m = opened()
        saves += json(500, "{}")
        m.save()
        wait("the message") { m.notice == Notice.NotSaved }
        m.answer()
        wait("the refusal") { failed != null }
        assertEquals(1, keys.size)
    }

    @Test fun `an answer the app cannot read is a refusal, not a crash, and is not sent twice`() {
        val m = opened()
        saves += json(200, "[1]")
        m.save()
        wait("the refusal") { failed != null }
        assertEquals(Api.BAD_ANSWER, failed?.code)
        assertNull(m.notice)
    }

    @Test fun `only the owner may do this`() {
        val m = opened()
        saves += refusal("ask_owner")
        m.save()
        wait("the refusal") { failed != null }
        assertEquals(Notice.AskOwner, m.notice)
        assertTrue(m.screen is Screen.Home)
    }

    @Test fun `a shop on a PC opens for looking, and nothing is made or changed`() {
        moved = "2026-12-20T10:00:00.000Z"
        val m = opened()
        assertTrue(m.viewOnly)
        m.open(Route.SaleBills)
        assertEquals(1, m.stack.size)
        m.open(Route.PartyForm(null))
        assertEquals(1, m.stack.size)
        assertEquals(Notice.OnPc, m.notice)
    }

    @Test fun `books moved to a PC while the app is open`() {
        val m = opened()
        assertFalse(m.viewOnly)
        saves += refusal("moved_to_pc")
        m.save()
        wait("the refusal") { failed != null }
        assertTrue(m.viewOnly)
        assertEquals(Notice.OnPc, m.notice)
    }

    @Test fun `the owner reset the password while the app is open`() {
        val m = opened()
        saves += refusal("change_password")
        m.save()
        wait("the page") { m.screen is Screen.SignedOut }
        assertEquals(Screen.SignedOut(reset = true), m.screen)
        assertNull(store.refreshToken)
        m.toSignIn()
        assertEquals(Screen.SignIn, m.screen)
    }

    @Test fun `a sign-in that ended, while open and when opening`() {
        val m = opened()
        refreshWorks = false
        saves += json(401, """{"message":"Your session has expired."}""")
        m.save()
        wait("the page") { m.screen is Screen.SignedOut }
        assertEquals(Screen.SignedOut(reset = false), m.screen)
        store.refreshToken = "R1"
        assertEquals(Screen.SignedOut(reset = false), opened().screen)
    }

    @Test fun `someone removed from the shop is told so`() {
        val m = opened()
        saves += refusal("removed")
        m.save()
        wait("the page") { m.screen is Screen.Starting }
        assertEquals("removed", (m.screen as Screen.Starting).problem?.code)
    }

    @Test fun `an ended trial is told once, to those who may choose a plan`() {
        plan = "expired"
        val m = opened()
        assertTrue(m.trialEnded)
        m.viewBooks()
        m.resume(); wait("Home") { m.screen is Screen.Home }
        assertFalse(m.trialEnded)
        permissions = """["sales.create"]"""
        assertFalse(opened().trialEnded)
    }

    @Test fun `a version older than the oldest allowed must be updated`() {
        minimum = "1.1.0"
        val m = opened("1.0.24")
        wait("the page") { m.mustUpdate != null }
        assertEquals("https://example.com/new.apk", m.mustUpdate)
        assertFalse(tooOld("1.1.0", AppVersion(latest = "1.2.0", download = "x", minimum = "1.1.0")))
        assertFalse(tooOld("1.0.0", AppVersion(latest = "1.2.0", download = "x")))
        // nothing to download: the app stays open
        assertFalse(tooOld("1.0.0", AppVersion(minimum = "1.1.0")))
    }

    @Test fun `lists stay open and forms close in a view-only shop`() {
        assertTrue(changes(Route.Sale)); assertTrue(changes(Route.Quotes(pick = true))); assertTrue(changes(Route.Receive()))
        assertFalse(changes(Route.Quotes())); assertFalse(changes(Route.Bill("1", "INV-1"))); assertFalse(changes(Route.Reports))
    }
}
