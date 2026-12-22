package dev.duse.live.app.media

import android.content.Context
import android.media.AudioManager

/** 라이브 소리를 낼 때 다른 앱의 음악을 멈추게 하고, 전화 등이 오면 라이브 소리를 끈다. 동영상은 ExoPlayer가 직접 한다 */
@Suppress("DEPRECATION") // 새 API(AudioFocusRequest)는 26부터다. 하는 일은 같다
class PlaybackAudioFocus(context: Context) {
    private val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var onAudible: ((Boolean) -> Unit)? = null

    private val listener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> onAudible?.invoke(true)
            AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> onAudible?.invoke(false)
        }
    }

    fun request(onAudible: (Boolean) -> Unit) {
        this.onAudible = onAudible
        manager.requestAudioFocus(listener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
    }

    fun abandon() {
        onAudible = null
        manager.abandonAudioFocus(listener)
    }
}
