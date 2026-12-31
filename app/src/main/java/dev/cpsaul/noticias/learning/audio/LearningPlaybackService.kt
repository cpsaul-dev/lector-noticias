package dev.cpsaul.noticias.learning.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import dev.cpsaul.noticias.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Mantiene la lectura con la app fuera de la pantalla y pone sus controles en la notificación, la
 * pantalla de bloqueo y los auriculares (2.11.0): pausa y, en el pódcast, noticia anterior y siguiente.
 */
class LearningPlaybackService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val session by lazy { ListeningSession.get(this) }
    private lateinit var media: MediaSession
    private var idle: Job? = null
    private var watching: Job? = null
    private var isForeground = false

    /** Lo que enseñan los controles. */
    private data class Shown(val now: NowListening?, val isPlaying: Boolean, val isPodcast: Boolean)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.learning_audio_channel), NotificationManager.IMPORTANCE_LOW)
        )
        media = MediaSession(this, "DVoile").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() = session.controller.play()
                override fun onPause() = session.controller.pause()
                override fun onStop() = session.close()
                override fun onSkipToNext() = session.next()
                override fun onSkipToPrevious() = session.previous()
            })
            isActive = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Android exige la notificación cada vez que se arranca, aunque ya no haya nada que oír.
        show(shown(session.controller.state.value))
        if (!isForeground) {
            isForeground = true
            running = this
            watching = scope.launch {
                combine(session.controller.state, session.state) { playback, _ -> shown(playback) }
                    .distinctUntilChanged()
                    .collect(::show)
            }
        }
        when (intent?.action) {
            ACTION_PLAY -> session.controller.play()
            ACTION_PAUSE -> session.controller.pause()
            ACTION_NEXT -> session.next()
            ACTION_PREVIOUS -> session.previous()
            ACTION_STOP -> session.close()
        }
        // Se paró antes de que el servicio llegara a arrancar.
        if (stopRequested) end()
        return START_NOT_STICKY
    }

    private fun shown(playback: PlaybackUiState) = Shown(session.nowListening(playback), playback.isPlaying, playback.isPodcast)

    private fun show(shown: Shown) {
        if (stopRequested && isForeground) return
        media.setPlaybackState(
            PlaybackState.Builder()
                .setActions(
                    PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                        PlaybackState.ACTION_STOP or
                        (if (shown.isPodcast) PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS else 0L)
                )
                .setState(
                    if (shown.isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                    PlaybackState.PLAYBACK_POSITION_UNKNOWN,
                    1f
                )
                .build()
        )
        val title = shown.now?.title ?: getString(R.string.app_name)
        val detail = shown.now?.detail ?: getString(R.string.learning_audio_playing)
        media.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, detail)
                .build()
        )
        runCatching {
            startForeground(NOTIFICATION_ID, notification(shown, title, detail), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        }
        // En pausa mucho rato no hace falta ocupar la notificación ni la memoria.
        idle?.cancel()
        idle = if (shown.isPlaying) null else scope.launch {
            delay(MAX_PAUSE_MS)
            finish()
        }
    }

    private fun notification(shown: Shown, title: String, detail: String): Notification {
        val openApp = packageManager.getLaunchIntentForPackage(packageName)?.let { launch ->
            PendingIntent.getActivity(this, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        val playPause = if (shown.isPlaying) {
            button(android.R.drawable.ic_media_pause, R.string.audio_pause, ACTION_PAUSE)
        } else {
            button(android.R.drawable.ic_media_play, R.string.audio_play, ACTION_PLAY)
        }
        val style = Notification.MediaStyle().setMediaSession(media.sessionToken)
        val builder = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(detail)
            .setSmallIcon(R.drawable.ic_notification_pulse)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(shown.isPlaying)
            .setContentIntent(openApp)
            .setDeleteIntent(action(ACTION_STOP))
        if (shown.isPodcast) {
            builder.addAction(button(android.R.drawable.ic_media_previous, R.string.podcast_previous, ACTION_PREVIOUS))
            builder.addAction(playPause)
            builder.addAction(button(android.R.drawable.ic_media_next, R.string.listen_queue_next, ACTION_NEXT))
            style.setShowActionsInCompactView(0, 1, 2)
        } else {
            builder.addAction(playPause)
            style.setShowActionsInCompactView(0)
        }
        return builder.setStyle(style).build()
    }

    private fun action(name: String): PendingIntent = PendingIntent.getService(
        this,
        1,
        Intent(this, LearningPlaybackService::class.java).setAction(name),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun button(icon: Int, label: Int, name: String): Notification.Action =
        Notification.Action.Builder(Icon.createWithResource(this, icon), getString(label), action(name)).build()

    /** Al cerrar la app desde «Recientes»: si suena, sigue; en pausa, se acaba. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!session.controller.state.value.isPlaying) session.close()
    }

    private fun end() {
        // Si se vuelve a escuchar antes de que se cierre, hay que arrancarlo otra vez.
        if (running === this) running = null
        isForeground = false
        watching?.cancel()
        idle?.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (running === this) running = null
        scope.cancel()
        media.release()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "pulse_learning_playback"
        private const val NOTIFICATION_ID = 4201
        private const val MAX_PAUSE_MS = 30 * 60_000L
        const val ACTION_PLAY = "dev.cpsaul.noticias.audio.PLAY"
        const val ACTION_PAUSE = "dev.cpsaul.noticias.audio.PAUSE"
        const val ACTION_NEXT = "dev.cpsaul.noticias.audio.NEXT"
        const val ACTION_PREVIOUS = "dev.cpsaul.noticias.audio.PREVIOUS"
        const val ACTION_STOP = "dev.cpsaul.noticias.audio.STOP"

        @Volatile
        private var running: LearningPlaybackService? = null

        /** Pararlo antes de que llegue a enseñar su notificación cierra la app: entonces se para él solo. */
        @Volatile
        private var stopRequested = false

        fun start(context: Context) {
            stopRequested = false
            // Con la pantalla apagada Android no deja arrancarlo de nuevo, y no hace falta: ya está.
            if (running != null) return
            runCatching { context.startForegroundService(Intent(context, LearningPlaybackService::class.java)) }
        }

        fun finish() {
            stopRequested = true
            // Los avisos de la voz llegan en otros hilos.
            Handler(Looper.getMainLooper()).post { if (stopRequested) running?.end() }
        }
    }
}
