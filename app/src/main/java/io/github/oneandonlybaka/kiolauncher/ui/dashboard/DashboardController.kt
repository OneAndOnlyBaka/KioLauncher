// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.dashboard

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ApplicationInfo
import android.graphics.Color
import android.net.http.SslError
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.oneandonlybaka.kiolauncher.data.DashboardUrl
import io.github.oneandonlybaka.kiolauncher.data.Plaintext
import java.io.ByteArrayInputStream

/**
 * Owns the dashboard WebView so it survives page and screen switches without reloading.
 * Shows an error state when the page cannot be loaded and retries on its own.
 */
@SuppressLint("SetJavaScriptEnabled")
class DashboardController(private val context: Context) {

    /** Human-readable reason while the dashboard cannot be shown, null when it loaded. */
    var error by mutableStateOf<String?>(null)
        private set
    var loading by mutableStateOf(false)
        private set

    /** What is wrong with the server's certificate if [error] is about that, otherwise null. */
    var certificateProblem by mutableStateOf<CertificateProblem?>(null)
        private set

    /** The address is not encrypted and nobody has allowed that, so nothing is loaded. */
    var refused by mutableStateOf(false)
        private set

    /** Whether pages may be loaded without encryption. Read by the web view's threads too. */
    @Volatile var allowPlain = false
        set(value) {
            if (field == value) return
            field = value
            // The page that is there may have come without encryption although the address asked for has it:
            // it was loaded before the address changed, or a redirect led to it.
            if (Plaintext.isPlain(url) || shownPlain()) reload()
        }

    /** The address of the page that is really there, also after moving on inside the dashboard; empty if there is none. */
    var shownAddress by mutableStateOf("")
        private set

    private fun shownPlain() = shownAddress.startsWith("http://", ignoreCase = true)

    /** The address that is loaded, or empty. */
    var url = ""
        private set
    private val handler = Handler(Looper.getMainLooper())
    private val retry = Runnable { reload() }
    private val timeout = Runnable { fail("timeout") }
    private val unanswered = Runnable { reload() }

    /** Counts what was begun; an answer to anything but the latest comes too late. */
    private var turn = 0

    /** The open page was told to change its view and has not confirmed it: [shownAddress] is about to change. */
    private var switching = false

    /** Replaced by a new one when its renderer process dies: read it anew instead of keeping it. */
    var webView by mutableStateOf(create())
        private set

    init {
        // Debug builds can be inspected from a desktop browser (chrome://inspect).
        val debuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        WebView.setWebContentsDebuggingEnabled(debuggable)
    }

