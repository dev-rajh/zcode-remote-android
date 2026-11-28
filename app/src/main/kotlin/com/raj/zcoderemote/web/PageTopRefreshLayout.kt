package com.raj.zcoderemote.web

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import kotlin.math.abs

/**
 * Pull-to-refresh that can only start when the hosted page is scrolled to the
 * very top.
 *
 * The stock SwipeRefreshLayout asks the WebView itself whether it can scroll
 * up, which only covers pages that scroll the whole document. ZCode's mobile
 * UI scrolls inside its own elements, so the stock check always answered "at
 * the top" and every downward swipe was taken as a refresh instead of a
 * scroll. This subclass asks the page through [RemoteWebViewHolder] instead.
 */
class PageTopRefreshLayout(context: Context, attrs: AttributeSet? = null) :
    SwipeRefreshLayout(context, attrs) {

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var sideways = false

    override fun canChildScrollUp(): Boolean = RemoteWebViewHolder.canPageScrollUp()

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                sideways = false
                // The page may have switched views since it last reported
                // (e.g. back to the task list). Ask for a fresh answer before
                // the finger has moved far enough to start a pull.
                RemoteWebViewHolder.recheckPageScroll()
            }
            MotionEvent.ACTION_MOVE -> if (!sideways) {
                val dx = abs(ev.x - downX)
                val dy = abs(ev.y - downY)
                // A swipe that is clearly sideways is never a pull.
                sideways = dx > dy && dx > touchSlop
            }
        }
        if (sideways) return false
        return super.onInterceptTouchEvent(ev)
    }
}
