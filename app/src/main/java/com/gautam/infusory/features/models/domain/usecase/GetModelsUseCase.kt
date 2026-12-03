package com.gautam.infusory.features.models.domain.usecase

import com.gautam.infusory.core.model.Outcome
import com.gautam.infusory.features.models.domain.model.ModelEntry
import com.gautam.infusory.features.models.domain.repository.ModelRepository

class GetModelsUseCase(private val repository: ModelRepository) {
    suspend operator fun invoke(): Outcome<List<ModelEntry>> = repository.models()
}
