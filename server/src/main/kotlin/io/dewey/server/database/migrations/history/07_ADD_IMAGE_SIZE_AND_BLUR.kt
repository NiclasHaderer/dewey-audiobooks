package io.dewey.server.database.migrations.history

import io.dewey.server.database.migrations.Migration
import org.jetbrains.exposed.v1.core.dao.id.UuidTable
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager

class `07_ADD_IMAGE_SIZE_AND_BLUR` : Migration() {
    private object Image : UuidTable("image") {
        val width = integer("width").nullable()
        val height = integer("height").nullable()
        val blur = text("blur").nullable()
    }

    override fun migrate() {
        val transaction = TransactionManager.current()
        SchemaUtils.addMissingColumnsStatements(Image).forEach { transaction.exec(it) }
    }
}
