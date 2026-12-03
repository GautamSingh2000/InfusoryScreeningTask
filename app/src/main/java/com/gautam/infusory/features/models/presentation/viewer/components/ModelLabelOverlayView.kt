package com.gautam.infusory.features.models.presentation.viewer.components

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Region
import android.os.Build
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import android.view.View
import com.gautam.infusory.core.render.ModelInstance
import com.gautam.infusory.features.models.domain.model.ModelPartLabel
import kotlin.math.min

/**
 * Draws the part labels of EVERY box, on one transparent layer above the 3D.
 *
 * One plain Android View with one Canvas, not one Compose Text per label: labels move on every
 * frame while you rotate, and a Canvas redraw is far cheaper than recomposing and re-laying-out
 * dozens of composables 60 times a second.
 *
 * Each label is: a dot on the part, a short connector line, and the text on a dark "pill".
 *
 * Per frame there are NO allocations: Paints, RectF, the box list are all created once and
 * reused; text widths are measured once per box, not per frame.
 *
 * Z-order: a box's labels are clipped to its own rectangle MINUS the rectangles of the boxes in
 * front of it, so a box at the back can't paint its labels over a box at the front.
 */
@SuppressLint("ViewConstructor") // only created from code
internal class ModelLabelOverlayView(context: Context) : View(context) {

    /** One box, as the overlay needs it. Pooled: reused across updates, never re-created. */
    private class LabelBox {
        var model: ModelInstance? = null
        var labels: List<ModelPartLabel> = emptyList()
        var fullWidths = FloatArray(0) // measured once per labels list
        var fittedTexts: Array<String> = emptyArray() // shortened to half the box, if needed
        var fittedWidths = FloatArray(0)
        var fittedForWidth = -1 // the box width fittedTexts were made for (-1 = not yet)
        var showLabels = false
        val bounds = Rect()
    }

    private val boxes = ArrayList<LabelBox>() // grow-only pool
    private var boxCount = 0
    private var anyLabelsShown = false

