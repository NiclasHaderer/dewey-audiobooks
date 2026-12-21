package io.dewey.app

import androidx.media3.common.C
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy

// A phone loses its connection for minutes at a time, in a tunnel or a lift. The player keeps playing from its buffer
// meanwhile, and the retries count from the first failure, not from when the buffer runs dry. So a book that plays
// only stops once the buffer is empty and about three minutes of retries have failed. The default policy gives up
// after a few seconds of retries.
//
// A book that was never ready to play keeps the default count, so a server that cannot be reached fails within
// seconds instead of loading for minutes. Media3 asks for the count each time it checks for an error, so the answer
// can change once the book is ready.
class StreamRetries(
    private val wasReady: () -> Boolean,
) : DefaultLoadErrorHandlingPolicy() {
    override fun getMinimumLoadableRetryCount(dataType: Int): Int =
        if (wasReady()) MAX_RETRIES else super.getMinimumLoadableRetryCount(dataType)

    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        if (super.getRetryDelayMsFor(loadErrorInfo) == C.TIME_UNSET) return C.TIME_UNSET
        val status = (loadErrorInfo.exception as? HttpDataSource.InvalidResponseCodeException)?.responseCode
        return delayMs(loadErrorInfo.errorCount, status) ?: C.TIME_UNSET
    }

    companion object {
        const val MAX_RETRIES = 10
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
