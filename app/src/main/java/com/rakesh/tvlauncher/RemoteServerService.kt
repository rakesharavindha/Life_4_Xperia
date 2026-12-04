package com.rakesh.tvlauncher

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import kotlinx.coroutines.*
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.ServerSocket
import java.net.Socket

/** Plain-text TCP server so the remote-control app (or anything else -- `nc host 7979`, a KDE Connect
 *  run-command, whatever) can drive the launcher. No auth/TLS: this is meant for a trusted home LAN only.
 *  Runs as a foreground service so Android doesn't kill the listening socket in the background. */
class RemoteServerService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var server: ServerSocket? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIF_ID, notification())
        if (server == null) scope.launch { listen() }
        return START_STICKY
    }

    private suspend fun listen() {
        val port = Prefs(this).remotePort
        try {
            server = ServerSocket(port)
            Dbg.log("remote server listening on :$port")
            while (scope.isActive) {
                val sock = server?.accept() ?: break
                scope.launch { handleClient(sock) }
            }
        } catch (e: Exception) {
            Dbg.log("remote server error: ${e.message}")
        }
    }

    private suspend fun handleClient(sock: Socket) = withContext(Dispatchers.IO) {
        sock.use { s ->
            val reader = BufferedReader(InputStreamReader(s.getInputStream()))
            val writer = PrintWriter(s.getOutputStream(), true)
            try {
                while (isActive) {
                    val line = reader.readLine() ?: break
                    val appCtx: Context = this@RemoteServerService
                    val reply = withContext(Dispatchers.Main) { CommandRouter.handle(appCtx, line) }
                    writer.println(reply)
                }
            } catch (e: Exception) {
                Dbg.log("client error: ${e.message}")
            }
        }
    }

    override fun onDestroy() {
        server?.close()
        scope.cancel()
        super.onDestroy()
    }

    private fun notification(): Notification {
        val channelId = "remote_server"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(NotificationManager::class.java)
            if (mgr.getNotificationChannel(channelId) == null) {
                mgr.createNotificationChannel(NotificationChannel(channelId, "Remote control server", NotificationManager.IMPORTANCE_MIN))
            }
        }
        return Notification.Builder(this, channelId)
            .setContentTitle("TV Launcher remote server")
            .setContentText("Listening on port ${Prefs(this).remotePort}")
            .setSmallIcon(android.R.drawable.ic_menu_manage)
            .setOngoing(true)
            .build()
    }

    companion object { const val NOTIF_ID = 42 }
}
