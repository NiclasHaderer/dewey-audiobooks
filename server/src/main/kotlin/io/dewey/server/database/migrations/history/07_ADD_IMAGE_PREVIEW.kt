package io.dewey.server.database.migrations.history

import io.dewey.server.database.migrations.Migration
import org.jetbrains.exposed.v1.core.ReferenceOption.CASCADE
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.dao.id.UuidTable
import org.jetbrains.exposed.v1.jdbc.SchemaUtils

class `07_ADD_IMAGE_PREVIEW` : Migration() {
    private object Image : UuidTable("image")

    private object ImagePreview : Table("image_preview") {
        val image = reference("image_id", Image, onDelete = CASCADE)
        val width = integer("width")
        val height = integer("height")
        val blur = text("blur")

        override val primaryKey = PrimaryKey(image)
    }

    override fun migrate() {
        SchemaUtils.create(ImagePreview)
    }
}
