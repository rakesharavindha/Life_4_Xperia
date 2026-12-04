package com.rakesh.tvremote

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.Socket

enum class ConnState { DISCONNECTED, CONNECTING, CONNECTED }

/** Keeps one socket open to the host, reconnecting on drop. Commands are queued through a Channel so
 *  callers (button taps, the scroll wheel) never block the UI thread on a flaky Wi-Fi hop. */
class RemoteClient(private val scope: CoroutineScope) {
    var state by mutableStateOf(ConnState.DISCONNECTED)
    private val outbox = Channel<String>(capacity = 64)
    private var job: Job? = null

    fun connect(host: String, port: Int) {
        job?.cancel()
        job = scope.launch(Dispatchers.IO) {
            while (isActive) {
                state = ConnState.CONNECTING
                try {
                    Socket(host, port).use { sock ->
                        sock.tcpNoDelay = true
                        val writer = PrintWriter(sock.getOutputStream(), true)
                        val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
                        state = ConnState.CONNECTED
                        // Drain the outbox until the socket dies.
                        while (isActive) {
                            val cmd = outbox.receive()
                            writer.println(cmd)
                            reader.readLine() ?: break   // host closed -> fall through to reconnect
                        }
                    }
                } catch (e: Exception) {
                    // ignore -- just retry below
                }
                state = ConnState.DISCONNECTED
                delay(1500)
            }
        }
    }

    fun disconnect() { job?.cancel(); state = ConnState.DISCONNECTED }

    /** Fire-and-forget send; drops the command if the outbox is full rather than blocking the caller. */
    fun send(cmd: String) { outbox.trySend(cmd) }
}
