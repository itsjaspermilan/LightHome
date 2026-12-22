package dev.lighthome

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch

private const val EdgeScrollZonePx = 120
private const val EdgeScrollStepPx = 28f

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(
    apps: List<AppEntry>,
    hidden: Set<String>,
    onToggle: (AppEntry) -> Unit,
    onMove: (fromKey: String, toKey: String) -> Unit,
    dotsEnabled: Boolean,
    listenerGranted: Boolean,
    onDotsToggle: (Boolean) -> Unit,
    onNotificationAccess: () -> Unit,
    onWallpaper: () -> Unit,
    onDisplay: () -> Unit,
    onBack: () -> Unit,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val currentOnMove by rememberUpdatedState(onMove)

    // Same capacity logic as the home pager: window height minus safe-drawing insets.
    val density = LocalDensity.current
    val windowHeight = with(density) { LocalWindowInfo.current.containerSize.height.toDp() }
    val insets = WindowInsets.safeDrawing
    val homeHeight = windowHeight - with(density) { (insets.getTop(density) + insets.getBottom(density)).toDp() }
    val perPage = appsPerPage(homeHeight)
    val visibleApps = apps.filter { it.key !in hidden }
    val hiddenApps = apps.filter { it.key in hidden }
    val pages = paginate(visibleApps, perPage)

    var draggedKey by remember { mutableStateOf<String?>(null) }
    var dragDelta by remember { mutableFloatStateOf(0f) }
    // Index of the dragged item the last time we swapped; layout info is stale until it changes.
    var swappedFromIndex by remember { mutableStateOf(-1) }

    val appItem: @Composable LazyItemScope.(AppEntry) -> Unit = { app ->
        val dragging = app.key == draggedKey
        val elevation by animateDpAsState(if (dragging) 8.dp else 0.dp, label = "lift")
        val visible = app.key !in hidden

        Surface(
            shape = RoundedCornerShape(if (dragging) 28.dp else 12.dp),
            color = if (dragging) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainer
            },
            shadowElevation = elevation,
            modifier = Modifier
                .zIndex(if (dragging) 1f else 0f)
                .graphicsLayer { translationY = if (dragging) dragDelta else 0f }
                .then(if (dragging) Modifier else Modifier.animateItem()),
        ) {
            ListItem(
                headlineContent = {
                    Text(app.label, modifier = Modifier.alpha(if (visible) 1f else 0.5f))
                },
                leadingContent = {
                    Icon(
                        Icons.Filled.Menu,
                        contentDescription = "Drag to reorder ${app.label}",
                        modifier = Modifier
                            .size(40.dp)
                            .padding(8.dp)
                            .pointerInput(app.key) {
                                detectDragGestures(
                                    onDragStart = {
                                        draggedKey = app.key
                                        dragDelta = 0f
                                        swappedFromIndex = -1
                                    },
                                    onDragEnd = { draggedKey = null; dragDelta = 0f },
                                    onDragCancel = { draggedKey = null; dragDelta = 0f },
                                ) { change, amount ->
                                    change.consume()
                                    dragDelta += amount.y
                                    handleDrag(
                                        listState = listState,
                                        key = app.key,
                                        delta = dragDelta,
                                        swappedFromIndex = swappedFromIndex,
                                        onSwap = { target, from, newDelta ->
                                            currentOnMove(app.key, target)
                                            swappedFromIndex = from
                                            dragDelta = newDelta
                                        },
                                        onStaleCheck = { swappedFromIndex = -1 },
                                        onEdgeScroll = { step ->
                                            scope.launch { dragDelta += listState.scrollBy(step) }
                                        },
                                    )
                                }
                            },
                    )
                },
                trailingContent = {
                    Switch(
                        checked = visible,
                        onCheckedChange = { onToggle(app) },
                        thumbContent = if (visible) {
                            { Icon(Icons.Filled.Check, null, Modifier.size(SwitchDefaults.IconSize)) }
                        } else {
                            null
                        },
                    )
                },
                colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
            )
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("Settings") },
                subtitle = { Text("Choose and order your home apps") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            item(key = "header-system") { SectionHeader("Appearance") }
            item(key = "wallpaper") {
                SystemRow(
                    title = "Wallpaper & style",
                    summary = "Colors on this screen follow your wallpaper",
                    shape = topShape,
                    onClick = onWallpaper,
                )
            }
            item(key = "display") {
                SystemRow(
                    title = "Display & dark theme",
                    summary = "Open Android display settings",
                    shape = bottomShape,
                    onClick = onDisplay,
                )
            }
            item(key = "header-notif") { SectionHeader("Notifications") }
            item(key = "dots") {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.clickable {
                        if (dotsEnabled && !listenerGranted) onNotificationAccess() else onDotsToggle(!dotsEnabled)
                    },
                ) {
                    ListItem(
                        headlineContent = { Text("Notification dots") },
                        supportingContent = {
                            Text(
                                if (dotsEnabled && !listenerGranted) "Tap to grant notification access"
                                else "Show a count next to apps with notifications",
                            )
                        },
                        trailingContent = {
                            Switch(checked = dotsEnabled && listenerGranted, onCheckedChange = { onDotsToggle(it) })
                        },
                        colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                    )
                }
            }
            item(key = "header-preview") { SectionHeader("Home pages  ·  $perPage apps per page") }
            item(key = "preview") {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    // Bleed past the list's 16dp side padding so cards scroll edge to edge.
                    modifier = Modifier.layout { measurable, constraints ->
                        val extra = 32.dp.roundToPx()
                        val placeable = measurable.measure(constraints.copy(maxWidth = constraints.maxWidth + extra))
                        layout(constraints.maxWidth, placeable.height) { placeable.place(-extra / 2, 0) }
                    },
                ) {
                    itemsIndexed(pages) { i, page -> PagePreviewCard(i + 1, page) }
                    if (pages.isEmpty()) item { PagePreviewCard(1, emptyList()) }
                }
            }

            pages.forEachIndexed { index, page ->
                item(key = "header-page-$index") { SectionHeader("Page ${index + 1}  ·  ${page.size} apps") }
                items(page, key = { it.key }) { app -> appItem(app) }
            }
            if (hiddenApps.isNotEmpty()) {
                item(key = "header-hidden") { SectionHeader("Hidden  ·  not shown on home") }
                items(hiddenApps, key = { it.key }) { app -> appItem(app) }
            }
            item(key = "footer") { Spacer(Modifier.height(8.dp)) }
        }
    }
}

