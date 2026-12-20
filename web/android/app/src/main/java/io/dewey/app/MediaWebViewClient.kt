package io.dewey.app

import android.net.http.HttpResponseCache
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import com.getcapacitor.Bridge
import com.getcapacitor.BridgeWebViewClient
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

private const val PATH = "/_dewey_media_"

private const val CACHE_BYTES = 200L * 1024 * 1024

private val DROPPED_REQUEST_HEADERS = setOf("cookie", "accept-encoding")

// <img> and <audio> load without fetch, so Capacitor's fetch patch never sees them, and from the app's own origin the
// browser would not send the SameSite=Strict auth cookie to the server. They point at this route instead, which fetches
// them natively. HttpURLConnection takes the cookie from the shared jar through the CookieHandler that CapacitorCookies
// installs. The WebView never caches what a route like this answers, so the
// route keeps what the server lets it in an HTTP cache of its own.
class MediaWebViewClient(
    bridge: Bridge,
) : BridgeWebViewClient(bridge) {
    init {
        // The cache sits under every HttpURLConnection in the app. Without the default turned off it would also write
        // API answers, downloaded books and the native player's audio, so only this route asks for it.
        HttpResponseCache.install(File(bridge.context.cacheDir, "http"), CACHE_BYTES)
        URL("http://localhost").openConnection().defaultUseCaches = false
    }

    override fun shouldInterceptRequest(
        view: WebView,
        request: WebResourceRequest,
    ): WebResourceResponse? {
        val url = request.url.takeIf { it.path == PATH }?.getQueryParameter("u")
        if (url == null) return super.shouldInterceptRequest(view, request)
        // An exception thrown out of here takes the whole app down, so anything that goes wrong answers as a broken
        // upstream would.
        return try {
            fetch(url, request)
        } catch (e: Exception) {
            WebResourceResponse(null, null, 502, "Bad Gateway", emptyMap(), null)
        }
    }

    private fun fetch(
        url: String,
        request: WebResourceRequest,
    ): WebResourceResponse {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.useCaches = true
        connection.requestMethod = request.method
        for ((name, value) in request.requestHeaders) {
            if (name.lowercase() !in DROPPED_REQUEST_HEADERS) connection.setRequestProperty(name, value)
        }
        // The WebView needs the status before it reads the body, so this waits for the response headers. It runs on
        // one of the WebView's background threads, and a cached response never leaves the device.
        val code = connection.responseCode
        // The WebView refuses a redirect status here. HttpURLConnection follows redirects within one scheme itself, so
        // what is left, such as http to https, cannot be answered.
        if (code in 300..399) throw IOException("$url redirects to ${connection.getHeaderField("Location")}")
        val type = connection.contentType?.split(";")
        return WebResourceResponse(
            type?.first()?.trim(),
            type?.getOrNull(1)?.substringAfter("=", "")?.trim()?.ifEmpty { null },
            code,
            connection.responseMessage?.ifEmpty { null } ?: "HTTP $code",
            connection.headerFields.entries
                .filter { (name, _) -> name != null && !name.startsWith("X-Android-") }
                .associate { (name, values) -> name!! to values.joinToString(", ") },
            connection.errorStream ?: connection.inputStream,
        )
    }
}
