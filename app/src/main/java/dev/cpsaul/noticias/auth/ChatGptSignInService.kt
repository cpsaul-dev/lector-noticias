package dev.cpsaul.noticias.auth

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.annotation.MainThread
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dev.cpsaul.noticias.R

/**
 * Mantiene D'Voile despierta y con red mientras inicias sesión en ChatGPT en el navegador (2.7.1).
 *
 * Con el navegador delante, la app queda en segundo plano: Android puede congelarla (la página de vuelta se
 * queda cargando) y, desde Android 15, le corta la red con `UnknownHostException`, justo al canjear el permiso.
 * Un `shortService` (3 minutos como mucho, sin permisos nuevos) evita las dos cosas. Es lo mismo que hace Rabb4fit.
 */
class ChatGptSignInService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Siempre primero: si no, Android cierra la app por no llamarlo a tiempo.
        runCatching {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE)
        }
        running = this
        if (!wanted) stopSelf()
        return START_NOT_STICKY
    }

    /** Se acabaron los 3 minutos: hay que parar ya o Android lo cuenta como bloqueo. */
    override fun onTimeout(startId: Int) = stopSelf()

    override fun onTimeout(startId: Int, fgsType: Int) = stopSelf()

    override fun onDestroy() {
        if (running === this) running = null
        super.onDestroy()
    }

    private fun notification() = NotificationCompat.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.ic_notification_pulse)
        .setContentTitle(getString(R.string.chatgpt_signin_notification))
        .setContentIntent(
            PendingIntent.getActivity(this, NOTIFICATION_ID, ChatGptReturnActivity.backToApp(this), PendingIntent.FLAG_IMMUTABLE)
        )
        .setOngoing(true)
        .setSilent(true)
        .also {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, getString(R.string.chatgpt_signin_channel), NotificationManager.IMPORTANCE_LOW)
            )
        }
        .build()

    companion object {
        private const val CHANNEL = "chatgpt-sesion"
        private const val NOTIFICATION_ID = 4_160

        // Solo se tocan en el hilo principal. No se usa stopService: pararlo antes de startForeground cierra la app.
        private var wanted = false
        private var running: ChatGptSignInService? = null

        /** Con la app delante (al tocar «Iniciar sesión»). Si Android no lo permite, el inicio de sesión sigue igual. */
        @MainThread
        fun start(context: Context) {
            wanted = true
            runCatching { ContextCompat.startForegroundService(context, Intent(context, ChatGptSignInService::class.java)) }
        }

        @MainThread
        fun stop() {
            wanted = false
            running?.stopSelf()
        }
    }
}
