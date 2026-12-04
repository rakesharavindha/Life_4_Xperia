package com.rakesh.tvremote

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.MainScope

private const val PREFS = "tvremote"

class MainActivity : ComponentActivity() {
    private val scope = MainScope()
    private lateinit var client: RemoteClient

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        client = RemoteClient(scope)
        val sp = getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        setContent {
            var host by remember { mutableStateOf(sp.getString("host", "") ?: "") }
            var port by remember { mutableStateOf(sp.getInt("port", 7979).toString()) }
            var connected by remember { mutableStateOf(false) }

            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(Modifier.fillMaxSize(), color = Color.Black) {
                    if (!connected) {
                        ConnectScreen(host, port, onHostChange = { host = it }, onPortChange = { port = it }, onConnect = {
                            sp.edit().putString("host", host).putInt("port", port.toIntOrNull() ?: 7979).apply()
                            client.connect(host, port.toIntOrNull() ?: 7979)
                            connected = true
                        })
                    } else {
                        RemoteScreen(client, onDisconnect = { client.disconnect(); connected = false })
                    }
                }
            }
        }
    }

    override fun onDestroy() { client.disconnect(); scope.cancel(); super.onDestroy() }
}

@Composable
private fun ConnectScreen(host: String, port: String, onHostChange: (String) -> Unit, onPortChange: (String) -> Unit, onConnect: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("TV Remote", fontSize = 28.sp, color = Color.White)
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(host, onHostChange, label = { Text("Host IP (Xperia's address)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(port, onPortChange, label = { Text("Port") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(16.dp))
        Button(onClick = onConnect, enabled = host.isNotBlank()) { Text("Connect") }
        Text("Find the IP in the launcher's Settings -> Remote control.", fontSize = 12.sp, color = Color.Gray, modifier = Modifier.padding(top = 12.dp))
    }
}

@Composable
private fun RemoteScreen(client: RemoteClient, onDisconnect: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(client.state.name, color = when (client.state) {
                ConnState.CONNECTED -> Color.Green; ConnState.CONNECTING -> Color.Yellow; else -> Color.Red
            })
            TextButton(onClick = onDisconnect) { Text("Disconnect") }
        }
        Spacer(Modifier.height(16.dp))

        // D-pad
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            RemoteButton("▲") { client.send("DPAD UP") }
            Row {
                RemoteButton("◀") { client.send("DPAD LEFT") }
                RemoteButton("OK") { client.send("DPAD ENTER") }
                RemoteButton("▶") { client.send("DPAD RIGHT") }
            }
            RemoteButton("▼") { client.send("DPAD DOWN") }
        }
        Spacer(Modifier.height(16.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RemoteButton("Back", small = true) { client.send("BACK") }
            RemoteButton("Home", small = true) { client.send("HOME") }
        }
        Spacer(Modifier.height(16.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RemoteButton("⏪ 10s", small = true) { client.send("SEEK_BACK") }
            RemoteButton("⏯", small = true) { client.send("PLAYPAUSE") }
            RemoteButton("10s ⏩", small = true) { client.send("SEEK_FWD") }
        }
        Spacer(Modifier.height(12.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RemoteButton("◀ Tab", small = true) { client.send("TAB_PREV") }
            RemoteButton("Tab ▶", small = true) { client.send("TAB_NEXT") }
        }
        Spacer(Modifier.height(20.dp))

        Text("Scroll wheel", color = Color.Gray, fontSize = 12.sp)
        ScrollWheel { dy -> client.send("SCROLL $dy") }
    }
}

@Composable
private fun RemoteButton(label: String, small: Boolean = false, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.padding(4.dp).let { if (small) it else it.size(64.dp) }) {
        Text(label, fontSize = if (small) 14.sp else 18.sp)
    }
}

/** Circular drag surface. Vertical drag delta is sent straight through as SCROLL <dy>; the host
 *  turns each tick into a short swipe inside whatever content area zones.json defines. */
@Composable
private fun ScrollWheel(onScroll: (Float) -> Unit) {
    Box(
        Modifier
            .size(160.dp)
            .clip(CircleShape)
            .background(Color(0xFF222222))
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onScroll(dragAmount.y)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text("drag ↕", color = Color.Gray)
    }
}
