package billingo.app.ui.parts

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import billingo.app.data.Route
import billingo.app.data.Screen
import billingo.app.ui.theme.Colours
import billingo.app.ui.theme.Colours.see

/*
 * How the app moves (owner, 20 Dec 2026): nothing jumps in or out. A page slides in from the right and
 * back out to the right, the page under it follows a little; sheets rise, the side menu slides in from
 * the left, boxes fade. Short, so it never feels slow. With Android's "Remove animations" all of it is off.
 */
private const val PAGE_MS = 300
private const val OPEN_MS = 240
private const val CLOSE_MS = 180

/** What fills the screen: a start screen, Home, or the page on top of it ([depth] pages up from Home). */
data class Page(val screen: Screen, val route: Route?, val depth: Int) {
    /** the same key = the same page with newer data, so nothing moves */
    val key: String = when {
        screen !is Screen.Home -> screen::class.java.simpleName
        route == null -> "home:${screen.me.business?.id}"
        else -> "$depth:$route"
    }
}

/** Deeper: from the right, over the old page. Back: the old page leaves to the right. Otherwise one fades into the other. */
fun AnimatedContentTransitionScope<Page>.pageMove(): ContentTransform {
    val from = initialState
    val to = targetState
    val home = from.screen is Screen.Home && to.screen is Screen.Home
    val move = tween<androidx.compose.ui.unit.IntOffset>(PAGE_MS, easing = FastOutSlowInEasing)
    val t = when {
        home && to.depth > from.depth -> slideInHorizontally(move) { it } togetherWith slideOutHorizontally(move) { -it / 4 }
        home && to.depth < from.depth -> slideInHorizontally(move) { -it / 4 } togetherWith slideOutHorizontally(move) { it }
        else -> fadeIn(tween(OPEN_MS)) togetherWith fadeOut(tween(OPEN_MS))
    }
    t.targetContentZIndex = to.depth.toFloat()
    return t
}

/** A page on its way out takes no more taps, so a quick second tap can't open or close something twice. */
fun Modifier.still(on: Boolean): Modifier = if (!on) this else pointerInput(Unit) {
    awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } }
}

/** For the [Dim] inside a [Pop]: whether it is open (it stays a moment longer to close smoothly). */
private val LocalPop = staticCompositionLocalOf<MutableTransitionState<Boolean>?> { null }

/** Inside a [Dim]: closes it smoothly, then does what was asked. */
val LocalClose = staticCompositionLocalOf<(() -> Unit) -> Unit> { { it() } }

/** Shows [content] (a [Dim]) while [open], and lets it close smoothly, whatever closed it. */
@Composable
fun Pop(open: Boolean, content: @Composable () -> Unit) {
    val state = remember { MutableTransitionState(false) }
    state.targetState = open
    if (state.currentState || state.targetState) CompositionLocalProvider(LocalPop provides state, content = content)
}

/**
 * The dimmed layer behind a sheet or a confirm box (.dim): tapping outside closes it (owner,
 * 17 Nov 2026), and so does Back. Put it last in a screen's Box so it covers everything.
 * [canClose] is false while something is being saved.
 */
@Composable
fun Dim(onDismiss: () -> Unit, centre: Boolean = false, left: Boolean = false, canClose: Boolean = true, content: @Composable BoxScope.() -> Unit) {
    val pop = LocalPop.current
    val own = remember { MutableTransitionState(false) }
    // what to do once it has closed; null = open
    var after by remember { mutableStateOf<(() -> Unit)?>(null) }
    if (pop == null) own.targetState = after == null
    val state = pop ?: own
    val shown by rememberTransition(state, label = "dim").animateFloat({ tween(if (targetState) OPEN_MS else CLOSE_MS, easing = FastOutSlowInEasing) }, label = "shown") { if (it) 1f else 0f }
    val dismiss by rememberUpdatedState(onDismiss)
    val close = remember(pop) { { act: () -> Unit -> if (pop != null) act() else if (after == null) after = act } }
    val closed = state.isIdle && !state.currentState
    LaunchedEffect(closed, after) {
        val act = after
        // still here afterwards (the screen kept it open): it comes back
        if (closed && act != null) { act(); after = null }
    }
    BackHandler(enabled = canClose && state.targetState) { close { dismiss() } }
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind { drawRect(see(Colours.Text, 0.45f * shown)) }
            .still(!state.targetState)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { if (canClose) close { dismiss() } },
        contentAlignment = when { centre -> Alignment.Center; left -> Alignment.TopStart; else -> Alignment.BottomCenter },
    ) {
        Box(
            Modifier.graphicsLayer {
                when {
                    centre -> { alpha = shown; scaleX = 0.94f + 0.06f * shown; scaleY = scaleX }
                    left -> translationX = -size.width * (1f - shown)
                    else -> translationY = size.height * (1f - shown)
                }
            },
        ) {
            // what is inside may open a sheet of its own
            CompositionLocalProvider(LocalPop provides null, LocalClose provides close) { content() }
        }
    }
}
