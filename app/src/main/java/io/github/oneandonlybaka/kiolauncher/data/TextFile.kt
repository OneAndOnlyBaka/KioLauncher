// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.data

import java.io.File

/**
 * Writes [text] beside the file and then puts it in the file's place, so that a launcher that ends
 * in the middle leaves the old content and not half of the new. Returns false if the last step,
 * the renaming, did not work.
 */
fun File.replaceWith(text: String): Boolean {
    val draft = File(parentFile, "$name.tmp")
    draft.writeText(text)
    return draft.renameTo(this)
}
