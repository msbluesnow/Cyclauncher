package dev.msbs.cyclauncher.widget

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.MotionEvent
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.AdapterViewAnimator
import android.widget.FrameLayout

/**
 * Custom AppWidgetHost for Cyclauncher modeled after modern Android launcher implementations (AOSP Launcher3 / Lawnchair).
 * Automatically instantiates [LauncherAppWidgetHostView] with zeroed system padding,
 * correct touch propagation (disallow-parent-intercept), and responsive size updating.
 */
class LauncherAppWidgetHost(
    context: Context,
    hostId: Int
) : AppWidgetHost(context, hostId) {

    override fun onCreateView(
        context: Context,
        appWidgetId: Int,
        appWidget: AppWidgetProviderInfo?
    ): AppWidgetHostView {
        return LauncherAppWidgetHostView(context).apply {
            setAppWidget(appWidgetId, appWidget)
        }
    }
}

/**
 * Optimized AppWidgetHostView for launcher embedding:
 * 1. Zeroes out legacy/default framework padding so widgets fill the allocated container area without artificial margins.
 * 2. Manages touch interception: disallows parent Compose scroll/gestures on ACTION_DOWN so widgets can be scrolled/clicked properly.
 * 3. Dispatches exact options bundles via [applyWidgetSize] including API 31+ OPTION_APPWIDGET_SIZES.
 */
class LauncherAppWidgetHostView(context: Context) : AppWidgetHostView(context) {

    init {
        super.setPadding(0, 0, 0, 0)
        isFocusable = true
        isClickable = false
        layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
    }

    override fun setPadding(left: Int, top: Int, right: Int, bottom: Int) {
        // Suppress system-injected default widget padding so widgets expand to full container width
        super.setPadding(0, 0, 0, 0)
    }

    private fun hasScrollableChildAt(group: ViewGroup, x: Float, y: Float): Boolean {
        for (i in 0 until group.childCount) {
            val child = group.getChildAt(i)
            if (child.visibility != VISIBLE) continue
            val localX = x - child.left + group.scrollX
            val localY = y - child.top + group.scrollY
            if (localX >= 0f && localX < child.width && localY >= 0f && localY < child.height) {
                if (child is AdapterViewAnimator || child.canScrollVertically(-1) || child.canScrollVertically(1)) {
                    return true
                }
                if (child is ViewGroup && hasScrollableChildAt(child, localX, localY)) {
                    return true
                }
            }
        }
        return false
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (hasScrollableChildAt(this, ev.x, ev.y)) {
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        return super.onInterceptTouchEvent(ev)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (hasScrollableChildAt(this, ev.x, ev.y)) {
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private val hostOptions = WidgetHostOptions()
    private val displayObserver = ViewTreeObserver.OnPreDrawListener {
        syncWidgetDisplay(retry = false)
        true
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (Build.VERSION.SDK_INT >= 37) {
            // Moving to an identically configured display can redraw without laying out the view.
            viewTreeObserver.addOnPreDrawListener(displayObserver)
        }
        retryWidgetOptions()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus) retryWidgetOptions()
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (changed) retryWidgetOptions()
    }

    private fun retryWidgetOptions() {
        syncWidgetDisplay(retry = true)
        hostOptions.size.pending?.let { hostOptions.size.update(it, send = ::sendWidgetSize) }
    }

    /** API 37 updateAppWidgetSize can skip an equal-size move to a different display. */
    private fun syncWidgetDisplay(retry: Boolean) {
        if (Build.VERSION.SDK_INT < 37 || appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        val option = hostOptions.display
        val id = WidgetPolicy.displayUpdate(Build.VERSION.SDK_INT, display?.displayId, option.applied) ?: return
        option.update(id, retry) {
            val key = AppWidgetManager.OPTION_APPWIDGET_DISPLAY_ID
            val stored = option.applied ?: AppWidgetManager.getInstance(context)
                .getAppWidgetOptions(appWidgetId).getInt(key, -1)
            if (stored != id) updateAppWidgetOptions(Bundle().apply { putInt(key, id) })
        }
    }

    override fun onDetachedFromWindow() {
        if (Build.VERSION.SDK_INT >= 37) viewTreeObserver.removeOnPreDrawListener(displayObserver)
        hostOptions.detach()
        super.onDetachedFromWindow()
    }

    override fun setAppWidget(appWidgetId: Int, info: AppWidgetProviderInfo?) {
        super.setAppWidget(appWidgetId, info)
        hostOptions.bind(appWidgetId)
    }

    /** Sends the requested dimensions once the system accepts them for this widget. */
    fun applyWidgetSize(widthDp: Int, heightDp: Int) {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        val size = WidgetSize(widthDp.coerceAtLeast(40), heightDp.coerceAtLeast(40))
        hostOptions.size.update(size, send = ::sendWidgetSize)
        if (hostOptions.size.applied == size && hostOptions.display.pending != null) {
            syncWidgetDisplay(retry = true)
        }
    }

    private fun sendWidgetSize(size: WidgetSize) {
        val (safeWidth, safeHeight) = size
        val options = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, safeWidth)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, safeWidth)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, safeHeight)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, safeHeight)
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                updateAppWidgetSize(options, listOf(SizeF(safeWidth.toFloat(), safeHeight.toFloat())))
            } else {
                @Suppress("DEPRECATION")
                updateAppWidgetSize(options, safeWidth, safeHeight, safeWidth, safeHeight)
            }
        } catch (_: RuntimeException) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                options.putParcelableArrayList(
                    AppWidgetManager.OPTION_APPWIDGET_SIZES,
                    arrayListOf(SizeF(safeWidth.toFloat(), safeHeight.toFloat()))
                )
            }
            AppWidgetManager.getInstance(context).updateAppWidgetOptions(appWidgetId, options)
        }
    }
}
