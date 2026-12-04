package com.rakesh.tvlauncher

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.*

/** Watches for a window of a package that has a macro, then runs it once (with a cooldown).
 *  Also the thing RemoteServerService/CommandRouter dispatch gestures through, and the thing that
 *  tracks "what app is in front right now" so zones.json can resolve per-app coordinates. */
class AutoNavService : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    private val lastRun = HashMap<String, Long>()

    companion object {
        @Volatile var instance: AutoNavService? = null
            private set
        @Volatile var foregroundPackage: String? = null
            private set
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        if (Prefs(this).remoteServerOn) startService(Intent(this, RemoteServerService::class.java))
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        if (e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = e.packageName?.toString() ?: return
        if (pkg != packageName) foregroundPackage = pkg   // track even if there's no macro for it
        if (pkg == packageName || job?.isActive == true) return   // ignore ourselves / already running

        val macros = MacroStore.load(this) ?: return
        val name = macros.keys().asSequence().firstOrNull { macros.getJSONObject(it).optString("package") == pkg } ?: return
        val m = macros.getJSONObject(name)

        // Cooldown: stops the macro re-firing every time the app opens a new screen.
        val now = System.currentTimeMillis()
        if (now - (lastRun[pkg] ?: 0) < m.optLong("cooldownMs", 30_000)) return
        lastRun[pkg] = now

        Dbg.log("start macro '$name' for $pkg")
        job = scope.launch { try { MacroEngine.run(this@AutoNavService, name, m) } catch (ex: Exception) { Dbg.log("macro crashed: $ex") } }
    }

    override fun onInterrupt() { job?.cancel() }
    override fun onDestroy() { instance = null; scope.cancel(); super.onDestroy() }
}
