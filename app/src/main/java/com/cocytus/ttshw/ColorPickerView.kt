package com.cocytus.ttshw

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View

class ColorPickerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var hue: Float = 0f
    private var bitmap: Bitmap? = null
    private val paint = Paint()

    var selectedColor: Int = Color.BLACK
        set(value) {
            field = value
            invalidate()
        }

    fun setHue(newHue: Float) {
        hue = newHue.coerceIn(0f, 360f)
        bitmap = null
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w != oldw || h != oldh) {
            bitmap = null
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (bitmap == null && width > 0 && height > 0) {
            val w = width
            val h = height
            val pixels = IntArray(w * h)
            val hsv = floatArrayOf(hue, 1f, 1f)
            val topRow = IntArray(w)
            val maxW = (w - 1).coerceAtLeast(1)
            val maxH = (h - 1).coerceAtLeast(1)

            for (x in 0 until w) {
                hsv[1] = x.toFloat() / maxW
                topRow[x] = Color.HSVToColor(hsv)
            }
            for (y in 0 until h) {
                val valueFactor = 1f - (y.toFloat() / maxH)
                val rowOffset = y * w
                for (x in 0 until w) {
                    val base = topRow[x]
                    val r = (Color.red(base) * valueFactor).toInt()
                    val g = (Color.green(base) * valueFactor).toInt()
                    val b = (Color.blue(base) * valueFactor).toInt()
                    pixels[rowOffset + x] = Color.rgb(r, g, b)
                }
            }
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            bmp.setPixels(pixels, 0, w, 0, 0, w, h)
            bitmap = bmp
        }
        bitmap?.let { canvas.drawBitmap(it, 0f, 0f, paint) }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action != MotionEvent.ACTION_DOWN && event.action != MotionEvent.ACTION_MOVE) {
            return super.onTouchEvent(event)
        }
        if (width <= 0 || height <= 0) return true
        parent?.requestDisallowInterceptTouchEvent(true)
        val clampedX = event.x.coerceIn(0f, (width - 1).toFloat()).toInt()
        val clampedY = event.y.coerceIn(0f, (height - 1).toFloat()).toInt()
        bitmap?.let { selectedColor = it.getPixel(clampedX, clampedY) }
        invalidate()
        return true
    }
}
