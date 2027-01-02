package com.automotive.swiftlauncher

import android.content.Context
import android.graphics.Typeface
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

/** Size the whole grid together so a large drawable or long name cannot shift a row. */
internal class AppTileGrid(context: Context, private val columns: Int) : LinearLayout(context) {
    private val gutter = resources.getDimensionPixelSize(R.dimen.card_gap)
    private val iconLimit = resources.getDimensionPixelSize(R.dimen.square_card_icon_max)
    private val labelSize = resources.getDimensionPixelSize(R.dimen.square_card_text_size)
    private val face = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    init {
        orientation = VERTICAL
    }

    fun addRow() = LinearLayout(context).also { row ->
        row.isBaselineAligned = false
        val gap = if (childCount == 0) 0 else gutter
        addView(row, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = gap })
    }

    fun addTile(row: LinearLayout, tile: LinearLayout) {
        tile.orientation = VERTICAL
        tile.gravity = Gravity.CENTER
        tile.setPaddingRelative(gutter, 0, gutter, 0)
        (tile.getChildAt(0) as ImageView).apply {
            adjustViewBounds = false
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(0, 0, 0, 0)
            layoutParams = LayoutParams(iconLimit, iconLimit)
        }
        (tile.getChildAt(1) as TextView).apply {
            typeface = face
            gravity = Gravity.CENTER
            includeFontPadding = false
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setAutoSizeTextTypeUniformWithConfiguration(
                (labelSize * 0.7f).roundToInt(), labelSize, 1, TypedValue.COMPLEX_UNIT_PX)
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        }
        val gap = if (row.childCount == 0) 0 else gutter
        row.addView(tile, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply { marginStart = gap })
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (childCount > 0 && MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) {
            val h = (MeasureSpec.getSize(heightMeasureSpec) - gutter * (childCount - 1)) / childCount
            val w = (MeasureSpec.getSize(widthMeasureSpec) - gutter * (columns - 1)) / columns
            val caption = minOf((labelSize * 1.35f).roundToInt(), h / 3).coerceAtLeast(1)
            val gap = minOf(gutter, h / 16).coerceAtLeast(0)
            val side = minOf(iconLimit, w - 2 * gutter, h / 2, h - caption - 3 * gap).coerceAtLeast(1)
            for (i in 0 until childCount) {
                val row = getChildAt(i) as LinearLayout
                for (j in 0 until row.childCount) {
                    val tile = row.getChildAt(j) as LinearLayout
                    tile.getChildAt(0).layoutParams.apply { width = side; height = side }
                    (tile.getChildAt(1).layoutParams as LayoutParams).apply {
                        height = caption
                        topMargin = gap
                    }
                }
            }
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}
