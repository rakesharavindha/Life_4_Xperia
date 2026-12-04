package com.rakesh.tvlauncher

import android.content.Intent
import androidx.activity.compose.BackHandler
import java.net.NetworkInterface
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

/** Plain touch/mouse screen (drive it with KDE Connect mouse). Back = return home. */
@Composable
fun SettingsScreen(prefs: Prefs, onClose: () -> Unit) {
    val ctx = LocalContext.current
    BackHandler(onBack = onClose)

    var apps by remember { mutableStateOf(prefs.apps) }
    var fullscreen by remember { mutableStateOf(prefs.fullscreen) }
    var debug by remember { mutableStateOf(prefs.debugOverlay) }
    var shizuku by remember { mutableStateOf(prefs.shizukuFallback) }
    var pad by remember { mutableIntStateOf(prefs.safePadDp) }
    var macroText by remember { mutableStateOf(MacroStore.readText(ctx)) }
    var zoneText by remember { mutableStateOf(ZoneStore.readText(ctx)) }
    var remoteOn by remember { mutableStateOf(prefs.remoteServerOn) }
    var picking by remember { mutableStateOf(false) }

    fun saveApps(l: List<AppEntry>) { apps = l; prefs.apps = l }
    // Live JSON validation: shown under the editor so typos at 1am are obvious.
    val jsonError = try { JSONObject(macroText).getJSONObject("macros"); null } catch (e: Exception) { e.message }

    Column(Modifier.fillMaxSize().padding(prefs.safePadDp.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Settings", fontSize = 30.sp)
        Button(onClick = onClose) { Text("← Back to launcher") }

        ToggleRow("Fullscreen (hide bars)", fullscreen) { fullscreen = it; prefs.fullscreen = it }
        ToggleRow("Debug overlay", debug) { debug = it; prefs.debugOverlay = it }
        ToggleRow("Shizuku am-start fallback", shizuku) { shizuku = it; prefs.shizukuFallback = it }
        Text("Shizuku status: " + if (Launcher.shizukuReady()) "ready" else "not available (fallback disabled)")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Safe-area padding: $pad dp  ")
            Button(onClick = { pad = (pad - 8).coerceAtLeast(0); prefs.safePadDp = pad }) { Text("−") }
            Spacer(Modifier.width(8.dp))
            Button(onClick = { pad += 8; prefs.safePadDp = pad }) { Text("+") }
        }

        Text("Remote control", fontSize = 22.sp)
        ToggleRow("Server running", remoteOn) { on ->
            remoteOn = on; prefs.remoteServerOn = on
            val i = Intent(ctx, RemoteServerService::class.java)
            if (on) ctx.startForegroundService(i) else ctx.stopService(i)
        }
        Text("Point the remote app at: ${localIp() ?: "?"} : ${prefs.remotePort}", fontSize = 13.sp)

        Text("zones.json", fontSize = 22.sp)
        Text("Fractional x/y (0..1) per app package, used by the remote's buttons. \"default\" is the fallback.", fontSize = 12.sp)
        val zoneError = try { JSONObject(zoneText); null } catch (e: Exception) { e.message }
        OutlinedTextField(zoneText, { zoneText = it }, modifier = Modifier.fillMaxWidth().heightIn(min = 220.dp),
            textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp), isError = zoneError != null)
        if (zoneError != null) Text("JSON error: $zoneError", color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = zoneError == null, onClick = { ZoneStore.writeText(ctx, zoneText) }) { Text("Save") }
            Button(onClick = { ZoneStore.reset(ctx); zoneText = ZoneStore.readText(ctx) }) { Text("Reset") }
        }

        Text("Apps", fontSize = 22.sp)
        apps.forEachIndexed { i, a ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Column(Modifier.weight(1f)) { Text(a.label); Text(a.pkg, fontSize = 11.sp) }
                OutlinedTextField(a.macro, { v -> saveApps(apps.toMutableList().also { it[i] = a.copy(macro = v) }) },
                    label = { Text("macro") }, singleLine = true, modifier = Modifier.width(130.dp))
                TextButton(onClick = { if (i > 0) saveApps(apps.toMutableList().also { it.add(i - 1, it.removeAt(i)) }) }) { Text("↑") }
                TextButton(onClick = { if (i < apps.size - 1) saveApps(apps.toMutableList().also { it.add(i + 1, it.removeAt(i)) }) }) { Text("↓") }
                TextButton(onClick = { saveApps(apps.filterIndexed { j, _ -> j != i }) }) { Text("✕") }
            }
        }
        Button(onClick = { picking = !picking }) { Text(if (picking) "Hide app picker" else "Add app…") }
        if (picking) {
            val pm = ctx.packageManager
            val launchables = remember {
                pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                    .map { AppEntry(it.loadLabel(pm).toString(), it.activityInfo.packageName, "") }
                    .filter { it.pkg != ctx.packageName }.sortedBy { it.label.lowercase() }
            }
            launchables.forEach { c ->
                TextButton(onClick = { if (apps.none { it.pkg == c.pkg }) saveApps(apps + c); picking = false }) { Text("${c.label}  (${c.pkg})") }
            }
        }

        Text("macros.json", fontSize = 22.sp)
        Text("Same file you can edit from a PC over MTP. Save to apply (no rebuild).", fontSize = 12.sp)
        OutlinedTextField(macroText, { macroText = it }, modifier = Modifier.fillMaxWidth().heightIn(min = 300.dp),
            textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp), isError = jsonError != null)
        if (jsonError != null) Text("JSON error: $jsonError", color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = jsonError == null, onClick = { MacroStore.writeText(ctx, macroText) }) { Text("Save") }
            Button(onClick = {
                // Export: share sheet -> pick Telegram "Saved Messages", edit on PC, paste back here.
                val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, macroText)
                ctx.startActivity(Intent.createChooser(i, "Export macros").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }) { Text("Export") }
            Button(onClick = { MacroStore.reset(ctx); macroText = MacroStore.readText(ctx) }) { Text("Reset") }
        }
        // Import = paste edited JSON into the box above and Save (keeps us free of file-picker permissions).
    }
}

@Composable private fun ToggleRow(label: String, value: Boolean, onChange: (Boolean) -> Unit) =
    Row(verticalAlignment = Alignment.CenterVertically) { Text(label, Modifier.weight(1f)); Switch(value, onChange) }

/** Best-effort LAN IPv4 (skips loopback/VPN tunnels). No ACCESS_WIFI_STATE permission needed this way. */
private fun localIp(): String? = try {
    NetworkInterface.getNetworkInterfaces().asSequence()
        .flatMap { it.inetAddresses.asSequence() }
        .firstOrNull { !it.isLoopbackAddress && it.hostAddress?.contains(':') == false }
        ?.hostAddress
} catch (e: Exception) { null }
