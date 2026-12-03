package com.gautam.infusory.features.models.presentation.viewer.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gautam.infusory.core.render.SceneRenderer
import com.google.android.filament.Renderer
import kotlinx.coroutines.delay

/**
 * DEBUG / PROFILE builds only (the release build has a no-op twin): a small text in the corner,
 * updated once a second:
 *   "60 fps · GPU 4.1 ms"  -> frames drawn in the last second, average GPU time per frame
 *   "idle"                 -> nothing changed, nothing drawn (render on demand)
 *   "· 3D 85%"             -> the adaptive render scale lowered the 3D resolution
 *
 * Read GPU time with care: phone GPUs lower their clock when the work is light (DVFS), so at
 * 60 fps it stretches towards the 16.7 ms frame budget. It's good for comparing two runs on the
 * same phone, not as absolute headroom (for that: a stress test, see docs/Step-7-Explained).
 *
 * Reads Filament's own frame history once per second (no per-frame work, no per-frame
 * allocation), so measuring doesn't change what is measured.
 */
@Composable
internal fun ModelPerformanceHud(sceneRenderer: SceneRenderer, modifier: Modifier = Modifier) {
    var text by remember { mutableStateOf("") }

    LaunchedEffect(sceneRenderer) {
        val history = Array(sceneRenderer.maxFrameHistorySize) { Renderer.FrameInfo() }
        var lastFrameId = -1
        while (true) {
            delay(1_000)
            val count = sceneRenderer.readFrameHistory(history)
            if (count == 0) continue
            val newestId = history[0].frameId // newest first
            val framesThisSecond = if (lastFrameId < 0) 0 else newestId - lastFrameId
            lastFrameId = newestId

            var gpuNanos = 0L
            var timed = 0
            for (i in 0 until count) {
                val gpu = history[i].gpuFrameDuration
                if (gpu > 0) { // PENDING / INVALID are negative: GPU not finished / not measured
                    gpuNanos += gpu
                    timed++
                }
            }
            val gpu = if (timed == 0) "GPU n/a" else "GPU %.1f ms".format(gpuNanos / timed / 1e6)
            val scale = sceneRenderer.renderScale
            val resolution = if (scale < 1f) " · 3D ${(scale * 100).toInt()}%" else ""
            text = if (framesThisSecond == 0) "idle · last $gpu$resolution" else "$framesThisSecond fps · $gpu$resolution"
        }
    }

    if (text.isNotEmpty()) {
        Text(
            text = text,
            color = Color.White,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            modifier = modifier
                .statusBarsPadding()
                .padding(8.dp)
                .background(Color(0x99000000), RoundedCornerShape(6.dp))
                .padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}
