package dev.duse.live.app

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.compose.runtime.snapshotFlow
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlin.math.roundToInt
import kotlin.reflect.KClass
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * 화면을 떠나도 이어지는 일을 하는 동안 떠 있는 포그라운드 서비스. 일 자체는 Controller가 하고,
 * 서비스는 앱이 멈추지 않게 붙들고 진행 알림만 보인다
 */
abstract class LongWorkService(private val notificationId: Int, private val type: Int) : Service() {
    protected val container get() = (application as DuseLiveApplication).container
    private var wakeLock: PowerManager.WakeLock? = null

    protected abstract val isWorking: Boolean
    protected abstract fun notification(): NotificationCompat.Builder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // 서비스가 뜨는 사이 일이 끝났을 수 있다. 그래도 startForeground는 반드시 불러야 한다
        ServiceCompat.startForeground(this, notificationId, build(), if (Build.VERSION.SDK_INT >= 29) type else 0)
        if (!isWorking) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (wakeLock == null) {
            wakeLock = (getSystemService(Context.POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "duselive:${javaClass.simpleName}")
                .apply { acquire(MAX_WORK_MILLIS) }
        }
        return START_NOT_STICKY
    }

    // 알림 권한(POST_NOTIFICATIONS)은 청하지 않는다. 없어도 서비스는 돌고 알림만 안 보인다.
    // 권한을 늘리면 접근권한 안내와 스토어 고지도 바뀐다
    @SuppressLint("NotificationPermission")
    protected fun refresh() {
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(notificationId, build())
    }

    private fun build(): Notification = notification()
        .setSmallIcon(R.drawable.ic_live)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setContentIntent(
            PendingIntent.getActivity(
                this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
            ),
        )
        .build()

    protected fun channel(id: String, name: String): String {
        if (Build.VERSION.SDK_INT >= 26) {
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                .createNotificationChannel(NotificationChannel(id, name, NotificationManager.IMPORTANCE_LOW))
        }
        return id
    }

    override fun onDestroy() {
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    /** 앱이 보일 때(버튼을 눌렀을 때) 시작하므로 백그라운드 시작 제한에 걸리지 않는다 */
    open class Launcher(private val service: KClass<out LongWorkService>) {
        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, service.java)) }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, service.java))
        }
    }

    private companion object {
        /** 놓치더라도 배터리를 끝없이 쓰지 않게 */
        const val MAX_WORK_MILLIS = 12 * 60 * 60 * 1000L
    }
}

/** 방송 중. 다른 앱을 보거나 화면을 꺼도 소리는 계속 나간다 */
class BroadcastService : LongWorkService(1, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) {
    override val isWorking get() = container.broadcast.isTransmitting

    override fun notification() = NotificationCompat.Builder(this, channel("broadcast", "방송 중"))
        .setContentTitle("방송 중입니다")
        .setContentText("다른 앱을 보는 동안 소리만 나갑니다. 돌아오면 화면이 이어집니다.")

    /** 최근 앱에서 밀어 끄면 방송을 끝낸다. 끝나면 Application이 서비스를 내린다 */
    override fun onTaskRemoved(rootIntent: Intent?) {
        container.scope.launch { container.broadcast.end() }
    }

    companion object : Launcher(BroadcastService::class)
}

/** 동영상 올리는 중 */
class UploadService : LongWorkService(2, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) {
    private var follow: Job? = null
    private val percent get() = ((container.upload.progress ?: 0.0) * 100).roundToInt()

    override val isWorking get() = container.upload.isUploading

    override fun notification() = NotificationCompat.Builder(this, channel("upload", "동영상 업로드"))
        .setContentTitle(if (percent < 100) "동영상 업로드 중 $percent%" else "파일 확인 중…")
        .setProgress(100, percent, percent >= 100)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (follow == null) {
            follow = container.scope.launch {
                snapshotFlow { container.upload.progress }.map { percent }.distinctUntilChanged()
                    .collect { if (isWorking) refresh() }
            }
        }
        return super.onStartCommand(intent, flags, startId)
    }

    /** Android 15부터 dataSync 서비스는 하루 6시간까지다. 서비스만 내리고, 앱이 살아 있는 동안 업로드는 이어진다 */
    override fun onTimeout(startId: Int, fgsType: Int) = stopSelf()

    override fun onDestroy() {
        follow?.cancel()
        super.onDestroy()
    }

    companion object : Launcher(UploadService::class)
}
