package com.lichader.hipdanext.ui.adapter

import android.content.Context
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import androidx.core.view.GestureDetectorCompat
import com.lichader.hipdanext.R

class RecyclerItemClickListener(context: Context, private val mListener: OnItemClickListener?) : View.OnTouchListener {

    private var mChildView: View? = null
    private var mLastClickTime: Long = 0
    private val mGestureDetector = GestureDetectorCompat(context, object : GestureDetector.SimpleOnGestureListener() {

        override fun onSingleTapUp(e: MotionEvent): Boolean {
            val child = mChildView
            if (child != null && mListener != null) {
                val currentClickTime = System.currentTimeMillis()
                val elapsedTime = currentClickTime - mLastClickTime
                mLastClickTime = currentClickTime

                if (elapsedTime <= MIN_CLICK_INTERVAL) return true

                mListener.onItemClick(child, child.tag as Int)
            }
            return true
        }

        override fun onLongPress(e: MotionEvent) {
            val child = mChildView
            if (child != null && mListener != null) {
                mListener.onLongItemClick(child, child.tag as Int)
            }
            super.onLongPress(e)
        }

        override fun onDoubleTap(e: MotionEvent): Boolean {
            val child = mChildView
            if (child != null && mListener != null) {
                mListener.onDoubleTap(child, child.tag as Int)
            }
            return super.onDoubleTap(e)
        }
    })

    interface OnItemClickListener {
        fun onItemClick(view: View, position: Int)

        fun onLongItemClick(view: View, position: Int)

        fun onDoubleTap(view: View, position: Int)
    }

    abstract class SimpleOnItemClickListener : OnItemClickListener {

        override fun onItemClick(view: View, position: Int) {
        }

        override fun onLongItemClick(view: View, position: Int) {
        }

        override fun onDoubleTap(view: View, position: Int) {
        }
    }

    override fun onTouch(view: View, event: MotionEvent): Boolean {
        mChildView = view
        mGestureDetector.onTouchEvent(event)

        val x = event.x
        val y = event.y

        //hack to delay ripple effect, should be replaced by better way
        view.drawableHotspotChanged(x, y)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                view.setTag(R.id.rippleKey, "")
                view.postDelayed({
                    try {
                        if (view.getTag(R.id.rippleKey) != null) view.isPressed = true
                    } catch (ignored: Exception) {
                    }
                }, 200)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                view.setTag(R.id.rippleKey, null)
                view.isPressed = false
                if (event.actionMasked == MotionEvent.ACTION_UP) view.performClick()
            }
        }
        return true
    }

    private companion object {
        const val MIN_CLICK_INTERVAL = 600L
    }
}
