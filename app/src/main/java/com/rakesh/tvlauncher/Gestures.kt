package com.rakesh.tvlauncher

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path

/** Raw-coordinate gesture dispatch. Unlike MacroEngine.click (which targets a found node),
 *  these hit absolute screen pixels -- the "invisible button" primitive everything else is built on. */
object Gestures {
    fun tap(svc: AccessibilityService, x: Float, y: Float, durationMs: Long = 60): Boolean {
        val p = Path().apply { moveTo(x, y) }
        val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(p, 0, durationMs)).build()
        return svc.dispatchGesture(g, null, null)
    }

    fun longPress(svc: AccessibilityService, x: Float, y: Float): Boolean = tap(svc, x, y, 600)

    fun swipe(svc: AccessibilityService, x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long = 250): Boolean {
        val p = Path().apply { moveTo(x1, y1); lineTo(x2, y2) }
        val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(p, 0, durationMs)).build()
        return svc.dispatchGesture(g, null, null)
    }

    /** One scroll "tick": a short swipe inside a content area. dy > 0 scrolls content down (swipe up), matching
     *  the client's wheel convention in RemoteClient. */
    fun scrollTick(svc: AccessibilityService, cx: Float, cy: Float, dy: Float): Boolean =
        swipe(svc, cx, cy + dy / 2, cx, cy - dy / 2, 120)
}
