package io.dewey.metadata

import io.dewey.models.Library
import io.github.oshai.kotlinlogging.KotlinLogging.logger

class MetadataAgents(
    private val items: List<MetadataAgent>,
) : List<MetadataAgent> by items {
    private val log = logger {}

    private val byName by lazy { associateBy { it.name } }

    fun named(names: List<String>): List<MetadataAgent> = names.distinct().mapNotNull { byName[it] }

    fun forLibrary(library: Library): MetadataAgentWrapper {
        val libraryAgents = library.metadataAgents.map { it.name }
        val agentsToUse = named(libraryAgents)
        if (agentsToUse.isEmpty()) {
            log.warn {
                "Library does not reference any available metadata agents " +
                    "(available agents: ${map { it.name }}) (library agents: $libraryAgents)"
            }
        }
        return MetadataAgentWrapper(agentsToUse, combineFields = library.combineMetadataAgentFields)
    }
}
