package io.dewey.server.api

import io.dewey.server.config.DeweyConfig
import io.ktor.http.CacheControl
import io.ktor.server.http.content.staticFiles
import io.ktor.server.request.path
import io.ktor.server.routing.Routing
import org.koin.ktor.ext.inject
import kotlin.time.Duration.Companion.days

fun Routing.webRouting() {
    val config by inject<DeweyConfig>()
    val webDir = config.webDir?.toFile() ?: return
    val assetsDir = webDir.resolve("assets")
    val maxAge = 365.days.inWholeSeconds.toInt()

    staticFiles("/", webDir) {
        // Client-side routes have no file of their own, so every miss gets the app, except under /api, where a
        // miss is a wrong endpoint and has to stay a 404 instead of answering an API client with HTML.
        default("index.html")
        filter { call -> call.request.path().let { it == "/api" || it.startsWith("/api/") } }
        // Vite puts a content hash in every name under assets/. Everything else (index.html, the service worker,
        // the manifest) keeps its name across releases and has to be revalidated, or clients stay on an old build.
        cacheControl { file ->
            if (file.startsWith(assetsDir)) {
                listOf(CacheControl.MaxAge(maxAgeSeconds = maxAge, visibility = CacheControl.Visibility.Public))
            } else {
                listOf(CacheControl.NoCache(null))
            }
        }
    }
}