    private val density = resources.displayMetrics.density
    private val leaderDx = 20f * density // horizontal gap between a part and its text
    private val pillGap = 3f * density // minimum vertical gap between two texts
    private val edgeMargin = 4f * density
    // Labels stay below the box's button row (4dp padding + 48dp touch targets + a little).
    private val topReserved = 56f * density
    private val pillPaddingX = 6f * density
    private val pillPaddingY = 3f * density
    private val pillRadius = 6f * density
    private val dotRadius = 3f * density

    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12f, resources.displayMetrics)
    }
    private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCC1E1E24.toInt() }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        strokeWidth = 1.5f * density
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }

    // Vertical text metrics, measured once: used to centre the text inside its pill.
    private val textBaselineFromCentre: Float
    private val pillHeight: Float

    private val pillRect = RectF()
    // Layout scratch arrays, reused every frame (grown only for a model with more labels).
    // Index k = k-th label from the top on one side; order[k] = its index in the model's labels.
    private var order = IntArray(16)
    private var textCentreY = FloatArray(16)
    private var isOnRight = BooleanArray(16) // per label index: which half its text goes in

    init {
        val metrics = textPaint.fontMetrics
        textBaselineFromCentre = -(metrics.ascent + metrics.descent) / 2f
        pillHeight = (metrics.descent - metrics.ascent) + 2 * pillPaddingY
    }

    // --- Updating the boxes (from ModelSceneView, after every UI state change) -------------

    /** Starts a new list of boxes, back to front. Follow with [addBox] calls and [endUpdate]. */
    fun beginUpdate() {
        boxCount = 0
    }

    /** Adds the next box (in draw order: later = in front). */
    fun addBox(
        model: ModelInstance,
        labels: List<ModelPartLabel>,
        showLabels: Boolean,
        left: Int,
        top: Int,
        width: Int,
        height: Int,
    ) {
        val box = if (boxCount < boxes.size) boxes[boxCount] else LabelBox().also(boxes::add)
        boxCount++
        if (box.labels !== labels) { // same list as last time -> widths already known
            box.labels = labels
            box.fullWidths = FloatArray(labels.size) { textPaint.measureText(labels[it].text) }
            box.fittedTexts = Array(labels.size) { labels[it].text }
            box.fittedWidths = FloatArray(labels.size)
            box.fittedForWidth = -1
        }
        box.model = model
        box.showLabels = showLabels
        box.bounds.set(left, top, left + width, top + height)
        if (showLabels) fitTexts(box, width)
    }

    /** Finishes the update and redraws if labels are, or were, on screen. */
    fun endUpdate() {
        // Unused pool slots must not keep a closed model (and its native memory) reachable.
        for (i in boxCount until boxes.size) boxes[i].model = null

        var shownNow = false
        for (i in 0 until boxCount) if (boxes[i].showLabels) shownNow = true
        // Also redraw when labels were just switched OFF, so they disappear.
        if (shownNow || anyLabelsShown) invalidate()
        anyLabelsShown = shownNow
    }

    /** The 3D layer drew a new frame: the labels must follow it (only if any are shown). */
    fun onSceneFrameDrawn() {
        if (anyLabelsShown) invalidate()
    }

    // --- Drawing ---------------------------------------------------------------------------

    override fun onDraw(canvas: Canvas) {
        for (index in 0 until boxCount) {
            val box = boxes[index]
            val model = box.model ?: continue
            if (!box.showLabels || !model.isShowing) continue

            canvas.save()
            canvas.clipRect(box.bounds)
            for (front in index + 1 until boxCount) clipOut(canvas, boxes[front].bounds)

            val positions = model.projectLabels() // projected NOW, for this exact frame
            val count = min(model.labelCount, box.labels.size)
            ensureLayoutCapacity(count)
            chooseSides(box, positions, count)
            layOutSide(canvas, box, positions, count, rightSide = false)
            layOutSide(canvas, box, positions, count, rightSide = true)
            canvas.restore()
        }
    }

    /**
     * Picks the side (left/right half of the box) for each label's text, into [isOnRight].
     * A part left of the box's centre gets its text on the left, otherwise on the right. If one
     * side then has more texts than fit in the box's height, the parts closest to the centre
     * move to the other side, while it has room.
     */
    private fun chooseSides(box: LabelBox, positions: FloatArray, count: Int) {
        val stride = ModelInstance.LABEL_STRIDE
        val centreX = box.bounds.exactCenterX()
        var rightCount = 0
        var leftCount = 0
        for (i in 0 until count) {
            val p = i * stride
            if (positions[p + 2] == 0f) continue // hidden: node missing or behind camera
            isOnRight[i] = positions[p] >= centreX
            if (isOnRight[i]) rightCount++ else leftCount++
        }
        val capacity = sideCapacity(box.bounds)
        while (rightCount > capacity && leftCount < capacity) {
            moveClosestToCentre(positions, count, fromRight = true)
            rightCount--
            leftCount++
        }
        while (leftCount > capacity && rightCount < capacity) {
            moveClosestToCentre(positions, count, fromRight = false)
            leftCount--
            rightCount++
        }
    }

    private fun moveClosestToCentre(positions: FloatArray, count: Int, fromRight: Boolean) {
        val stride = ModelInstance.LABEL_STRIDE
        var best = -1
        for (i in 0 until count) {
            val p = i * stride
            if (positions[p + 2] == 0f || isOnRight[i] != fromRight) continue
            val x = positions[p]
            // From the right side: the smallest x is closest to the centre; from the left: the largest.
            if (best < 0 || (fromRight && x < positions[best * stride]) || (!fromRight && x > positions[best * stride])) {
                best = i
            }
        }
        if (best >= 0) isOnRight[best] = !fromRight
    }

    /** How many texts fit in one side's column, between the button row and the box's bottom. */
    private fun sideCapacity(bounds: Rect): Int {
        val room = (bounds.bottom - edgeMargin - pillHeight / 2) - (bounds.top + topReserved + pillHeight / 2)
        return if (room < 0f) 1 else (room / (pillHeight + pillGap)).toInt() + 1
    }

    /**
     * Places and draws the labels of one side of a box, without overlaps:
     * 1. Each text is in its side's half of the box ([chooseSides]). A text is never wider than
     *    half the box ([fitTexts]), so the two sides can never collide.
     * 2. On one side, labels are sorted top to bottom by their part's height on screen.
     * 3. Going down, each text is pushed below the previous one if they would overlap
     *    (and kept under the box's button row).
     * 4. Going up, the column is pushed back if it ran past the box's bottom.
     * If a side has more texts than its height can hold (tiny box), they are spaced tighter
     * and overlap a little, rather than covering the buttons or leaving the box.
     * The dot always stays exactly on the part; only the text moves, and the connector line
     * joins them. Runs every frame on about a dozen labels: insertion sort, reused arrays.
     */
    private fun layOutSide(canvas: Canvas, box: LabelBox, positions: FloatArray, count: Int, rightSide: Boolean) {
        val stride = ModelInstance.LABEL_STRIDE
        val bounds = box.bounds

        var n = 0
        for (i in 0 until count) {
            if (positions[i * stride + 2] == 0f) continue // hidden: node missing or behind camera
            if (isOnRight[i] == rightSide) order[n++] = i
        }
        for (a in 1 until n) { // insertion sort by the part's y: tiny n, no allocation
            val label = order[a]
            val y = positions[label * stride + 1]
            var b = a - 1
            while (b >= 0 && positions[order[b] * stride + 1] > y) {
                order[b + 1] = order[b]
                b--
            }
            order[b + 1] = label
        }

        val topLimit = bounds.top + topReserved + pillHeight / 2
        val bottomLimit = bounds.bottom - edgeMargin - pillHeight / 2
        var step = pillHeight + pillGap
        if (n > 1 && (n - 1) * step > bottomLimit - topLimit) {
            step = ((bottomLimit - topLimit) / (n - 1)).coerceAtLeast(0f) // too many: squeeze
        }
        var previous = Float.NEGATIVE_INFINITY
        for (k in 0 until n) { // push down
            val wanted = positions[order[k] * stride + 1]
            textCentreY[k] = maxOf(wanted, topLimit, previous + step)
            previous = textCentreY[k]
        }
        var next = Float.POSITIVE_INFINITY
        for (k in n - 1 downTo 0) { // push back up if the column overflowed
            textCentreY[k] = minOf(textCentreY[k], bottomLimit, next - step)
            next = textCentreY[k]
        }

        for (k in 0 until n) {
            val label = order[k]
            val p = label * stride
            drawLabel(
                canvas, positions[p], positions[p + 1], textCentreY[k], rightSide,
                box.fittedTexts[label], box.fittedWidths[label], bounds,
            )
        }
    }

    /** A dot on the part at ([x], [y]), a connector line, and the text centred at [textY]. */
    private fun drawLabel(
        canvas: Canvas,
        x: Float,
        y: Float,
        textY: Float,
        rightSide: Boolean,
        text: String,
        textWidth: Float,
        bounds: Rect,
    ) {
        val pillWidth = textWidth + 2 * pillPaddingX
        // Beside the part, but inside its own half of the box (never cut off, never crossing).
        // fitTexts guarantees pillWidth fits in a half, so these ranges are never empty.
        val centreX = bounds.exactCenterX()
        val pillLeft = if (rightSide) {
            (x + leaderDx).coerceIn(centreX + pillGap, maxOf(centreX + pillGap, bounds.right - edgeMargin - pillWidth))
        } else {
            (x - leaderDx - pillWidth).coerceIn(bounds.left + edgeMargin, maxOf(bounds.left + edgeMargin, centreX - pillGap - pillWidth))
        }
        val attachX = if (rightSide) pillLeft else pillLeft + pillWidth // edge facing the part

        canvas.drawLine(x, y, attachX, textY, linePaint)
        canvas.drawCircle(x, y, dotRadius, dotPaint)
        pillRect.set(pillLeft, textY - pillHeight / 2, pillLeft + pillWidth, textY + pillHeight / 2)
        canvas.drawRoundRect(pillRect, pillRadius, pillRadius, pillPaint)
        canvas.drawText(text, pillLeft + pillPaddingX, textY + textBaselineFromCentre, textPaint)
    }

    /**
     * Shortens ("Coarse Adjustm…") every text wider than half the box, so each side's texts stay
     * in their own half. Runs on box updates only (not per frame), only while labels are shown,
     * and only for the box width it hasn't fitted yet. Texts that already fit are reused as-is,
     * so in the common case this allocates nothing.
     */
    private fun fitTexts(box: LabelBox, boxWidth: Int) {
        if (box.fittedForWidth == boxWidth) return
        box.fittedForWidth = boxWidth
        val maxTextWidth = boxWidth / 2f - edgeMargin - pillGap - 2 * pillPaddingX
        for (i in box.labels.indices) {
            val full = box.labels[i].text
            if (box.fullWidths[i] <= maxTextWidth) {
                box.fittedTexts[i] = full
                box.fittedWidths[i] = box.fullWidths[i]
            } else {
                val short = TextUtils.ellipsize(full, textPaint, maxTextWidth.coerceAtLeast(0f), TextUtils.TruncateAt.END)
                    .toString()
                box.fittedTexts[i] = short
                box.fittedWidths[i] = textPaint.measureText(short)
            }
        }
    }

    private fun ensureLayoutCapacity(count: Int) {
        if (order.size < count) { // only when a model with more labels than ever before shows up
            order = IntArray(count)
            textCentreY = FloatArray(count)
            isOnRight = BooleanArray(count)
        }
    }

    private fun clipOut(canvas: Canvas, rect: Rect) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            canvas.clipOutRect(rect)
        } else {
            @Suppress("DEPRECATION") // the pre-API-26 way to do the same thing
            canvas.clipRect(rect, Region.Op.DIFFERENCE)
        }
    }
}
