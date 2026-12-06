package io.dewey.client.models

enum class ScanReason {
    REQUESTED,
    STARTUP,
    SCHEDULE,
    LIBRARY_CHANGED,
    MISSED_FILE_CHANGES,
}
