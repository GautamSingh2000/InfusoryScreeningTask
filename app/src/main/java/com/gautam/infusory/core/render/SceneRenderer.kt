package com.gautam.infusory.core.render

import android.content.Context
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
import com.google.android.filament.android.DisplayHelper
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import java.nio.ByteBuffer

/**
 * The single owner of Filament for the whole screen:
 * - one [Engine] (the GPU connection),
 * - one [Renderer] (draws frames),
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

    // glTF loading: materials are prebuilt "ubershaders" shipped in the gltfio library.
    private val materialProvider = UbershaderProvider(engine)
    private val assetLoader = AssetLoader(engine, materialProvider, EntityManager.get())
    private val resourceLoader = ResourceLoader(engine)

    // Lights are shared by every model's scene, so there is one of each for the whole app.
    private val sunEntity = EntityManager.get().create()
    private val indirectLight: IndirectLight

    private val models = ArrayList<ModelInstance>()
    private var swapChain: SwapChain? = null
    private var surfaceWidth = 0
    private var surfaceHeight = 0

    private var isDirty = false
    private var isFrameScheduled = false
    private var isResumed = false
    private var isLoadingResources = false
    private var isDestroyed = false

    private val frameCallback = Choreographer.FrameCallback { frameTimeNanos ->
        isFrameScheduled = false
        onFrame(frameTimeNanos)
    }

    init {
        renderer.clearOptions = renderer.clearOptions.apply {
            clear = true
            clearColor = BACKGROUND_COLOR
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
        uiHelper.renderCallback = SurfaceCallback(surfaceView)
        uiHelper.attachTo(surfaceView)
    }

    /**
     * Creates a model from the bytes of a .glb file and shows it. Textures decode in the
     * background and appear over the next frames.
     *
     * @throws IllegalArgumentException if the bytes are not a valid glTF binary.
     */
    fun addModel(glb: ByteBuffer): ModelInstance {
        check(!isDestroyed) { "SceneRenderer already destroyed" }
        val asset = requireNotNull(assetLoader.createAsset(glb)) { "Not a valid .glb file" }
        resourceLoader.asyncBeginLoad(asset)
        // The resource loader has taken what it needs; free the parsed glTF data to save RAM.
        asset.releaseSourceData()

        val model = ModelInstance(engine, asset, sunEntity, indirectLight)
        model.setViewport(0, 0, surfaceWidth, surfaceHeight)
        models += model
        isLoadingResources = true
        requestRender()
        return model
    }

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
    }

    /** Frees every Filament object, in reverse order of creation. Safe to call twice. */
    fun destroy() {
        if (isDestroyed) return
        isDestroyed = true
        choreographer.removeFrameCallback(frameCallback)

        // Destroying an asset while its textures are still decoding would crash: stop first.
        if (isLoadingResources) resourceLoader.asyncCancelLoad()
        uiHelper.detach() // triggers onDetachedFromSurface -> destroys the swap chain

        models.forEach { it.destroy(assetLoader) }
        models.clear()

        resourceLoader.destroy()
        assetLoader.destroy()
        materialProvider.destroyMaterials()
        materialProvider.destroy()

        engine.destroyIndirectLight(indirectLight)
        engine.destroyEntity(sunEntity)
        EntityManager.get().destroy(sunEntity)
        engine.destroyRenderer(renderer)
        engine.destroy()
    }

    private fun scheduleFrame() {
        if (isFrameScheduled || !isResumed || isDestroyed) return
        isFrameScheduled = true
        choreographer.postFrameCallback(frameCallback)
    }

    private fun onFrame(frameTimeNanos: Long) {
        if (isLoadingResources) {
            resourceLoader.asyncUpdateLoad()
            if (resourceLoader.asyncGetLoadProgress() >= 1f) isLoadingResources = false
            isDirty = true // newly decoded textures must reach the screen
        }
        if (isDirty) drawFrame(frameTimeNanos)
        if (isDirty || isLoadingResources) scheduleFrame()
    }

    private fun drawFrame(frameTimeNanos: Long) {
        val swapChain = swapChain ?: return
        if (!uiHelper.isReadyToRender) return
        // beginFrame returns false when the GPU is still busy with earlier frames. The frame
        // is skipped, isDirty stays true, and we retry on the next vsync.
        if (renderer.beginFrame(swapChain, frameTimeNanos)) {
            for (i in models.indices) renderer.render(models[i].view) // index loop: no Iterator per frame
            renderer.endFrame()
            isDirty = false
        }
    }

    /** UiHelper tells us when the SurfaceView's drawing surface appears, resizes or goes away. */
    private inner class SurfaceCallback(private val surfaceView: SurfaceView) : UiHelper.RendererCallback {

        override fun onNativeWindowChanged(surface: Surface) {
            swapChain?.let(engine::destroySwapChain)
            swapChain = engine.createSwapChain(surface, uiHelper.swapChainFlags)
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
            surfaceWidth = width
            surfaceHeight = height
            // Step 1: every model fills the whole surface. Step 3 gives each one its own box.
            for (i in models.indices) models[i].setViewport(0, 0, width, height)
            requestRender()
        }
    }

    private companion object {
        val BACKGROUND_COLOR = doubleArrayOf(0.10, 0.11, 0.13, 1.0)
        const val SUN_INTENSITY_LUX = 100_000f
        val AMBIENT_IRRADIANCE = floatArrayOf(1f, 1f, 1f)
        const val AMBIENT_INTENSITY = 30_000f
    }
}
