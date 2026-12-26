package billingo.app.ui.settings

import billingo.app.data.BackupStatus
import billingo.app.ui.parts.Format
import billingo.app.ui.salesman.SmMaths
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/** Google Drive Backup: what the server's answer means for the page. */
object BackupMaths {
    /** [First]: connected, the first full copy is on its way. [Retrying] turns into [Failing] after the server's 15 minutes. */
    enum class State { NotSetUp, NotConnected, Off, Reconnect, Failing, Retrying, First, Working }

    fun state(s: BackupStatus): State {
        val d = s.drive
        return when {
            !s.keySet || !s.driveSetUp -> State.NotSetUp
            d == null || !d.connected -> State.NotConnected
            !d.enabled -> State.Off
            d.reconnect -> State.Reconnect
            d.failingSince != null -> if (minutes(d.failingSince, s.now) >= s.failMinutes) State.Failing else State.Retrying
            d.lastOkAt == null || d.lastSnapshotAt == null -> State.First
            else -> State.Working
        }
    }

    /** only from a place that is on, can be read and has a full copy */
    fun canRestore(s: BackupStatus) = state(s) in setOf(State.Working, State.Retrying, State.Failing) && s.drive?.lastSnapshotAt != null

    /** Where backups go after Google Drive is switched on or off; a computer's folder chosen on the web stays. */
    fun dest(now: String?, driveOn: Boolean): String? {
        val pc = now == "local" || now == "both"
        return if (driveOn) (if (pc) "both" else "drive") else if (pc) "local" else null
    }

    fun spaceLow(s: BackupStatus) = s.space.limitMb > 0 && s.space.usedMb * 100L >= s.space.limitMb * 85L

    /** "2026-12-26T13:09:00.000Z" → "26 Dec 2026, 6:39 pm" in India; empty when it can't be read. */
    fun at(iso: String?, hindi: Boolean): String {
        val t = iso?.let(::time) ?: return ""
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("Asia/Kolkata") }.format(t)
        return Format.date(day, hindi) + ", " + SmMaths.clock(iso, hindi)
    }

    private fun minutes(from: String, to: String): Long { val a = time(from); val b = time(to); return if (a == null || b == null) 0 else (b - a) / 60_000 }
    private fun time(iso: String): Long? = try {
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(iso.take(19))?.time
    } catch (_: java.text.ParseException) { null }
}
