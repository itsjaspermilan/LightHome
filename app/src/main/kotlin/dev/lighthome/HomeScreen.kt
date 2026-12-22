package dev.lighthome

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ripple
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val RowHeight = 68.dp
private val BadgeRed = androidx.compose.ui.graphics.Color(0xFFE5484D)
private const val MaxAppsPerPage = 6

/** Number of app rows that fit in [availableHeight]; shared by the home pager and the settings preview. */
fun appsPerPage(availableHeight: androidx.compose.ui.unit.Dp): Int =
    (availableHeight / RowHeight).toInt().coerceIn(1, MaxAppsPerPage)

fun paginate(apps: List<AppEntry>, perPage: Int): List<List<AppEntry>> = apps.chunked(perPage)

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeScreen(
    apps: List<AppEntry>,
    resetSignal: Int,
    notifiedPackages: Map<String, Int>,
    onLaunch: (AppEntry) -> Unit,
    onOpenSettings: () -> Unit,
    onPullDownAtTop: () -> Unit,
    searchReveal: SearchReveal,
) {
    val pullDown by rememberUpdatedState(onPullDownAtTop)
    val threshold = with(LocalDensity.current) { EdgePullThreshold.toPx() }
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.6f))
            .combinedClickable(indication = null, interactionSource = null, onClick = {}, onLongClick = onOpenSettings)
            // Not safeDrawing: that includes the keyboard, and search's keyboard would resize the pages.
            .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))
            .padding(horizontal = 32.dp),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val pages = paginate(apps, appsPerPage(maxHeight))
            val pageCount = pages.size.coerceAtLeast(1)
            val pagerState = rememberPagerState(pageCount = { pageCount })

            LaunchedEffect(resetSignal) { pagerState.animateScrollToPage(0) }
            // If the pages are re-split mid-scroll (screen size or app list changed), land on a whole page.
            LaunchedEffect(pageCount, maxHeight) {
                if (!pagerState.isScrollInProgress && pagerState.currentPageOffsetFraction != 0f) {
                    pagerState.animateScrollToPage(pagerState.currentPage.coerceAtMost(pageCount - 1))
                }
            }

            val edgePull = remember(pagerState, threshold) {
                EdgePull(pagerState, threshold, searchReveal, onTop = { pullDown() })
            }

            VerticalPager(state = pagerState, modifier = Modifier.fillMaxSize().nestedScroll(edgePull)) { page ->
                Column(
                    Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    pages.getOrNull(page).orEmpty().forEach { app ->
                        AppRow(app, notifiedPackages[app.component.packageName] ?: 0, onLaunch, onOpenSettings)
                    }
                }
            }
            if (pageCount > 1) {
                PageDots(pageCount, pagerState.currentPage, Modifier.align(Alignment.CenterEnd))
            }
        }
    }
}

private val EdgePullThreshold = 56.dp

/**
 * Overscroll past the first page (down) pulls the notification shade once it passes [threshold]. Overscroll past
 * the last page (up) drags the search panel up with the finger, and releasing settles it open or closed.
 * Only gestures that start on that page count, so paging to an end and continuing doesn't trigger either.
 */
private class EdgePull(
    private val pager: PagerState,
    private val threshold: Float,
    private val search: SearchReveal,
    private val onTop: () -> Unit,
) : NestedScrollConnection {
    private var inGesture = false
    private var startedAtTop = false
    private var startedAtBottom = false
    private var pull = 0f
    private var fired = false

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput) return Offset.Zero
        if (!inGesture) {
            inGesture = true
            startedAtTop = !pager.canScrollBackward
            startedAtBottom = !pager.canScrollForward
            pull = 0f
            fired = false
        }
        // While the search panel is partly up, every movement drives it rather than the pager.
        if (search.progress > 0f) {
            search.dragBy(available.y)
            return Offset(0f, available.y)
        }
        return Offset.Zero
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || available.y == 0f) return Offset.Zero
        if (startedAtBottom && available.y < 0f) {
            search.dragBy(available.y)
            return Offset(0f, available.y)
        }
        if (fired) return Offset.Zero
        pull = if (pull != 0f && (pull > 0) != (available.y > 0)) available.y else pull + available.y
        if (startedAtTop && pull > threshold) {
            fired = true
            onTop()
        }
        return Offset.Zero
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        inGesture = false
        if (search.progress > 0f) {
            search.settle(available.y)
            return available
        }
        return Velocity.Zero
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AppRow(app: AppEntry, count: Int, onLaunch: (AppEntry) -> Unit, onLongPress: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "press",
    )

    // Only the text (plus a little padding) is tappable, not the full-width row.
    Box(Modifier.fillMaxWidth().height(RowHeight), contentAlignment = Alignment.Center) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .clip(RoundedCornerShape(20.dp))
                .combinedClickable(
                    interactionSource = interaction,
                    indication = ripple(),
                    onClick = { onLaunch(app) },
                    onLongClick = onLongPress,
                )
                .padding(horizontal = 16.dp, vertical = 6.dp),
        ) {
            Text(
                text = app.label,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (count > 0) {
                Box(
                    Modifier
                        .padding(start = 6.dp)
                        .height(20.dp)
                        .defaultMinSize(minWidth = 20.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(BadgeRed)
                        .padding(horizontal = 5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (count > 99) "99+" else count.toString(),
                        style = MaterialTheme.typography.labelMedium.copy(
                            lineHeight = 12.sp,
                            lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(
                                androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center,
                                androidx.compose.ui.text.style.LineHeightStyle.Trim.Both,
                            ),
                        ),
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                        color = androidx.compose.ui.graphics.Color.White,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun PageDots(count: Int, current: Int, modifier: Modifier = Modifier) {
    Column(
        modifier.padding(end = 4.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        repeat(count) { i ->
            Box(
                Modifier
                    .padding(vertical = 5.dp)
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(
                        if (i == current) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
                        },
                    ),
            )
        }
    }
}
