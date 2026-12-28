// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.setup

import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import android.system.StructPollfd
import java.net.Socket
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/** Puts encryption over a connection that has been accepted. */
internal object Tls {
    /** The first byte of a TLS connection; plain HTTP begins with a letter. */
    private const val HANDSHAKE: Byte = 0x16
    private val VERSIONS = arrayOf("TLSv1.2", "TLSv1.3")

    /** Whether [client] speaks TLS. Looks at the first byte and leaves it where it is. */
    fun begins(client: Socket, timeoutMs: Int): Boolean = ParcelFileDescriptor.fromSocket(client).use { copy ->
        val poll = StructPollfd().apply { fd = copy.fileDescriptor; events = OsConstants.POLLIN.toShort() }
        check(Os.poll(arrayOf(poll), timeoutMs) == 1) { "nothing was sent" }
        val first = ByteArray(1)
        check(Os.recvfrom(copy.fileDescriptor, first, 0, 1, OsConstants.MSG_PEEK, null) == 1) { "closed" }
        first[0] == HANDSHAKE
    }

    /** The server's end of an encrypted connection over [client]; closing it closes both. */
    fun answer(factory: SSLSocketFactory, client: Socket): SSLSocket =
        (factory.createSocket(client, client.inetAddress.hostAddress, client.port, true) as SSLSocket).apply {
            useClientMode = false
            enabledProtocols = VERSIONS
        }
}
