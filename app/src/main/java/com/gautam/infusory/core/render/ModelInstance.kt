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
        // Shadows are the most expensive default; SSAO, bloom, MSAA and SSR are off by default.
        view.isShadowingEnabled = false
        // Pixels where the model isn't are left see-through, so a box shows the background
        // (and any box behind it) instead of a solid rectangle.
        view.blendMode = View.BlendMode.TRANSLUCENT
    }

    /** Adds the model's meshes to its scene. Called once its geometry is on the GPU. */
    internal fun showInScene() {
        scene.addEntities(asset.entities)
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
     * Turns the stored box rectangle into Filament's viewport.
     *
     * Filament's origin is the BOTTOM-left of the surface, Android's is the top-left, so the
     * vertical position is flipped: bottom = surfaceHeight - (top + height).
     */
    internal fun applyViewport(surfaceHeight: Int) {
        if (!hasArea || surfaceHeight <= 0) return
        viewport.left = left
        viewport.bottom = surfaceHeight - (top + height)
        viewport.width = width
        viewport.height = height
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

    private companion object {
        const val FOV_DEGREES = 45.0
        const val NEAR_PLANE = 0.05
        const val FAR_PLANE = 50.0

        // "Sunny 16" exposure: matches a sun of ~100,000 lux.
        const val APERTURE = 16f
        const val SHUTTER_SPEED = 1f / 125f
        const val ISO = 100f
    }
}
