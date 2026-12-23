package dev.duse.live.app

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.media.AudioManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.duse.live.app.ui.AppRoot
import dev.duse.live.controllers.AppLink
import dev.duse.live.controllers.SessionController
import kotlinx.coroutines.launch

/** 화면 회전과 크기 변화는 매니페스트의 configChanges로 직접 받는다. 재생 중에 액티비티가 다시 만들어지지 않는다 */
class MainActivity : ComponentActivity() {
    private val container get() = (application as DuseLiveApplication).container
    private lateinit var windowController: WindowController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        volumeControlStream = AudioManager.STREAM_MUSIC
        windowController = WindowController(this)
        container.notifications.attach(this)
        windowController.applyOrientation()
        addOnPictureInPictureModeChangedListener { windowController.pipChanged(it.isInPictureInPictureMode) }

        // 프로세스가 죽었다 살아난 경우에만 되살린다. 앱이 살아 있었으면 router가 더 새것이다
        if (savedInstanceState == null) {
            // 최근 앱 목록에서 다시 열면 처음에 받은 intent가 또 온다. 지난 알림의 방송을 다시 열지 않는다
            if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) open(intent)
        } else if (container.session.state == SessionController.State.Checking) {
            savedInstanceState.getString(ROUTES)?.let(container.router::restore)
        }
        setContent { AppRoot(container, windowController) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        open(intent)
    }

    /** 웹의 "앱에서 보기"(webbroadcast://live/…)와 방송 시작 알림 */
    private fun open(intent: Intent) {
        val link = intent.dataString ?: intent.getStringExtra(LiveNotifications.BROADCAST_ID)?.let { "webbroadcast://live/$it" }
        link?.let(AppLink::liveTarget)?.let(container.router::openLive)
    }

    override fun onStart() {
        super.onStart()
        container.publisher.appShown()
        // 앱을 켤 때와, 브라우저에서 이메일을 인증하고 돌아왔을 때 로그인 상태를 묻는다. CSRF 토큰도 받는다
        container.scope.launch {
            container.session.refresh()
            container.push.sync()
        }
    }

    override fun onStop() {
        super.onStop()
        container.publisher.appHidden()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        windowController.userLeaving()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // 폴드를 펴고 접으면 허용하는 방향이 달라진다
        windowController.applyOrientation()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(ROUTES, container.router.save())
    }

    private companion object {
        const val ROUTES = "routes"
    }
}
