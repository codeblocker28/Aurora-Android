package dev.aurora.player.playback

import android.content.Intent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.hardware.usb.UsbManager
import android.media.AudioManager
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/** Stable, system-supported audio path. Media3 delegates codec support to Android. */
class AuroraPlaybackService : MediaSessionService() {
    private companion object { const val TAG = "AURORA_AUDIO" }
    private var session: MediaSession? = null
    private val playerListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
            Log.d(TAG, "Playback service command received id=${mediaItem?.mediaId ?: "none"}")
        }
        override fun onPlaybackStateChanged(playbackState: Int) {
            Log.d(TAG, "ExoPlayer state=${stateName(playbackState)}")
            if (playbackState == Player.STATE_BUFFERING) Log.d(TAG, "ExoPlayer preparation started")
        }
        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            Log.e(TAG, "ExoPlayer playback exception: ${error.errorCodeName}", error)
        }
    }
    private val routeLossReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY || intent.action == UsbManager.ACTION_USB_DEVICE_DETACHED) {
                // Do not unexpectedly continue on the phone speaker after a private route disappears.
                session?.player?.pause()
            }
        }
    }
    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this).build().apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            setHandleAudioBecomingNoisy(true)
            repeatMode = Player.REPEAT_MODE_OFF
            addListener(playerListener)
        }
        session = MediaSession.Builder(this, player).build()
        Log.d(TAG, "MediaSessionService initialized")
        ContextCompat.registerReceiver(this, routeLossReceiver, IntentFilter().apply {
            addAction(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
    }
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        Log.d(TAG, "MediaSessionService received controller connection")
        return session
    }
    override fun onTaskRemoved(rootIntent: Intent?) { if (session?.player?.playWhenReady != true) stopSelf() }
    override fun onDestroy() {
        Log.d(TAG, "MediaSessionService destroyed")
        unregisterReceiver(routeLossReceiver)
        session?.run { player.removeListener(playerListener); player.release(); release() }
        session = null
        super.onDestroy()
    }

    private fun stateName(state: Int) = when (state) {
        Player.STATE_IDLE -> "IDLE"
        Player.STATE_BUFFERING -> "BUFFERING"
        Player.STATE_READY -> "READY"
        Player.STATE_ENDED -> "ENDED"
        else -> "UNKNOWN($state)"
    }
}
