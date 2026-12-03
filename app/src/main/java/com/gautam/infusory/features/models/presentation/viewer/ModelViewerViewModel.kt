package com.gautam.infusory.features.models.presentation.viewer

import com.gautam.infusory.core.model.DomainError
import com.gautam.infusory.core.model.Outcome
import com.gautam.infusory.core.ui.BaseViewModel
import com.gautam.infusory.features.models.domain.model.ModelData
import com.gautam.infusory.features.models.domain.model.ModelEntry
import com.gautam.infusory.features.models.domain.usecase.GetModelsUseCase
import com.gautam.infusory.features.models.domain.usecase.LoadModelUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min

/**
 * Owns which models are on screen and where. It survives rotation, so the boxes do too:
 * after rotation the new renderer simply redraws whatever this state says.
 */
class ModelViewerViewModel(
    private val getModels: GetModelsUseCase,
    private val loadModel: LoadModelUseCase,
) : BaseViewModel() {

    private val _state = MutableStateFlow(ModelViewerUiState())
    val state: StateFlow<ModelViewerUiState> = _state.asStateFlow()

    private var nextBoxId = 0L
    private var area = ModelArea.Empty

    init {
        loadCatalog()
    }

    /**
     * The size of the area the boxes live in, in pixels, and the smallest box side allowed.
     * Called on first layout and again after rotation, when the screen changes shape.
     */
    fun onContainerSized(width: Int, height: Int, minBoxSide: Float) {
        val newArea = ModelArea(width.toFloat(), height.toFloat(), minBoxSide)
        if (newArea == area) return
        area = newArea
        // After rotation a box may stick out of the new screen: pull every box back inside.
        _state.update { current ->
            current.copy(boxes = current.boxes.map { it.copy(bounds = it.bounds.keptInside(newArea)) })
        }
    }

    fun onAddModelClick() = _state.update { it.copy(isPickerVisible = true) }

    fun onPickerDismissed() = _state.update { it.copy(isPickerVisible = false) }

    fun onModelPicked(entry: ModelEntry) {
        _state.update { it.copy(isPickerVisible = false) }
        scope.launch {
            when (val outcome = loadModel(entry)) {
                is Outcome.Success -> addBox(entry, outcome.value)
                is Outcome.Failure -> _state.update { it.copy(error = outcome.error) }
            }
        }
    }

    /** A finger went down on the box: bring it to the front, like a window on a desktop. */
    fun onBoxTouched(boxId: Long) = _state.update { current ->
        val reordered = current.boxes.withBoxOnTop(boxId)
        // Same list = already on top: return the same state, so StateFlow emits nothing.
        if (reordered === current.boxes) current else current.copy(boxes = reordered)
    }

    /** One finger dragged the box by ([dx], [dy]) pixels. */
    fun onBoxDragged(boxId: Long, dx: Float, dy: Float) =
        updateBounds(boxId) { it.movedBy(dx, dy, area) }

    /** Two fingers pinched the box: [zoom] > 1 grows it, < 1 shrinks it. */
    fun onBoxPinched(boxId: Long, zoom: Float) =
        updateBounds(boxId) { it.scaledBy(zoom, area) }

    /** The renderer could not build a model from its data: drop the box and tell the user. */
    fun onModelFailed(boxId: Long) = _state.update { current ->
        current.copy(
            boxes = current.boxes.filterNot { it.id == boxId },
            error = DomainError.InvalidData,
        )
    }

    fun onErrorShown() = _state.update { it.copy(error = null) }

    private fun loadCatalog() {
        scope.launch {
            val outcome = getModels()
            _state.update { current ->
                when (outcome) {
                    is Outcome.Success -> current.copy(isCatalogLoading = false, catalog = outcome.value)
                    is Outcome.Failure -> current.copy(isCatalogLoading = false, error = outcome.error)
                }
            }
        }
    }

    private fun addBox(entry: ModelEntry, data: ModelData) {
        val id = nextBoxId++ // outside update{}: its lambda may run more than once
        _state.update { current ->
            val box = ModelBox(id, entry, data, defaultBounds(index = current.boxes.size))
            current.copy(boxes = current.boxes + box)
        }
    }

    /**
     * Replaces one box's bounds. If nothing changed (e.g. dragging against the screen edge),
     * the new state equals the old one and StateFlow emits nothing: no recomposition, no redraw.
     */
    private inline fun updateBounds(boxId: Long, crossinline change: (ModelBounds) -> ModelBounds) =
        _state.update { current ->
            current.copy(
                boxes = current.boxes.map { box ->
                    if (box.id == boxId) box.copy(bounds = change(box.bounds)) else box
                },
            )
        }

    /**
     * Where a new box appears: a square of 60% of the short screen side. The first one is
     * centred; the next ones shift diagonally (+1, -1, +2, -2 steps) so boxes do not hide
     * each other exactly.
     */
    private fun defaultBounds(index: Int): ModelBounds {
        val shortSide = min(area.width, area.height)
        val size = max(shortSide * DEFAULT_BOX_FRACTION, area.minBoxSide)
        val step = shortSide * CASCADE_STEP_FRACTION
        val shift = CASCADE_SHIFTS[index % CASCADE_SHIFTS.size] * step
        return ModelBounds(
            left = (area.width - size) / 2f + shift,
            top = (area.height - size) / 2f + shift,
            width = size,
            height = size,
        ).keptInside(area)
    }

    private companion object {
        const val DEFAULT_BOX_FRACTION = 0.6f
        const val CASCADE_STEP_FRACTION = 0.08f
        val CASCADE_SHIFTS = intArrayOf(0, 1, -1, 2, -2)
    }
}
