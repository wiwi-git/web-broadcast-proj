package dev.duse.live.controllers

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.duse.live.domain.PushRepository
import dev.duse.live.domain.RepositoryError
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 알림 권한. Android 12까지는 묻지 않아도 처음부터 허용이다 */
enum class PushPermission { NOT_ASKED, DENIED, ALLOWED }

/** 알림 권한과 FCM. 앱이 구현한다 */
interface PushSystem {
    /** Firebase 설정이 든 빌드이고 Google Play 서비스가 있는 기기인가. 아니면 알림 이야기를 꺼내지 않는다 */
    val isAvailable: Boolean
    fun permission(): PushPermission

    /** 운영체제의 권한 창을 띄운다. 허용하면 true */
    suspend fun requestPermission(): Boolean

    /** FCM에 이 기기를 등록한다. 번호는 나중에 [PushController.tokenReceived]로 들어온다 */
    fun registerForPush()
    fun openSettings()
}

/** 이 기기에 남기는 것 */
interface PushSettings {
    var isDisabled: Boolean

    /** 처음 팔로우했을 때 한 번 물었는가 */
    var hasOffered: Boolean

    /** 서버에 마지막으로 등록한 번호. 앱을 새로 켠 뒤 FCM에 닿지 못해도 로그아웃할 때 지울 수 있게 남긴다 */
    var registeredToken: String?
}

/**
 * 방송 시작 알림. iOS 앱(DuseLiveKit의 PushController)과 같다.
 * 1. 처음 팔로우할 때 왜 쓰는지 알리고([isExplaining]) 권한을 묻는다.
 * 2. 로그인했고 알림이 허용돼 있으면 앱을 켤 때마다 번호를 받아 서버에 등록한다. 로그인하지 않으면 번호를 만들지 않는다.
 * 3. 로그아웃하기 전에 등록을 지운다. 이 기기로 앞 회원의 알림이 오지 않게 한다.
 * 내 정보의 "알림"에서 끄면 등록을 지우고, 다시 켤 때까지 등록하지 않는다
 */
class PushController(
    private val repository: PushRepository,
    private val system: PushSystem,
    private val settings: PushSettings,
    private val session: SessionController,
) {
    val isAvailable: Boolean get() = system.isAvailable
    var permission by mutableStateOf(system.permission())
        private set
    var isBusy by mutableStateOf(false)
        private set

    /** 권한 창을 띄우기 전에 무엇을 위한 권한인지 알리는 중 */
    var isExplaining by mutableStateOf(false)
        private set
    private var isEnabled by mutableStateOf(!settings.isDisabled)
    private var token: String? = null

    /** 서버에 등록한 (회원 id, 번호) */
    private var registered: Pair<String, String>? = null

    /** 서버에 등록하고 지우는 요청을 부른 차례대로 하나씩 보낸다. 빠르게 껐다 켜도 마지막 것이 남는다 */
    private val requests = Mutex()

    init {
        session.beforeLogOut = ::unregister
    }

    /** 이 기기로 알림이 오는가 (내 정보의 스위치) */
    val isOn: Boolean get() = isEnabled && permission == PushPermission.ALLOWED

    /** 앱이 보일 때마다, 그리고 로그인한 회원이 바뀌면 부른다. 권한은 설정 앱에서 바뀌었을 수 있어 다시 읽는다 */
    suspend fun sync() {
        permission = system.permission()
        val member = session.member?.id
        if (member == null) registered = null
        if (!isAvailable || member == null) return
        if (!isEnabled) {
            // 끌 때 서버에 닿지 못해 등록이 남았으면 다시 지운다
            if (settings.registeredToken != null) unregister()
            return
        }
        if (!isOn) return
        val token = token ?: return system.registerForPush()
        requests.withLock {
            // 차례를 기다리는 사이 껐거나 이미 등록했을 수 있다
            if (!isEnabled || session.member?.id != member || registered == member to token) return
            try {
                repository.register(token)
                registered = member to token
                settings.registeredToken = token
            } catch (_: RepositoryError) {
                // 다음에 앱이 보일 때 다시 한다
            }
        }
    }

    suspend fun tokenReceived(token: String) {
        this.token = token
        sync()
    }

    /** 팔로우했을 때. 처음 한 번만 묻는다. 나중에는 내 정보에서 켤 수 있다 */
    fun followed() {
        permission = system.permission()
        if (!isAvailable || !isEnabled || permission != PushPermission.NOT_ASKED || settings.hasOffered) return
        settings.hasOffered = true
        isExplaining = true
    }

    suspend fun agree() {
        isExplaining = false
        system.requestPermission()
        sync()
    }

    fun decline() {
        isExplaining = false
    }

    suspend fun turn(on: Boolean) {
        isBusy = true
        try {
            isEnabled = on
            settings.isDisabled = !on
            when {
                !on -> unregister()
                system.permission() == PushPermission.NOT_ASKED -> isExplaining = true
                else -> sync()
            }
        } finally {
            isBusy = false
        }
    }

    fun openSettings() = system.openSettings()

    private suspend fun unregister() = requests.withLock {
        val token = token ?: settings.registeredToken ?: return@withLock
        registered = null
        try {
            repository.unregister(token)
            settings.registeredToken = null
        } catch (_: RepositoryError) {
            // 서버에 닿지 못했다. 로그아웃은 그대로 하고, 스위치를 끈 것이면 다음에 앱이 보일 때 다시 지운다
        }
    }
}
