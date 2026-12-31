// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.backup

import kotlinx.coroutines.flow.StateFlow
import android.content.Context
import android.net.Uri
import io.github.oneandonlybaka.kiolauncher.alarm.AlarmCenter
import io.github.oneandonlybaka.kiolauncher.data.Secrets
import io.github.oneandonlybaka.kiolauncher.data.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Writes a [Backup] to a file somebody chose at the tablet, reads one, and puts it into effect. */
class BackupFiles(context: Context, private val settings: Settings, private val secrets: Secrets, private val alarms: AlarmCenter, private val scope: CoroutineScope) {
    private val files = context.applicationContext.contentResolver

    /** A file as it was found. [content] is null as long as it needs a password. */
    class Found(val text: String, val content: Backup.Content?) {
        val sealed get() = content == null
    }

    /** What a backup made now holds, locked with [password]. */
    suspend fun text(password: String): String = withContext(Dispatchers.Default) {
        SealedBackup.seal(Backup.encode(settings.config.first(), alarms.alarms.value), password)
    }

    /** Returns whether the file was written. */
    suspend fun save(to: Uri, password: String): Boolean = withContext(Dispatchers.IO) {
        // The page that knew it may have been made anew while the file was being chosen.
        if (!SealedBackup.isPassword(password)) return@withContext false
        val text = text(password)
        runCatching { files.openOutputStream(to, "wt")!!.use { it.write(text.toByteArray()) } }.isSuccess
    }

    /** Null if the file cannot be read or is no backup. */
    suspend fun read(from: Uri): Found? = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = files.openInputStream(from)!!.use { input ->
                // One byte more than allowed tells a file that is too long.
                val buffer = ByteArray(SealedBackup.MAX_FILE + 1)
                var length = 0
                while (length < buffer.size) {
                    val count = input.read(buffer, length, buffer.size - length)
                    if (count < 0) break
                    length += count
                }
                buffer.copyOf(length)
            }
            if (bytes.size > SealedBackup.MAX_FILE) null else look(bytes.decodeToString())
        }.getOrNull()
    }

    /** Null if [text] is no backup. */
    fun look(text: String): Found? =
        if (SealedBackup.isSealed(text)) Found(text, null) else if (text.length > Backup.MAX_LENGTH) null else Backup.parse(text)?.let { Found(text, it) }

    /** Null if the password is wrong or the file was changed. */
    suspend fun open(found: Found, password: String): Backup.Content? = withContext(Dispatchers.Default) {
        found.content ?: SealedBackup.open(found.text, password)?.takeIf { it.length <= Backup.MAX_LENGTH }?.let(Backup::parse)
    }

    /** Goes on whatever becomes of the page it was started from. [onDone] gets the keys that could not be used. */
    fun restoreInBackground(content: Backup.Content, replaces: Boolean, onDone: (skipped: List<String>) -> Unit) {
        scope.launch(Dispatchers.Main) { onDone(restore(content, replaces).orEmpty()) }
    }

    /**
     * Returns the keys that could not be used, or null if nothing was restored because it was not [allowed] any more
     * by the time others were done storing.
     */
    suspend fun restore(content: Backup.Content, replaces: Boolean, allowed: () -> Boolean = { true }): List<String>? = withContext(Dispatchers.IO) {
        var skipped: List<String>? = null
        secrets.together.withLock { settings.update { current ->
            if (!allowed()) return@update current
            val result = Backup.apply(current, content, replaces)
            // Before the new addresses are stored: a password must not reach the new server for a moment.
            secrets.forget(result.forget)
            skipped = result.skipped
            result.config
        } }
        if (skipped != null) alarms.replaceAll(content.alarms)
        skipped
    }
}

/** Drops what was kept for servers that are no longer the ones in use. */
internal fun Secrets.forget(what: Set<Forgotten>) {
    if (Forgotten.MqttPassword in what) setMqttPassword("")
    if (Forgotten.HaToken in what) setHaToken("")
    if (Forgotten.SipPassword in what) setSipPassword("")
    for (secret in Forgotten.DOORS) if (secret in what) setDoorCameraPassword(secret.door, "")
}

/** What is stored of [secret] now; empty if nothing. */
internal fun Secrets.kept(secret: Forgotten): StateFlow<String> = when (secret) {
    Forgotten.MqttPassword -> mqttPassword
    Forgotten.HaToken -> haToken
    Forgotten.SipPassword -> sipPassword
    else -> doorCameraPassword(secret.door)
}
