// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.assist

import java.io.IOException
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response

/**
 * Keeps what began encrypted from going on without encryption. A server may answer with a
 * redirect to an `http` address; followed, the token or the spoken text would be sent readable
 * to it although nobody allowed that. Going from `http` to `https` stays possible.
 */
object StayEncrypted {
    private class Began(val encrypted: Boolean)

    /** Whether a request for [encryptedNow] may be sent if the first one of its call was [beganEncrypted]. */
    fun allows(beganEncrypted: Boolean, encryptedNow: Boolean): Boolean = encryptedNow || !beganEncrypted

    // A redirect keeps the tags of the request it answers, so the first address is still known later.
    private val remember = Interceptor { chain ->
        val request = chain.request()
        chain.proceed(request.newBuilder().tag(Began::class.java, Began(request.isHttps)).build())
    }

    // Asked before every request that really goes out, also the ones a redirect leads to. Not for a
    // WebSocket: there the library leaves these out, and [HaSocket] asks by itself.
    private val refuse = Interceptor { chain ->
        val request = chain.request()
        val began = request.tag(Began::class.java)
        if (began != null && !allows(began.encrypted, request.isHttps)) {
            throw IOException("redirected to an address without encryption")
        }
        chain.proceed(request)
    }

    fun OkHttpClient.Builder.stayEncrypted(): OkHttpClient.Builder = addInterceptor(remember).addNetworkInterceptor(refuse)
}
