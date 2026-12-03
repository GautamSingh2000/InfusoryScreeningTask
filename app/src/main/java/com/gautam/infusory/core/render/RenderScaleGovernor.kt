package com.gautam.infusory.core.render

/**
 * Adaptive render scale: lowers the 3D resolution when THIS phone's GPU can't keep up.
 *
 * We can't know the GPU the app will run on, so it measures itself. While frames are drawn
 * back to back (the user is rotating / dragging), each frame reports whether it came late.
 * In every window of [windowSize] frames, if at least [lateFramesToStepDown] were late, the
 * scale steps down one level (fewer pixels to shade = faster GPU frames). It never steps up,
 * so it can't oscillate between two sizes (each change resizes the surface).
 *
 * The lowest level is 0.7: below that the 3D looked visibly jagged on a 1080p screen.
 * Pure Kotlin (no Android, no Filament), so it is unit tested.
 */
internal class RenderScaleGovernor(
    private val levels: FloatArray = floatArrayOf(1f, 0.85f, 0.7f),
    private val windowSize: Int = 30,
    private val lateFramesToStepDown: Int = 10,
) {
    private var level = 0
    private var framesInWindow = 0
    private var lateInWindow = 0

    /** Current fraction of full resolution, per side. */
    val scale: Float get() = levels[level]

    /**
     * Reports one frame of continuous drawing. [late] = it came too long after the previous one.
     * @return true if [scale] just changed (the caller resizes the surface).
     */
    fun onContinuousFrame(late: Boolean): Boolean {
        framesInWindow++
        if (late) lateInWindow++
        if (framesInWindow < windowSize) return false

        val stepDown = lateInWindow >= lateFramesToStepDown && level < levels.lastIndex
        framesInWindow = 0
        lateInWindow = 0
        if (stepDown) level++
        return stepDown
    }

    /** Continuous drawing stopped (idle, loading...): a new window starts from scratch. */
    fun onPause() {
        framesInWindow = 0
        lateInWindow = 0
    }
}
