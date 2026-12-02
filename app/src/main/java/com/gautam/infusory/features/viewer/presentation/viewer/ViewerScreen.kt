package com.gautam.infusory.features.viewer.presentation.viewer

import android.util.Log
import android.view.SurfaceView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.gautam.infusory.core.render.SceneRenderer
import com.gautam.infusory.core.util.mapAsset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

private const val TAG = "ViewerScreen"

// Step 1 only: a fixed model. Step 2 replaces this with the "Add model" list.
private const val DEMO_MODEL_PATH = "models/Bulb.glb"

@Composable
fun ViewerScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val sceneRenderer = remember { SceneRenderer(context.applicationContext) }

    // The renderer lives exactly as long as this screen: pause/resume follow the lifecycle,
    // and leaving composition frees every GPU resource.
    DisposableEffect(lifecycle, sceneRenderer) {
        lifecycle.addObserver(sceneRenderer)
        onDispose {
            lifecycle.removeObserver(sceneRenderer)
            sceneRenderer.destroy()
        }
    }

    LaunchedEffect(sceneRenderer) {
        try {
            // File access off the main thread; Filament calls back on the main thread.
            val glb = withContext(Dispatchers.IO) { context.assets.mapAsset(DEMO_MODEL_PATH) }
            sceneRenderer.addModel(glb)
        } catch (e: IOException) {
            Log.e(TAG, "Could not read $DEMO_MODEL_PATH", e)
        } catch (e: IllegalArgumentException) {
            Log.e(TAG, "Could not parse $DEMO_MODEL_PATH", e)
        }
    }

    AndroidView(
        factory = { SurfaceView(it).also(sceneRenderer::attachTo) },
        modifier = modifier.fillMaxSize(),
    )
}
