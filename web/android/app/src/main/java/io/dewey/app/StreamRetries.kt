package io.dewey.app

import androidx.media3.common.C
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy

// A phone can lose its connection for minutes, so a book that has played retries until it is back. A fixed count would
// run out while the buffer still plays, because it starts at the first failure. ExoPlayer itself gives up once the
// buffer has been empty for 10 minutes.
//
// A book that never played keeps the default count, so an unreachable server fails instead of loading forever.
class StreamRetries(
    private val wasReady: () -> Boolean,
) : DefaultLoadErrorHandlingPolicy() {
    override fun getMinimumLoadableRetryCount(dataType: Int): Int =
        if (wasReady()) Int.MAX_VALUE else super.getMinimumLoadableRetryCount(dataType)

    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        if (super.getRetryDelayMsFor(loadErrorInfo) == C.TIME_UNSET) return C.TIME_UNSET
        val status = (loadErrorInfo.exception as? HttpDataSource.InvalidResponseCodeException)?.responseCode
        return delayMs(loadErrorInfo.errorCount, status) ?: C.TIME_UNSET
    }

    companion object {
        private const val FIRST_DELAY_MS = 1_000L
        private const val MAX_DELAY_MS = 30_000L

        // A missing track or a refused request stays that way, so only a server that is busy or down, and a request
        // that timed out, are tried again.
        fun delayMs(
            errorCount: Int,
            status: Int?,
        ): Long? {
            if (status != null && status in 400..499 && status !in listOf(408, 429)) return null
            return (FIRST_DELAY_MS shl (errorCount - 1).coerceIn(0, 5)).coerceAtMost(MAX_DELAY_MS)
        }
    }
}
