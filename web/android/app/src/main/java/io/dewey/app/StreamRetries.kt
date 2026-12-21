package io.dewey.app

import androidx.media3.common.C
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy

// A phone loses its connection for minutes at a time, in a tunnel or a lift. The player keeps playing from its buffer
// meanwhile, and a book that has played keeps retrying for as long as the connection is gone, so it waits instead of
// failing once the buffer runs dry and plays on by itself when the connection is back. A bounded count would not do,
// because the retries count from the first failure, so they would be used up while the buffer still played.
//
// A book that was never ready to play keeps the default count, so a server that cannot be reached fails within
// seconds instead of loading forever. Media3 asks for the count each time it checks for an error, so the answer can
// change once the book is ready. A failure that is not retried at all fails right away whatever the count.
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
