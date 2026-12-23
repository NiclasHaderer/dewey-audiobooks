package io.dewey.server.database.tables

import org.jetbrains.exposed.v1.core.ReferenceOption.CASCADE
import org.jetbrains.exposed.v1.core.Table

// Not columns of ImageTable, because to read a column stored after the image, SQLite has to step through the whole image.
object ImagePreviewTable : Table("image_preview") {
    val image = reference("image_id", ImageTable, onDelete = CASCADE)
    val width = integer("width")
    val height = integer("height")
    val blur = text("blur")

    override val primaryKey = PrimaryKey(image)
}
