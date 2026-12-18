package com.funmusic.ardy.service

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.funmusic.ardy.MainActivity
import com.funmusic.ardy.R
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object SleepTimerStore {
    private val _endElapsedMs = MutableStateFlow<Long?>(null)
    val endElapsedMs: StateFlow<Long?> = _endElapsedMs.asStateFlow()

    fun setEnd(elapsedMs: Long) {
        _endElapsedMs.value = elapsedMs
    }

    fun clear() {
        _endElapsedMs.value = null
    }
}

class MusicFunPlaybackService : MediaSessionService() {
    companion object {
        const val CMD_SET_SLEEP_TIMER = "com.funmusic.ardy.SET_SLEEP_TIMER"
        const val CMD_CANCEL_SLEEP_TIMER = "com.funmusic.ardy.CANCEL_SLEEP_TIMER"
        const val EXTRA_DURATION_MS = "duration_ms"
    }

    private var mediaSession: MediaSession? = null
    private val sleepHandler = Handler(Looper.getMainLooper())
    private val sleepRunnable = Runnable {
        mediaSession?.player?.let { player ->
            player.playWhenReady = false
            player.pause()
        }
        SleepTimerStore.clear()
    }

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .build()
                .apply { setSmallIcon(R.drawable.ic_notif) }
        )

        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                true
            )
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .setHandleAudioBecomingNoisy(true)
            .build()

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("OPEN_PLAYER", true)
        }
        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val callback = object : MediaSession.Callback {
            override fun onConnect(
                session: MediaSession,
                controller: MediaSession.ControllerInfo
            ): MediaSession.ConnectionResult {
                val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                    .add(SessionCommand(CMD_SET_SLEEP_TIMER, Bundle.EMPTY))
                    .add(SessionCommand(CMD_CANCEL_SLEEP_TIMER, Bundle.EMPTY))
                    .build()
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailableSessionCommands(commands)
                    .build()
            }

            override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle
            ): ListenableFuture<SessionResult> {
                when (customCommand.customAction) {
                    CMD_SET_SLEEP_TIMER -> {
                        val durationMs = args.getLong(EXTRA_DURATION_MS, 0L)
                        scheduleSleepTimer(durationMs)
                    }
                    CMD_CANCEL_SLEEP_TIMER -> cancelSleepTimer()
                }
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
        }

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivity)
            .setCallback(callback)
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            CMD_SET_SLEEP_TIMER -> {
                val durationMs = intent.getLongExtra(EXTRA_DURATION_MS, 0L)
                scheduleSleepTimer(durationMs)
            }
            CMD_CANCEL_SLEEP_TIMER -> cancelSleepTimer()
        }
        return super.onStartCommand(intent, flags, startId)
    }

    private fun scheduleSleepTimer(durationMs: Long) {
        sleepHandler.removeCallbacks(sleepRunnable)
        if (durationMs <= 0L) {
            SleepTimerStore.clear()
            return
        }
        SleepTimerStore.setEnd(SystemClock.elapsedRealtime() + durationMs)
        sleepHandler.postDelayed(sleepRunnable, durationMs)
    }

    private fun cancelSleepTimer() {
        sleepHandler.removeCallbacks(sleepRunnable)
        SleepTimerStore.clear()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        // Keep playing in background when app is swiped/closed unless explicitly paused
        if (player == null || !player.playWhenReady || player.playbackState == Player.STATE_IDLE) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        sleepHandler.removeCallbacks(sleepRunnable)
        SleepTimerStore.clear()
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }
}
