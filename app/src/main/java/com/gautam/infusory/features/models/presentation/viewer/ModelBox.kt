package com.gautam.infusory.features.models.presentation.viewer

import com.gautam.infusory.features.models.domain.model.ModelData
import com.gautam.infusory.features.models.domain.model.ModelEntry

/**
 * One model on screen, inside its box.
 *
 * @property id unique per box, so the same model can be added twice and still be told apart.
 */
data class ModelBox(
    val id: Long,
    val entry: ModelEntry,
    val data: ModelData,
    val bounds: ModelBounds,
)

/** A box's rectangle in screen pixels, Android-style: origin at the TOP-left. */
data class ModelBounds(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
)
