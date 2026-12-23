package io.dewey.server.config

import com.cronutils.model.Cron
import com.sksamuel.hoplite.ConfigLoaderBuilder
import com.sksamuel.hoplite.addFileSource
import com.sksamuel.hoplite.sources.EnvironmentVariablesPropertySource
import io.dewey.server.common.extensions.toCron
import java.nio.file.Path
import kotlin.io.path.createDirectories

data class DeweyConfig(
    val dataDir: Path = Path.of("data"),
    val port: Int = 8080,
    val baseUrl: String = "/",
    // The built web app, served next to the API. Unset in development, where Vite serves it and proxies the API.
    val webDir: Path? = null,
    // Only marks the auth cookies as secure, the server itself never terminates TLS
    val tls: Boolean = false,
    // How many reverse proxies a request passes on its way here, each of which has to append to X-Forwarded-For. Behind a
    // proxy, 0 makes all clients look like one, so somebody guessing a password keeps its owner from logging in. A number
    // that is too high lets a client make up its address and guess without limit.
    val trustedProxies: Int = 0,
    val allowNewSignups: Boolean = true,
    val fullScanCron: Cron = "0 2 * * *".toCron(),
    // 0 derives it from the CPU count. Keep low, if you have hdds if you have SSDs go wild
    val scanThreads: Int = 0,
    // How long a file has to keep the mtime before it is read
    val settleMillis: Long = 2000,
    // How long file changes and new items wait for more of their kind, so a burst becomes one job instead of many
    val batchQuietMillis: Long = 1000,
    // Progress older than this drops out of "continue listening", but stays resumable
    val continueListeningWeeks: Int = 8,
    // The git tag, set by the image of a release
    val release: String = "dev",
) {
    val importThreads: Int
        get() = if (scanThreads > 0) scanThreads else (Runtime.getRuntime().availableProcessors() - 1).coerceIn(2, 6)

    val jwtKeyFile: Path get() = dataDir.resolve("jwt.pem")
    val sqliteFile: Path get() = dataDir.resolve("dewey.db")

    companion object {
        private const val ENV_PREFIX = "DEWEY_"
        private const val CONFIG_PATH_ENV = "DEWEY_CONFIG_PATH"

        fun load(environment: Map<String, String> = System.getenv()): DeweyConfig {
            val loader =
                ConfigLoaderBuilder
                    .default()
                    .withResolveTypesCaseInsensitive()
                    .addDecoder(CronDecoder())
                    .addPropertySource(
                        EnvironmentVariablesPropertySource(
                            environmentVariableMap = { deweyEnvironment(environment) },
                            prefix = ENV_PREFIX,
                        ),
                    )

            val configPath = environment[CONFIG_PATH_ENV]
            if (configPath != null) {
                loader.addFileSource(configPath)
            } else {
                loader.addFileSource("dewey-config.yaml", optional = true)
                loader.addFileSource("dewey-config.json", optional = true)
            }

            return loader.build().loadConfigOrThrow<DeweyConfig>().also { it.dataDir.createDirectories() }
        }

        private fun deweyEnvironment(environment: Map<String, String>): Map<String, String> =
            environment
                .filterKeys { it.startsWith(ENV_PREFIX) && it != CONFIG_PATH_ENV }
                // Hoplite nests on every "_", which would turn DEWEY_DATA_DIR into data.dir instead of dataDir
                .mapKeys { (key, _) -> ENV_PREFIX + camelCase(key.removePrefix(ENV_PREFIX)) }

        private fun camelCase(name: String): String =
            name
                .lowercase()
                .split('_')
                .filter { it.isNotEmpty() }
                .mapIndexed { index, word -> if (index == 0) word else word.replaceFirstChar { it.uppercase() } }
                .joinToString("")
    }
}
