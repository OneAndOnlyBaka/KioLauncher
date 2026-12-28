// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.data

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The text of a JSON string; null for anything else, numbers, booleans and `null` included. */
fun JsonElement?.textOrNull(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

/** The text of the field [key] if it holds a JSON string, else null. */
fun JsonObject.text(key: String): String? = this[key].textOrNull()
