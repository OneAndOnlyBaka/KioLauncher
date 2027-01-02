// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.apps.AppEntry
import io.github.oneandonlybaka.kiolauncher.ui.clock.icon
import io.github.oneandonlybaka.kiolauncher.ui.clock.iconOutline
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset

private val TileShape = RoundedCornerShape(18.dp)
private const val TILE_ASPECT = 16f / 9f

/** A badge counts up to here and says "99+" beyond. */
private const val MAX_BADGE = 99

/** One tile: an app's banner, or an icon and a name. While tiles are being arranged it carries the buttons for that. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HomeTileBox(
    tile: HomeTile,
    editing: Boolean,
    badge: Int,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onRemove: () -> Unit,
    onMove: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .aspectRatio(TILE_ASPECT)
            .clip(TileShape)
            .background((tile as? AppHomeTile)?.entry?.color ?: MaterialTheme.colorScheme.surfaceVariant)
            .combinedClickable(
                enabled = !editing,
                role = Role.Button,
                onClickLabel = when (tile) {
                    is AppHomeTile -> tile.entry.label
                    is FunctionTile -> stringResource(tile.which.label)
                },
                onClick = onClick,
                onLongClick = onLongClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        when (tile) {
            is AppHomeTile -> TileFace(tile.entry)
            is FunctionTile -> IconAndName(stringResource(tile.which.label)) { FunctionIcon(tile, Modifier.size(56.dp), Color.White) }
        }
        if (badge > 0 && !editing) TileBadge(badge, Modifier.align(Alignment.TopEnd))
        if (editing) TileEditButtons(onMove = onMove, onRemove = onRemove)
    }
}

@Composable
private fun TileFace(entry: AppEntry) {
    if (entry.banner != null) {
        Image(
            bitmap = entry.banner,
            contentDescription = entry.label,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    } else {
        IconAndName(entry.label) { Image(bitmap = entry.icon, contentDescription = null, modifier = Modifier.size(56.dp)) }
    }
}

@Composable
private fun IconAndName(name: String, icon: @Composable () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(12.dp),
    ) {
        icon()
        Spacer(Modifier.height(8.dp))
        Text(
            name,
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The icon pack's icon for something the launcher does itself, or the launcher's own drawing in [color]. */
@Composable
internal fun FunctionIcon(tile: FunctionTile, modifier: Modifier, color: Color) {
    if (tile.icon != null) {
        Image(bitmap = tile.icon, contentDescription = null, modifier = modifier)
    } else {
        val outline = iconOutline(tile.which.icon)
        Canvas(modifier) { if (outline != null) icon(outline, color, Offset.Zero, size.minDimension) }
    }
}

/** How many notifications of the app are waiting. */
@Composable
private fun TileBadge(count: Int, modifier: Modifier = Modifier) {
    Box(
        modifier
            .padding(10.dp)
            .defaultMinSize(minWidth = 34.dp, minHeight = 34.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary)
            .padding(horizontal = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            if (count > MAX_BADGE) "$MAX_BADGE+" else count.toString(),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimary,
        )
    }
}

/** Lies over the tile while tiles are being arranged: one place towards the start, remove, one place towards the end. */
@Composable
private fun TileEditButtons(onMove: (Int) -> Unit, onRemove: () -> Unit) {
    Row(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.38f)),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundButton("‹", stringResource(R.string.move_left)) { onMove(-1) }
        RoundButton("×", stringResource(R.string.remove), MaterialTheme.colorScheme.error, onRemove)
        RoundButton("›", stringResource(R.string.move_right)) { onMove(1) }
    }
}

@Composable
private fun RoundButton(
    glyph: String,
    description: String,
    color: Color = MaterialTheme.colorScheme.surfaceVariant,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(color)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(glyph, fontSize = 28.sp, color = Color.White, textAlign = TextAlign.Center)
    }
}

/** A tile that is no app but something to do: add a tile, show all apps. */
@Composable
internal fun ActionTile(glyph: String, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .aspectRatio(TILE_ASPECT)
            .clip(TileShape)
            .border(1.5.dp, MaterialTheme.colorScheme.surfaceVariant, TileShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.height(52.dp), contentAlignment = Alignment.Center) {
            Text(glyph, fontSize = 40.sp, fontWeight = FontWeight.Light, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            label,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
