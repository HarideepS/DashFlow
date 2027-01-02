package com.automotive.swiftlauncher

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.provider.Settings
import android.view.KeyEvent
import androidx.core.app.NotificationManagerCompat

data class MediaUiState @JvmOverloads constructor(
    val hasActiveSession: Boolean = false,
    val title: String = "",
    val artist: String = "",
    val isPlaying: Boolean = false,
    val artwork: android.graphics.Bitmap? = null
)

class MediaSessionHelper(
    private val context: Context,
    private val onStateChanged: (MediaUiState) -> Unit
) {
    private val mediaSessionManager =
        context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
    private val listenerComponent = ComponentName(context, MediaNotificationListener::class.java)

    private val audioManager =
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var activeController: MediaController? = null
    private var isListening = false
    private var receiverRegistered = false
    private var broadcastTrack: String = ""
    private var broadcastArtist: String = ""
    private var broadcastPlaying: Boolean = false

    private val avrcpMetaReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            // Legacy head-unit senders are external. Treat all metadata as untrusted display text.
            val action = intent?.action ?: return
            val track = (intent.getStringExtra("track")
                ?: intent.getStringExtra("title")
                ?: intent.getStringExtra("TrackName")).orEmpty().take(160).filterNot { it.isISOControl() }.trim()
            val artist = (intent.getStringExtra("artist")
                ?: intent.getStringExtra("ArtistName")).orEmpty().take(160).filterNot { it.isISOControl() }.trim()
            if (track.isNotEmpty()) {
                broadcastTrack = track
                broadcastArtist = artist
            }
            if (intent.hasExtra("playing")) {
                broadcastPlaying = intent.getBooleanExtra("playing", broadcastPlaying)
            } else if (action.contains("metachanged", ignoreCase = true) && track.isNotEmpty()) {
                broadcastPlaying = true
            }
            emitState()
        }
    }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            emitState()
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            emitState()
        }
    }

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        attachPrimaryController(controllers)
    }

    fun hasNotificationAccess(): Boolean {
        return NotificationManagerCompat.getEnabledListenerPackages(context)
            .contains(context.packageName)
    }

    fun openNotificationAccessSettings() {
        try {
            val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {}
    }

    fun start() {
        registerAvrcpReceiverIfNeeded()
        if (isListening || !hasNotificationAccess() || mediaSessionManager == null) {
            if (!hasNotificationAccess()) {
                emitState()
            }
            return
        }
        try {
            mediaSessionManager.addOnActiveSessionsChangedListener(sessionsListener, listenerComponent)
            attachPrimaryController(mediaSessionManager.getActiveSessions(listenerComponent))
            isListening = true
        } catch (_: SecurityException) {
            emitState()
        } catch (_: Exception) {
            emitState()
        }
    }

    fun stop() {
        if (isListening) {
            try {
                mediaSessionManager?.removeOnActiveSessionsChangedListener(sessionsListener)
            } catch (_: Exception) {}
            isListening = false
        }
        if (receiverRegistered) {
            try {
                context.unregisterReceiver(avrcpMetaReceiver)
            } catch (_: Exception) {}
            receiverRegistered = false
        }
        detachController()
    }

    private fun registerAvrcpReceiverIfNeeded() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction("com.android.music.metachanged")
            addAction("com.android.music.playstatechanged")
            addAction("com.android.music.queuechanged")
            addAction("com.spotify.music.metadatachanged")
            addAction("com.spotify.music.playbackstatechanged")
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(avrcpMetaReceiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                context.registerReceiver(avrcpMetaReceiver, filter)
            }
            receiverRegistered = true
        } catch (_: Exception) {}
    }

    fun togglePlayPause() {
        val controls = activeController?.transportControls
        if (controls != null) {
            val state = activeController?.playbackState?.state
            if (state == PlaybackState.STATE_PLAYING) controls.pause() else controls.play()
        } else {
            dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        }
    }

    fun skipToNext() {
        val controls = activeController?.transportControls
        if (controls != null) controls.skipToNext() else dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
    }

    fun skipToPrevious() {
        val controls = activeController?.transportControls
        if (controls != null) controls.skipToPrevious() else dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
    }

    private fun dispatchMediaKey(keyCode: Int) {
        val am = audioManager ?: return
        try {
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        } catch (_: Exception) {}
    }

    fun openPlayerApp() {
        val pkg = activeController?.packageName ?: return
        try {
            context.packageManager.getLaunchIntentForPackage(pkg)?.let { intent ->
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
            }
        } catch (_: Exception) {}
    }

    private fun attachPrimaryController(controllers: List<MediaController>?) {
        val chosen = controllers?.firstOrNull {
            val st = it.playbackState?.state
            st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_PAUSED || st == PlaybackState.STATE_BUFFERING
        } ?: controllers?.firstOrNull {
            val meta = it.metadata
            val title = (meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
                ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)).orEmpty().trim()
            title.isNotEmpty()
        } ?: controllers?.firstOrNull()

        if (chosen?.sessionToken != activeController?.sessionToken) {
            detachController()
            activeController = chosen
            activeController?.registerCallback(controllerCallback)
        }
        emitState()
    }

    private fun detachController() {
        try {
            activeController?.unregisterCallback(controllerCallback)
        } catch (_: Exception) {}
        activeController = null
    }

    private fun emitState() {
        val controller = activeController
        val metadata = controller?.metadata
        val state = controller?.playbackState?.state
        val title = (metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE))
            .orEmpty().trim()
        val artist = (metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM))
            .orEmpty()

        val hasSessionTrack = controller != null && title.isNotEmpty() &&
            state != PlaybackState.STATE_STOPPED

        if (hasSessionTrack) {
            onStateChanged(
                MediaUiState(
                    hasActiveSession = true,
                    title = title,
                    artist = artist.trim(),
                    artwork = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                        ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                        ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON),
                    isPlaying = state == PlaybackState.STATE_PLAYING
                )
            )
            return
        }

        // Fallback to standard AVRCP / music metadata broadcasts (useful for BT A2DP sinks)
        if (broadcastTrack.isNotEmpty()) {
            onStateChanged(
                MediaUiState(
                    hasActiveSession = true,
                    title = broadcastTrack,
                    artist = broadcastArtist,
                    isPlaying = broadcastPlaying
                )
            )
            return
        }

        onStateChanged(MediaUiState(hasActiveSession = false))
    }
}
