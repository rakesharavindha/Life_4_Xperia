package com.rakesh.tvlauncher

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * zones.json -- same idea as macros.json but for *named remote actions* instead of auto-run scripts.
 * Structure:
 * {
 *   "default": {                              // used when the foreground package has no entry
 *     "playPause": {"type":"tap","x":0.5,"y":0.92},
 *     "seekBack":  {"type":"swipe","x1":0.6,"y1":0.92,"x2":0.3,"y2":0.92},
 *     "seekFwd":   {"type":"swipe","x1":0.3,"y1":0.92,"x2":0.6,"y2":0.92},
 *     "tabPrev":   {"type":"swipe","x1":0.3,"y1":0.08,"x2":0.7,"y2":0.08},
 *     "tabNext":   {"type":"swipe","x1":0.7,"y1":0.08,"x2":0.3,"y2":0.08},
 *     "scrollZoneX": 0.5, "scrollZoneY": 0.5    // centre point scroll ticks pivot around
 *   },
 *   "com.netflix.mediaclient": { ... same keys, overrides "default" ... }
 * }
 * All x/y are fractions of screen width/height (0..1) so they survive different TVs/resolutions
 * without recalibration. Edit from Settings -> Remote control, same as macros.json.
 */
object ZoneStore {
    fun file(ctx: Context) = File(ctx.getExternalFilesDir(null), "zones.json")

    fun readText(ctx: Context): String {
        val f = file(ctx)
        if (!f.exists()) f.writeText(ctx.assets.open("zones.json").bufferedReader().readText())
        return f.readText()
    }
    fun writeText(ctx: Context, s: String) = file(ctx).writeText(s)
    fun reset(ctx: Context) { file(ctx).delete(); readText(ctx) }

    fun load(ctx: Context): JSONObject? = try {
        JSONObject(readText(ctx))
    } catch (e: Exception) { Dbg.log("zones.json error: ${e.message}"); null }

    /** Zone object for [action], preferring [pkg]'s own entry, falling back to "default". */
    fun zoneFor(ctx: Context, pkg: String?, action: String): JSONObject? {
        val root = load(ctx) ?: return null
        val pkgObj = pkg?.let { root.optJSONObject(it) }
        pkgObj?.optJSONObject(action)?.let { return it }
        return root.optJSONObject("default")?.optJSONObject(action)
    }

    fun scrollCenter(ctx: Context, pkg: String?): Pair<Double, Double> {
        val root = load(ctx)
        val pkgObj = pkg?.let { root?.optJSONObject(it) }
        val x = pkgObj?.optDouble("scrollZoneX", Double.NaN)?.takeIf { !it.isNaN() }
            ?: root?.optJSONObject("default")?.optDouble("scrollZoneX", 0.5) ?: 0.5
        val y = pkgObj?.optDouble("scrollZoneY", Double.NaN)?.takeIf { !it.isNaN() }
            ?: root?.optJSONObject("default")?.optDouble("scrollZoneY", 0.5) ?: 0.5
        return x to y
    }
}
