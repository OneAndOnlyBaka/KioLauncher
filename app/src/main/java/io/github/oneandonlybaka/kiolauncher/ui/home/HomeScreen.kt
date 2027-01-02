// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.home

import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.apps.AppEntry
import io.github.oneandonlybaka.kiolauncher.apps.BuiltIn
import io.github.oneandonlybaka.kiolauncher.data.Background
import io.github.oneandonlybaka.kiolauncher.mqtt.MqttStatus
import io.github.oneandonlybaka.kiolauncher.ui.settings.ConnectPart
import io.github.oneandonlybaka.kiolauncher.ui.theme.LocalBackdrop

/** How long tiles take to glide to their new places. */
private const val SETTLE_MS = 450L

/** How long a tile that was moved stays the one meant by further taps on the same arrow. */
private const val CARRY_MS = 1500L

private const val ADD_TILE_KEY = "__add"
private const val ALL_APPS_KEY = "__all"

internal val ScreenBackground: Brush
    @Composable get() = LocalBackdrop.current

/** The page of tiles: the top bar and below it the chosen apps, which can be arranged here as well. */
@Composable
fun HomeScreen(
    tiles: List<HomeTile>,
    editing: Boolean,
    mqttStatus: MqttStatus,
    /** Whether to offer that Home Assistant sets the tablet up. */
    offerConnect: Boolean,
    background: Background,
    backgroundDim: Int,
    backgroundBlur: Int,
    onLaunch: (AppEntry) -> Unit,
    onEditMode: (Boolean) -> Unit,
    onRemove: (HomeTile) -> Unit,
    onMove: (HomeTile, Int) -> Unit,
    onAllApps: () -> Unit,
    onPickTiles: () -> Unit,
    onSettings: () -> Unit,
    onRest: () -> Unit,
    onClock: () -> Unit,
    /** Opens the list of people to call; null where the telephone has nobody to call. */
    onPhone: (() -> Unit)? = null,
    onDashboard: () -> Unit,
    status: @Composable () -> Unit,
    /** Waiting notifications per package name, shown as a number on the tile. */
    badges: Map<String, Int> = emptyMap(),
) {
    Box(Modifier.fillMaxSize()) {
        BackgroundLayer(background, backgroundDim, backgroundBlur)
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 32.dp),
        ) {
            TopBar(
                editing = editing,
                asTiles = tiles.mapNotNullTo(HashSet()) { (it as? FunctionTile)?.which },
                mqttStatus = mqttStatus,
                onEditMode = onEditMode,
                onSettings = onSettings,
                onRest = onRest,
                onClock = onClock,
                onDashboard = onDashboard,
                onPhone = onPhone,
                status = status,
            )

            if (tiles.isEmpty() && !editing) {
                Text(
                    stringResource(R.string.empty_hint),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                if (offerConnect) ConnectPart(Modifier.padding(bottom = 16.dp))
            }

            TileGrid(
                tiles = tiles,
                editing = editing,
                badges = badges,
                onLaunch = onLaunch,
                onFunction = {
                    when (it) {
                        BuiltIn.Call -> onPhone?.invoke()
                        BuiltIn.Dashboard -> onDashboard()
                        BuiltIn.Alarm -> onClock()
                        BuiltIn.Clock -> onRest()
                    }
                },
                onEditMode = onEditMode,
                onRemove = onRemove,
                onMove = onMove,
                onAllApps = onAllApps,
                onPickTiles = onPickTiles,
            )
        }
    }
}

/** Fills the page: built-in gradient, a colour, or a picture darkened so tiles and text stay readable. */
@Composable
private fun BackgroundLayer(background: Background, dim: Int, blur: Int) {
    when (background) {
        Background.Default -> Box(Modifier.fillMaxSize().background(ScreenBackground))
        is Background.Solid -> Box(Modifier.fillMaxSize().background(background.color))
        is Background.Picture -> {
            Image(
                bitmap = background.image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .blur(blur.dp),
            )
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = dim.coerceIn(0, 100) / 100f)))
        }
    }
}

/** The tile being moved along by repeated taps: which arrow, at which place in the grid, and when. */
private class Carried(val tile: HomeTile, val delta: Int, val place: Int, val at: Long) {
    /**
     * The moved tile has left the finger and its neighbour sits there now. A second tap on the
     * same arrow at the same place still means the tile that is on its way.
     */
    fun isMeantBy(delta: Int, place: Int, tapped: HomeTile, now: Long): Boolean =
        now - at < CARRY_MS && this.delta == delta && this.place == place && tile.key != tapped.key
}

@Composable
private fun TileGrid(
    tiles: List<HomeTile>,
    editing: Boolean,
    badges: Map<String, Int>,
    onLaunch: (AppEntry) -> Unit,
    onFunction: (BuiltIn) -> Unit,
    onEditMode: (Boolean) -> Unit,
    onRemove: (HomeTile) -> Unit,
    onMove: (HomeTile, Int) -> Unit,
    onAllApps: () -> Unit,
    onPickTiles: () -> Unit,
) {
    // Tiles glide to their new places after a change. A quick second tap would then land on
    // whatever passes under the finger, so removing and adding wait until they have settled.
    var changedAt by remember { mutableLongStateOf(0L) }
    val settled = { SystemClock.uptimeMillis() - changedAt > SETTLE_MS }
    var carried by remember { mutableStateOf<Carried?>(null) }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 200.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(tiles, key = { it.key }) { entry ->
            HomeTileBox(
                tile = entry,
                editing = editing,
                badge = badges[entry.key] ?: 0,
                onClick = {
                    when (entry) {
                        is AppHomeTile -> onLaunch(entry.entry)
                        is FunctionTile -> onFunction(entry.which)
                    }
                },
                onLongClick = { onEditMode(true) },
                onRemove = {
                    if (settled()) {
                        changedAt = SystemClock.uptimeMillis()
                        onRemove(entry)
                    }
                },
                onMove = { delta ->
                    val now = SystemClock.uptimeMillis()
                    val place = tiles.indexOf(entry)
                    val last = carried
                    val tile = if (last != null && last.isMeantBy(delta, place, entry, now)) last.tile else entry
                    carried = Carried(tile, delta, place, now)
                    changedAt = now
                    onMove(tile, delta)
                },
                modifier = Modifier.animateItem(),
            )
        }
        if (editing || tiles.isEmpty()) {
            item(key = ADD_TILE_KEY) {
                ActionTile("+", stringResource(R.string.add_tile), { if (settled()) onPickTiles() }, Modifier.animateItem())
            }
        }
        if (!editing) {
            item(key = ALL_APPS_KEY) {
                ActionTile("⋯", stringResource(R.string.all_apps), onAllApps, Modifier.animateItem())
            }
        }
    }
}
