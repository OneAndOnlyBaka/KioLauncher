// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.home

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.ImageBitmap
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.apps.AppEntry
import io.github.oneandonlybaka.kiolauncher.apps.BuiltIn

/** What a tile on the home page stands for. [key] is what the list of tiles stores for it. */
sealed interface HomeTile {
    val key: String
}

data class AppHomeTile(val entry: AppEntry) : HomeTile {
    override val key get() = entry.packageName
}

/** Something the launcher does itself. [icon] comes from the chosen icon pack; null where the launcher draws its own. */
data class FunctionTile(val which: BuiltIn, val icon: ImageBitmap?) : HomeTile {
    override val key get() = which.key
}

/** The same words as in the head line, so that a tile is recognised as what stood there. */
@get:StringRes
val BuiltIn.label: Int
    get() = when (this) {
        BuiltIn.Call -> R.string.phone_call
        BuiltIn.Dashboard -> R.string.dashboard
        BuiltIn.Alarm -> R.string.alarm
        BuiltIn.Clock -> R.string.show_clock
    }
