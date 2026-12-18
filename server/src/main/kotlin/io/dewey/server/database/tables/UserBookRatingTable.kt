package io.dewey.server.database.tables

import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.Table

object UserBookRatingTable : Table("user_book_rating") {
    val user = reference("user_id", UserTable, onDelete = ReferenceOption.CASCADE)
    val book = reference("book_id", BookTable, onDelete = ReferenceOption.CASCADE)
    val rating = float("rating")

    override val primaryKey = PrimaryKey(user, book)
}
