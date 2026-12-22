package io.dewey.server.api

import io.dewey.models.ChangeEvent
import io.dewey.models.ChangeEventBatch
import io.dewey.models.ChangeType
import io.dewey.models.ChangedEntity
import io.dewey.openapi.ktor.errors.ErrorResponse
import io.dewey.openapi.ktor.webSocket
import io.dewey.server.events.ChangeEvents
import io.dewey.server.plugins.auth.DeweyPrincipalImpl
import io.dewey.server.plugins.auth.limitedTo
import io.dewey.server.plugins.auth.resolveUserPermissions
import io.dewey.server.repositories.AccessTokenRepository
import io.ktor.server.auth.principal
import io.ktor.server.routing.Routing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.ktor.ext.inject
import kotlin.uuid.Uuid

fun Routing.eventRouting() {
    val changeEvents by inject<ChangeEvents>()
    val accessTokens by inject<AccessTokenRepository>()

    // Read again instead of taken from the principal, which keeps what the token was allowed when the socket opened
    suspend fun readableLibraries(principal: DeweyPrincipalImpl): Set<Uuid> =
        withContext(Dispatchers.IO) {
            val user = resolveUserPermissions(principal.userId)
            val permissions =
                principal.accessToken?.let { token ->
                    user.limitedTo(accessTokens.getTokenPermissions(token.id) ?: return@withContext emptySet())
                } ?: user
            permissions.libraries.mapTo(mutableSetOf()) { it.id }
        }

    webSocket<Api.Events, Unit, ChangeEventBatch> {
        val principal =
            call.principal<DeweyPrincipalImpl>()
                ?: throw ErrorResponse.internalError("Could not get principal of the event socket")

        val forwarding =
            launch {
                var permissionVersion = changeEvents.permissionsVersion
                var readable = readableLibraries(principal)
                // Tells the client from when on no commit is missed, the handshake finishes earlier
                val listening = ChangeEventBatch(emptyList())
                changeEvents.listen { send(listening) }.collect { batch ->
                    val version = changeEvents.permissionsVersion
                    // An admin reads a library from the moment it exists, without anyone granting it
                    if (version != permissionVersion || batch.events.any { it.isNewLibrary }) {
                        permissionVersion = version
                        readable = readableLibraries(principal)
                    }
                    val events = batch.events.filter { it.libraryId in readable || it.isDeletedLibrary }
                    if (events.isNotEmpty() || batch.missedPreviousEvents) send(batch.copy(events = events))
                }
            }
        incoming.collect {}
        forwarding.cancel()
    }
}

private val ChangeEvent.isNewLibrary get() = entity == ChangedEntity.LIBRARY && type == ChangeType.CREATED

// Sent to everyone: the permissions that would say who may know are deleted with the library
private val ChangeEvent.isDeletedLibrary get() = entity == ChangedEntity.LIBRARY && type == ChangeType.DELETED
