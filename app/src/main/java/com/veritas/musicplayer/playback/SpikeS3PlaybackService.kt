package com.veritas.musicplayer.playback

import android.content.Intent
import android.media.AudioAttributes as PlatformAudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.util.Log
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import java.io.File

@OptIn(UnstableApi::class)
class SpikeS3PlaybackService : MediaSessionService() {

    companion object {
        const val TAG = "SpikeS3Service"
        @Volatile
        var ignorePermanentFocusLoss: Boolean = true
        @Volatile
        var lastFocusChange: Int? = null
        @Volatile
        var resumptionCalledCount: Int = 0
        @Volatile
        var lastMediaButtonKeyCode: Int? = null
    }

    private var mediaSession: MediaSession? = null
    private lateinit var player: ExoPlayer
    private lateinit var audioManager: AudioManager
    private var focusRequest: AudioFocusRequest? = null

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        lastFocusChange = focusChange
        Log.i(TAG, "onAudioFocusChange: $focusChange (ignorePermanent=$ignorePermanentFocusLoss, isPlaying=${player.isPlaying})")
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                if (ignorePermanentFocusLoss) {
                    Log.i(TAG, "Ignoring permanent AUDIOFOCUS_LOSS as configured")
                } else {
                    player.pause()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> player.pause()
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> player.volume = 0.25f
            AudioManager.AUDIOFOCUS_GAIN -> {
                player.volume = 1.0f
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(AudioManager::class.java)

        val audioAttributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(C.USAGE_MEDIA)
            .build()

        // Disable Media3's built-in audio focus handling so our own focus manager controls it
        player = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ false)
            .build()

        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                Log.i(TAG, "onIsPlayingChanged: $isPlaying")
                if (isPlaying) {
                    requestMusicAudioFocus()
                }
            }
        })

        val callback = object : MediaSession.Callback {
            override fun onMediaButtonEvent(
                session: MediaSession,
                controllerInfo: MediaSession.ControllerInfo,
                intent: Intent
            ): Boolean {
                val keyEvent = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
                }
                lastMediaButtonKeyCode = keyEvent?.keyCode
                Log.i(TAG, "onMediaButtonEvent: keyCode=${keyEvent?.keyCode} action=${keyEvent?.action}")
                return super.onMediaButtonEvent(session, controllerInfo, intent)
            }

            override fun onPlaybackResumption(
                mediaSession: MediaSession,
                controller: MediaSession.ControllerInfo,
                isForPlayback: Boolean
            ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
                resumptionCalledCount++
                Log.i(TAG, "onPlaybackResumption called! count=$resumptionCalledCount isForPlayback=$isForPlayback")
                val resumeFile = File(filesDir, "spike_s3_resume.mp3")
                val item = if (resumeFile.exists()) {
                    MediaItem.fromUri(Uri.fromFile(resumeFile))
                } else {
                    MediaItem.EMPTY
                }
                return Futures.immediateFuture(
                    MediaSession.MediaItemsWithStartPosition(listOf(item), 0, 0L)
                )
            }
        }

        mediaSession = MediaSession.Builder(this, player)
            .setCallback(callback)
            .build()
        Log.i(TAG, "onCreate complete; MediaSession created")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.i(TAG, "onStartCommand: action=${intent?.action}")
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onDestroy() {
        focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        Log.i(TAG, "onDestroy complete")
        super.onDestroy()
    }

    private fun requestMusicAudioFocus() {
        if (focusRequest == null) {
            focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    PlatformAudioAttributes.Builder()
                        .setUsage(PlatformAudioAttributes.USAGE_MEDIA)
                        .setContentType(PlatformAudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setOnAudioFocusChangeListener(focusChangeListener)
                .build()
        }
        val res = audioManager.requestAudioFocus(focusRequest!!)
        Log.i(TAG, "requestMusicAudioFocus result=$res")
    }
}
