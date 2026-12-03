package com.gautam.infusory.features.models.domain.model

/**
 * One model the user can pick from the "Add model" list.
 *
 * @property id stable identifier (the file name), unique within the catalog.
 * @property displayName what the list shows.
 * @property assetPath where the .glb lives inside the APK's assets.
 */
data class ModelEntry(
    val id: String,
    val displayName: String,
    val assetPath: String,
)
