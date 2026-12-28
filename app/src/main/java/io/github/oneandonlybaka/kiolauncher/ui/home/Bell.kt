// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path

/** A small bell: the sign for the next alarm. */
@Composable
fun Bell(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val body = Path().apply {
            moveTo(w * 0.12f, h * 0.74f)
            lineTo(w * 0.24f, h * 0.58f)
            lineTo(w * 0.24f, h * 0.40f)
            cubicTo(w * 0.24f, h * 0.02f, w * 0.76f, h * 0.02f, w * 0.76f, h * 0.40f)
            lineTo(w * 0.76f, h * 0.58f)
            lineTo(w * 0.88f, h * 0.74f)
            close()
        }
        drawPath(body, color)
        drawCircle(color, w * 0.11f, Offset(w * 0.5f, h * 0.88f))
    }
}
