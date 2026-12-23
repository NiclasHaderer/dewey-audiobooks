package io.dewey.app

import android.content.Context
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.time.Duration

class ServerApi(
    context: Context,
) {
    private val storage = AppStorage(context)

    class Failed(
        val status: Int,
    ) : IOException("The server answered $status")

    val client: OkHttpClient = withoutLogin.newBuilder().addInterceptor(ServerLogin(storage::login)).build()

    fun send(
        method: String,
        path: String,
        body: JSONObject,
    ) {
        val url = storage.login()?.server?.resolve(path) ?: throw IOException("Nobody is logged in")
        val request = Request
            .Builder()
            .url(url)
            .method(method, body.toString().toRequestBody(JSON))
            .build()
        client.newCall(request).execute().use { if (!it.isSuccessful) throw Failed(it.code) }
    }

    private companion object {
        val JSON = "application/json".toMediaType()

        // A hotel's Wi-Fi answers with a redirect to its login page. Following it would count as the server's answer.
        val withoutLogin =
            OkHttpClient
                .Builder()
                .followRedirects(false)
                .connectTimeout(Duration.ofSeconds(8))
                .readTimeout(Duration.ofSeconds(30))
                .build()
    }
}
