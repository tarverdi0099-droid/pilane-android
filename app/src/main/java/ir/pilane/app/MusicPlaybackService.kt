package ir.pilane.app

import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

class MusicPlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private var exoPlayer: ExoPlayer? = null

    override fun onCreate() {
        super.onCreate()

        val player = ExoPlayer.Builder(this).build().apply {

            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true
            )

            setHandleAudioBecomingNoisy(true)

            addListener(object : Player.Listener {

                override fun onPlaybackStateChanged(
                    playbackState: Int
                ) {
                    android.util.Log.d(
                        "PilaneMusic",
                        "Playback state changed: $playbackState"
                    )
                }

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    android.util.Log.d(
                        "PilaneMusic",
                        "Is playing: $isPlaying"
                    )
                }

                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    android.util.Log.e(
                        "PilaneMusic",
                        "Playback error",
                        error
                    )
                }
            })
        }

        exoPlayer = player

        mediaSession = MediaSession.Builder(this, player)
            .build()
    }

    override fun onGetSession(
        controllerInfo: MediaSession.ControllerInfo
    ): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: android.content.Intent?) {
        val player = exoPlayer

        if (player == null || !player.isPlaying) {
            stopSelf()
        }
    }

    override fun onDestroy() {

        mediaSession?.release()
        mediaSession = null

        exoPlayer?.release()
        exoPlayer = null

        super.onDestroy()
    }
}
