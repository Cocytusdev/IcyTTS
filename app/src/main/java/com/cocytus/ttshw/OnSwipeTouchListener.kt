package com.cocytus.ttshw

import android.content.Context
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs

open class OnSwipeTouchListener(ctx: Context) : View.OnTouchListener {

    private val gestureDetector = GestureDetector(ctx, GestureListener())

    override fun onTouch(v: View?, event: MotionEvent): Boolean {
        return gestureDetector.onTouchEvent(event)
    }

    open fun onSwipeRight() {}
    open fun onSwipeLeft() {}
    open fun onSwipeTop() {}
    open fun onSwipeBottom() {}

    private inner class GestureListener : GestureDetector.SimpleOnGestureListener() {
        private val swipeThreshold = 100
        private val swipeVelocity = 100

        override fun onDown(e: MotionEvent): Boolean = true

        override fun onFling(
            e1: MotionEvent?,
            e2: MotionEvent,
            velocityX: Float,
            velocityY: Float
        ): Boolean {
            if (e1 == null) return false
            val diffY = e2.y - e1.y
            val diffX = e2.x - e1.x
            if (abs(diffY) > abs(diffX)) {
                if (abs(diffY) > swipeThreshold && abs(velocityY) > swipeVelocity) {
                    if (diffY > 0f) onSwipeBottom() else onSwipeTop()
                    return true
                }
            } else if (abs(diffX) > swipeThreshold && abs(velocityX) > swipeVelocity) {
                if (diffX > 0f) onSwipeRight() else onSwipeLeft()
                return true
            }
            return false
        }
    }
}
