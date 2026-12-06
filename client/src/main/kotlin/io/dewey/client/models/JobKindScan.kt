package io.dewey.client.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
@SerialName("scan")
data class JobKindScan(
    val libraryId: Uuid,
    val reanalyze: Boolean,
    val reason: ScanReason,
) : JobKind
