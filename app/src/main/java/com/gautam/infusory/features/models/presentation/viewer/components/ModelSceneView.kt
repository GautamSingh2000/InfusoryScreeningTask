package com.gautam.infusory.features.models.presentation.viewer.components

import android.util.Log
import android.view.SurfaceView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.gautam.infusory.core.render.ModelInstance
import com.gautam.infusory.core.render.SceneRenderer
import com.gautam.infusory.features.models.presentation.viewer.ModelBox
import kotlin.math.roundToInt

private const val TAG = "ModelSceneView"

/**
 * The 3D layer: one SurfaceView drawing every [ModelBox] into its own rectangle, with one
 * label overlay on top of it.
 *
 * It is a "follower": [boxes] (from the ViewModel) is the truth, and this composable only makes
 * the renderer match it: new box -> create its 3D model, moved or resized box -> move its
 * viewport, rotated/zoomed -> move its camera, closed box -> free its model, labels on/off ->
 * tell the overlay.
 */
@Composable
fun ModelSceneView(
    boxes: List<ModelBox>,
    onModelFailed: (boxId: Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val sceneRenderer = remember { SceneRenderer(context.applicationContext) }
    val labelOverlay = remember { ModelLabelOverlayView(context) }
    // box id -> its 3D model. Lives exactly as long as the renderer that owns the models.
    val instances = remember(sceneRenderer) { HashMap<Long, ModelInstance>() }
    val currentOnModelFailed by rememberUpdatedState(onModelFailed)

    // Pause/resume follow the lifecycle; leaving the screen frees every GPU resource.
    DisposableEffect(lifecycle, sceneRenderer) {
        lifecycle.addObserver(sceneRenderer)
        // Every drawn 3D frame (textures arriving, surface resized...) re-projects the labels.
        sceneRenderer.onFrameDrawn = labelOverlay::onSceneFrameDrawn
        onDispose {
            lifecycle.removeObserver(sceneRenderer)
            sceneRenderer.destroy()
        }
    }

    // SideEffect = "after every successful recomposition, push the new state into a
    // non-Compose object". It runs synchronously on the main thread (Filament's thread) in the
    // same frame, without starting and cancelling a coroutine on every drag event.
    SideEffect {
        var drawPosition = 0 // counts only boxes that really have a 3D model
        labelOverlay.beginUpdate()
        for (box in boxes) {
            val instance = instances[box.id] ?: try {
                val nodeNames = box.data.labels.map { it.nodeName } // once per model, not per frame
                sceneRenderer.addModel(box.data.glb, nodeNames).also { instances[box.id] = it }
            } catch (e: IllegalArgumentException) {
                Log.e(TAG, "Could not build model ${box.entry.id}", e)
                currentOnModelFailed(box.id)
                continue
            }
            val left = box.bounds.left.roundToInt()
            val top = box.bounds.top.roundToInt()
            val width = box.bounds.width.roundToInt()
            val height = box.bounds.height.roundToInt()
            sceneRenderer.setModelBounds(instance, left, top, width, height)
            val orbit = box.orbit
            sceneRenderer.setModelOrbit(instance, orbit.yawDegrees, orbit.pitchDegrees, orbit.zoom)
            // The list order is the z-order (last = on top); the 3D draw order follows it.
            sceneRenderer.setDrawPosition(instance, drawPosition++)
            // Same rectangle and order for the labels; boxes without labels shown still count,
            // because they cover the labels of the boxes behind them.
            labelOverlay.addBox(instance, box.data.labels, box.areLabelsVisible, left, top, width, height)
        }
        // drawPosition = how many boxes have a 3D model. More models than that means a box was
        // closed: free its model. (Checked by count first, so a drag event does no extra work.)
        if (instances.size > drawPosition) removeClosedModels(boxes, instances, sceneRenderer)
        // Last: the overlay now only refers to live models; it redraws in this same UI frame,
        // so the labels move together with the box outlines.
        labelOverlay.endUpdate()
    }

    Box(modifier) {
        AndroidView(
            factory = { SurfaceView(it).also(sceneRenderer::attachTo) },
            modifier = Modifier.fillMaxSize(),
        )
        // A normal (non-SurfaceView) View is composited ABOVE the SurfaceView's 3D image.
        AndroidView(factory = { labelOverlay }, modifier = Modifier.fillMaxSize())
        // fps + GPU time per frame. Debug/profile builds only; nothing in release.
        ModelPerformanceHud(sceneRenderer, Modifier.align(Alignment.TopStart))
    }
}

/** Frees the 3D model of every box that is no longer in [boxes] (i.e. was closed). */
private fun removeClosedModels(
    boxes: List<ModelBox>,
    instances: MutableMap<Long, ModelInstance>,
    sceneRenderer: SceneRenderer,
) {
    val iterator = instances.entries.iterator()
    while (iterator.hasNext()) {
        val (boxId, instance) = iterator.next()
        if (boxes.none { it.id == boxId }) {
            sceneRenderer.removeModel(instance) // frees GPU + native memory
            iterator.remove() // drops our last reference: nothing left to leak
        }
    }
}
