package io.dewey.server.database

import io.github.classgraph.ClassGraph
import org.jetbrains.exposed.v1.core.Table

private const val TABLES_PACKAGE = "io.dewey.server.database.tables"

val DEWEY_TABLES: Array<Table> by lazy {
    val tables =
        ClassGraph()
            .enableClasspath()
            .acceptPackages(TABLES_PACKAGE)
            .enableClassInfo()
            .scan()
            .use { scan -> scan.allClasses.map { it.name } }
            .mapNotNull { Class.forName(it).kotlin.objectInstance as? Table }
            .sortedBy { it.tableName }

    check(tables.isNotEmpty()) { "No Exposed tables found in $TABLES_PACKAGE" }
    tables.toTypedArray()
}
