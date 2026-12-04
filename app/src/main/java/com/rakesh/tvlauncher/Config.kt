package com.rakesh.tvlauncher

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.mutableStateListOf
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** One tile on the home grid. [macro] is a key into macros.json ("" = no macro). */
data class AppEntry(val label: String, val pkg: String, val macro: String)

/** All settings live in SharedPreferences. The app list is a JSON array string. */
class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("cfg", Context.MODE_PRIVATE)

    var fullscreen: Boolean get() = sp.getBoolean("fullscreen", true); set(v) = sp.edit().putBoolean("fullscreen", v).apply()
    var debugOverlay: Boolean get() = sp.getBoolean("debug", false); set(v) = sp.edit().putBoolean("debug", v).apply()
    var shizukuFallback: Boolean get() = sp.getBoolean("shizuku", true); set(v) = sp.edit().putBoolean("shizuku", v).apply()
    var remoteServerOn: Boolean get() = sp.getBoolean("remoteOn", false); set(v) = sp.edit().putBoolean("remoteOn", v).apply()
    var remotePort: Int get() = sp.getInt("remotePort", 7979); set(v) = sp.edit().putInt("remotePort", v.coerceIn(1024, 65535)).apply()
    /** Safe-area padding in dp (TV overscan / damaged phone edges). */
    var safePadDp: Int get() = sp.getInt("pad", 32); set(v) = sp.edit().putInt("pad", v.coerceIn(0, 200)).apply()

    var apps: List<AppEntry>
        get() {
            val raw = sp.getString("apps", null) ?: return DEFAULTS
            return try {
                val a = JSONArray(raw)
                (0 until a.length()).map { val o = a.getJSONObject(it); AppEntry(o.getString("label"), o.getString("pkg"), o.optString("macro")) }
            } catch (e: Exception) { DEFAULTS }
        }
        set(v) {
            val a = JSONArray()
            v.forEach { a.put(JSONObject().put("label", it.label).put("pkg", it.pkg).put("macro", it.macro)) }
            sp.edit().putString("apps", a.toString()).apply()
        }

    companion object {
        val DEFAULTS = listOf(
            AppEntry("Disney+", "com.disney.disneyplus", "disney"),
            AppEntry("Netflix", "com.netflix.mediaclient", ""),
            AppEntry("YouTube", "com.google.android.youtube", ""),
            AppEntry("Telegram", "org.telegram.messenger", "telegram"),
        )
    }
}

/** macros.json lives in app-specific external storage -> visible over MTP at
 *  /sdcard/Android/data/com.rakesh.tvlauncher/files/macros.json (no permission needed). */
object MacroStore {
    fun file(ctx: Context) = File(ctx.getExternalFilesDir(null), "macros.json")

    /** Returns file text; seeds it from the bundled asset on first run. */
    fun readText(ctx: Context): String {
        val f = file(ctx)
        if (!f.exists()) f.writeText(ctx.assets.open("macros.json").bufferedReader().readText())
        return f.readText()
    }
    fun writeText(ctx: Context, s: String) = file(ctx).writeText(s)
    fun reset(ctx: Context) { file(ctx).delete(); readText(ctx) }

    /** Parsed {"macros":{...}} object, or null if the JSON is broken (we log it instead of crashing). */
    fun load(ctx: Context): JSONObject? = try {
        JSONObject(readText(ctx)).getJSONObject("macros")
    } catch (e: Exception) { Dbg.log("macros.json error: ${e.message}"); null }
}

/** Tiny logger: logcat + an in-memory list the debug overlay renders. */
object Dbg {
    val lines = mutableStateListOf<String>()
    private val main = Handler(Looper.getMainLooper())
    fun log(msg: String) {
        Log.d("TvLauncher", msg)
        main.post { lines.add(msg); while (lines.size > 12) lines.removeAt(0) }
    }
}
