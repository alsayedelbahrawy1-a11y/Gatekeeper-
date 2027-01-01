package com.alsayed.gatekeeper

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.OverScroller
import kotlin.math.abs
import kotlin.math.roundToInt

class TabPagerView(context: Context) : ViewGroup(context) {

    var swipeEnabled: Boolean = true
    var onPageScrolled: ((positionFloat: Float) -> Unit)? = null
    var onPageSelected: ((index: Int) -> Unit)? = null
    var onPageWillShow: ((index: Int) -> Unit)? = null

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val minFlingVelocityPx = Ui.dpf(context, 360f)
    private val scroller = OverScroller(context, Ui.SMOOTH_INTERPOLATOR)

    private var velocityTracker: VelocityTracker? = null
    private var isDragging = false
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var currentIndex = 0
    private var pendingNotifyIndex = -1

    fun currentItem(): Int = currentIndex

    fun setPages(pages: List<View>) {
        removeAllViews()
        pages.forEach { page ->
            addView(page, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }
        requestLayout()
    }

    fun setCurrentItem(index: Int, smooth: Boolean) {
        if (childCount == 0) return
        val clamped = index.coerceIn(0, childCount - 1)
        val changed = clamped != currentIndex
        currentIndex = clamped
        onPageWillShow?.invoke(clamped)

        val w = width
        if (w <= 0 || !smooth) {
            scroller.abortAnimation()
            scrollTo(clamped * w, 0)
            onPageScrolled?.invoke(clamped.toFloat())
            pendingNotifyIndex = -1
            if (changed) onPageSelected?.invoke(clamped)
            return
        }

        val targetX = clamped * w
        val dx = targetX - scrollX
        if (dx == 0) {
            pendingNotifyIndex = -1
            onPageScrolled?.invoke(clamped.toFloat())
            if (changed) onPageSelected?.invoke(clamped)
            return
        }
        pendingNotifyIndex = clamped
        scroller.abortAnimation()
        scroller.startScroll(scrollX, 0, dx, 0, 290)
        postInvalidateOnAnimation()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        val cwSpec = MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY)
        val chSpec = MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY)
        for (i in 0 until childCount) {
            getChildAt(i).measure(cwSpec, chSpec)
        }
        setMeasuredDimension(w, h)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l
        val h = b - t
        for (i in 0 until childCount) {
            getChildAt(i).layout(i * w, 0, (i + 1) * w, h)
        }
        if (changed && w > 0 && !isDragging) {
            scroller.abortAnimation()
            pendingNotifyIndex = -1
            scrollTo(currentIndex * w, 0)
            onPageScrolled?.invoke(currentIndex.toFloat())
        }
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (!swipeEnabled || childCount <= 1 || width <= 0) return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                lastX = ev.x
                isDragging = false
                if (!scroller.isFinished) {
                    scroller.abortAnimation()
                    isDragging = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                    return true
                }
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = ev.x - downX
                val dy = ev.y - downY
                if (abs(dx) > touchSlop && abs(dx) > abs(dy) * 1.45f) {
                    if (canChildScrollHorizontally(this, false, dx.toInt(), ev.x.toInt(), ev.y.toInt())) {
                        return false
                    }
                    isDragging = true
                    lastX = ev.x
                    velocityTracker?.recycle()
                    velocityTracker = VelocityTracker.obtain().apply { addMovement(ev) }
                    parent?.requestDisallowInterceptTouchEvent(true)
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                isDragging = false
            }
        }
        return isDragging
    }

    private fun canChildScrollHorizontally(v: View, checkV: Boolean, dx: Int, x: Int, y: Int): Boolean {
        if (v is ViewGroup) {
            val sx = v.scrollX
            val sy = v.scrollY
            for (i in v.childCount - 1 downTo 0) {
                val child = v.getChildAt(i)
                if (child.visibility != VISIBLE) continue
                if (x + sx >= child.left && x + sx < child.right &&
                    y + sy >= child.top && y + sy < child.bottom &&
                    canChildScrollHorizontally(child, true, dx, x + sx - child.left, y + sy - child.top)
                ) {
                    return true
                }
            }
        }
        if (checkV) {
            if (v is android.widget.HorizontalScrollView) {
                val inner = v.getChildAt(0)
                if (inner != null && inner.width > v.width - v.paddingLeft - v.paddingRight) return true
            }
            if (v.canScrollHorizontally(-dx)) return true
        }
        return false
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!swipeEnabled || childCount <= 1 || width <= 0) return false
        val vt = velocityTracker ?: VelocityTracker.obtain().also { velocityTracker = it }
        vt.addMovement(ev)

        val w = width
        val maxScroll = (childCount - 1) * w

        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!scroller.isFinished) scroller.abortAnimation()
                downX = ev.x
                downY = ev.y
                lastX = ev.x
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!isDragging) {
                    val dx = ev.x - downX
                    val dy = ev.y - downY
                    if (abs(dx) > touchSlop && abs(dx) > abs(dy) * 1.3f) {
                        isDragging = true
                        parent?.requestDisallowInterceptTouchEvent(true)
                    }
                }
                if (isDragging) {
                    val deltaX = lastX - ev.x
                    lastX = ev.x
                    val nextX = (scrollX + deltaX).roundToInt().coerceIn(0, maxScroll)
                    scrollTo(nextX, 0)
                    val posFloat = nextX.toFloat() / w.toFloat()
                    onPageScrolled?.invoke(posFloat)
                    val neighbor = when {
                        posFloat > currentIndex -> currentIndex + 1
                        posFloat < currentIndex -> currentIndex - 1
                        else -> currentIndex
                    }
                    if (neighbor in 0 until childCount) {
                        onPageWillShow?.invoke(neighbor)
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                vt.computeCurrentVelocity(1000)
                val xVel = vt.xVelocity
                vt.recycle()
                velocityTracker = null

                val target = if (isDragging) {
                    val posFloat = scrollX.toFloat() / w.toFloat()
                    when {
                        xVel < -minFlingVelocityPx -> (currentIndex + 1).coerceIn(0, childCount - 1)
                        xVel > minFlingVelocityPx -> (currentIndex - 1).coerceIn(0, childCount - 1)
                        posFloat - currentIndex > 0.34f -> (currentIndex + 1).coerceIn(0, childCount - 1)
                        currentIndex - posFloat > 0.34f -> (currentIndex - 1).coerceIn(0, childCount - 1)
                        else -> posFloat.roundToInt().coerceIn(0, childCount - 1)
                    }
                } else {
                    currentIndex
                }
                isDragging = false
                parent?.requestDisallowInterceptTouchEvent(false)
                setCurrentItem(target, smooth = true)
                return true
            }
        }
        return true
    }

    override fun computeScroll() {
        val w = width
        if (scroller.computeScrollOffset()) {
            scrollTo(scroller.currX, 0)
            if (w > 0) {
                onPageScrolled?.invoke(scroller.currX.toFloat() / w.toFloat())
            }
            postInvalidateOnAnimation()
        } else if (pendingNotifyIndex != -1) {
            val doneIdx = pendingNotifyIndex
            pendingNotifyIndex = -1
            if (w > 0) onPageScrolled?.invoke(doneIdx.toFloat())
            onPageSelected?.invoke(doneIdx)
        }
    }

    override fun onDetachedFromWindow() {
        scroller.abortAnimation()
        velocityTracker?.recycle()
        velocityTracker = null
        super.onDetachedFromWindow()
    }
}
