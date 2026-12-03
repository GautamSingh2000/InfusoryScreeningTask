package com.gautam.infusory.core.render

import android.content.Context
import android.util.Log
import android.view.Choreographer
import android.view.Surface
import android.view.SurfaceView
import androidx.annotation.MainThread
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.Renderer
import com.google.android.filament.SwapChain
import com.google.android.filament.SwapChainFlags
import com.google.android.filament.Viewport
import com.google.android.filament.android.DisplayHelper
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import java.nio.ByteBuffer
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * The single owner of Filament for the whole screen:
 * - one [Engine] (the GPU connection),
 * - one [Renderer][com.google.android.filament.Renderer] (draws frames),
 * - one [SwapChain] (the SurfaceView's drawing buffer).
 *
 * Every [ModelInstance] draws into its own rectangle of that one surface. Moving or resizing a
 * model only changes its viewport: no new surface, no layout pass.
 *
 * Rendering is on demand. A frame is drawn only after [requestRender], or while a model's
 * textures are still streaming in. An idle screen costs no GPU work and no battery.
 *
 * Threading: main thread only. Filament's API is single-threaded, and Choreographer calls
 * back on the thread that registered.
 */
@MainThread
class SceneRenderer(context: Context) : DefaultLifecycleObserver {

    private val engine = Engine.create()
    private val renderer = engine.createRenderer()
    private val uiHelper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)
    private val displayHelper = DisplayHelper(context)
    private val choreographer = Choreographer.getInstance()

    /**
     * The fast path (see [applySharedSurfaceSettings]): views drawn straight to an sRGB swap
     * chain, no post-processing. Decided once, from what this phone's GPU driver supports.
     */
    private val drawDirect = SwapChain.isSRGBSwapChainSupported(engine)

    // glTF loading: materials are prebuilt "ubershaders" shipped in the gltfio library.
    private val materialProvider = UbershaderProvider(engine)
    private val assetLoader = AssetLoader(engine, materialProvider, EntityManager.get())
    private val resourceLoader = ResourceLoader(engine)

    // Lights are shared by every model's scene, so there is one of each for the whole app.
    private val sunEntity = EntityManager.get().create()
    private val indirectLight: IndirectLight

    // Filament clears the screen while drawing the first View of a frame. With no model on
    // screen there is no View, so nothing would clear it (it stays black or shows the last
    // frame). This empty full-screen View is drawn only then, and does nothing but clear.
    // It uses the same settings as model views, so the background colour is identical
    // whether or not models are on screen.
    private val backgroundScene = engine.createScene()
    private val backgroundCameraEntity = EntityManager.get().create()
    private val backgroundView = engine.createView().apply {
        scene = backgroundScene
        camera = engine.createCamera(backgroundCameraEntity)
        applySharedSurfaceSettings(drawDirect)
    }

    /** Every model, in draw order: the last one is drawn last, i.e. on top. */
    private val models = ArrayList<ModelInstance>()

    /**
     * Models wait here for their turn to load. Only one model streams its resources at a time:
     * decoding several models' textures at once would make a low-end phone stutter.
     */
    private val pendingLoads = ArrayDeque<ModelInstance>()
    private var loadingModel: ModelInstance? = null

    /**
     * Called on the main thread after every drawn 3D frame. Things drawn on top of the 3D
     * (the part labels) use it to follow the picture, e.g. while textures stream in or the
     * surface is resized, even when no UI state changed.
     */
    var onFrameDrawn: (() -> Unit)? = null

    private var swapChain: SwapChain? = null
    private var surfaceView: SurfaceView? = null
    private var surfaceHeight = 0

    // Adaptive render scale (see RenderScaleGovernor and applyRenderScale).
    private val renderScaleGovernor = RenderScaleGovernor()
    // Surface buffer pixels per view pixel; exact, from the real sizes (see onResized).
    private var surfaceScaleX = 1f
    private var surfaceScaleY = 1f
    private var desiredWidth = 0
    private var desiredHeight = 0
    // When the last frame was drawn while drawing back to back; 0 = not drawing continuously.
    private var lastContinuousDrawNanos = 0L

    /** Fraction of the screen's resolution the 3D is drawn at, per side (1 = full). */
    val renderScale: Float get() = renderScaleGovernor.scale

    private var isDirty = false
    private var isFrameScheduled = false
    private var isResumed = false
    private var isDestroyed = false

    private val frameCallback = Choreographer.FrameCallback { frameTimeNanos ->
        isFrameScheduled = false
        onFrame(frameTimeNanos)
    }

    init {
        renderer.clearOptions = renderer.clearOptions.apply {
            clear = true
            // An sRGB swap chain encodes every value written to it, the clear colour included,
            // so it must be given in linear light to end up as the same colour on screen.
            clearColor = if (drawDirect) BACKGROUND_COLOR.toLinear() else BACKGROUND_COLOR
        }

        // A "sun": parallel rays from one direction. Shadows off: they are expensive.
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(1f, 1f, 1f)
            .intensity(SUN_INTENSITY_LUX)
            .direction(0.3f, -1f, -0.6f)
            .castShadows(false)
            .build(engine, sunEntity)

        // Ambient light from every direction, so the side away from the sun is not pitch
        // black. Given as one spherical-harmonics coefficient: no environment texture to
        // ship or keep in memory.
        indirectLight = IndirectLight.Builder()
            .irradiance(1, AMBIENT_IRRADIANCE)
            .intensity(AMBIENT_INTENSITY)
            .build(engine)
    }

    /** Connects Filament to the [SurfaceView] it draws into. Call once. */
    fun attachTo(surfaceView: SurfaceView) {
        this.surfaceView = surfaceView
        uiHelper.renderCallback = SurfaceCallback(surfaceView)
        // A scaled-down buffer must follow the view's size whenever it changes (rotation...).
        surfaceView.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> applyRenderScale() }
        uiHelper.attachTo(surfaceView)
    }

    /**
     * Render scale: the surface's pixel buffer is made smaller than the view, and the display
     * hardware stretches it to full size for free. Fewer pixels to shade is the biggest saving
     * on a weak GPU (measured: it is pixel-bound); buttons and labels are separate layers and
     * stay sharp. At full scale nothing is set: the buffer simply follows the view.
     */
    private fun applyRenderScale() {
        val view = surfaceView ?: return
        val scale = renderScaleGovernor.scale
        if (scale >= 1f) return
        val bufferWidth = (view.width * scale).roundToInt()
        val bufferHeight = (view.height * scale).roundToInt()
        if (bufferWidth <= 0 || bufferHeight <= 0) return
        if (bufferWidth == desiredWidth && bufferHeight == desiredHeight) return
        desiredWidth = bufferWidth
        desiredHeight = bufferHeight
        uiHelper.setDesiredSize(bufferWidth, bufferHeight) // -> onResized with the new size
    }

    /**
     * Creates a model from the bytes of a .glb file. It appears once [setModelBounds] gives it
     * a rectangle and its turn in the load queue comes; textures stream in over the next frames.
     *
     * @param labelNodeNames the glTF nodes that carry part labels; their screen positions come
     * from [ModelInstance.projectLabels], in the same order.
     * @throws IllegalArgumentException if the bytes are not a valid glTF binary.
     */
    fun addModel(glb: ByteBuffer, labelNodeNames: List<String> = emptyList()): ModelInstance {
        check(!isDestroyed) { "SceneRenderer already destroyed" }
        val asset = requireNotNull(assetLoader.createAsset(glb)) { "Not a valid .glb file" }
        val model = ModelInstance(engine, asset, sunEntity, indirectLight, labelNodeNames, drawDirect)
        models += model
        pendingLoads.addLast(model)
        if (loadingModel == null) startNextLoad()
        requestRender()
        return model
    }

    /**
     * Places [model] in a rectangle of the surface, in Android pixels (origin top-left).
     * Called for every box on every state change (a drag event moves only one of them), so an
     * unchanged rectangle returns at once: no projection update, no redraw request.
     */
    fun setModelBounds(model: ModelInstance, left: Int, top: Int, width: Int, height: Int) {
        if (!model.setBounds(left, top, width, height)) return
        model.applyViewport(surfaceHeight, surfaceScaleX, surfaceScaleY)
        requestRender()
    }

    /** Sets where [model]'s camera looks from (see [ModelInstance.setOrbit]). Cheap if unchanged. */
    fun setModelOrbit(model: ModelInstance, yawDegrees: Float, pitchDegrees: Float, zoom: Float) {
        if (model.setOrbit(yawDegrees, pitchDegrees, zoom)) requestRender()
    }

    /**
     * Removes [model] from the screen and frees EVERYTHING it owns: meshes, textures and
     * materials (the asset), its View, Scene, Camera and camera entity. [model] must not be
     * used afterwards. Safe to call twice.
     */
    fun removeModel(model: ModelInstance) {
        if (isDestroyed || !models.remove(model)) return
        if (model === loadingModel) {
            // Its textures may still be decoding on worker threads, writing into this asset.
            // Destroying it under their feet would crash: cancel that work first.
            resourceLoader.asyncCancelLoad()
            loadingModel = null
        } else {
            pendingLoads.remove(model) // never started loading: just forget it
        }
        model.destroy(assetLoader)
        if (loadingModel == null) startNextLoad() // the queue moves on to the next model
        requestRender() // the box's pixels must disappear
    }

    /**
     * Puts [model] at draw [position]: 0 is drawn first (bottom), the last one is drawn last
     * (on top). Each View is blended over the ones before it, so draw order IS z-order.
     * Already in place -> returns at once, so it is cheap to call for every box on every update.
     */
    fun setDrawPosition(model: ModelInstance, position: Int) {
        if (models.getOrNull(position) === model) return
        if (!models.remove(model)) return // not ours (or already destroyed)
        models.add(position.coerceAtMost(models.size), model)
        requestRender()
    }

    /** How many frames [readFrameHistory] can return at most. */
    val maxFrameHistorySize: Int get() = renderer.maxFrameHistorySize

    /**
     * For performance tools (the debug/profile HUD): Filament's timing of the most recent frames,
     * newest first, including how long the GPU worked on each ([Renderer.FrameInfo.gpuFrameDuration]).
     * Fills [into] and returns how many entries are valid.
     */
    fun readFrameHistory(into: Array<Renderer.FrameInfo>): Int =
        if (isDestroyed) 0 else renderer.getFrameInfoHistory(into)

    /** Marks the screen as changed; it will be redrawn on the next vsync. */
    fun requestRender() {
        isDirty = true
        scheduleFrame()
    }

    override fun onResume(owner: LifecycleOwner) {
        isResumed = true
        requestRender()
    }

    override fun onPause(owner: LifecycleOwner) {
        isResumed = false
        isFrameScheduled = false
        choreographer.removeFrameCallback(frameCallback)
        lastContinuousDrawNanos = 0L // the time away must not count as a late frame
        renderScaleGovernor.onPause()
    }

    /** Frees every Filament object, in reverse order of creation. Safe to call twice. */
    fun destroy() {
        if (isDestroyed) return
        isDestroyed = true
        choreographer.removeFrameCallback(frameCallback)
        onFrameDrawn = null // drop the listener (a View) so it can't outlive the screen

        // Destroying an asset while its textures are still decoding would crash: stop first.
        if (loadingModel != null) resourceLoader.asyncCancelLoad()
        loadingModel = null
        pendingLoads.clear()
        uiHelper.detach() // triggers onDetachedFromSurface -> destroys the swap chain

        models.forEach { it.destroy(assetLoader) }
        models.clear()

        resourceLoader.destroy()
        assetLoader.destroy()
        materialProvider.destroyMaterials()
        materialProvider.destroy()

        engine.destroyView(backgroundView)
        engine.destroyScene(backgroundScene)
        engine.destroyCameraComponent(backgroundCameraEntity)
        EntityManager.get().destroy(backgroundCameraEntity)

        engine.destroyIndirectLight(indirectLight)
        engine.destroyEntity(sunEntity)
        EntityManager.get().destroy(sunEntity)
        engine.destroyRenderer(renderer)
        engine.destroy()
    }

    /**
     * Starts streaming the next queued model: uploads its geometry now, decodes its textures
     * over the following frames (see [onFrame]).
     */
    private fun startNextLoad() {
        val next = pendingLoads.removeFirstOrNull() ?: return
        if (!resourceLoader.asyncBeginLoad(next.asset)) {
            Log.w(TAG, "asyncBeginLoad failed; the model may render without some resources")
        }
        // The resource loader has taken what it needs; free the parsed glTF data to save RAM.
        next.asset.releaseSourceData()
        next.showInScene()
        loadingModel = next
    }

    private fun scheduleFrame() {
        if (isFrameScheduled || !isResumed || isDestroyed) return
        isFrameScheduled = true
        choreographer.postFrameCallback(frameCallback)
    }

    private fun onFrame(frameTimeNanos: Long) {
        if (loadingModel != null) {
            resourceLoader.asyncUpdateLoad()
            if (resourceLoader.asyncGetLoadProgress() >= 1f) {
                loadingModel = null
                startNextLoad()
            }
            isDirty = true // newly decoded textures must reach the screen
        }
        val drawn = isDirty && drawFrame(frameTimeNanos)
        trackFrameRate(frameTimeNanos, drawn)
        // After a drawn frame, look at ONE more vsync even if nothing changed: that is how
        // "drawing back to back" is told apart from "stopped" (see trackFrameRate). Then idle.
        if (isDirty || loadingModel != null || drawn) scheduleFrame()
    }

    /** @return true if a frame was drawn; false if skipped (it stays dirty and is retried). */
    private fun drawFrame(frameTimeNanos: Long): Boolean {
        val swapChain = swapChain ?: return false
        if (!uiHelper.isReadyToRender) return false
        // beginFrame returns false when the GPU is still busy with earlier frames. The frame
        // is skipped, isDirty stays true, and we retry on the next vsync.
        if (!renderer.beginFrame(swapChain, frameTimeNanos)) return false
        var drawnViews = 0
        for (i in models.indices) { // index loop: no Iterator allocated per frame
            val model = models[i]
            if (model.hasArea) {
                renderer.render(model.view)
                drawnViews++
            }
        }
        if (drawnViews == 0) renderer.render(backgroundView)
        renderer.endFrame()
        isDirty = false
        onFrameDrawn?.invoke() // e.g. the label overlay re-projects its labels
        return true
    }

    /**
     * Feeds the adaptive render scale. Only frames drawn back to back count (the user is
     * rotating or dragging): a frame is LATE if it came more than [LATE_FRAME_NANOS] after the
     * previous one (below 40 fps; a skipped beginFrame shows up as a late next frame).
     * A vsync with nothing to draw, or a model loading (texture uploads are slow on every
     * phone), ends the run, so idle gaps and loading never count as slowness.
     */
    private fun trackFrameRate(frameTimeNanos: Long, drawn: Boolean) {
        if (loadingModel != null || (!drawn && !isDirty)) {
            lastContinuousDrawNanos = 0L
            renderScaleGovernor.onPause()
            return
        }
        if (!drawn) return // skipped while dirty: the GPU is behind, the next frame will be late
        val previous = lastContinuousDrawNanos
        lastContinuousDrawNanos = frameTimeNanos
        if (previous == 0L) return
        val late = frameTimeNanos - previous > LATE_FRAME_NANOS
        if (renderScaleGovernor.onContinuousFrame(late)) {
            Log.i(TAG, "GPU can't keep up: 3D resolution -> ${renderScaleGovernor.scale}")
            lastContinuousDrawNanos = 0L // the resize frame itself is slow: start a fresh run
            applyRenderScale()
        }
    }

    /** UiHelper tells us when the SurfaceView's drawing surface appears, resizes or goes away. */
    private inner class SurfaceCallback(private val surfaceView: SurfaceView) : UiHelper.RendererCallback {

        override fun onNativeWindowChanged(surface: Surface) {
            swapChain?.let(engine::destroySwapChain)
            // sRGB: the GPU turns linear light into screen colours while writing each pixel.
            val flags = uiHelper.swapChainFlags or
                (if (drawDirect) SwapChainFlags.CONFIG_SRGB_COLORSPACE else 0L)
            swapChain = engine.createSwapChain(surface, flags)
            displayHelper.attach(renderer, surfaceView.display) // matches frame pacing to the display
            requestRender()
        }

        override fun onDetachedFromSurface() {
            displayHelper.detach()
            swapChain?.let {
                engine.destroySwapChain(it)
                // The surface is about to be destroyed: wait until the GPU no longer uses it.
                engine.flushAndWait()
                swapChain = null
            }
        }

        override fun onResized(width: Int, height: Int) {
            surfaceHeight = height
            // Box rectangles come in view pixels; the buffer may be smaller (render scale).
            surfaceScaleX = if (surfaceView.width > 0) width.toFloat() / surfaceView.width else 1f
            surfaceScaleY = if (surfaceView.height > 0) height.toFloat() / surfaceView.height else 1f
            backgroundView.viewport = Viewport(0, 0, width, height)
            // Viewports are stored bottom-up, so they depend on the surface height.
            for (i in models.indices) models[i].applyViewport(height, surfaceScaleX, surfaceScaleY)
            requestRender()
        }
    }

    private companion object {
        const val TAG = "SceneRenderer"
        /** 25 ms = below 40 fps. At 60 Hz one missed vsync (33 ms) is late; at 90/120 Hz it isn't. */
        const val LATE_FRAME_NANOS = 25_000_000L
        /** Screen background, as an sRGB colour (what you see), with alpha. */
        val BACKGROUND_COLOR = doubleArrayOf(0.10, 0.11, 0.13, 1.0)

        /** sRGB (screen) colour -> linear light. The standard sRGB curve; alpha is unchanged. */
        fun DoubleArray.toLinear() = DoubleArray(size) { i ->
            val c = this[i]
            when {
                i == 3 -> c
                c <= 0.04045 -> c / 12.92
                else -> ((c + 0.055) / 1.055).pow(2.4)
            }
        }
        const val SUN_INTENSITY_LUX = 100_000f
        val AMBIENT_IRRADIANCE = floatArrayOf(1f, 1f, 1f)
        const val AMBIENT_INTENSITY = 30_000f
    }
}
