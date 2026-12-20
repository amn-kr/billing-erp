package billingo.app.ui.parts

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.currentCompositeKeyHash
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import billingo.app.data.ApiError

/** One screen's data from the server: loading, ready, or refused (with why). */
class Loaded<T> {
    var data by mutableStateOf<T?>(null)
        internal set
    var problem by mutableStateOf<ApiError?>(null)
        internal set
    var loading by mutableStateOf(true)
        internal set
    internal var again by mutableIntStateOf(0)
    /** the [again] last answered */
    internal var seen = 0
    /** ask the server again (pull down, Try Again, internet back) */
    fun reload() { again++ }
}

/**
 * What an open page has loaded, kept while another page is on top of it: coming back shows it at once
 * (and at the same place in the list), and the server is asked again quietly. Closing the page drops it.
 */
val LocalKept = staticCompositionLocalOf<MutableMap<Any, Loaded<*>>?> { null }

/**
 * Loads [get] when the screen opens and again on [Loaded.reload], when [key] changes (other data: starts
 * empty) or when [version] goes up (the same data, changed: the old stays until the new comes).
 */
@Composable
fun <T> load(vararg key: Any?, version: Int = 0, get: suspend () -> T): Loaded<T> {
    val kept = LocalKept.current
    val place = currentCompositeKeyHash
    @Suppress("UNCHECKED_CAST")
    val l = remember(*key) { (kept?.getOrPut(place to key.toList()) { Loaded<T>() } ?: Loaded<T>()) as Loaded<T> }
    LaunchedEffect(l.again, version, *key) {
        // asked for by hand, or nothing to show yet: the loading signs; otherwise quietly
        l.loading = l.data == null || l.again != l.seen
        try { l.data = get(); l.problem = null } catch (e: ApiError) { l.problem = e } finally { l.loading = false; l.seen = l.again }
    }
    return l
}
