package com.gautam.infusory.features.models.domain.model

/**
 * A text label for one part of a model, e.g. "Eyepiece".
 *
 * @property nodeName the glTF node the label is anchored to. The label follows that node's
 * position on screen.
 * @property text what the label says (the node's `extras.prop`).
 */
data class ModelPartLabel(
    val nodeName: String,
    val text: String,
)
