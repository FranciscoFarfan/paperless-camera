package com.example.docscanner

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot

class ManualCropOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var corners = Array(4) { PointF(0f, 0f) }
    private var selectedCornerIndex = -1
    private val touchThreshold = 60f

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4000FF66")
        style = Paint.Style.FILL
    }

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FF00FF66")
        style = Paint.Style.STROKE
        strokeWidth = 8f
    }

    private val cornerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
        setShadowLayer(8f, 0f, 0f, Color.BLACK)
    }

    private val path = Path()

    fun setInitialCorners(newCorners: Array<PointF>?) {
        if (newCorners != null && newCorners.size == 4) {
            // Expecting absolute coordinates here
            corners = newCorners
        } else {
            // Default to a centered rectangle
            val w = width.toFloat()
            val h = height.toFloat()
            corners[0] = PointF(w * 0.2f, h * 0.2f)
            corners[1] = PointF(w * 0.8f, h * 0.2f)
            corners[2] = PointF(w * 0.8f, h * 0.8f)
            corners[3] = PointF(w * 0.2f, h * 0.8f)
        }
        invalidate()
    }

    fun getCorners(): Array<PointF> {
        return corners
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        
        path.reset()
        path.moveTo(corners[0].x, corners[0].y)
        path.lineTo(corners[1].x, corners[1].y)
        path.lineTo(corners[2].x, corners[2].y)
        path.lineTo(corners[3].x, corners[3].y)
        path.close()

        canvas.drawPath(path, fillPaint)
        canvas.drawPath(path, strokePaint)

        for (point in corners) {
            canvas.drawCircle(point.x, point.y, 30f, cornerPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y

        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                selectedCornerIndex = -1
                var minDistance = Float.MAX_VALUE
                for (i in corners.indices) {
                    val dist = hypot(x - corners[i].x, y - corners[i].y)
                    if (dist < touchThreshold && dist < minDistance) {
                        minDistance = dist
                        selectedCornerIndex = i
                    }
                }
                return selectedCornerIndex != -1
            }
            MotionEvent.ACTION_MOVE -> {
                if (selectedCornerIndex != -1) {
                    corners[selectedCornerIndex].x = x.coerceIn(0f, width.toFloat())
                    corners[selectedCornerIndex].y = y.coerceIn(0f, height.toFloat())
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                selectedCornerIndex = -1
            }
        }
        return true
    }
}
