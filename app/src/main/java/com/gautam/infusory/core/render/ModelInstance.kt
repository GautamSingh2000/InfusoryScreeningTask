package com.gautam.infusory.core.render

import androidx.annotation.MainThread
import com.google.android.filament.Camera
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndirectLight
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * One 3D model on screen, with everything Filament needs to draw it on its own:
 * - [asset]: the loaded glTF (meshes, materials, textures).
 * - a [Scene][com.google.android.filament.Scene]: the list of things to draw (model + lights).
 * - a [Camera]: where we look from.
 * - a [View]: "draw this scene, through this camera, into this rectangle of the screen".
 *
 * Because each model has its own View, many models can share one surface: each just draws
 * into a different viewport rectangle.
 *
 * Created and destroyed only by [SceneRenderer], on the main thread.
 */
@MainThread
class ModelInstance internal constructor(
    private val engine: Engine,
    internal val asset: FilamentAsset,
    sunEntity: Int,
    indirectLight: IndirectLight,
    labelNodeNames: List<String>,
    drawDirect: Boolean,
) {
    internal val view: View = engine.createView()
    private val scene = engine.createScene()
    private val cameraEntity = EntityManager.get().create()
    private val camera = engine.createCamera(cameraEntity)

    /** Radius of a sphere that fully contains the model after [fitIntoUnitCube]. */
    private val boundingRadius: Float

    /** Camera distance at zoom 1: the whole model just fits. */
    private val fitDistance: Double

    // The camera's place on an invisible ball around the model (see setOrbit).
    private var yawDegrees = 0f
    private var pitchDegrees = 0f
    private var zoom = 1f

    // The box rectangle in Android coordinates (origin top-left), in pixels.
    private var left = 0
    private var top = 0
    private var width = 0
    private var height = 0

    // Reused on every move: dragging updates the viewport ~60 times a second, and a new
    // object each time would feed the garbage collector.
    private val viewport = Viewport(0, 0, 0, 0)

    /** True once the box has a real size; until then there is nothing to draw. */
    internal val hasArea: Boolean get() = width > 0 && height > 0

    /** True once the model's meshes are in its scene (see [showInScene]): it is on screen. */
    var isShowing: Boolean = false
        private set

    private var isDestroyed = false

    // --- Labels ---------------------------------------------------------------------------
    // For each label (same order as labelNodeNames): the node's ENTITY, or 0 if the asset has
    // no node with that name. The name search happens ONCE here, not every frame.
    //
    // Entities, not transform-component instances: an entity id stays the same for the whole
    // life of the model, but Filament may renumber component instances whenever components are
    // added or removed elsewhere (e.g. while another model loads). An instance kept from load
    // time can silently point at a different node later, so it is looked up again on use.
    private val labelEntities: IntArray = IntArray(labelNodeNames.size) { i ->
        asset.getFirstEntityByName(labelNodeNames[i])
    }

    /** How many labels this model has (same order as the names given to SceneRenderer). */
    val labelCount: Int get() = labelEntities.size

    // Reused by projectLabels() on every frame: no allocation in the per-frame path.
    private val labelPositions = FloatArray(labelCount * LABEL_STRIDE)
    private val worldTransform = FloatArray(16)
    private val viewMatrix = DoubleArray(16)
    private val projectionMatrix = DoubleArray(16)

    init {
        scene.indirectLight = indirectLight
        scene.addEntity(sunEntity)
        // The model's own entities are added later, by showInScene(), once its geometry is
        // uploaded. Drawing them earlier could show uninitialised buffers.

        boundingRadius = fitIntoUnitCube()
        // Far enough that the whole bounding sphere fits the field of view.
        fitDistance = boundingRadius / sin(Math.toRadians(FOV_DEGREES / 2))

        // Physically based camera settings; together with the light intensities in
        // SceneRenderer they decide how bright the image is.
        camera.setExposure(APERTURE, SHUTTER_SPEED, ISO)
        applyOrbit()

        view.scene = scene
        view.camera = camera
        view.applySharedSurfaceSettings(drawDirect)
    }

    /** Adds the model's meshes to its scene. Called once its geometry is on the GPU. */
    internal fun showInScene() {
        scene.addEntities(asset.entities)
        isShowing = true
    }

    /**
     * Where each label's node is on screen RIGHT NOW, in surface pixels (origin top-left, same
     * coordinates as the box). Call it every time the picture is drawn: rotating, zooming,
     * moving or resizing the box all change the answer.
     *
     * For each node, 3 steps:
     * 1. World position: the node's world transform (its own position combined with every
     *    parent's, including our fit-into-unit-cube scale). The position is the last column.
     * 2. Through the camera: clip = projection x view x position. If w <= 0 the point is
     *    behind the camera and can't be shown.
     * 3. To pixels: divide by w (perspective: far things move to the centre) -> -1..1 inside
     *    the viewport -> stretch to the box rectangle. Screen y points down, so y is flipped.
     *
     * @return a REUSED array (do not keep it): for label i, [3i] = x, [3i+1] = y,
     * [3i+2] = 1 if visible, 0 if not (node missing, behind the camera, or no box size yet).
     */
    fun projectLabels(): FloatArray {
        if (isDestroyed || !hasArea) {
            for (i in 0 until labelCount) labelPositions[i * LABEL_STRIDE + 2] = 0f
            return labelPositions
        }
        camera.getViewMatrix(viewMatrix)
        camera.getProjectionMatrix(projectionMatrix)
        val v = viewMatrix
        val p = projectionMatrix
        val tm = engine.transformManager

        for (i in 0 until labelCount) {
            val out = i * LABEL_STRIDE
            val entity = labelEntities[i]
            // A cheap hash lookup; never cached (see labelEntities). 0 = no transform component.
            val transform = if (entity == 0) 0 else tm.getInstance(entity)
            if (transform == 0) {
                labelPositions[out + 2] = 0f
                continue
            }
            tm.getWorldTransform(transform, worldTransform)
            val x = worldTransform[12].toDouble()
            val y = worldTransform[13].toDouble()
            val z = worldTransform[14].toDouble()

            // view = V * (x, y, z, 1). Matrices are column-major: element (row r, col c) = [c*4 + r].
            val vx = v[0] * x + v[4] * y + v[8] * z + v[12]
            val vy = v[1] * x + v[5] * y + v[9] * z + v[13]
            val vz = v[2] * x + v[6] * y + v[10] * z + v[14]
            val vw = v[3] * x + v[7] * y + v[11] * z + v[15]
            // clip = P * view (z is not needed for a 2D position)
            val cx = p[0] * vx + p[4] * vy + p[8] * vz + p[12] * vw
            val cy = p[1] * vx + p[5] * vy + p[9] * vz + p[13] * vw
            val cw = p[3] * vx + p[7] * vy + p[11] * vz + p[15] * vw
            if (cw <= 0.0) { // behind the camera (possible when zoomed in a lot)
                labelPositions[out + 2] = 0f
                continue
            }
            val ndcX = cx / cw
            val ndcY = cy / cw
            labelPositions[out] = (left + (ndcX + 1.0) * 0.5 * width).toFloat()
            labelPositions[out + 1] = (top + (1.0 - ndcY) * 0.5 * height).toFloat()
            labelPositions[out + 2] = 1f
        }
        return labelPositions
    }

    /**
     * Moves the camera on an invisible ball around the model (the model itself never moves):
     * [yawDegrees] = around left/right, [pitchDegrees] = up/down, [zoom] = how much closer than
     * the "whole model fits" distance.
     *
     * @return false if nothing changed, so the caller can skip the redraw.
     */
    internal fun setOrbit(yawDegrees: Float, pitchDegrees: Float, zoom: Float): Boolean {
        if (yawDegrees == this.yawDegrees && pitchDegrees == this.pitchDegrees && zoom == this.zoom) {
            return false
        }
        this.yawDegrees = yawDegrees
        this.pitchDegrees = pitchDegrees
        this.zoom = zoom
        applyOrbit()
        return true
    }

    /**
     * Turns the orbit angles into a camera position ("spherical to x, y, z"):
     *   x = d * cos(pitch) * sin(yaw)   (left/right)
     *   y = d * sin(pitch)              (up/down)
     *   z = d * cos(pitch) * cos(yaw)   (towards the viewer)
     * At yaw 0, pitch 0 this is (0, 0, d): straight in front, as in Step 1.
     * The camera always looks at the model's centre (the origin, see fitIntoUnitCube).
     */
    private fun applyOrbit() {
        val distance = fitDistance / zoom
        val yaw = Math.toRadians(yawDegrees.toDouble())
        val pitch = Math.toRadians(pitchDegrees.toDouble())
        val horizontal = distance * cos(pitch)
        camera.lookAt(
            horizontal * sin(yaw), distance * sin(pitch), horizontal * cos(yaw), // eye
            0.0, 0.0, 0.0, // target: model centre
            0.0, 1.0, 0.0, // up direction
        )
    }

    /**
     * Stores the box rectangle, in Android coordinates (origin top-left), in pixels.
     *
     * @return false if it is the same rectangle as before, so the caller can skip the work.
     */
    internal fun setBounds(left: Int, top: Int, width: Int, height: Int): Boolean {
        if (left == this.left && top == this.top && width == this.width && height == this.height) {
            return false
        }
        this.left = left
        this.top = top
        this.width = width
        this.height = height
        return true
    }

    /**
     * Turns the stored box rectangle (view pixels) into Filament's viewport (surface pixels).
     *
     * - [scaleX]/[scaleY]: surface pixels per view pixel; below 1 when the surface is drawn at
     *   a lower resolution than the screen (render scale). Edges are scaled, then rounded, so
     *   neighbouring boxes never get a gap or overlap from rounding.
     * - Filament's origin is the BOTTOM-left of the surface, Android's is the top-left, so the
     *   vertical position is flipped: bottom = surfaceHeight - boxBottom.
     *
     * Labels keep using the view-pixel rectangle: they are drawn by Android, not by Filament.
     */
    internal fun applyViewport(surfaceHeight: Int, scaleX: Float, scaleY: Float) {
        if (!hasArea || surfaceHeight <= 0) return
        val surfaceLeft = (left * scaleX).roundToInt()
        val surfaceRight = ((left + width) * scaleX).roundToInt()
        val surfaceTop = (top * scaleY).roundToInt()
        val surfaceBottom = ((top + height) * scaleY).roundToInt()
        viewport.left = surfaceLeft
        viewport.bottom = surfaceHeight - surfaceBottom
        viewport.width = maxOf(1, surfaceRight - surfaceLeft)
        viewport.height = maxOf(1, surfaceBottom - surfaceTop)
        view.viewport = viewport

        // Apply the field of view to the narrower side, so the model always fits whether
        // the box is wide or tall. The projection follows the box's shape, which is what
        // makes the model scale with its box.
        val aspect = width.toDouble() / height
        val fovAxis = if (aspect >= 1.0) Camera.Fov.VERTICAL else Camera.Fov.HORIZONTAL
        camera.setProjection(FOV_DEGREES, aspect, NEAR_PLANE, FAR_PLANE, fovAxis)
    }

    /**
     * Frees every GPU and native resource this model owns. The caller must make sure the
     * resource loader is no longer streaming this asset.
     */
    internal fun destroy(assetLoader: AssetLoader) {
        if (isDestroyed) return
        isDestroyed = true // projectLabels() must never touch freed native objects
        isShowing = false
        scene.removeEntities(asset.entities)
        assetLoader.destroyAsset(asset)
        engine.destroyView(view)
        engine.destroyScene(scene)
        engine.destroyCameraComponent(cameraEntity)
        EntityManager.get().destroy(cameraEntity)
    }

    /**
     * Models come in any size and position (a lung in metres, a microscope in centimetres).
     * Scale and move the model so it is centred at the origin and fits a 2x2x2 cube; then
     * one camera setup works for every model.
     *
     * @return radius of the sphere around the fitted model.
     */
    private fun fitIntoUnitCube(): Float {
        val box = asset.boundingBox
        val center = box.center
        val half = box.halfExtent
        val maxHalf = maxOf(half[0], half[1], half[2])
        if (maxHalf <= 0f) return 1f

        val s = 1f / maxHalf
        // 4x4 column-major matrix: uniform scale, then translate the centre to the origin.
        val transform = floatArrayOf(
            s, 0f, 0f, 0f,
            0f, s, 0f, 0f,
            0f, 0f, s, 0f,
            -center[0] * s, -center[1] * s, -center[2] * s, 1f,
        )
        val tm = engine.transformManager
        tm.setTransform(tm.getInstance(asset.root), transform)

        return sqrt(half[0] * half[0] + half[1] * half[1] + half[2] * half[2]) * s
    }

    companion object {
        /** Floats per label in [projectLabels]'s result: x, y, visible. */
        const val LABEL_STRIDE = 3

        private const val FOV_DEGREES = 45.0
        private const val NEAR_PLANE = 0.05
        private const val FAR_PLANE = 50.0

        // "Sunny 16" exposure: matches a sun of ~100,000 lux.
        private const val APERTURE = 16f
        private const val SHUTTER_SPEED = 1f / 125f
        private const val ISO = 100f
    }
}
