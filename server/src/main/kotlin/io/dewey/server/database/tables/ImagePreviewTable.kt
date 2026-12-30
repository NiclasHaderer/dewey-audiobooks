package io.dewey.server.database.tables

import org.jetbrains.exposed.v1.core.ReferenceOption.CASCADE
import org.jetbrains.exposed.v1.core.Table

// Not columns of ImageTable. SQLite skips a large value that a query does not select, but not when it reads a column stored
// after it. That column sits at the end of a chain of pages, so SQLite has to read every page of the image to get there.
object ImagePreviewTable : Table("image_preview") {
    val image = reference("image_id", ImageTable, onDelete = CASCADE)
    val width = integer("width")
    val height = integer("height")
    val blur = text("blur")

    override val primaryKey = PrimaryKey(image)
}
