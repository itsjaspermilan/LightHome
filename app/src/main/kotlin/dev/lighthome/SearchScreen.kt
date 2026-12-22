package dev.lighthome

import androidx.compose.foundation.background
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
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
    onLaunch: (AppEntry) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val results = remember(apps, query) { search(apps, query) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        focus.requestFocus()
        keyboard?.show()
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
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
                keyboardActions = KeyboardActions(onGo = { results.firstOrNull()?.let(onLaunch) ?: onDismiss() }),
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
