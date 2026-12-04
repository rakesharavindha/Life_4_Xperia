package com.rakesh.tvlauncher

import android.view.accessibility.AccessibilityNodeInfo
import android.view.View

/**
 * Turns a one-line text command from the remote client into a gesture, using zones.json to resolve
 * coordinates for whatever app is currently in the foreground (tracked by AutoNavService).
 *
 * Protocol (newline-terminated ASCII, case-insensitive):
 *   DPAD UP|DOWN|LEFT|RIGHT|ENTER
 *   BACK | HOME
 *   PLAYPAUSE
 *   SEEK_BACK | SEEK_FWD
 *   TAB_PREV | TAB_NEXT
 *   SCROLL <dy>            // dy in px-equivalent units; positive = scroll content down
 *   PING                   // connectivity check, server replies "PONG"
 */
object CommandRouter {
    fun handle(ctx: android.content.Context, line: String): String {
        val svc = AutoNavService.instance
        if (svc == null) return "ERR no-accessibility-service"
        val pkg = AutoNavService.foregroundPackage
        val parts = line.trim().split(" ")
        val cmd = parts.getOrNull(0)?.uppercase() ?: return "ERR empty"

        fun zoneTap(action: String): String {
            val z = ZoneStore.zoneFor(ctx, pkg, action) ?: return "ERR no-zone:$action"
            val (w, h) = screenSize(svc)
            return when (z.optString("type")) {
                "tap" -> if (Gestures.tap(svc, (z.getDouble("x") * w).toFloat(), (z.getDouble("y") * h).toFloat())) "OK" else "ERR dispatch"
                "swipe" -> if (Gestures.swipe(
                        svc, (z.getDouble("x1") * w).toFloat(), (z.getDouble("y1") * h).toFloat(),
                        (z.getDouble("x2") * w).toFloat(), (z.getDouble("y2") * h).toFloat()
                    )) "OK" else "ERR dispatch"
                else -> "ERR bad-zone-type"
            }
        }

        return when (cmd) {
            "PING" -> "PONG"
            "BACK" -> if (svc.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)) "OK" else "ERR"
            "HOME" -> if (svc.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME)) "OK" else "ERR"
            "PLAYPAUSE" -> zoneTap("playPause")
            "SEEK_BACK" -> zoneTap("seekBack")
            "SEEK_FWD" -> zoneTap("seekFwd")
            "TAB_PREV" -> zoneTap("tabPrev")
            "TAB_NEXT" -> zoneTap("tabNext")
            "SCROLL" -> {
                val dy = parts.getOrNull(1)?.toFloatOrNull() ?: return "ERR bad-arg"
                val (w, h) = screenSize(svc)
                val (fx, fy) = ZoneStore.scrollCenter(ctx, pkg)
                if (Gestures.scrollTick(svc, (fx * w).toFloat(), (fy * h).toFloat(), dy)) "OK" else "ERR dispatch"
            }
            "DPAD" -> {
                val dir = parts.getOrNull(1)?.uppercase() ?: return "ERR bad-arg"
                dpad(svc, dir); "OK"
            }
            else -> "ERR unknown-cmd:$cmd"
        }
    }

    private fun screenSize(svc: android.accessibilityservice.AccessibilityService): Pair<Int, Int> {
        val dm = svc.resources.displayMetrics
        return dm.widthPixels to dm.heightPixels
    }

    // Same focus-search approach as MacroEngine.dpad -- no Shizuku required.
    private fun dpad(svc: android.accessibilityservice.AccessibilityService, dir: String) {
        val root = svc.rootInActiveWindow ?: return
        val cur = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: root.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)
        if (dir == "ENTER") { cur?.performAction(AccessibilityNodeInfo.ACTION_CLICK); return }
        val d = when (dir) { "UP" -> View.FOCUS_UP; "DOWN" -> View.FOCUS_DOWN; "LEFT" -> View.FOCUS_LEFT; else -> View.FOCUS_RIGHT }
        val next = cur?.focusSearch(d) ?: return
        next.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
    }
}