    private fun create(): WebView {
        val view = WebView(context)
        view.setBackgroundColor(Color.TRANSPARENT)
        view.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true // Home Assistant keeps its login here
            mediaPlaybackRequiresUserGesture = false
            setSupportMultipleWindows(false)
        }
        view.webViewClient = guardingClient()
        return view
    }

    /** Keeps the view on the dashboard's server and tells this controller how loading went. */
    private fun guardingClient() = object : WebViewClient() {
        /**
         * The panel shows the dashboard, not the web: a link or a redirect that leaves the
         * server of the configured address is not followed. There is no address bar that
         * would show where one has ended up.
         */
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
            request.isForMainFrame && leaves(request.url.toString())

        /**
         * A form that is sent off does not ask above. This is asked for every request, on
         * another thread: a page from elsewhere that is to fill the view gets an empty answer.
         */
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            val scheme = request.url.scheme?.lowercase()
            val leaves = request.isForMainFrame && (scheme == "http" || scheme == "https") &&
                leaves(request.url.toString())
            return if (leaves) WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0))) else null
        }

        override fun onPageCommitVisible(view: WebView, url: String) {
            if (view === webView) handler.removeCallbacks(timeout)
        }

        /** Also called when the dashboard changes its view without loading a page. */
        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
            if (view !== webView) return
            // Whatever way a page without encryption has found into the view, it does not stay.
            if (!allows(url) && url.startsWith("http://", ignoreCase = true)) return refuse()
            if (error == null) shownAddress = url
        }

        override fun onPageFinished(view: WebView, url: String) {
            if (view === webView) loading = false
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, err: WebResourceError) {
            if (view === webView && request.isForMainFrame) fail(err.description?.toString() ?: "error ${err.errorCode}")
        }

        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
            if (view === webView && request.isForMainFrame && response.statusCode >= 500) fail("HTTP ${response.statusCode}")
        }

        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, sslError: SslError) {
            handler.cancel()
            if (view === webView) fail("TLS: ${sslError.primaryError}", CertificateProblem.of(sslError.primaryError))
        }

        /**
         * The process that renders the page has crashed or was killed for its memory. Unanswered,
         * that takes the whole launcher down with it; the view itself is of no use any more.
         */
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            handler.post { if (view === webView) replace() else discard(view) }
            return true
        }
    }

    /** Off the dashboard's server, or off the encryption. */
    private fun leaves(to: String) = !DashboardUrl.sameHost(to, url) || !allowPlain && Plaintext.isPlain(to)

    private fun discard(view: WebView) {
        view.detachFromParent()
        runCatching { view.destroy() }
    }

    /** Puts a fresh view in the place of the dead one and loads the page again. */
    private fun replace() {
        val dead = webView
        webView = create()
        discard(dead)
        cancelPending()
        loading = url.isNotEmpty()
        error = null
        handler.postDelayed(retry, REPLACE_MS)
    }

    /**
     * Loads [newUrl] unless it is on show or on its way; an empty URL clears the view. What was
     * asked for last says nothing: somebody may have moved on inside the dashboard since.
     */
    fun show(newUrl: String) {
        val there = if (loading || newUrl.isEmpty()) newUrl == url else !switching && DashboardUrl.isShowing(newUrl, shownAddress) &&
            // The same server with and without encryption are two pages: the one that is there must not stay for the other.
            Plaintext.isPlain(newUrl) == shownPlain() &&
            // The address on show does not tell the name and password it was loaded with.
            DashboardUrl.sameLogin(newUrl, url)
        val open = !loading && error == null && url.isNotEmpty()
        val sameLogin = DashboardUrl.sameLogin(newUrl, url)
        url = newUrl
        if (there) return
        val script = if (open && sameLogin) ViewSwitch.script(newUrl, shownAddress) else null
        if (script == null) reload() else switchView(script)
    }

    /** Has the open page change its view. Loads the address instead if the page cannot, or does not answer. */
    private fun switchView(script: String) {
        cancelPending()
        switching = true
        handler.postDelayed(unanswered, SWITCH_TIMEOUT_MS)
        val view = webView
        val asked = turn
        view.evaluateJavascript(script) { begun ->
            if (asked != turn) return@evaluateJavascript
            if (begun != "true") return@evaluateJavascript reload()
            // The page draws anew before it can tell whether it has understood.
            handler.postDelayed({
                if (asked != turn) return@postDelayed
                view.evaluateJavascript(ViewSwitch.CHECK) { done ->
                    if (asked != turn) return@evaluateJavascript
                    if (done == "true") cancelPending() else reload()
                }
            }, SWITCH_CHECK_MS)
        }
    }

    fun reload() {
        cancelPending()
        error = null
        refused = false
        if (!allows(url)) {
            refuse()
        } else if (url.isEmpty()) {
            loading = false
            shownAddress = ""
            webView.loadUrl(BLANK_PAGE)
        } else {
            loading = true
            webView.loadUrl(url)
            // A blocked connection (e.g. a per-app firewall) never reports an error on its own.
            handler.postDelayed(timeout, LOAD_TIMEOUT_MS)
        }
    }

    /** Empties the view and says why, instead of showing a page that would come without encryption. */
    private fun refuse() {
        cancelPending()
        refused = true
        loading = false
        shownAddress = ""
        webView.stopLoading()
        webView.loadUrl(BLANK_PAGE)
    }

    /** Whether [address] may be loaded as things are. */
    fun allows(address: String) = allowPlain || !Plaintext.isPlain(address)

    /**
     * Starts over at [startUrl], or at the page last asked for, with a new view: a page that no
     * longer answers cannot be loaded again. The login is kept. The process that renders the page goes too: views share it, so a page that keeps it
     * busy would hold up the new view as well. Its end is answered in [guardingClient].
     */
    fun startOver(startUrl: String = url) {
        url = startUrl
        if (webView.webViewRenderProcess?.terminate() != true) replace()
    }

    /** Steps back inside the dashboard; returns false if there is nothing to go back to. */
    fun goBack(): Boolean {
        if (error != null || !webView.canGoBack()) return false
        // What is behind may be from the time when pages without encryption were allowed.
        val pages = webView.copyBackForwardList()
        val behind = pages.getItemAtIndex(pages.currentIndex - 1)?.url.orEmpty()
        if (!allows(behind) && behind.startsWith("http://", ignoreCase = true)) return false
        webView.goBack()
        return true
    }

    /** A field of the page that is being typed into is left. */
    fun endTyping() = webView.clearFocus()

    fun destroy() {
        cancelPending()
        webView.detachFromParent()
        webView.destroy()
    }

    /** Neither the next try nor a wait for the page or for its answer is due any more. */
    private fun cancelPending() {
        turn++
        switching = false
        handler.removeCallbacks(retry)
        handler.removeCallbacks(timeout)
        handler.removeCallbacks(unanswered)
    }

    private fun fail(reason: String, certificate: CertificateProblem? = null) {
        loading = false
        shownAddress = ""
        certificateProblem = certificate
        error = reason
        webView.stopLoading()
        cancelPending()
        handler.postDelayed(retry, RETRY_MS)
    }

    private companion object {
        const val RETRY_MS = 15_000L
        const val REPLACE_MS = 1_000L
        const val LOAD_TIMEOUT_MS = 20_000L
        const val SWITCH_CHECK_MS = 300L
        const val SWITCH_TIMEOUT_MS = 2_500L
        const val BLANK_PAGE = "about:blank"
    }
}

/** Takes the view out of the layout it sits in, so that it can be put into another. */
internal fun WebView.detachFromParent() {
    (parent as? ViewGroup)?.removeView(this)
}
