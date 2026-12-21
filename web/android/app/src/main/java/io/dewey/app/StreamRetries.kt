package io.dewey.app

import androidx.media3.common.C
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy

// A phone loses its connection for minutes at a time, in a tunnel or a lift. The player keeps playing from its buffer
// meanwhile, and only fails once that buffer is empty and the retries have run out. With the default policy, that is a
// few seconds after the buffer runs dry, so the book stops when the connection would have come back soon after.
class StreamRetries : DefaultLoadErrorHandlingPolicy(MAX_RETRIES) {
    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        if (super.getRetryDelayMsFor(loadErrorInfo) == C.TIME_UNSET) return C.TIME_UNSET
        val status = (loadErrorInfo.exception as? HttpDataSource.InvalidResponseCodeException)?.responseCode
        return delayMs(loadErrorInfo.errorCount, status) ?: C.TIME_UNSET
    }

    companion object {
        // About three minutes of retries once the buffer is empty.
        const val MAX_RETRIES = 10
        private const val FIRST_DELAY_MS = 1_000L
        private const val MAX_DELAY_MS = 30_000L

        // A missing track or a refused request stays that way, so only a server that is busy or down, and a request
        // that timed out, are tried again. A 401 is tried again because each request asks for a fresh token.
        fun delayMs(
            errorCount: Int,
            status: Int?,
        ): Long? {
            if (status != null && status in 400..499 && status !in listOf(401, 408, 429)) return null
            return (FIRST_DELAY_MS shl (errorCount - 1).coerceIn(0, 5)).coerceAtMost(MAX_DELAY_MS)
        }
    }
}
