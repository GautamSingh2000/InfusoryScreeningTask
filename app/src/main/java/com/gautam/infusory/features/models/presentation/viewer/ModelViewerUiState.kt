package com.gautam.infusory.features.models.presentation.viewer

import com.gautam.infusory.core.model.DomainError
import com.gautam.infusory.features.models.domain.model.ModelEntry

/**
 * Everything the viewer screen shows, as one value.
 *
 * @property catalog the models the "Add model" list offers.
 * @property boxes the models on screen, in draw order (last = on top).
 */
data class ModelViewerUiState(
    val isCatalogLoading: Boolean = true,
    val catalog: List<ModelEntry> = emptyList(),
    val isPickerVisible: Boolean = false,
    val boxes: List<ModelBox> = emptyList(),
    val error: DomainError? = null,
)
