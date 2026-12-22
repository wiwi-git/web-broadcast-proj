package dev.duse.live.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailabilityLight
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import dev.duse.live.controllers.PushPermission
import dev.duse.live.controllers.PushSettings
import dev.duse.live.controllers.PushSystem
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch

/** 방송 시작 알림의 모양과, 눌렀을 때 여는 곳 */
object LiveNotifications {
    /** 서버(FcmSender)가 같은 이름으로 보낸다 */
    const val CHANNEL = "live_start"

    /** 앱이 뒤에 있을 때 시스템이 띄운 알림도 data의 같은 이름으로 넘겨준다 */
    const val BROADCAST_ID = "broadcastId"

    fun createChannel(context: Context) = NotificationManagerCompat.from(context).createNotificationChannel(
        NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_HIGH)
            .setName("방송 시작").setDescription("팔로우한 채널이 방송을 시작하면 알립니다").build(),
    )

    /** 앱을 보고 있을 때 온 알림. 뒤에 있을 때는 시스템이 직접 띄운다 */
    @SuppressLint("MissingPermission")
    fun show(context: Context, title: String, body: String, broadcastId: String) {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        val open = Intent(context, MainActivity::class.java).putExtra(BROADCAST_ID, broadcastId)
        manager.notify(
            broadcastId, 0,
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_live)
                .setContentTitle(title)
                .setContentText(body)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(
                    PendingIntent.getActivity(
                        context, broadcastId.hashCode(), open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    ),
                )
                .build(),
        )
    }
}

/** FCM이 부른다. 앱이 꺼져 있었으면 Application부터 뜬다 */
class LivePushService : FirebaseMessagingService() {
    private val container get() = (application as DuseLiveApplication).container

    override fun onRegistered(installationId: String) {
        container.scope.launch { container.push.tokenReceived(installationId) }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val broadcastId = message.data[LiveNotifications.BROADCAST_ID] ?: return
        val notification = message.notification ?: return
        LiveNotifications.show(this, notification.title.orEmpty(), notification.body.orEmpty(), broadcastId)
    }
}

/** 알림 권한과 FCM 등록 */
class NotificationSystem(private val context: Context) : PushSystem {
    private val preferences = context.getSharedPreferences("push", Context.MODE_PRIVATE)
    private var launcher: ActivityResultLauncher<String>? = null
    private var answer: CompletableDeferred<Boolean>? = null

    /** google-services.json 없이 만든 빌드에서는 비어 있다 (app/build.gradle.kts) */
    private val isConfigured = BuildConfig.FIREBASE_APP_ID.isNotEmpty()

    init {
        if (isConfigured) {
            FirebaseApp.initializeApp(
                context,
                FirebaseOptions.Builder()
                    .setApplicationId(BuildConfig.FIREBASE_APP_ID)
                    .setProjectId(BuildConfig.FIREBASE_PROJECT_ID)
                    .setGcmSenderId(BuildConfig.FIREBASE_SENDER_ID)
                    .setApiKey(BuildConfig.FIREBASE_API_KEY)
                    .build(),
            )
            LiveNotifications.createChannel(context)
        }
    }

    override val isAvailable: Boolean by lazy {
        isConfigured &&
            GoogleApiAvailabilityLight.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
    }

    override fun permission(): PushPermission {
        val manager = NotificationManagerCompat.from(context)
        val granted = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        val channelOff = Build.VERSION.SDK_INT >= 26 &&
            manager.getNotificationChannelCompat(LiveNotifications.CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE
        return when {
            !granted && !preferences.getBoolean(ASKED, false) -> PushPermission.NOT_ASKED
            !granted || !manager.areNotificationsEnabled() || channelOff -> PushPermission.DENIED
            else -> PushPermission.ALLOWED
        }
    }

    /** 권한 창은 액티비티가 띄운다. 액티비티가 만들어질 때 부른다 */
    fun attach(activity: ComponentActivity) {
        launcher = activity.registerForActivityResult(RequestPermission()) { granted ->
            preferences.edit().putBoolean(ASKED, true).apply()
            answer?.complete(granted)
            answer = null
        }
    }

    override suspend fun requestPermission(): Boolean {
        if (Build.VERSION.SDK_INT < 33) return true
        val launcher = launcher ?: return false
        val waiting = answer ?: CompletableDeferred<Boolean>().also {
            answer = it
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        return waiting.await()
    }

    /** 실패하면(네트워크 등) 다음에 앱이 보일 때 PushController가 다시 부른다 */
    override fun registerForPush() {
        FirebaseMessaging.getInstance().register()
    }

    override fun openSettings() {
        val intent = if (Build.VERSION.SDK_INT >= 26) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
        }
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private companion object {
        const val ASKED = "asked"
    }
}

class PreferencesPushSettings(context: Context) : PushSettings {
    private val preferences = context.getSharedPreferences("push", Context.MODE_PRIVATE)
    override var isDisabled: Boolean
        get() = preferences.getBoolean("disabled", false)
        set(value) = preferences.edit().putBoolean("disabled", value).apply()
    override var hasOffered: Boolean
        get() = preferences.getBoolean("offered", false)
        set(value) = preferences.edit().putBoolean("offered", value).apply()
    override var registeredToken: String?
        get() = preferences.getString("registeredToken", null)
        set(value) = preferences.edit().putString("registeredToken", value).apply()
}
