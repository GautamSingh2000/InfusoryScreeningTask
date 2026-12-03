package com.gautam.infusory.core.render

import com.google.android.filament.View

/**
 * The drawing settings every [View] on the shared surface uses (each model's and the empty
 * background one), in one place so they can't drift apart.
 *
 * [drawDirect] = true (the fast path, used whenever the phone supports an sRGB swap chain):
 * - Post-processing OFF: the view is drawn straight into the surface in ONE pass. With it on,
 *   Filament would first draw each view into its own hidden HDR image (8 bytes per pixel) and
 *   then run a second full pass over it (tone mapping, anti-aliasing, dithering) to copy it on
 *   screen. On a phone GPU, whose bottleneck is memory bandwidth, that extra image + pass per
 *   box is most of the frame cost. Measured with 5 models: 45-54 fps -> 60 fps, and ~66 MB
 *   less GPU memory.
 * - Converting linear light to screen colours (sRGB), normally done by post-processing, is
 *   then done for free by the GPU while writing pixels to the sRGB swap chain.
 * - Blend mode OPAQUE: without post-processing a view is drawn on top of what's already on the
 *   surface (Filament clears it only before the first view), so a box still shows the boxes
 *   behind it. (TRANSLUCENT is for post-processed views, which are composited; it draws nothing
 *   here.)
 *
 * [drawDirect] = false (fallback, phone without sRGB swap chain support): post-processing ON,
 * so colours stay correct; slower, but never wrong.
 */
internal fun View.applySharedSurfaceSettings(drawDirect: Boolean) {
    // Shadows are the most expensive default; SSAO, bloom, MSAA and SSR are off by default.
    isShadowingEnabled = false
    if (drawDirect) {
        isPostProcessingEnabled = false
        blendMode = View.BlendMode.OPAQUE
    } else {
        // Pixels where the model isn't are left see-through, so a box shows the background
        // (and any box behind it) instead of a solid rectangle.
        blendMode = View.BlendMode.TRANSLUCENT
    }
}
