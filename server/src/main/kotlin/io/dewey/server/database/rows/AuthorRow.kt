package io.dewey.server.database.rows

import io.dewey.models.Author
import io.dewey.models.ChangeType
import io.dewey.server.database.access.imagePreviews
import io.dewey.server.database.tables.AuthorField
import io.dewey.server.database.tables.AuthorTable
import kotlinx.datetime.LocalDate
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.Transaction
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.time.Instant
import kotlin.uuid.Uuid

data class AuthorRow(
    val id: Uuid,
    val library: Uuid,
    val name: String,
    val taggedName: String?,
    val biography: String?,
    val website: String?,
    val birthDate: LocalDate?,
    val bornIn: String?,
    val deathDate: LocalDate?,
    val provider: String?,
    val providerID: String?,
    val imageID: Uuid?,
    val locked: Set<AuthorField>,
    val addedAt: Instant,
)

context(_: Transaction)
fun AuthorRow.toModel(): Author = authorsToModels(listOf(this)).single()

context(_: Transaction)
fun authorsToModels(rows: List<AuthorRow>): List<Author> {
    if (rows.isEmpty()) return emptyList()
    val previews = imagePreviews(rows.map { it.imageID })
    return rows.map { row ->
        Author(
            id = row.id,
            libraryId = row.library,
            name = row.name,
            biography = row.biography,
            provider = row.provider,
            birthDate = row.birthDate,
            bornIn = row.bornIn,
            deathDate = row.deathDate,
            imageID = row.imageID,
            imagePreview = previews[row.imageID],
            website = row.website,
            providerID = row.providerID,
            addedAt = row.addedAt,
        )
    }
}

fun ResultRow.toAuthorRow(): AuthorRow =
    AuthorRow(
        id = this[AuthorTable.id].value,
        library = this[AuthorTable.library].value,
        name = this[AuthorTable.name],
        taggedName = this[AuthorTable.taggedName],
        biography = this[AuthorTable.biography],
        website = this[AuthorTable.website],
        birthDate = this[AuthorTable.birthDate],
        bornIn = this[AuthorTable.bornIn],
        deathDate = this[AuthorTable.deathDate],
        provider = this[AuthorTable.provider],
        providerID = this[AuthorTable.providerId],
        imageID = this[AuthorTable.imageId]?.value,
        locked = this[AuthorTable.locked],
        addedAt = this[AuthorTable.createdAt],
    )

context(_: Transaction)
fun AuthorTable.update(
    stored: AuthorRow,
    row: AuthorRow,
) {
    if (stored == row) return
    update({ id eq row.id }) {
        it[name] = row.name
        it[taggedName] = row.taggedName
        it[biography] = row.biography
        it[website] = row.website
        it[birthDate] = row.birthDate
        it[bornIn] = row.bornIn
        it[deathDate] = row.deathDate
        it[provider] = row.provider
        it[providerId] = row.providerID
        it[imageId] = row.imageID
        it[locked] = row.locked
    }
    record(ChangeType.UPDATED, listOf(row.id))
}
