package com.rakesh.tvlauncher

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.focusable

private const val COLS = 3

class MainActivity : ComponentActivity() {
    private lateinit var prefs: Prefs
    private var selected by mutableIntStateOf(0)
    private var showSettings by mutableStateOf(false)
    private var apps by mutableStateOf(listOf<AppEntry>())
    private var tick by mutableIntStateOf(0) // bump to re-check "installed" state

    /** Grid = configured apps + one trailing Settings tile (index == apps.size). */
    private val tileCount get() = apps.size + 1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        MacroStore.readText(this) // seed macros.json so it's visible over MTP immediately
        Launcher.requestShizukuPermission()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Box(Modifier.fillMaxSize().background(Color.Black).focusable()) {
                    if (showSettings) {
                        SettingsScreen(prefs) { showSettings = false; reload() }
                    } else {
                        HomeScreen()
                    }
                    if (prefs.debugOverlay) DebugOverlay()
                }
            }
        }
    }

    override fun onResume() { super.onResume(); reload() }

    private fun reload() {
        prefs = Prefs(this); apps = prefs.apps; tick++
        selected = selected.coerceIn(0, tileCount - 1)
        val c = WindowCompat.getInsetsController(window, window.decorView)
        WindowCompat.setDecorFitsSystemWindows(window, !prefs.fullscreen)
        if (prefs.fullscreen) {
            c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c.hide(WindowInsetsCompat.Type.systemBars())
        } else c.show(WindowInsetsCompat.Type.systemBars())
    }

    @Composable private fun HomeScreen() {
        val rows = (tileCount + COLS - 1) / COLS
        Column(
            Modifier.fillMaxSize().padding(prefs.safePadDp.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            for (r in 0 until rows) Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                for (c in 0 until COLS) {
                    val i = r * COLS + c
                    if (i >= tileCount) { Spacer(Modifier.weight(1f)); continue }
                    val isSettings = i == apps.size
                    val app = apps.getOrNull(i)
                    @Suppress("UNUSED_EXPRESSION") tick
                    val installed = isSettings || Launcher.isInstalled(this@MainActivity, app!!.pkg)
                    val focused = i == selected
                    Box(
                        Modifier.weight(1f).fillMaxHeight()
                            .background(if (installed) Color(0xFF2A2F3A) else Color(0xFF444444), RoundedCornerShape(20.dp))
                            // Thick, bright focus ring: readable from the couch.
                            .border(if (focused) 10.dp else 2.dp, if (focused) Color(0xFFFFD600) else Color(0xFF555555), RoundedCornerShape(20.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(if (isSettings) "⚙ Settings" else app!!.label, fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            if (!installed) Text("Not installed", fontSize = 20.sp, color = Color(0xFFBBBBBB))
                        }
                    }
                }
            }
        }
    }

    @Composable private fun BoxScope.DebugOverlay() {
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Color(0xCC000000)).padding(8.dp)) {
            Dbg.lines.forEach { Text(it, color = Color.Green, fontSize = 14.sp) }
        }
    }

    // ---- Remote input. KDE Connect "remote input" arrives as ordinary key events. ----
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (showSettings) return super.onKeyDown(keyCode, event)   // let Compose handle focus in Settings
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_RIGHT -> move(1)
            KeyEvent.KEYCODE_DPAD_LEFT -> move(-1)
            KeyEvent.KEYCODE_DPAD_DOWN -> move(COLS)
            KeyEvent.KEYCODE_DPAD_UP -> move(-COLS)
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> activate()
            KeyEvent.KEYCODE_BACK -> event.startTracking()          // needed so onKeyLongPress fires
            else -> return super.onKeyDown(keyCode, event)
        }
        return true
    }

    /** ESCAPE HATCH: long-press BACK -> system "Default apps" screen, so the default launcher can be
     *  changed using only KDE Connect mouse clicks. */
    override fun onKeyLongPress(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK && !showSettings) {
            try { startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            catch (e: Exception) { startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            return true
        }
        return super.onKeyLongPress(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        // Short BACK on the home screen does nothing (we ARE home).
        if (keyCode == KeyEvent.KEYCODE_BACK && !showSettings) return true
        return super.onKeyUp(keyCode, event)
    }

    private fun move(d: Int) { val n = selected + d; if (n in 0 until tileCount) selected = n }

    private fun activate() {
        if (selected == apps.size) { showSettings = true; return }
        val a = apps[selected]
        if (!Launcher.launch(this, a.pkg, prefs)) Dbg.log("could not launch ${a.pkg}")
    }
}
