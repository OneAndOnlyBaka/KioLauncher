// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.photos

import android.content.Context

/** Keeps on the tablet which photo was shown last. A name cannot contain a slash, so that can part them. */
class PhotoBookmark(context: Context) : PhotoFrame.Bookmark {
    private val store = context.getSharedPreferences("photos", Context.MODE_PRIVATE)

    override fun read(folder: String): List<String>? =
        store.getString("path", null)?.takeIf { store.getString("folder", null) == folder }?.split('/')

    override fun write(folder: String, path: List<String>) =
        store.edit().putString("folder", folder).putString("path", path.joinToString("/")).apply()
}
