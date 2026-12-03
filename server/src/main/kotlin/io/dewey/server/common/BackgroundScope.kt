package io.dewey.server.common

import io.github.oshai.kotlinlogging.KotlinLogging.logger
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

private val log = logger {}

// A failing coroutine takes down only itself, not the other work of its owner
fun backgroundScope() =
    CoroutineScope(
        SupervisorJob() + Dispatchers.IO +
            CoroutineExceptionHandler { _, failure -> log.error(failure) { "A background coroutine failed" } },
    )
