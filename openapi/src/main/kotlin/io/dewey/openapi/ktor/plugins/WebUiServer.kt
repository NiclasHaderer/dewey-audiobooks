package io.dewey.openapi.ktor.plugins

import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.path
import io.ktor.server.request.uri
import io.ktor.server.response.respond
import io.ktor.server.response.respondRedirect
import io.ktor.server.response.respondText
import java.net.URL

private val ASSETS =
    listOf(
        "swagger-ui.css",
        "index.css",
        "favicon-32x32.png",
        "favicon-16x16.png",
        "swagger-ui-bundle.js",
        "swagger-ui-standalone-preset.js",
    )

internal class WebUiServer(
    private val config: WebUiConfig,
) {
    // Only these names are ever looked up. The path of a request is not, because ".." in it would leave the folder of
    // Swagger UI for any other folder on the classpath.
    private val files: Map<String, WebUiResource> by lazy {
        ASSETS.associateWith { name ->
            val path = "/META-INF/resources/webjars/swagger-ui/${config.webUiVersion}/$name"
            WebUiResource(checkNotNull(this::class.java.getResource(path)) { "Swagger UI does not contain $name" })
        } + ("index.html" to WebUiResource.index(config.schemaPath))
    }

    suspend fun interceptCall(call: ApplicationCall) {
        val pluginConfig = call.application.attributes[OpenAPIConfigurationKey]
        if (!call.request.uri.startsWith(config.docsPath)) {
            return
        }

        if (config.docsPath == call.request.path()) {
            call.respondRedirect("${config.docsPath}/")
            return
        }

        if (isSchemaRequest(call)) {
            respondWithSchema(call, pluginConfig)
        } else {
            files[getStaticFileName(call)]?.let { call.respond(it) }
        }
    }

    private suspend fun respondWithSchema(
        call: ApplicationCall,
        pluginConfig: OpenAPIConfiguration,
    ) {
        when (config.schemaType) {
            OpenAPISchemaType.JSON -> {
                call.respondText(ContentType.Application.Json, HttpStatusCode.OK) { pluginConfig.schemaHolder.json() }
            }

            OpenAPISchemaType.YAML -> {
                call.respondText(ContentType.Text.Plain, HttpStatusCode.OK) { pluginConfig.schemaHolder.yaml() }
            }
        }
    }

    private fun isSchemaRequest(call: ApplicationCall): Boolean {
        val callPath = call.request.path()
        val schemaPath = config.schemaPath
        return callPath == schemaPath
    }

    private fun getStaticFileName(call: ApplicationCall): String {
        val callPath = call.request.path()
        val fileName = callPath.removePrefix(config.docsPath).trimEnd('/')

        return fileName
            .ifEmpty {
                return "index.html"
            }.trimStart('/')
    }
}

internal class WebUiResource(
    private val bytes: ByteArray,
    override val contentType: ContentType,
) : OutgoingContent.ByteArrayContent() {
    constructor(
        url: URL,
    ) : this(
        url.readBytes(),
        url.run {
            val extension = file.substring(file.lastIndexOf(".") + 1)
            extensionToContentType[extension] ?: ContentType.Text.Html
        },
    )

    companion object {
        private val extensionToContentType =
            mapOf(
                "html" to ContentType.Text.Html,
                "css" to ContentType.Text.CSS,
                "js" to ContentType.Text.JavaScript,
                "json" to ContentType.Application.Json,
                "png" to ContentType.Image.PNG,
            )

        fun index(openapiURL: String): WebUiResource =
            WebUiResource(
                // language=HTML
                """
                <!-- HTML for static distribution bundle build -->
                <!DOCTYPE html>
                <html lang="en">
                  <head>
                    <meta charset="UTF-8">
                    <title>Swagger UI</title>
                    <link rel="stylesheet" type="text/css" href="./swagger-ui.css" />
                    <link rel="stylesheet" type="text/css" href="index.css" />
                    <link rel="icon" type="image/png" href="./favicon-32x32.png" sizes="32x32" />
                    <link rel="icon" type="image/png" href="./favicon-16x16.png" sizes="16x16" />
                  </head>
                  <body>
                    <div id="swagger-ui"></div>
                    <script src="./swagger-ui-bundle.js" charset="UTF-8"> </script>
                    <script src="./swagger-ui-standalone-preset.js" charset="UTF-8"> </script>
                    <script type="text/javascript">
                    SwaggerUIBundle({
                        url: "$openapiURL",
                        dom_id: '#swagger-ui',
                        deepLinking: true,
                        presets: [
                          SwaggerUIBundle.presets.apis,
                          SwaggerUIStandalonePreset
                        ],
                        plugins: [
                          SwaggerUIBundle.plugins.DownloadUrl
                        ],
                        layout: "StandaloneLayout"
                      });
                    </script>
                  </body>
                </html>
                """.trimIndent()
                    .toByteArray(),
                ContentType.Text.Html,
            )
    }

    override val contentLength: Long by lazy { bytes.size.toLong() }

    override fun bytes() = bytes
}
