package dev.duse.live.app

import android.app.PictureInPictureParams
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.Rational
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

enum class Fullscreen { LANDSCAPE, PORTRAIT }

/** 창에 관한 것: 화면 방향, 전체화면, 화면 켜 두기, PiP(화면 속 화면). 화면들이 바라는 것을 적으면 한곳에서 적용한다 */
class WindowController(private val activity: ComponentActivity) {
    var fullscreen by mutableStateOf<Fullscreen?>(null)
        private set
    var isInPip by mutableStateOf(false)
        private set

    /** 방송하기 화면이면 가로로 들고 찍을 수 있게 회전을 푼다 */
    private var allowsRotation = false

    /** null이 아니면 앱을 나갈 때 이 비율의 PiP로 이어 본다 */
    private var pipAspect: Float? = null
    private val keepingOn = HashSet<Any>()
    private val supportsPip =
        Build.VERSION.SDK_INT >= 26 && activity.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    fun showFullscreen(mode: Fullscreen?) {
        fullscreen = mode
        applyOrientation()
        val bars = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        if (mode != null) {
            bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            bars.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    fun allowRotation(allow: Boolean) {
        allowsRotation = allow
        applyOrientation()
    }

    /** 폰은 평소 세로만 쓴다. 펼친 폴드·태블릿은 막지 않는다 */
    fun applyOrientation() {
        activity.requestedOrientation = when {
            activity.resources.configuration.smallestScreenWidthDp >= 600 -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            fullscreen == Fullscreen.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            allowsRotation -> ActivityInfo.SCREEN_ORIENTATION_FULL_USER
            else -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    fun keepScreenOn(owner: Any, on: Boolean) {
        if (on) keepingOn += owner else keepingOn -= owner
        if (keepingOn.isEmpty()) {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // PiP

    fun setPip(aspect: Float?) {
        if (!supportsPip || pipAspect == aspect) return
        pipAspect = aspect
        // Android 12부터는 홈으로 나갈 때 시스템이 알아서 PiP로 바꾼다
        if (Build.VERSION.SDK_INT >= 31) activity.setPictureInPictureParams(pipParams(aspect))
    }

    /** Android 11까지는 홈 버튼을 눌렀을 때 직접 들어간다 */
    fun userLeaving() {
        if (Build.VERSION.SDK_INT in 26..30 && supportsPip && pipAspect != null) {
            runCatching { activity.enterPictureInPictureMode(pipParams(pipAspect)) }
        }
    }

    /** 버튼으로 PiP에 들어갈 수 있는가 */
    val canEnterPip: Boolean get() = supportsPip

    fun enterPip() {
        if (Build.VERSION.SDK_INT >= 26 && supportsPip) runCatching { activity.enterPictureInPictureMode(pipParams(pipAspect)) }
    }

    fun pipChanged(inPip: Boolean) {
        isInPip = inPip
    }

    @androidx.annotation.RequiresApi(26)
    private fun pipParams(aspect: Float?): PictureInPictureParams = PictureInPictureParams.Builder().apply {
        // 시스템이 받는 비율은 1:2.39 ~ 2.39:1이다
        if (aspect != null) setAspectRatio(Rational((aspect.coerceIn(0.42f, 2.39f) * 1000).toInt(), 1000))
        if (Build.VERSION.SDK_INT >= 31) setAutoEnterEnabled(aspect != null)
    }.build()
}
