// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.DrawStyle
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import io.github.oneandonlybaka.kiolauncher.KioApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The pictures of the icons are drawn on a field of this many units each way. */
private const val ICON_FIELD = 24f

/** The outline of the icon [name]; null while it is being looked up, and if there is none. */
@Composable
internal fun iconOutline(name: String?): Path? {
    val app = LocalContext.current.applicationContext as? KioApp
    val path by produceState<Path?>(null, name) {
        value = null
        val outline = withContext(Dispatchers.IO) { name?.let { app?.icons?.outline(it) } } ?: return@produceState
        value = runCatching { PathParser().parsePathString(outline).toPath() }.getOrNull()
    }
    return path
}

/** Draws an [outline] of [iconOutline], [side] pixels each way, its upper left corner at [at]. */
internal fun DrawScope.icon(outline: Path, color: Color, at: Offset, side: Float, style: DrawStyle = Fill) = withTransform({
    translate(at.x, at.y)
    scale(side / ICON_FIELD, side / ICON_FIELD, Offset.Zero)
}) { drawPath(outline, color, style = style) }
