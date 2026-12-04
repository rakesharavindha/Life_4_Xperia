package com.rakesh.tvlauncher

import android.content.Context
import android.content.Intent
import rikka.shizuku.Shizuku

object Launcher {
    fun isInstalled(ctx: Context, pkg: String) = ctx.packageManager.getLaunchIntentForPackage(pkg) != null

    /** Primary: plain startActivity. Fallback: `am start` through Shizuku (only if enabled + running). */
    fun launch(ctx: Context, pkg: String, prefs: Prefs): Boolean {
        val intent = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { ctx.startActivity(intent); Dbg.log("startActivity ok: $pkg"); return true }
        catch (e: Exception) { Dbg.log("startActivity blocked: ${e.message}") }

        if (!prefs.shizukuFallback) return false
        val cn = intent.component?.flattenToShortString() ?: return false
        return shizukuShell("am start -n $cn").also { Dbg.log("shizuku am start $cn -> $it") } != null
    }

    fun shizukuReady(): Boolean = try {
        Shizuku.pingBinder() && Shizuku.checkSelfPermission() == android.content.pm.PackageManager.PERMISSION_GRANTED
    } catch (e: Throwable) { false }

    fun requestShizukuPermission() { try { if (Shizuku.pingBinder()) Shizuku.requestPermission(1) } catch (_: Throwable) {} }

    /** Runs a shell command at ADB level. Returns output, or null if Shizuku is unavailable/failed.
     *  Shizuku.newProcess() is private since API 13 (they want you to use a UserService), but reflection
     *  still works and avoids writing an AIDL service. If a future Shizuku breaks it, we just return null
     *  and everything else keeps working. */
    fun shizukuShell(cmd: String): String? {
        if (!shizukuReady()) return null
        return try {
            val m = Shizuku::class.java.getDeclaredMethod(
                "newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java)
            m.isAccessible = true
            val p = m.invoke(null, arrayOf("sh", "-c", cmd), null, null) as Process
            val out = p.inputStream.bufferedReader().readText()
            p.waitFor(); out
        } catch (e: Throwable) { Dbg.log("shizuku failed: ${e.message}"); null }
    }
}
