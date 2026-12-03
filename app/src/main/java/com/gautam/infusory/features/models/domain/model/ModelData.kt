package com.gautam.infusory.features.models.domain.model

import java.nio.ByteBuffer

/**
 * The content of a model, ready to hand to the renderer.
 *
 * A plain class, NOT a data class, on purpose: a data class would compare [glb] byte by byte
 * (ByteBuffer.equals compares content), i.e. megabytes on every UI-state comparison.
 * Identity equality is what we want: same loaded model = same object.
 */
class ModelData(val glb: ByteBuffer)
