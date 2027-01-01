package io.dewey.app

import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import com.getcapacitor.Bridge
import com.getcapacitor.BridgeWebViewClient
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.CapacitorPlugin
import okhttp3.Cache
import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import java.io.InputStream

private const val COVERS = "/api/stream/images/"
private const val COVER_CACHE_BYTES = 200L * 1024 * 1024

// The server only sends covers to logged-in users, but an <img> can't send the login. It can't use the session cookie
// either, because that is SameSite=Strict and the app's pages are on a different site than the server. So the app loads
// the covers for the page.
@CapacitorPlugin(name = "Covers")
class CoversPlugin : Plugin() {
    override fun load() {
        val client = ServerApi(context)
            .client
            .newBuilder()
            .cache(openCache())
            .build()
        bridge.webViewClient = CoverWebViewClient(bridge, client, AppStorage(context)::login)
    }

    @PluginMethod
    fun clear(call: PluginCall) {
        openCache().evictAll()
        call.resolve()
    }

    private fun openCache() = cache ?: Cache(context.cacheDir.resolve("covers"), COVER_CACHE_BYTES).also { cache = it }

    private companion object {
        // Two caches must not share a folder, and a new activity loads the plugins again.
        var cache: Cache? = null
    }
}

private class CoverWebViewClient(
    bridge: Bridge,
    private val client: Call.Factory,
    private val login: () -> Login?,
) : BridgeWebViewClient(bridge) {
    override fun shouldInterceptRequest(
        view: WebView,
        request: WebResourceRequest,
    ): WebResourceResponse? {
        val url = request.url.toString()
        if (!isCover(url, login)) return super.shouldInterceptRequest(view, request)
        // Without a type, the WebView finds out itself which kind of image it is.
        return WebResourceResponse(null, null, CoverStream(client, url))
    }
}

internal fun isCover(
    url: String,
    login: () -> Login?,
): Boolean {
    val address = url.toHttpUrlOrNull() ?: return false
    return address.encodedPath.startsWith(COVERS) && login()?.isFor(address) == true
}

// Chromium asks the app about one request at a time, and the next one waits for the answer. So the cover is only loaded
// once Chromium reads it, which it does for many at once.
internal class CoverStream(
    client: Call.Factory,
    url: String,
) : InputStream() {
    private val response =
        lazy {
            client.newCall(Request.Builder().url(url).build()).execute().also {
                if (!it.isSuccessful) {
                    it.close()
                    throw ServerApi.Failed(it.code)
                }
            }
        }

    private val cover get() = response.value.body

    // Chromium takes this as the size of the cover. Without it, it reads 2 KB at a time, which is slow for a large one.
    override fun available(): Int =
        cover
            .contentLength()
            .coerceAtLeast(0)
            .toInt()

    override fun read(): Int = cover.byteStream().read()

    override fun read(
        buffer: ByteArray,
        offset: Int,
        length: Int,
    ): Int = cover.byteStream().read(buffer, offset, length)

    override fun close() {
        if (response.isInitialized()) response.value.close()
    }
}
