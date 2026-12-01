package com.asterion.art.creation

import java.util.UUID
import kotlinx.serialization.Serializable

/** Shared working project identity. Specialist content stays in its authoritative store. */
@Serializable
data class ProductionProject(
    val id: String,
    val name: String,
    val createdAt: Long,
    val schemaVersion: Int = 1,
) {
    init {
        requireProjectId(id)
        require(name.isNotBlank())
        require(schemaVersion == 1)
    }
}

internal fun requireProjectId(id: String) {
    require(UUID.fromString(id).toString() == id) { "Invalid project identity" }
}
