package dev.duse.live.app

import android.content.Context
import dev.duse.live.app.media.PlaybackAudioFocus
import dev.duse.live.app.media.Rtc
import dev.duse.live.app.media.WhepPlayer
import dev.duse.live.app.media.WhipPublisher
import dev.duse.live.controllers.BroadcastController
import dev.duse.live.controllers.PushController
import dev.duse.live.controllers.SessionController
import dev.duse.live.controllers.UploadController
import dev.duse.live.data.ApiClient
import dev.duse.live.data.CookieVault
import dev.duse.live.data.PersistentCookieJar
import dev.duse.live.data.RemoteAuthRepository
import dev.duse.live.data.RemoteBroadcastRepository
import dev.duse.live.data.RemoteBroadcastingRepository
import dev.duse.live.data.RemoteChannelRepository
import dev.duse.live.data.RemoteCommentRepository
import dev.duse.live.data.RemoteDonationRepository
import dev.duse.live.data.RemoteModerationRepository
import dev.duse.live.data.RemotePushRepository
import dev.duse.live.data.RemoteVideoRepository
import dev.duse.live.data.RemoteVideoUploadRepository
import dev.duse.live.data.SdpClient
import dev.duse.live.data.ServerConfig
import dev.duse.live.domain.AuthRepository
import dev.duse.live.domain.BroadcastRepository
import dev.duse.live.domain.ChannelRepository
import dev.duse.live.domain.CommentRepository
import dev.duse.live.domain.DonationRepository
import dev.duse.live.domain.ModerationRepository
import dev.duse.live.domain.VideoRepository
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import okhttp3.OkHttpClient

/** 앱에 하나뿐인 것들. 구현을 만들어 Controller에 넘긴다. 저장소 구현(data)을 아는 곳은 여기와 media뿐이다 */
class AppContainer(context: Context) {
    /**
     * 버튼이 시작한 일은 화면이 아니라 앱의 수명으로 한다. 화면이 사라져도 로그아웃·신고 같은 요청이 끊기지 않는다
     * (Dioxus판 0.1.8에서 로그아웃이 화면과 함께 취소되던 문제)
     */
    val scope: CoroutineScope = MainScope()

    private val http = OkHttpClient()
    private val api = ApiClient(
        ServerConfig(BuildConfig.API_ORIGIN, BuildConfig.HLS_ORIGIN, BuildConfig.WHIP_ORIGIN),
        PersistentCookieJar(PreferencesCookieVault(context, BuildConfig.API_ORIGIN)), http,
    )
    private val sdp = SdpClient(http)

    val broadcasts: BroadcastRepository = RemoteBroadcastRepository(api)
    val donations: DonationRepository = RemoteDonationRepository(api)
    val videos: VideoRepository = RemoteVideoRepository(api)
    val comments: CommentRepository = RemoteCommentRepository(api)
    val channels: ChannelRepository = RemoteChannelRepository(api)
    val moderation: ModerationRepository = RemoteModerationRepository(api)
    private val auth: AuthRepository = RemoteAuthRepository(api)

    val rtc = Rtc(context)
    private val focus = PlaybackAudioFocus(context)
    val publisher = WhipPublisher(context, rtc, sdp)

    val session = SessionController(auth)
    val broadcast = BroadcastController(RemoteBroadcastingRepository(api), broadcasts, publisher, session)
    val upload = UploadController(RemoteVideoUploadRepository(api), session)
    val notifications = NotificationSystem(context)
    val push = PushController(RemotePushRepository(api), notifications, PreferencesPushSettings(context), session)
    val router = AppRouter()
    val notices = Notices(context)
    val links = WebLinks(BuildConfig.WEB_ORIGIN)

    /** 라이브 시청 화면마다 새 재생기를 만든다 (WebRTC WHEP, ADR-0006) */
    fun newLivePlayer() = WhepPlayer(rtc, sdp, focus)
}

/** 로그인 쿠키를 앱 전용 저장소에 서버별로 둔다. 다른 앱은 읽지 못하고, 백업도 하지 않는다(매니페스트의 allowBackup) */
private class PreferencesCookieVault(context: Context, private val server: String) : CookieVault {
    private val preferences = context.getSharedPreferences("cookies", Context.MODE_PRIVATE)
    override fun load(): String? = preferences.getString(server, null)
    override fun save(text: String?) = preferences.edit().putString(server, text).apply()
}

/** 한 번 확인하면 다시 묻지 않는 안내. 내용을 바꾸면 키의 버전을 올려 다시 묻는다 */
class Notices(private val context: Context) {
    private val preferences = context.getSharedPreferences("notices", Context.MODE_PRIVATE)

    /** Dioxus판은 같은 이름의 파일로 남겼다. 업데이트한 사람에게 다시 묻지 않는다 */
    fun isAccepted(key: String): Boolean = preferences.getBoolean(key, false) || File(context.filesDir, key).exists()

    fun accept(key: String) = preferences.edit().putBoolean(key, true).apply()

    companion object {
        const val CONTENT = "content-notice-v1"
        const val PERMISSION = "permission-notice-v1"
    }
}

/** 앱 밖(기본 브라우저)에서 여는 웹 화면과 공유 주소 */
class WebLinks(private val web: String) {
    val terms = "$web/terms"
    val privacy = "$web/privacy"
    val forgotPassword = "$web/forgot-password"

    fun video(id: String) = "$web/videos/$id"
    fun live(nickname: String) = "$web/live/@${encode(nickname)}"
    fun channel(nickname: String) = "$web/@${encode(nickname)}"

    private fun encode(text: String) = android.net.Uri.encode(text)

    companion object {
        /** 계정 문제로 로그인할 수 없을 때 */
        const val CONTACT_EMAIL = "contact@duse.dev"
    }
}
