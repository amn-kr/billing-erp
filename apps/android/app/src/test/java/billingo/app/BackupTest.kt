package billingo.app

import billingo.app.data.Api
import billingo.app.data.BackupPlace
import billingo.app.data.BackupSpace
import billingo.app.data.BackupStatus
import billingo.app.data.MemoryStore
import billingo.app.ui.settings.BackupMaths
import billingo.app.ui.settings.BackupMaths.State
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Google Drive Backup (step 8.10, part 4). */
class BackupTest {
    private val good = BackupPlace(enabled = true, connected = true, account = "owner@gmail.com", lastOkAt = "2026-12-26T13:00:00.000Z", lastSnapshotAt = "2026-12-25T18:31:00.000Z")
    private fun status(d: BackupPlace?) = BackupStatus(keySet = true, driveSetUp = true, dest = "drive", drive = d, now = "2026-12-26T13:20:00.000Z")

    @Test fun `what the page says for each answer of the server`() {
        fun of(d: BackupPlace?) = BackupMaths.state(status(d))
        assertEquals(State.Working, of(good))
        assertEquals(State.NotSetUp, BackupMaths.state(status(good).copy(keySet = false)))
        assertEquals(State.NotSetUp, BackupMaths.state(status(good).copy(driveSetUp = false)))
        assertEquals(State.NotConnected, of(null))
        assertEquals(State.NotConnected, of(good.copy(connected = false)))
        assertEquals(State.Off, of(good.copy(enabled = false)))
        assertEquals(State.Reconnect, of(good.copy(reconnect = true, failingSince = "2026-12-26T13:19:00.000Z")))
        // red only after the server's 15 minutes
        assertEquals(State.Retrying, of(good.copy(failingSince = "2026-12-26T13:06:00.000Z")))
        assertEquals(State.Failing, of(good.copy(failingSince = "2026-12-26T13:05:00.000Z")))
        assertEquals(State.First, of(good.copy(lastOkAt = null)))
        assertEquals(State.First, of(good.copy(lastSnapshotAt = null)))
    }

    @Test fun `a restore needs a full copy at a place that is on`() {
        assertTrue(BackupMaths.canRestore(status(good)))
        assertTrue(BackupMaths.canRestore(status(good.copy(failingSince = "2026-12-26T13:06:00.000Z"))))
        assertFalse(BackupMaths.canRestore(status(good.copy(lastSnapshotAt = null))))
        assertFalse(BackupMaths.canRestore(status(good.copy(enabled = false))))
        assertFalse(BackupMaths.canRestore(status(null)))
        assertFalse(BackupMaths.canRestore(status(good.copy(reconnect = true))))
    }

    @Test fun `switching Google Drive never touches the computer's folder`() {
        assertEquals("drive", BackupMaths.dest(null, true)); assertEquals("drive", BackupMaths.dest("drive", true))
        assertEquals("both", BackupMaths.dest("local", true)); assertEquals("both", BackupMaths.dest("both", true))
        assertNull(BackupMaths.dest("drive", false)); assertNull(BackupMaths.dest(null, false))
        assertEquals("local", BackupMaths.dest("both", false)); assertEquals("local", BackupMaths.dest("local", false))
    }

    @Test fun `times are India's, and the space warning starts at 85 percent`() {
        assertEquals("26 Dec 2026, 6:30 pm", BackupMaths.at("2026-12-26T13:00:00.000Z", false))
        assertEquals("26 Dec 2026, 12:01 am", BackupMaths.at("2026-12-25T18:31:00.000Z", false))
        assertEquals("", BackupMaths.at(null, false)); assertEquals("", BackupMaths.at("soon", false))
        assertTrue(BackupMaths.spaceLow(status(good).copy(space = BackupSpace(425, 500))))
        assertFalse(BackupMaths.spaceLow(status(good).copy(space = BackupSpace(424, 500)))); assertFalse(BackupMaths.spaceLow(status(good)))
    }

    private fun json(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)

    @Test fun `the calls`() = runTest {
        val server = MockWebServer().apply { start() }
        try {
            val api = Api(server.url("/").toString(), MemoryStore())
            // the server's own shape, with parts the phone doesn't use
            server.enqueue(json("""{"keySet":true,"driveSetUp":true,"dest":null,"drive":null,"local":null,"snapshot":{"lastAt":null},"space":{"usedMb":38,"limitMb":500},"failMinutes":15,"now":"2026-12-26T13:20:00.000Z"}"""))
            assertNull(api.backupTo(null).dest)
            server.takeRequest().let { assertEquals("PUT", it.method); assertEquals("/api/backup/destination", it.path); assertEquals("""{"dest":null}""", it.body.readUtf8()) }

            server.enqueue(json("""{"url":"https://accounts.example/x"}"""))
            assertEquals("https://accounts.example/x", api.connectDrive())
            server.takeRequest().let { assertEquals("/api/backup/drive/connect", it.path); assertEquals("phone", it.getHeader("x-app-client")) }

            server.enqueue(json("""{"fullCopyAt":"2026-12-26T00:00:00.000Z","changes":3,"upTo":"2026-12-26T13:00:00.000Z","matches":true,"differences":[],"invoices":4,"parties":5,"items":6,"purchaseBills":1,"paymentsReceived":2,"salesTotalThisYear":"1250.00","from":"drive"}"""))
            assertEquals(4, api.checkBackup().invoices)
            server.takeRequest().let { assertEquals("/api/backup/test-restore", it.path); assertEquals("""{"from":"drive"}""", it.body.readUtf8()) }

            server.enqueue(json("""{"businessId":"b2","code":"BE-9","name":"Sharma"}"""))
            assertEquals("BE-9", api.restoreBackup().code)
            server.takeRequest().let { assertEquals("/api/backup/restore", it.path); assertEquals("""{"from":"drive","confirm":true}""", it.body.readUtf8()) }
        } finally { server.shutdown() }
    }
}
