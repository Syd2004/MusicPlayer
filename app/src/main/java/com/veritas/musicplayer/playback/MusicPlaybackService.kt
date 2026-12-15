package com.veritas.musicplayer.playback

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.veritas.musicplayer.MainActivity
import com.veritas.musicplayer.MusicPlayerApplication
import com.veritas.musicplayer.diagnostics.DiagnosticCategory
import com.veritas.musicplayer.settings.FocusSettings
import com.veritas.musicplayer.settings.ReplayGainMode
import com.veritas.musicplayer.sound.EqualizerAudioProcessor
import com.veritas.musicplayer.sound.ReplayGainTags
import com.veritas.musicplayer.sound.replayGainDb
import com.veritas.musicplayer.stats.ListenWriter
import com.veritas.musicplayer.stats.RoomListenStore
import com.veritas.musicplayer.stats.StatsRecorder
import com.veritas.musicplayer.stats.SystemRecorderClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.media.AudioAttributes as PlatformAudioAttributes

@OptIn(UnstableApi::class)
class MusicPlaybackService : MediaSessionService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var mediaSession: MediaSession? = null
    private lateinit var player: ExoPlayer
    private lateinit var audioManager: AudioManager
    private var focusRequest: AudioFocusRequest? = null

    private lateinit var statsRecorder: StatsRecorder

    @Volatile
    private var focusSettings: FocusSettings = FocusSettings()
    private var pausedByFocus: Boolean = false
    private var noisyReceiverRegistered: Boolean = false
    private lateinit var sleepTimer: SleepTimerController

    private val appContainer
        get() = (application as MusicPlayerApplication).container

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
//            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
//                if (focusSettings.pauseOnHeadphonesUnplugged && player.isPlaying) {
//                    pausedByFocus = false
//                    player.pause()
//                    appContainer.diagnosticsLog.log(DiagnosticCategory.PLAYBACK, "Paused on headphones unplugged")
//                }
//            }
            applyFocusEvent(FocusEvent.HeadphonesUnplugged)
        }
    }

    private fun isActivelyPlaying() = player.playWhenReady &&
            (player.playbackState == Player.STATE_READY || player.playbackState == Player.STATE_BUFFERING)

    private fun applyFocusEvent(event: FocusEvent) {
        val step = FocusPolicy.decide(event, focusSettings, FocusState(isActivelyPlaying(), pausedByFocus))
        pausedByFocus = step.pausedByFocus      // set first: pause()/play() fire listeners synchronously
        step.volume?.let { player.volume = it }
        when (step.playback) {
            PlaybackChange.Pause -> player.pause()
            PlaybackChange.Resume -> player.play()
            PlaybackChange.None -> Unit
        }
    }

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { change ->
        val event = when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> FocusEvent.PermanentLoss
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> FocusEvent.TransientLoss
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> FocusEvent.DuckableLoss
            AudioManager.AUDIOFOCUS_GAIN -> FocusEvent.Gain
            else -> return@OnAudioFocusChangeListener
        }
        applyFocusEvent(event)
    }

    private val eqProcessor = EqualizerAudioProcessor()
    private var rgMode = ReplayGainMode.TRACK
    private var currentRg: ReplayGainTags? = null

    private fun applyReplayGain() = eqProcessor.setReplayGainDb(replayGainDb(rgMode, currentRg))

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(AudioManager::class.java)

        serviceScope.launch {
            appContainer.settingsStore.settings.collectLatest { settings ->
                focusSettings = settings.focus
                val s = settings.sound
                eqProcessor.setEq(s.eqEnabled, s.preampDb, s.bandGainsDb.toFloatArray())
                rgMode = s.replayGainMode
                applyReplayGain()
            }
        }

        val audioAttributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(C.USAGE_MEDIA)
            .build()

        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(this@MusicPlaybackService)
                    .setEnableFloatOutput(true)
                    .setAudioProcessors(arrayOf(eqProcessor))
                    .build()
            }
        }

        player = ExoPlayer.Builder(this, renderersFactory)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ false)
            .build()

        sleepTimer = SleepTimerController(
            scope = serviceScope,
            nowMs = SystemClock::elapsedRealtime,
            pauseNow = { pausedByFocus = false; player.pause() },   // clear the flag so a later focus gain can't resume
            setPauseAtEndOfItems = { player.setPauseAtEndOfMediaItems(it) },
            state = appContainer.sleepTimerHub.mutableState,
        )
        appContainer.sleepTimerHub.attach(sleepTimer)

        statsRecorder = StatsRecorder(
            writer = ListenWriter(
                store = RoomListenStore(appContainer.database.listenDao()),
                scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),   // deliberately not serviceScope
                log = { appContainer.diagnosticsLog.log(DiagnosticCategory.STATS, it) },
            ),
            clock = SystemRecorderClock,
            mainScope = serviceScope,
        ).also { it.attach(player) }

        player.addListener(object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (playWhenReady) {
                    if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) {
                        pausedByFocus = false
                    }
                    if (!requestMusicAudioFocus()) {
                        player.pause()
                        appContainer.diagnosticsLog.log(DiagnosticCategory.PLAYBACK, "Audio focus denied")
                        mediaSession?.broadcastCustomCommand(
                            SessionCommand(ACTION_AUDIO_FOCUS_DENIED, Bundle.EMPTY),
                            Bundle.EMPTY,
                        )
                    }
                } else if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
                    pausedByFocus = false
                    sleepTimer.onEndOfItemPause()
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) sleepTimer.cancel()   // queue finished: nothing left to time
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                currentRg = mediaItem?.let(::readReplayGain)
                applyReplayGain()
            }

            override fun onPlayerError(error: PlaybackException) {
                val failedTitle = player.currentMediaItem?.mediaMetadata?.title?.toString()
                    ?: "Unknown track"
                appContainer.diagnosticsLog.log(
                    DiagnosticCategory.PLAYBACK,
                    "Playback error on '$failedTitle': ${error.errorCodeName}",
                )
                val extras = Bundle().apply { putString(EXTRA_ERROR_TITLE, failedTitle) }
                mediaSession?.broadcastCustomCommand(
                    SessionCommand(ACTION_TRACK_ERROR, Bundle.EMPTY),
                    extras,
                )
                if (player.hasNextMediaItem()) {
                    player.seekToNextMediaItem()
                    player.prepare()
                    player.play()
                } else {
                    player.stop()
                }
            }
        })

        registerNoisyReceiver()

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val callback = object : MediaSession.Callback {
            override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle,
            ): ListenableFuture<SessionResult> {
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }

            override fun onPlaybackResumption(
                mediaSession: MediaSession,
                controller: MediaSession.ControllerInfo,
                isForPlayback: Boolean,
            ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
                val future = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
                serviceScope.launch {
                    try {
                        val (items, clampedIndex, positionMs, shuffle, repeatMode, speed) = withContext(Dispatchers.IO) {
                            val queueDao = appContainer.database.queueDao()
                            val queueItems = queueDao.getQueue()
                            val savedState = queueDao.getPlaybackState()
                            if (queueItems.isEmpty()) {
                                return@withContext ResumptionData(emptyList(), 0, 0L, false, Player.REPEAT_MODE_OFF, 1.0f)
                            }
                            val songIds = queueItems.map { it.songId }
                            val startIndex = QueueLogic.clampIndex(savedState?.currentIndex ?: 0, songIds.size)
                            val mediaItems = PlaybackMediaHelper.loadMediaItemsForSongIds(
                                database = appContainer.database,
                                songIds = songIds,
                                coverAuthority = "$packageName.covers",
                            )
                            val clamped = QueueLogic.clampIndex(startIndex, mediaItems.size)
                            ResumptionData(
                                items = mediaItems,
                                index = clamped,
                                positionMs = (savedState?.positionMs ?: 0L).coerceAtLeast(0L),
                                shuffle = savedState?.shuffle ?: false,
                                repeatMode = savedState?.repeatMode ?: Player.REPEAT_MODE_OFF,
                                speed = (savedState?.speed ?: 1.0f).coerceIn(0.5f, 2.5f),
                            )
                        }
                        if (items.isNotEmpty()) {
                            player.shuffleModeEnabled = shuffle
                            player.repeatMode = repeatMode
                            player.playbackParameters = PlaybackParameters(speed)
                            appContainer.diagnosticsLog.log(
                                DiagnosticCategory.PLAYBACK,
                                "Resumed saved queue (${items.size} items, index=$clampedIndex, forPlayback=$isForPlayback)",
                            )
                        }
                        future.set(MediaSession.MediaItemsWithStartPosition(items, clampedIndex, positionMs))
                    } catch (t: Throwable) {
                        future.setException(t)
                    }
                }
                return future
            }
        }

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivity)
            .setCallback(callback)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!player.playWhenReady) {
            statsRecorder.checkpointNow()
            stopSelf()
        }
    }

    override fun onDestroy() {
        if (::sleepTimer.isInitialized) {
            sleepTimer.cancel()
            appContainer.sleepTimerHub.attach(null)
        }

        if (noisyReceiverRegistered) {
            unregisterReceiver(becomingNoisyReceiver)
            noisyReceiverRegistered = false
        }
        focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        mediaSession?.run {
            statsRecorder.release()
            player.release()
            release()
            mediaSession = null
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun registerNoisyReceiver() {
        val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        registerReceiver(becomingNoisyReceiver, filter, RECEIVER_NOT_EXPORTED)
        noisyReceiverRegistered = true
    }

    private fun requestMusicAudioFocus(): Boolean {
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
        return res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private data class ResumptionData(
        val items: List<MediaItem>,
        val index: Int,
        val positionMs: Long,
        val shuffle: Boolean,
        val repeatMode: Int,
        val speed: Float,
    )

    companion object {
        const val ACTION_AUDIO_FOCUS_DENIED = "com.veritas.musicplayer.AUDIO_FOCUS_DENIED"
        const val ACTION_TRACK_ERROR = "com.veritas.musicplayer.TRACK_ERROR"
        const val EXTRA_ERROR_TITLE = "error_title"
    }
}
