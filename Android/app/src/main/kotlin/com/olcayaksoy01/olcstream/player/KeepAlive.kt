package com.olcayaksoy01.olcstream.player

import com.olcayaksoy01.olcstream.core.tr

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.olcayaksoy01.olcstream.MainActivity
import com.olcayaksoy01.olcstream.R
import com.olcayaksoy01.olcstream.app

/** Ekran kilitliyken videonun sesi sürsün diye Android'e bildirilen hizmet. Bildiriminden duraklatılır ve kapatılır. */
class KeepAlive : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val playback = app.playback
        when (intent?.action) {
            PAUSE -> playback.togglePause()
            STOP -> playback.stop()
        }
        val state = playback.state.value
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) manager.createNotificationChannel(NotificationChannel(CHANNEL, tr("Arkada çalan yayın"), NotificationManager.IMPORTANCE_LOW))
        fun action(name: String) = PendingIntent.getService(this, name.hashCode(), Intent(this, KeepAlive::class.java).setAction(name), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notice = NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.bildirim).setContentTitle(state.item?.name ?: "Olc Stream").setContentText(state.subtitle)
            .setOngoing(true).setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .addAction(0, if (state.status == Status.Paused) tr("Oynat") else tr("Duraklat"), action(PAUSE)).addAction(0, tr("Kapat"), action(STOP)).build()
        ServiceCompat.startForeground(this, 77, notice, if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0)
        if (!state.isOn) { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE); stopSelf() }
        return START_NOT_STICKY
    }

    companion object {
        private const val CHANNEL = "arkada"
        private const val PAUSE = "duraklat"
        private const val STOP = "kapat"
        /** Android yalnızca ekranda görünürken başlatmaya izin verebilir, veremezse ses kesilir. */
        fun start(context: Context): Boolean = try { ContextCompat.startForegroundService(context, Intent(context, KeepAlive::class.java)); true } catch (_: IllegalStateException) { false }
        fun stop(context: Context) { context.stopService(Intent(context, KeepAlive::class.java)) }
    }
}
