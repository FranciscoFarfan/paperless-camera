package com.example.docscanner

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.util.AttributeSet
import android.view.View

class DocumentOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    // Normalized points (0.0 to 1.0)
    private var normalizedCorners: Array<PointF>? = null
    // Camera Aspect Ratio in portrait (width / height) = 480 / 640 = 0.75
    var cameraAspect: Float = 0.75f

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4000FF66") // Semi-transparent bright green
        style = Paint.Style.FILL
    }

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FF00FF66") // Neon green border
        style = Paint.Style.STROKE
        strokeWidth = 10f
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }

    private val cornerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }

    private val path = Path()

    fun setCorners(corners: Array<PointF>?) {
        this.normalizedCorners = corners
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val corners = normalizedCorners ?: return
        if (corners.size < 4) return

        val viewWidth = width.toFloat()
        val viewHeight = height.toFloat()
        if (viewWidth <= 0 || viewHeight <= 0) return

        // Calculate actual height of camera preview frame inside FIT_CENTER view
        val previewHeight = viewWidth / cameraAspect
        val previewTop = (viewHeight - previewHeight) / 2f

        val p0 = PointF(corners[0].x * viewWidth, previewTop + (corners[0].y * previewHeight))
        val p1 = PointF(corners[1].x * viewWidth, previewTop + (corners[1].y * previewHeight))
        val p2 = PointF(corners[2].x * viewWidth, previewTop + (corners[2].y * previewHeight))
        val p3 = PointF(corners[3].x * viewWidth, previewTop + (corners[3].y * previewHeight))

        path.reset()
        path.moveTo(p0.x, p0.y)
        path.lineTo(p1.x, p1.y)
        path.lineTo(p2.x, p2.y)
        path.lineTo(p3.x, p3.y)
        path.close()

        // Draw translucent green box
        canvas.drawPath(path, fillPaint)
        // Draw neon stroke line
        canvas.drawPath(path, strokePaint)

        // Draw corner points
        val radius = 16f
        canvas.drawCircle(p0.x, p0.y, radius, cornerPaint)
        canvas.drawCircle(p1.x, p1.y, radius, cornerPaint)
        canvas.drawCircle(p2.x, p2.y, radius, cornerPaint)
        canvas.drawCircle(p3.x, p3.y, radius, cornerPaint)
    }
}
