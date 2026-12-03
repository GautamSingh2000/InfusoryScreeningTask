package com.gautam.infusory.features.models.domain.repository

import com.gautam.infusory.core.model.Outcome
import com.gautam.infusory.features.models.domain.model.ModelData
import com.gautam.infusory.features.models.domain.model.ModelEntry

interface ModelRepository {

    /** Every model bundled with the app. */
    suspend fun models(): Outcome<List<ModelEntry>>

    /** The content of [entry]. Cached: asking twice for the same model reads the file once. */
    suspend fun modelData(entry: ModelEntry): Outcome<ModelData>
}
