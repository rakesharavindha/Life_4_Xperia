package com.rakesh.tvlauncher

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.SystemClock
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject

/**
 * MACRO LANGUAGE (each step is a JSON object with an "op"):
 *
 *   {"op":"WAIT","ms":1500}
 *   {"op":"CLICK_TEXT","text":"Skip","mode":"contains"|"exact","timeoutMs":5000}
 *   {"op":"CLICK_ID","id":"com.app:id/skip_button"}
 *   {"op":"CLICK_DESC","desc":"Close"}
 *   {"op":"PRESS_BACK"} / {"op":"PRESS_HOME"}
 *   {"op":"DPAD","dir":"UP|DOWN|LEFT|RIGHT|ENTER","count":3}
 *   {"op":"FIND","text":"Profiles","timeoutMs":8000}          -> fails the step if not found
 *   {"op":"IF_EXISTS","text":"Continue watching","then":[...],"else":[...]}
 *
 * Any step may add  "optional":true  (never counts as failure).
 * Macro-level keys: "package", "timeoutMs" (whole macro), "skipOnFail" (continue after a failed step).
 */
object MacroEngine {
    private const val POLL_MS = 250L

    suspend fun run(svc: AccessibilityService, name: String, macro: JSONObject) {
        val deadline = SystemClock.uptimeMillis() + macro.optLong("timeoutMs", 60_000)
        val ok = runSteps(svc, macro.getJSONArray("steps"), deadline, macro.optBoolean("skipOnFail", true), name)
        Dbg.log("macro '$name' finished ok=$ok")
    }

    private suspend fun runSteps(svc: AccessibilityService, steps: JSONArray, deadline: Long, skipOnFail: Boolean, tag: String): Boolean {
        var allOk = true
        for (i in 0 until steps.length()) {
            if (SystemClock.uptimeMillis() > deadline) { Dbg.log("[$tag] macro timeout"); return false }
            val s = steps.getJSONObject(i)
            val ok = runStep(svc, s, deadline, skipOnFail, tag)
            Dbg.log("[$tag] #$i ${s.optString("op")} -> $ok")
            if (!ok && !s.optBoolean("optional", false)) { allOk = false; if (!skipOnFail) return false }
        }
        return allOk
    }

    private suspend fun runStep(svc: AccessibilityService, s: JSONObject, deadline: Long, skipOnFail: Boolean, tag: String): Boolean {
        val stepTimeout = s.optLong("timeoutMs", 5_000)
        when (s.getString("op")) {
            "WAIT" -> { delay(s.optLong("ms", 1000)); return true }
            "PRESS_BACK" -> return svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            "PRESS_HOME" -> return svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            "CLICK_TEXT", "CLICK_ID", "CLICK_DESC" -> {
                val n = waitFor(svc, s, stepTimeout, deadline) ?: return false
                return click(svc, n)
            }
            "FIND" -> return waitFor(svc, s, stepTimeout, deadline) != null
            "IF_EXISTS" -> {
                // Short poll: if the element isn't there quickly, assume that A/B variant isn't showing.
                val hit = waitFor(svc, s, s.optLong("timeoutMs", 1_500), deadline) != null
                val branch = if (hit) s.optJSONArray("then") else s.optJSONArray("else")
                return if (branch == null) true else runSteps(svc, branch, deadline, skipOnFail, tag)
            }
            "DPAD" -> {
                val dir = s.getString("dir").uppercase()
                repeat(s.optInt("count", 1)) { dpad(svc, dir); delay(s.optLong("gapMs", 300)) }
                return true
            }
        }
        Dbg.log("unknown op: ${s.optString("op")}"); return false
    }

    /** Polls the active window until the query matches or time runs out. */
    private suspend fun waitFor(svc: AccessibilityService, q: JSONObject, timeout: Long, deadline: Long): AccessibilityNodeInfo? {
        val end = minOf(SystemClock.uptimeMillis() + timeout, deadline)
        while (SystemClock.uptimeMillis() < end) {
            find(svc, q)?.let { return it }
            delay(POLL_MS)
        }
        return null
    }

    private fun find(svc: AccessibilityService, q: JSONObject): AccessibilityNodeInfo? {
        // rootInActiveWindow can be null briefly during transitions; caller just retries.
        val root = svc.rootInActiveWindow ?: return null
        val exact = q.optString("mode", "contains") == "exact"
        q.optString("id").takeIf { it.isNotEmpty() }?.let {
            return root.findAccessibilityNodeInfosByViewId(it).firstOrNull()
        }
        q.optString("text").takeIf { it.isNotEmpty() }?.let { t ->
            // findAccessibilityNodeInfosByText is a case-insensitive "contains"; tighten for exact mode.
            val hits = root.findAccessibilityNodeInfosByText(t)
            return if (exact) hits.firstOrNull { it.text?.toString().equals(t, true) } else hits.firstOrNull()
        }
        q.optString("desc").takeIf { it.isNotEmpty() }?.let { d ->
            // No framework helper for content-description: walk the tree depth-first by hand.
            fun walk(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
                if (n == null) return null
                val cd = n.contentDescription?.toString()
                if (cd != null && (if (exact) cd.equals(d, true) else cd.contains(d, true))) return n
                for (i in 0 until n.childCount) walk(n.getChild(i))?.let { return it }
                return null
            }
            return walk(root)
        }
        return null
    }

    /** Text often sits on a non-clickable TextView inside a clickable container, so climb to the first
     *  clickable ancestor. If none exists, tap the node's centre with a gesture. */
    private fun click(svc: AccessibilityService, node: AccessibilityNodeInfo): Boolean {
        var n: AccessibilityNodeInfo? = node
        while (n != null && !n.isClickable) n = n.parent
        if (n != null && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        val r = Rect(); node.getBoundsInScreen(r)
        val p = Path().apply { moveTo(r.exactCenterX(), r.exactCenterY()) }
        val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(p, 0, 60)).build()
        return svc.dispatchGesture(g, null, null)
    }

    /** D-pad WITHOUT Shizuku: move accessibility input-focus using the framework's focus search.
     *  Not identical to a real remote (some apps ignore it), but needs no extra privileges. */
    private fun dpad(svc: AccessibilityService, dir: String) {
        val root = svc.rootInActiveWindow ?: return
        val cur = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: root.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)
        if (dir == "ENTER") { cur?.performAction(AccessibilityNodeInfo.ACTION_CLICK); return }
        val d = when (dir) { "UP" -> View.FOCUS_UP; "DOWN" -> View.FOCUS_DOWN; "LEFT" -> View.FOCUS_LEFT; else -> View.FOCUS_RIGHT }
        val next = cur?.focusSearch(d) ?: return
        next.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
    }
}
