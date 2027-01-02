// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.apps.AppEntry

/**
 * Grid of all installed apps. With [selected] == null a tap launches the app;
 * otherwise the screen is a picker and a tap adds or removes the app as a tile.
 */
@Composable
fun AllAppsScreen(
    apps: List<AppEntry>,
    selected: Set<String>?,
    onClick: (AppEntry) -> Unit,
    onBack: () -> Unit,
    /** What the launcher does itself and offers as a tile; only where tiles are chosen. */
    functions: List<FunctionTile> = emptyList(),
    onFunction: (FunctionTile) -> Unit = {},
) {
    var query by rememberSaveable { mutableStateOf("") }
    val shown = remember(apps, query) {
        val q = query.trim()
        if (q.isEmpty()) apps else apps.filter { it.label.contains(q, ignoreCase = true) }
    }
    val names = functions.associateWith { stringResource(it.which.label) }
    val own = functions.filter { names.getValue(it).contains(query.trim(), ignoreCase = true) }

    Column(
        Modifier
            .fillMaxSize()
            .background(ScreenBackground)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 32.dp),
    ) {
        AllAppsTitle(picking = selected != null, query = query, onQuery = { query = it }, onBack = onBack)

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 112.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            // First, as they are few and no app: nobody would look for them among the apps.
            items(own, key = { it.key }) { tile ->
                Cell(names.getValue(tile), selected?.contains(tile.key), { onFunction(tile) }) {
                    FunctionIcon(tile, Modifier.size(64.dp), MaterialTheme.colorScheme.primary)
                }
            }
            items(shown, key = { it.packageName }) { entry ->
                Cell(entry.label, selected?.contains(entry.packageName), { onClick(entry) }) {
                    Image(bitmap = entry.icon, contentDescription = null, modifier = Modifier.size(64.dp))
                }
            }
        }
    }
}

@Composable
private fun Cell(name: String, checked: Boolean?, onClick: () -> Unit, icon: @Composable () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier
            .clip(shape)
            .background(if (checked == true) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { if (checked != null) selected = checked }
            .padding(vertical = 14.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            icon()
            if (checked == true) CheckMark(Modifier.align(Alignment.TopEnd))
        }
        Spacer(Modifier.height(8.dp))
        Text(
            name,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 2,
            minLines = 2,
            textAlign = TextAlign.Center,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Marks an app that is a tile already. */
@Composable
private fun CheckMark(modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary),
        contentAlignment = Alignment.Center,
    ) {
        Text("✓", fontSize = 14.sp, color = MaterialTheme.colorScheme.onPrimary)
    }
}

/** Back, what the page is for, and the search field. [picking] is true where tiles are being chosen. */
@Composable
private fun AllAppsTitle(picking: Boolean, query: String, onQuery: (String) -> Unit, onBack: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 20.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onBack) {
            Text(
                "‹  " + stringResource(if (picking) R.string.done else R.string.back),
                style = MaterialTheme.typography.titleMedium,
            )
        }
        Spacer(Modifier.width(16.dp))
        Text(
            stringResource(if (picking) R.string.pick_tiles else R.string.all_apps),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
        )
        OutlinedTextField(
            value = query,
            onValueChange = onQuery,
            singleLine = true,
            placeholder = { Text(stringResource(R.string.search_apps)) },
            shape = RoundedCornerShape(28.dp),
            modifier = Modifier.width(280.dp),
        )
    }
}
