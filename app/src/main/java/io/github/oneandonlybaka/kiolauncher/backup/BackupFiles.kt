// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.backup

import android.content.Context
import android.net.Uri
import io.github.oneandonlybaka.kiolauncher.alarm.AlarmCenter
import io.github.oneandonlybaka.kiolauncher.data.Secrets
import io.github.oneandonlybaka.kiolauncher.data.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Writes a [Backup] to a file somebody chose at the tablet, reads one, and puts it into effect. */
class BackupFiles(context: Context, private val settings: Settings, private val secrets: Secrets, private val alarms: AlarmCenter, private val scope: CoroutineScope) {
    private val files = context.applicationContext.contentResolver

    /** What a backup made now holds. */
    suspend fun text(): String = Backup.encode(settings.config.first(), alarms.alarms.value)

    /** Returns whether the file was written. */
    suspend fun save(to: Uri): Boolean = withContext(Dispatchers.IO) {
        val text = text()
        runCatching { files.openOutputStream(to, "wt")!!.use { it.write(text.toByteArray()) } }.isSuccess
    }

    /** Null if the file cannot be read or is no backup. */
    suspend fun read(from: Uri): Backup.Content? = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = files.openInputStream(from)!!.use { input ->
                // One byte more than allowed tells a file that is too long.
                val buffer = ByteArray(Backup.MAX_LENGTH + 1)
                var length = 0
                while (length < buffer.size) {
                    val count = input.read(buffer, length, buffer.size - length)
                    if (count < 0) break
                    length += count
                }
                buffer.copyOf(length)
            }
            if (bytes.size > Backup.MAX_LENGTH) null else Backup.parse(bytes.decodeToString())
        }.getOrNull()
    }

    /** Goes on whatever becomes of the page it was started from. [onDone] gets the keys that could not be used. */
    fun restoreInBackground(content: Backup.Content, replaces: Boolean, onDone: (skipped: List<String>) -> Unit) {
        scope.launch(Dispatchers.Main) { onDone(restore(content, replaces)) }
    }

    /** Returns the keys that could not be used. */
    suspend fun restore(content: Backup.Content, replaces: Boolean): List<String> = withContext(Dispatchers.IO) {
        var skipped = emptyList<String>()
        settings.update { current ->
            val result = Backup.apply(current, content, replaces)
            // Before the new addresses are stored: a password must not reach the new server for a moment.
            if (Forgotten.MqttPassword in result.forget) secrets.setMqttPassword("")
            if (Forgotten.HaToken in result.forget) secrets.setHaToken("")
            if (Forgotten.SipPassword in result.forget) secrets.setSipPassword("")
            skipped = result.skipped
            result.config
        }
        alarms.replaceAll(content.alarms)
        skipped
    }
}
