package com.gautam.infusory.features.models.domain.usecase

import com.gautam.infusory.core.model.Outcome
import com.gautam.infusory.features.models.domain.model.ModelData
import com.gautam.infusory.features.models.domain.model.ModelEntry
import com.gautam.infusory.features.models.domain.repository.ModelRepository

class LoadModelUseCase(private val repository: ModelRepository) {
    suspend operator fun invoke(entry: ModelEntry): Outcome<ModelData> = repository.modelData(entry)
}
