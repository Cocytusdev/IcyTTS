package com.cocytus.ttshw

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.google.mlkit.vision.digitalink.recognition.Ink

class DrawView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private data class ColoredStroke(
        val inkStroke: Ink.Stroke,
        val color: Int
    )

    private val activePath = Path()
    private val paint = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 5f * resources.displayMetrics.density.coerceAtLeast(1f) / 2f
        color = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
            .getInt("stroke_color", Color.BLACK)
    }

    private var bitmap: Bitmap? = null
    private var canvasBitmap: Canvas? = null

    private val strokes = ArrayList<ColoredStroke>()
    private val currentPoints = ArrayList<Ink.Point>()

    private var lastInvalidate: Long = 0L
    private val invalidateInterval: Long = 16L

    fun getInk(): Ink? {
        if (strokes.isEmpty()) return null
        val inkBuilder = Ink.builder()
        for (item in strokes) {
            inkBuilder.addStroke(item.inkStroke)
        }
        return inkBuilder.build()
    }

    fun clear() {
        strokes.clear()
        currentPoints.clear()
        activePath.reset()
        canvasBitmap?.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) {
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val newCanvas = Canvas(bmp)
            // Replay captured strokes onto the new backing bitmap on resize
            val savedColor = paint.color
            val replayPath = Path()
            for (item in strokes) {
                val pts = item.inkStroke.points
                if (pts.isEmpty()) continue
                paint.color = item.color
                replayPath.reset()
                replayPath.moveTo(pts[0].x, pts[0].y)
                for (i in 1 until pts.size) {
                    replayPath.lineTo(pts[i].x, pts[i].y)
                }
                newCanvas.drawPath(replayPath, paint)
            }
            paint.color = savedColor
            bitmap = bmp
            canvasBitmap = newCanvas
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        bitmap?.let { canvas.drawBitmap(it, 0f, 0f, null) }
        canvas.drawPath(activePath, paint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        paint.color = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
            .getInt("stroke_color", Color.BLACK)

        val x = event.x
        val y = event.y
        val timestamp = event.eventTime

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                activePath.moveTo(x, y)
                currentPoints.clear()
                currentPoints.add(Ink.Point.create(x, y, timestamp))
            }
            MotionEvent.ACTION_MOVE -> {
                for (h in 0 until event.historySize) {
                    val hx = event.getHistoricalX(h)
                    val hy = event.getHistoricalY(h)
                    val ht = event.getHistoricalEventTime(h)
                    activePath.lineTo(hx, hy)
                    currentPoints.add(Ink.Point.create(hx, hy, ht))
                }
                activePath.lineTo(x, y)
                currentPoints.add(Ink.Point.create(x, y, timestamp))
            }
            MotionEvent.ACTION_UP -> {
                activePath.lineTo(x, y)
                if (currentPoints.isEmpty()) {
                    currentPoints.add(Ink.Point.create(x, y, timestamp))
                }
                canvasBitmap?.drawPath(activePath, paint)
                val strokeBuilder = Ink.Stroke.builder()
                for (pt in currentPoints) {
                    strokeBuilder.addPoint(pt)
                }
                strokes.add(ColoredStroke(strokeBuilder.build(), paint.color))
                activePath.reset()
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> {
                currentPoints.clear()
                activePath.reset()
                invalidate()
            }
        }

        val now = System.currentTimeMillis()
        if (now - lastInvalidate >= invalidateInterval) {
            invalidate()
            lastInvalidate = now
        }
        return true
    }
}
