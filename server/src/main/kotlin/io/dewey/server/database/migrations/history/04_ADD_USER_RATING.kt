package io.dewey.server.database.migrations.history

import io.dewey.server.database.migrations.Migration
import org.jetbrains.exposed.v1.core.ReferenceOption.CASCADE
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.dao.id.UuidTable
import org.jetbrains.exposed.v1.jdbc.SchemaUtils

class `04_ADD_USER_RATING` : Migration() {
    private object User : UuidTable("user")

    private object Book : UuidTable("book")

    private object UserBookRating : Table("user_book_rating") {
        val user = reference("user_id", User, onDelete = CASCADE)
        val book = reference("book_id", Book, onDelete = CASCADE)
        val rating = float("rating")
        override val primaryKey = PrimaryKey(user, book)
    }

    override fun migrate() {
        SchemaUtils.create(UserBookRating)
    }
}
