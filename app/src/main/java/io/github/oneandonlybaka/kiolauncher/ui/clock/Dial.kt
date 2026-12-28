// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import androidx.compose.ui.geometry.Offset
import kotlin.math.cos
import kotlin.math.sin

/** The point [length] away from [centre] where a hand at [angleDeg] points: degrees clockwise from twelve. */
internal fun onDial(centre: Offset, angleDeg: Double, length: Float): Offset {
    val a = Math.toRadians(angleDeg - 90.0)
    return Offset(centre.x + (cos(a) * length).toFloat(), centre.y + (sin(a) * length).toFloat())
}
