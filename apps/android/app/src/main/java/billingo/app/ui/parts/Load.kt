package billingo.app.ui.parts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import billingo.app.R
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
import billingo.app.data.Rights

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

/** What the signed-in person may do; the pages leave out what the server would refuse. Set once, around every page. */
val LocalCan = staticCompositionLocalOf { Rights.All }

/** What is true around every page (design 7.4j): shown as banners under the page's title. */
data class Around(val offline: Boolean = false, val viewOnly: Boolean = false, val onRetry: () -> Unit = {}, val onHome: () -> Unit = {})
val LocalAround = staticCompositionLocalOf { Around() }

/** No Internet and View Only, under the title of every page above Home. */
@Composable
fun Notices() {
    val a = LocalAround.current
    if (!a.offline && !a.viewOnly) return
    Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (a.offline) Banner(BannerKind.Offline, stringResource(R.string.offline_title), stringResource(R.string.offline_text), stringResource(R.string.st_retry), a.onRetry)
        if (a.viewOnly) Banner(BannerKind.ViewOnly, stringResource(R.string.st_view), stringResource(R.string.st_view_text))
    }
}

/**
 * May this person change this document? Everyone their own; someone else's only with "Edit all". A document's
 * page doesn't say whose it is, so [mine] asks the list, and only for a person who needs it.
 */
@Composable
fun mayEdit(id: String, version: Int = 0, mine: suspend () -> Boolean?): Boolean {
    val can = LocalCan.current
    if (can("sales.edit_all")) return true
    return load("mine", id, version = version) { mine() ?: false }.data == true
}
