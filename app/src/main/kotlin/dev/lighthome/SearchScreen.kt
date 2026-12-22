package dev.lighthome

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** Search across every launchable app, including ones hidden from the home pages. Enter opens the top match. */
@Composable
fun SearchScreen(
    apps: List<AppEntry>,
    notifiedPackages: Map<String, Int>,
    reveal: SearchReveal,
    onLaunch: (AppEntry) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val results = remember(apps, query) { search(apps, query) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    // The keyboard only comes up once the panel has settled fully open, and drops as soon as it is dragged.
    val open by remember { derivedStateOf { reveal.progress >= 1f } }
    LaunchedEffect(open) {
        if (open) {
            focus.requestFocus()
            keyboard?.show()
        } else {
            keyboard?.hide()
        }
    }
    val dismissDrag = remember(reveal) { DismissDrag(reveal) }
    val dragState = rememberDraggableState { reveal.dragBy(it) }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.6f))
            .nestedScroll(dismissDrag)
            .draggable(dragState, Orientation.Vertical, onDragStopped = { reveal.settle(it) })
            .safeDrawingPadding()
            .imePadding()
            .padding(horizontal = 32.dp),
    ) {
        Box(
            Modifier
                .padding(top = 24.dp, bottom = 8.dp)
                .fillMaxWidth()
                .height(56.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(28.dp))
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            val textStyle = MaterialTheme.typography.titleLarge.copy(textAlign = TextAlign.Center)
            if (query.isEmpty()) {
                Text("Search apps", style = textStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                textStyle = textStyle.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Go,
                ),
                keyboardActions = KeyboardActions(onGo = { results.firstOrNull()?.let(onLaunch) ?: reveal.close() }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        }
        if (results.isEmpty()) {
            Text(
                "No apps match",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
            )
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(vertical = 8.dp)) {
            items(results, key = { it.key }) { app ->
                AppRow(app, notifiedPackages[app.component.packageName] ?: 0, onLaunch, onLongPress = {})
            }
        }
    }
}

/** Names starting with the query first, then a word starting with it, then any match; each group alphabetical. */
private fun search(apps: List<AppEntry>, query: String): List<AppEntry> {
    val q = query.trim().lowercase()
    val sorted = apps.sortedBy { it.label.lowercase() }
    if (q.isEmpty()) return sorted
    return sorted
        .mapNotNull { app ->
            val label = app.label.lowercase()
            val rank = when {
                label.startsWith(q) -> 0
                label.split(' ', '-', '.').any { it.startsWith(q) } -> 1
                q in label -> 2
                else -> return@mapNotNull null
            }
            rank to app
        }
        .sortedBy { it.first }
        .map { it.second }
}

/**
 * How far the search panel is pulled up over the home pages: 0 is hidden, 1 is fully open.
 * Drags move it directly; [settle] springs it to whichever end the release points at.
 */
@Stable
class SearchReveal(private val scope: CoroutineScope) {
    var progress by mutableFloatStateOf(0f)
        private set
    var height = 1f
    private var settling: Job? = null

    /** [dy] in pixels, positive when the finger moves down. */
    fun dragBy(dy: Float) {
        settling?.cancel()
        progress = (progress - dy / height).coerceIn(0f, 1f)
    }

    /** [velocityY] in pixels per second, positive downwards. */
    fun settle(velocityY: Float) {
        val target = when {
            velocityY < -FlingVelocity -> 1f
            velocityY > FlingVelocity -> 0f
            else -> if (progress > 0.5f) 1f else 0f
        }
        animateTo(target, -velocityY / height)
    }

    fun close() = animateTo(0f)

    fun snapClosed() {
        settling?.cancel()
        progress = 0f
    }

    private fun animateTo(target: Float, velocity: Float = 0f) {
        settling?.cancel()
        if (progress == target) return
        settling = scope.launch {
            animate(progress, target, velocity, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow)) { value, _ ->
                progress = value
            }
        }
    }

    private companion object {
        const val FlingVelocity = 1200f
    }
}

/** Pulling down while the results are scrolled to the top drags the panel back down to the last home page. */
private class DismissDrag(private val reveal: SearchReveal) : NestedScrollConnection {
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || reveal.progress >= 1f) return Offset.Zero
        reveal.dragBy(available.y)
        return Offset(0f, available.y)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
        reveal.dragBy(available.y)
        return Offset(0f, available.y)
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (reveal.progress >= 1f) return Velocity.Zero
        reveal.settle(available.y)
        return available
    }
}
