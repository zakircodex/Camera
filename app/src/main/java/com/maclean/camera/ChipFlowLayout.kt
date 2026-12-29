package com.maclean.camera

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import kotlin.math.max

/** Places its children in rows and starts a new row when one is full. */
class ChipFlowLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : ViewGroup(context, attrs) {

    private val gap = (8 * resources.displayMetrics.density).toInt()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val available =
            if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) {
                Int.MAX_VALUE / 2
            } else {
                MeasureSpec.getSize(widthMeasureSpec)
            }
        val childSpec =
            MeasureSpec.makeMeasureSpec(available, MeasureSpec.AT_MOST)
        val free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)

        visibleChildren().forEach {
            it.measure(
                getChildMeasureSpec(childSpec, 0, it.layoutParams.width),
                getChildMeasureSpec(free, 0, it.layoutParams.height)
            )
        }

        val size = arrange(available) { _, _, _ -> }
        setMeasuredDimension(
            resolveSize(size.first, widthMeasureSpec),
            resolveSize(size.second, heightMeasureSpec)
        )
    }

    override fun onLayout(
        changed: Boolean,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int
    ) {
        arrange(right - left) { child, x, y ->
            child.layout(x, y, x + child.measuredWidth, y + child.measuredHeight)
        }
    }

    private fun arrange(
        available: Int,
        place: (View, Int, Int) -> Unit
    ): Pair<Int, Int> {
        var x = 0
        var y = 0
        var rowHeight = 0
        var widest = 0

        visibleChildren().forEach { child ->
            if (x > 0 && x + child.measuredWidth > available) {
                x = 0
                y += rowHeight + gap
                rowHeight = 0
            }
            place(child, x, y)
            widest = max(widest, x + child.measuredWidth)
            x += child.measuredWidth + gap
            rowHeight = max(rowHeight, child.measuredHeight)
        }

        return widest to y + rowHeight
    }

    private fun visibleChildren(): List<View> =
        (0 until childCount).map { getChildAt(it) }
            .filter { it.visibility != GONE }
}