@Composable
private fun PagePreviewCard(number: Int, apps: List<AppEntry>) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.width(100.dp).aspectRatio(9f / 19.5f),
    ) {
        Box(Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 8.dp)) {
            Text(
                "$number",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopCenter),
            )
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                apps.forEach {
                    Text(
                        it.label,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    )
                }
            }
        }
    }
}

private val topShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp, bottomStart = 6.dp, bottomEnd = 6.dp)
private val bottomShape = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 28.dp, bottomEnd = 28.dp)

private fun handleDrag(
    listState: LazyListState,
    key: String,
    delta: Float,
    swappedFromIndex: Int,
    onSwap: (targetKey: String, fromIndex: Int, newDelta: Float) -> Unit,
    onStaleCheck: () -> Unit,
    onEdgeScroll: (Float) -> Unit,
) {
    val layout = listState.layoutInfo
    val item = layout.visibleItemsInfo.firstOrNull { it.key == key } ?: return
    if (item.index != swappedFromIndex) onStaleCheck() else return

    val center = item.offset + item.size / 2f + delta
    val target = layout.visibleItemsInfo.firstOrNull {
        it.key != key && it.key is String && !(it.key as String).startsWith("header") &&
            it.key != "wallpaper" && it.key != "display" && it.key != "footer" &&
            center >= it.offset && center <= it.offset + it.size
    }
    if (target != null) {
        onSwap(target.key as String, item.index, delta - (target.offset - item.offset))
        return
    }

    val top = layout.viewportStartOffset
    val bottom = layout.viewportEndOffset
    when {
        center < top + EdgeScrollZonePx -> onEdgeScroll(-EdgeScrollStepPx)
        center > bottom - EdgeScrollZonePx -> onEdgeScroll(EdgeScrollStepPx)
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp),
    )
}

@Composable
private fun SystemRow(title: String, summary: String, shape: RoundedCornerShape, onClick: () -> Unit) {
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        ListItem(
            headlineContent = { Text(title) },
            supportingContent = { Text(summary) },
            colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
        )
    }
}
