package io.dewey.server.api

import io.dewey.models.ChangeEvent
import io.dewey.models.ChangeEventBatch
import io.dewey.models.ChangeType
import io.dewey.models.ChangedEntity
import io.dewey.openapi.ktor.errors.ErrorResponse
import io.dewey.openapi.ktor.webSocket
import io.dewey.server.events.ChangeEvents
import io.dewey.server.plugins.auth.DeweyPrincipalImpl
import io.ktor.server.routing.Routing
import kotlinx.coroutines.launch
import org.koin.ktor.ext.inject

fun Routing.eventRouting() {
    val changeEvents by inject<ChangeEvents>()

    webSocket<Api.Events, Unit, ChangeEventBatch> {
        val forwarding =
            launch {
                // Tells the client from when on no commit is missed, the handshake finishes earlier
                val listening = ChangeEventBatch(emptyList())
                changeEvents.listen { send(listening) }.collect { batch ->
                    val principal =
                        currentPrincipal<DeweyPrincipalImpl>()
                            ?: throw ErrorResponse.internalError("Could not get principal of the event socket")
                    val readable = principal.readableLibraries
                    val events = batch.events.filter { it.libraryId in readable || it.isDeletedLibrary }
                    if (events.isNotEmpty() || batch.missedPreviousEvents) send(batch.copy(events = events))
                }
            }
        incoming.collect {}
        forwarding.cancel()
    }
}

// Sent to everyone: the permissions that would say who may know are deleted with the library
private val ChangeEvent.isDeletedLibrary get() = entity == ChangedEntity.LIBRARY && type == ChangeType.DELETED
